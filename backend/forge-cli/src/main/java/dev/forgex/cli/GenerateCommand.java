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
        Path emitPlan = null;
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
                case "--emit-plan" -> {
                    emitPlan = pathOf(args, ++i, err);
                    if (emitPlan == null) {
                        return 2;
                    }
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

        try {
            return generate(template, providers, specFile, output, emitPlan, json, out, err);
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
            Path emitPlan,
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

        Path target = output != null ? output : Path.of(spec.artifactId() + ".zip");
        if (Files.exists(target)) {
            err.println("The output file already exists and is never overwritten: " + target);
            return 2;
        }
        Files.createDirectories(target.toAbsolutePath().getParent());
        Files.write(target, project.zip());

        if (json) {
            out.println(Json.toJson(Map.of(
                    "artifact", target.toString(),
                    "fileCount", project.files().size(),
                    "zipSha256", project.zipSha256(),
                    "planHash", project.planHash(),
                    "sizeBytes", project.zip().length)));
        } else {
            out.println("Generated project: " + target.toAbsolutePath().normalize());
            out.println("  files: " + project.files().size());
            out.println("  sha256: " + project.zipSha256());
            out.println("  plan:   " + project.planHash());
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

                Options:
                  --template  the template package (required)
                  --provider  provider packages, repeatable
                  --spec      project specification JSON (frozen project-spec schema)
                  --out       output ZIP path (default: <artifactId>.zip); never overwritten
                  --emit-plan write the resolved plan JSON for later `compare-plans` runs
                  --json      machine-readable summary

                The resolver runs with the bundled capability and compatibility catalogs, so the
                compatibility rules match the platform. Exit codes: 0 generated, 1 blocked by
                diagnostics, 2 usage or I/O error. Nothing from a package is executed.
                """);
    }
}
