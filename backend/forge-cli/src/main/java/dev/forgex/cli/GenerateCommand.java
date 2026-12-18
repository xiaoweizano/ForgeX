package dev.forgex.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion;
import dev.forgex.core.generator.FreeMarkerRenderer;
import dev.forgex.core.generator.GeneratedProject;
import dev.forgex.core.generator.GenerationException;
import dev.forgex.core.generator.GenerationLimits;
import dev.forgex.core.generator.Generator;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import dev.forgex.core.resolver.Resolver.ResolutionOutcome;
import dev.forgex.core.validator.ArchiveLimits;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Offline project generation with the same core engine as the server (V1.2): loads local template
 * and provider packages, validates the spec against the frozen schema, resolves with the bundled
 * catalogs and renders the deterministic project ZIP. Nothing is installed, nothing is executed
 * and an existing output file is never overwritten.
 */
final class GenerateCommand {

    /** Matches the platform's default package limits. */
    private static final ArchiveLimits DEFAULT_LIMITS =
            new ArchiveLimits(20L * 1024 * 1024, 5_000, 8L * 1024 * 1024, 64L * 1024 * 1024, 200);

    private static final JsonSchema SPEC_SCHEMA = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
            .getSchema(
                    loadResource("schemas/generation/project-spec.schema.json"),
                    SchemaValidatorsConfig.builder().locale(Locale.US).build());

    private GenerateCommand() {}

