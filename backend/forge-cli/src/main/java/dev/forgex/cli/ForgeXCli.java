package dev.forgex.cli;

import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.SemVer;
import dev.forgex.core.validator.ArchiveInspection;
import dev.forgex.core.validator.ArchiveInspector;
import dev.forgex.core.validator.ArchiveLimits;
import dev.forgex.core.validator.ManifestValidationResult;
import dev.forgex.core.validator.ManifestValidator;
import dev.forgex.core.validator.PackageValidationReport;
import dev.forgex.core.validator.ValidationDiagnostic;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Offline package validator for provider/template authors. It runs the same archive and manifest
 * validation pipeline as the server's import endpoint, without a database, storage or Spring
 * context, so authors can verify a package before distributing it.
 *
 * <pre>
 *   java -jar forge-cli.jar validate --type provider org.example.provider.zip
 *   java -jar forge-cli.jar validate --type template --json org.example.template/
 * </pre>
 *
 * The <em>directory</em> form builds a deterministic ZIP from the directory (the same builder the
 * server uses for built-in packages), so validation of a source tree matches validation of the
 * published archive. Exit codes: 0 valid, 1 invalid, 2 usage/IO error.
 */
public final class ForgeXCli {

    /** Matches the platform's default package limits (application.yml). */
    private static final ArchiveLimits DEFAULT_LIMITS =
            new ArchiveLimits(20L * 1024 * 1024, 5_000, 8L * 1024 * 1024, 64L * 1024 * 1024, 200);

    private ForgeXCli() {}

    public static void main(String[] args) {
        int exit = run(args, System.out, System.err);
        if (exit != 0) {
            System.exit(exit);
        }
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length == 0 || isHelp(args[0])) {
            usage(out);
            return args.length == 0 ? 2 : 0;
        }
        if ("scaffold".equals(args[0])) {
            return ScaffoldCommand.run(rest(args), out, err);
        }
        if ("generate".equals(args[0])) {
            return GenerateCommand.run(rest(args), out, err);
        }
        if ("write".equals(args[0])) {
            return WriteCommand.run(rest(args), out, err);
        }
        if ("compare-plans".equals(args[0])) {
            return ComparePlansCommand.run(rest(args), out, err);
        }
        if ("hash-password".equals(args[0])) {
            // Server-mode credential helper (ADR-017): PBKDF2 hash for forgex.security.*-hash.
            if (args.length < 2) {
                err.println("hash-password requires the secret as an argument:");
                err.println("  forge-cli hash-password <secret>");
                return 2;
            }
            out.println(dev.forgex.core.security.PasswordHashes.hash(args[1]));
            return 0;
        }
        if (!"validate".equals(args[0])) {
            err.println("Unknown command: " + args[0]);
            usage(err);
            return 2;
        }
        PackageType type = null;
        boolean json = false;
        Path input = null;
        for (int i = 1; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--type" -> {
                    if (i + 1 >= args.length) {
                        err.println("Missing value for --type");
                        return 2;
                    }
                    try {
                        type = PackageType.parse(args[++i]);
                    } catch (IllegalArgumentException e) {
                        err.println("--type must be 'provider' or 'template'");
                        return 2;
                    }
                }
                case "--json" -> json = true;
                case "--help", "-h" -> {
                    usage(out);
                    return 0;
                }
                default -> {
                    if (arg.startsWith("--")) {
                        err.println("Unknown option: " + arg);
                        return 2;
                    }
                    if (input != null) {
                        err.println("Only one package path may be given.");
                        return 2;
                    }
                    input = Path.of(arg);
                }
            }
        }
        if (type == null || input == null) {
            err.println("validate requires --type and a package path.");
            usage(err);
            return 2;
        }

        byte[] archive;
        try {
            archive = load(input);
        } catch (IOException e) {
            err.println("Could not read the package path: " + e.getMessage());
            return 2;
        }

        PackageValidationReport combined = validate(type, archive);
        if (json) {
            out.println(ValidationReportJson.render(type, input.toString(), combined));
        } else {
            printHuman(type, input, combined, out);
        }
        return combined.hasErrors() ? 1 : 0;
    }

    /** Runs the same validation pipeline as the server import, stopping where persistence begins. */
    static PackageValidationReport validate(PackageType type, byte[] archive) {
        ArchiveInspector inspector = new ArchiveInspector();
        ManifestValidator manifestValidator = new ManifestValidator();
        ArchiveInspection inspection = inspector.inspect(type, archive, DEFAULT_LIMITS);
        if (inspection.report().hasErrors() || inspection.manifestBytes() == null) {
            return inspection.report();
        }
        ManifestValidationResult manifestResult =
                manifestValidator.validate(type, inspection.manifestBytes(), inspection.contents());
        PackageValidationReport combined =
                inspection.report().withAll(manifestResult.report().diagnostics());
        if (manifestResult.manifest() == null || combined.hasErrors()) {
            return combined;
        }
        String version = manifestResult.manifest().path("version").asText();
        try {
            SemVer.parse(version);
        } catch (IllegalArgumentException e) {
            return combined.with(ValidationDiagnostic.error(
                    "VERSION_INVALID", "/version", "Version must be valid SemVer 2.0.0.", null));
        }
        return combined;
    }

    /** Reads a ZIP file or builds a deterministic archive from a package directory. */
    private static byte[] load(Path input) throws IOException {
        if (!Files.exists(input)) {
            throw new IOException("path does not exist: " + input);
        }
        if (Files.isDirectory(input)) {
            var files = new java.util.LinkedHashMap<String, byte[]>();
            try (var walk = Files.walk(input)) {
                List<Path> regular = walk.filter(Files::isRegularFile).toList();
                for (Path file : regular) {
                    String relative = input.relativize(file).toString().replace('\\', '/');
                    files.put(relative, Files.readAllBytes(file));
                }
            }
            return dev.forgex.core.packages.DeterministicZip.build(files);
        }
        return Files.readAllBytes(input);
    }

    private static void printHuman(PackageType type, Path input, PackageValidationReport report, PrintStream out) {
        out.println("ForgeX package validation");
        out.println("  type : " + type.apiName());
        out.println("  input: " + input);
        List<ValidationDiagnostic> errors = new ArrayList<>();
        List<ValidationDiagnostic> warnings = new ArrayList<>();
        for (ValidationDiagnostic diagnostic : report.diagnostics()) {
            if (diagnostic.severity() == dev.forgex.core.validator.ValidationSeverity.ERROR) {
                errors.add(diagnostic);
            } else {
                warnings.add(diagnostic);
            }
        }
        for (ValidationDiagnostic diagnostic : report.diagnostics()) {
            String severity = diagnostic.severity().name();
            out.println("  " + severity + "  " + diagnostic.code()
                    + (diagnostic.field() == null ? "" : "  " + diagnostic.field()));
            out.println("         " + diagnostic.message());
            if (diagnostic.remediation() != null) {
                out.println("         fix: " + diagnostic.remediation());
            }
        }
        out.println(
                report.hasErrors()
                        ? "Result: INVALID (" + errors.size() + " error(s), " + warnings.size() + " warning(s))"
                        : "Result: VALID (" + warnings.size() + " warning(s))");
    }

    private static String[] rest(String[] args) {
        String[] rest = new String[args.length - 1];
        System.arraycopy(args, 1, rest, 0, rest.length);
        return rest;
    }

    private static boolean isHelp(String arg) {
        return "--help".equals(arg) || "-h".equals(arg) || "help".equals(arg.toLowerCase(Locale.ROOT));
    }

    private static void usage(PrintStream stream) {
        stream.println("""
                ForgeX CLI — offline package tooling for provider/template authors

                Usage:
                  forge-cli validate --type provider <package.zip|package-dir> [--json]
                  forge-cli validate --type template <package.zip|package-dir> [--json]
                  forge-cli scaffold --type provider --id org.example.myprovider <target-dir>
                  forge-cli scaffold --type template --id org.example.mytemplate <target-dir>
                  forge-cli generate --template <dir|zip> [--provider <dir|zip>]... \\
                      --spec <spec.json> [--out <project.zip>] [--emit-plan <plan.json>] [--json]
                  forge-cli compare-plans <left-plan.json> <right-plan.json> [--json]
                  forge-cli write --agent <url> --token <token> --zip <artifact.zip> --dir <dir> [--preview]

                Commands:
                  validate      run the same archive and manifest checks as the server import
                  scaffold      generate a starter-kit package skeleton that validates as-is
                  generate      render a project ZIP from local packages with the core engine
                  compare-plans report the structural differences between two generation plans
                  write         write an artifact through the local agent (V1.3)

                Exit codes: 0 success/valid, 1 invalid/blocked, 2 usage or I/O error.
                Nothing is installed and no code from a package is ever executed.
                """);
    }
}