    static int run(String[] args, java.io.PrintStream out, java.io.PrintStream err) {
        Path template = null;
        List<Path> providers = new ArrayList<>();
        Path specFile = null;
        Path output = null;
        Path outDir = null;
        Path emitPlan = null;
        boolean gitInit = false;
        String gitCommitMessage = null;
        List<String> gitConfig = new ArrayList<>();
        boolean json = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--template" -> {
                    template = pathOf(args, ++i, err);
                    if (template == null) {
                        return 2;
                    }
                }
                case "--provider" -> {
                    Path provider = pathOf(args, ++i, err);
                    if (provider == null) {
                        return 2;
                    }
                    providers.add(provider);
                }
                case "--spec" -> {
                    specFile = pathOf(args, ++i, err);
                    if (specFile == null) {
                        return 2;
                    }
                }
                case "--out" -> {
                    output = pathOf(args, ++i, err);
                    if (output == null) {
                        return 2;
                    }
                }
                case "--out-dir" -> {
                    outDir = pathOf(args, ++i, err);
                    if (outDir == null) {
                        return 2;
                    }
                }
                case "--emit-plan" -> {
                    emitPlan = pathOf(args, ++i, err);
                    if (emitPlan == null) {
                        return 2;
                    }
                }
                case "--git-init" -> gitInit = true;
                case "--git-commit" -> {
                    if (i + 1 >= args.length) {
                        err.println("Missing value for --git-commit");
                        return 2;
                    }
                    gitCommitMessage = args[++i];
                }
                case "--git-config" -> {
                    if (i + 1 >= args.length) {
                        err.println("Missing value for --git-config");
                        return 2;
                    }
                    gitConfig.add(args[++i]);
                }
                case "--json" -> json = true;
                case "--help", "-h" -> {
                    usage(out);
                    return 0;
                }
                default -> {
                    err.println("Unknown option: " + args[i]);
                    usage(err);
                    return 2;
                }
            }
        }
        if (template == null || specFile == null) {
            err.println("generate requires --template and --spec.");
            usage(err);
            return 2;
        }
        if (gitCommitMessage != null || gitInit) {
            if (outDir == null) {
                err.println("--git-init/--git-commit require --out-dir.");
                return 2;
            }
            gitInit = true;
        }
        if (output != null && outDir != null) {
            err.println("Use either --out (ZIP) or --out-dir (expanded project), not both.");
            return 2;
        }

        try {
            return generate(
                    template,
                    providers,
                    specFile,
                    output,
                    outDir,
                    emitPlan,
                    gitInit,
                    gitCommitMessage,
                    gitConfig,
                    json,
                    out,
                    err);
        } catch (GenerationException e) {
            e.diagnostics()
                    .forEach(diagnostic -> err.println(
                            diagnostic.severity() + "  " + diagnostic.code() + "  " + diagnostic.message()));
            return 1;
        } catch (IOException e) {
            err.println("Generation failed: " + e.getMessage());
            return 2;
        }
    }

    private static int generate(
            Path template,
            List<Path> providers,
            Path specFile,
            Path output,
            Path outDir,
            Path emitPlan,
            boolean gitInit,
            String gitCommitMessage,
            List<String> gitConfig,
            boolean json,
            java.io.PrintStream out,
            java.io.PrintStream err)
            throws IOException {
        LocalPackageStore store = new LocalPackageStore();
        store.install(PackageType.TEMPLATE, template, DEFAULT_LIMITS);
        for (Path provider : providers) {
            store.install(PackageType.PROVIDER, provider, DEFAULT_LIMITS);
        }

        ProjectSpec spec = loadSpec(specFile);

        Resolver resolver = new Resolver(
                store.templateRepository(),
                store.providerRepository(),
                store.capabilityRepository(),
                store.compatibilityRepository(),
                new dev.forgex.common.id.UlidIdGenerator(),
                java.time.Clock.systemUTC(),
                PlatformVersion.VERSION);
        ResolutionOutcome resolution = resolver.resolve(spec, false);
        for (var diagnostic : resolution.diagnostics()) {
            out.println(diagnostic.severity() + "  " + diagnostic.code() + "  " + diagnostic.message());
        }
        if (!"valid".equals(resolution.status()) && !"warning".equals(resolution.status())) {
            err.println("Resolution status: " + resolution.status() + " — generation is blocked.");
            return 1;
        }
        if (emitPlan != null) {
            // The resolved plan is written verbatim (pretty-printed) so two runs can be compared
            // with `compare-plans`; the plan document is the same immutable snapshot the server
            // stores for a generation job.
            if (Files.exists(emitPlan)) {
                err.println("The plan file already exists and is never overwritten: " + emitPlan);
                return 2;
            }
            Files.createDirectories(emitPlan.toAbsolutePath().getParent());
            Files.writeString(
                    emitPlan,
                    Json.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(resolution.plan()),
                    StandardCharsets.UTF_8);
        }

        Generator generator = new Generator(
                store.templateRepository(),
                store.providerRepository(),
                store.blobStore(),
                new dev.forgex.core.validator.ArchiveInspector(),
                DEFAULT_LIMITS,
                GenerationLimits.defaults(),
                new FreeMarkerRenderer(),
                PlatformVersion.VERSION);
        GeneratedProject project = generator.generate(resolution.plan());

        // ZIP output (--out or default) and expanded-directory output (--out-dir) are mutually
        // exclusive; the directory must not exist or be empty — never overwritten (CLAUDE.md 11).
        Path target;
        if (outDir != null) {
            Path resolved = outDir.toAbsolutePath().normalize();
            if (Files.exists(resolved)) {
                try (var entries = Files.list(resolved)) {
                    if (entries.findAny().isPresent()) {
                        err.println("The output directory already exists and is never overwritten: " + resolved);
                        return 2;
                    }
                }
            } else {
                Files.createDirectories(resolved);
            }
            expand(project.zip(), resolved);
            if (gitInit) {
                int git = initializeGit(resolved, gitCommitMessage, gitConfig, err);
                if (git != 0) {
                    return git;
                }
            }
            target = resolved;
        } else {
            target = output != null ? output : Path.of(spec.artifactId() + ".zip");
            if (Files.exists(target)) {
                err.println("The output file already exists and is never overwritten: " + target);
                return 2;
            }
            Files.createDirectories(target.toAbsolutePath().getParent());
            Files.write(target, project.zip());
        }

        if (json) {
            out.println(Json.toJson(Map.of(
                    "artifact",
                    target.toString(),
                    "fileCount",
                    project.files().size(),
                    "zipSha256",
                    project.zipSha256(),
                    "planHash",
                    project.planHash(),
                    "sizeBytes",
                    project.zip().length,
                    "gitInitialized",
                    gitInit)));
        } else {
            out.println("Generated project: " + target.toAbsolutePath().normalize());
            out.println("  files: " + project.files().size());
            out.println("  sha256: " + project.zipSha256());
            out.println("  plan:   " + project.planHash());
            if (outDir != null) {
                out.println("  git:    "
                        + (gitInit
                                ? "initialized" + (gitCommitMessage != null ? ", committed" : "")
                                : "not requested"));
            }
        }
        return 0;
    }

    /** Defensive extraction of the generated ZIP: entries were built by this process, but the
     * same workspace-safety checks as the build verifier apply before any file touches disk. */
    private static void expand(byte[] zip, Path root) throws IOException {
        int entries = 0;
        try (var stream = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            java.util.zip.ZipEntry entry;
            while ((entry = stream.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                if (++entries > 20_000) {
                    throw new IOException("the artifact contains too many entries");
                }
                String name = entry.getName();
                if (name.startsWith("/") || name.contains("\\") || name.contains("..")) {
                    throw new IOException("unsafe artifact path: " + name);
                }
                Path targetPath = root.resolve(name).normalize();
                if (!targetPath.startsWith(root)) {
                    throw new IOException("artifact entry escapes the output directory: " + name);
                }
                Files.createDirectories(targetPath.getParent());
                Files.copy(stream, targetPath);
            }
        }
    }

    /** Opt-in local git initialization + optional first commit as a constrained subprocess. */
    private static int initializeGit(
            Path projectDir, String commitMessage, List<String> config, java.io.PrintStream err) {
        int init = gitRun(projectDir, config, err, "init");
        if (init != 0) {
            return init;
        }
        if (commitMessage == null) {
            return 0;
        }
        int add = gitRun(projectDir, config, err, "add", "-A");
        if (add != 0) {
            return add;
        }
        return gitRun(projectDir, config, err, "commit", "-m", commitMessage);
    }

    private static int gitRun(Path projectDir, List<String> config, java.io.PrintStream err, String... args) {
        List<String> command = new ArrayList<>();
        command.add("git");
        for (String entry : config) {
            int separator = entry.indexOf('=');
            if (separator <= 0) {
                err.println("--git-config expects key=value, got: " + entry);
                return 2;
            }
            command.add("-c");
            command.add(entry);
        }
        for (String arg : args) {
            command.add(arg);
        }
        Process process;
        try {
            process = new ProcessBuilder(command)
                    .directory(projectDir.toFile())
                    .redirectErrorStream(true)
                    .start();
        } catch (IOException e) {
            err.println("The git executable could not be started: " + e.getMessage());
            return 2;
        }
        String output;
        try (var stream = process.getInputStream()) {
            output = new String(stream.readAllBytes(), StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            output = "";
        }
        boolean finished;
        try {
            finished = process.waitFor(60, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            err.println("The git command was interrupted.");
            return 2;
        }
        if (!finished) {
            process.destroyForcibly();
            err.println("The git command timed out.");
            return 2;
        }
        if (process.exitValue() != 0) {
            err.println("git " + args[0] + " failed (exit " + process.exitValue() + "): "
                    + output.substring(0, Math.min(output.length(), 2_000)));
            if (output.contains("user.name") || output.contains("user.email")) {
                err.println("Configure a git identity (git config user.name / user.email) or pass "
                        + "--git-config user.name=... --git-config user.email=...");
            }
            return 2;
        }
        return 0;
    }

    static ProjectSpec loadSpec(Path specFile) throws IOException {
        JsonNode spec;
        try {
            spec = Json.parseJson(Files.readString(specFile, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw new IOException("The spec file is not valid JSON: " + specFile);
        }
        var errors = SPEC_SCHEMA.validate(spec);
        if (!errors.isEmpty()) {
            List<String> messages = errors.stream()
                    .limit(10)
                    .map(error -> error.getInstanceLocation() + " " + error.getMessage())
                    .toList();
            throw new IOException("The spec does not match the frozen project-spec schema: " + messages);
        }
        return ProjectSpec.parse(spec);
    }

    private static Path pathOf(String[] args, int index, java.io.PrintStream err) {
        if (index >= args.length) {
            err.println("Missing value for " + args[index - 1]);
            return null;
        }
        return Path.of(args[index]);
    }

    private static JsonNode loadResource(String path) {
        try (var stream = GenerateCommand.class.getClassLoader().getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("Missing bundled resource: " + path);
            }
            return Json.parseJson(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void usage(java.io.PrintStream stream) {
        stream.println("""
                ForgeX CLI — offline project generation with the core engine (V1.2)

                Usage:
                  forge-cli generate --template <dir|zip> [--provider <dir|zip>]... \\
                      --spec <spec.json> [--out <project.zip>] [--emit-plan <plan.json>] [--json]
                  forge-cli generate ... --out-dir <dir> [--git-init] [--git-commit "<message>"]
                      [--git-config user.name=...] [--git-config user.email=...]

                Options:
                  --template  the template package (required)
                  --provider  provider packages, repeatable
                  --spec      project specification JSON (frozen project-spec schema)
                  --out       output ZIP path (default: <artifactId>.zip); never overwritten
                  --out-dir   expand the project into this directory instead of a ZIP; the
                              directory must be new or empty and is never overwritten
                  --git-init  opt-in: run `git init` in the expanded project (needs --out-dir)
                  --git-commit  opt-in: stage everything and create the first commit
                                (implies --git-init)
                  --git-config  key=value passed to git as -c, repeatable (identity etc.)
                  --emit-plan write the resolved plan JSON for later `compare-plans` runs
                  --json      machine-readable summary

                The resolver runs with the bundled capability and compatibility catalogs, so the
                compatibility rules match the platform. Exit codes: 0 generated, 1 blocked by
                diagnostics, 2 usage or I/O error. Nothing from a package is executed.
                """);
    }
}
