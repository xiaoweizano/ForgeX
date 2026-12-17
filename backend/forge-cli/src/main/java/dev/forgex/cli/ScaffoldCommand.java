package dev.forgex.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Offline scaffold for provider/template starter kits (V1.1): generates a minimal, valid package
 * skeleton that passes {@code forge-cli validate} as-is, with comments pointing the author at the
 * fields to customize. Directories are never overwritten.
 */
final class ScaffoldCommand {

    private static final String PACKAGE_ID_PATTERN = "^(?!\\.\\.)[a-z][a-z0-9]*(\\.[a-z][a-z0-9-]*)+$";

    /** The project kinds the template schema allows (schema v1). */
    private static final List<String> PROJECT_KINDS = List.of(
            "java-basic",
            "java-multi-module",
            "spring-boot-web",
            "spring-boot-mybatis",
            "spring-boot-web-jpa",
            "spring-boot-jpa",
            "spring-boot-enterprise");

    private ScaffoldCommand() {}

    static int run(List<String> args, PrintStream out, PrintStream err) {
        String type = null;
        String id = null;
        String name = null;
        String capability = null;
        String projectKind = "java-basic";
        Path target = null;
        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            switch (arg) {
                case "--type" -> {
                    String value = valueOf(args, ++i, "--type", err);
                    if (value == null) {
                        return 2;
                    }
                    if (!"provider".equals(value) && !"template".equals(value)) {
                        err.println("--type must be 'provider' or 'template'");
                        return 2;
                    }
                    type = value;
                }
                case "--id" -> {
                    id = valueOf(args, ++i, "--id", err);
                    if (id == null) {
                        return 2;
                    }
                }
                case "--name" -> {
                    name = valueOf(args, ++i, "--name", err);
                    if (name == null) {
                        return 2;
                    }
                }
                case "--capability" -> {
                    capability = valueOf(args, ++i, "--capability", err);
                    if (capability == null) {
                        return 2;
                    }
                }
                case "--project-kind" -> {
                    projectKind = valueOf(args, ++i, "--project-kind", err);
                    if (projectKind == null) {
                        return 2;
                    }
                }
                case "--help", "-h" -> {
                    usage(out);
                    return 0;
                }
                default -> {
                    if (arg.startsWith("--")) {
                        err.println("Unknown option: " + arg);
                        return 2;
                    }
                    if (target != null) {
                        err.println("Only one target directory may be given.");
                        return 2;
                    }
                    target = Path.of(arg);
                }
            }
        }
        if (type == null || id == null || target == null) {
            err.println("scaffold requires --type, --id and a target directory.");
            usage(err);
            return 2;
        }
        if (!id.matches(PACKAGE_ID_PATTERN)) {
            err.println("--id must be a reverse-DNS lowercase package id, e.g. org.example.myprovider.");
            return 2;
        }
        if ("template".equals(type) && !PROJECT_KINDS.contains(projectKind)) {
            err.println("--project-kind must be one of: " + String.join(", ", PROJECT_KINDS));
            return 2;
        }
        String resolvedCapability = capability != null ? capability : "api-documentation";
        if (!resolvedCapability.matches("^[a-z][a-z0-9-]{0,63}$")) {
            err.println("--capability must be a lowercase capability id, e.g. api-documentation.");
            return 2;
        }
        String resolvedName = name != null ? name : humanName(id);
        String simpleName = id.substring(id.lastIndexOf('.') + 1);

        try {
            return write(type, id, resolvedName, resolvedCapability, projectKind, simpleName, target, out);
        } catch (IOException e) {
            err.println("Could not write the package skeleton: " + e.getMessage());
            return 2;
        }
    }

    private static int write(
            String type,
            String id,
            String name,
            String capability,
            String projectKind,
            String simpleName,
            Path target,
            PrintStream out)
            throws IOException {
        if (Files.exists(target)) {
            try (var entries = Files.list(target)) {
                if (entries.findAny().isPresent()) {
                    throw new IOException("target directory already exists and is not empty: " + target);
                }
            }
        } else {
            Files.createDirectories(target);
        }

        if ("provider".equals(type)) {
            writeFile(target, "provider.yaml", providerManifest(id, name, capability));
            writeFile(target, "templates/documentation/README.snippet.md.ftl", providerDocumentation(name));
        } else {
            writeFile(target, "template.yaml", templateManifest(id, name, projectKind));
            writeFile(target, "schemas/parameters.schema.json", templateParametersSchema());
            writeFile(target, "files/README.md.ftl", templateReadme(name));
        }
        writeFile(target, "README.md", authorReadme(type, id, name));

        out.println("Scaffolded a " + type + " starter kit in "
                + target.toAbsolutePath().normalize());
        out.println("  id: " + id);
        out.println("Next steps:");
        out.println("  1. Edit the manifest and templates (see docs/PROVIDER_AUTHOR_GUIDE.md).");
        out.println("  2. Validate offline:  java -jar forge-cli.jar validate --type " + type + " "
                + target.toAbsolutePath().normalize());
        out.println("  3. Commit to a git repository and import via \"From Git…\" pinned to a full"
                + " commit SHA, or import the ZIP directly. Versions are immutable — bump the"
                + " manifest version for every change.");
        return 0;
    }

    private static void writeFile(Path root, String relative, String content) throws IOException {
        Path path = root.resolve(relative);
        Files.createDirectories(path.getParent());
        Files.writeString(path, content);
    }

    private static String providerManifest(String id, String name, String capability) {
        return """
                # ForgeX provider manifest (schema version 1). Unknown fields are rejected.
                # Field reference: docs/PROVIDER_SPEC.md — author workflow: docs/PROVIDER_AUTHOR_GUIDE.md
                schemaVersion: "1"
                id: %s
                name: %s
                version: 0.1.0
                description: >-
                  Replace this description with what the provider actually adds to generated
                  projects (two or three sentences).
                category: developer-productivity
                maintainers:
                  - name: Your Name
                license: Apache-2.0
                capabilities:
                  # Declare the capability this provider implements. The id must exist in the
                  # capability catalog (docs/CAPABILITY_CATALOG.md); features should match the
                  # capability's baseline or the resolver will raise a warning.
                  - id: %s
                    level: implementation
                    selection: primary
                    features:
                      - starter-feature
                compatibility:
                  java:
                    - "21"
                  buildTools:
                    - id: maven
                      versions:
                        - "3.9.x"
                  templates:
                    # Declare every template the provider supports; the resolver blocks providers
                    # on undeclared templates. Add more entries as you verify them.
                    - id: org.forgex.template.java-basic
                      versions:
                        - ">=1.0.0 <2.0.0"
                generation:
                  templateRoot: templates
                  # The documentation slot works on every shipped template. Add application-config,
                  # source, dependencies or resources contributions as your provider grows — each
                  # needs a matching file under templates/.
                  contributions:
                    - slot: documentation
                      source: templates/documentation/README.snippet.md.ftl
                      strategy: append-block
                minimumForgeXVersion: ">=0.7.0 <1.0.0"
                """.formatted(id, name, capability);
    }

    private static String providerDocumentation(String name) {
        return """
                ## %s

                This block is appended to the generated project's README by the %s provider.
                Replace it with real usage instructions once the provider contributes more than
                documentation.
                """.formatted(name, name);
    }

    private static String templateManifest(String id, String name, String projectKind) {
        return """
                # ForgeX template manifest (schema version 1). Unknown fields are rejected.
                # Field reference: docs/TEMPLATE_SPEC.md — author workflow: docs/PROVIDER_AUTHOR_GUIDE.md
                schemaVersion: "1"
                id: %s
                name: %s
                version: 0.1.0
                description: >-
                  Replace this description with the project shape this template produces.
                license: Apache-2.0
                maintainers:
                  - name: Your Name
                projectKind: %s
                buildSystems:
                  - maven
                parametersSchema: schemas/parameters.schema.json
                files:
                  # Base output files. Targets are project-relative; ${packagePath} expands to the
                  # user's package path. Add sources, tests and resources as the template grows.
                  - source: files/README.md.ftl
                    target: README.md
                    strategy: create
                slots:
                  # Slots let providers contribute. Keep the documentation slot; add dependencies,
                  # application-config, source, resources and tests slots when the shape needs them
                  # (see docs/TEMPLATE_SPEC.md for slot kinds and merge strategies).
                  - id: documentation
                    kind: documentation
                    target: README.md
                    merge: append-block
                    description: Provider documentation blocks appended to the README.
                compatibility:
                  java:
                    - "21"
                  buildTools:
                    - id: maven
                      versions:
                        - "3.9.x"
                minimumForgeXVersion: ">=0.7.0 <1.0.0"
                """.formatted(id, name, projectKind);
    }

    private static String templateParametersSchema() {
        return """
                {
                  "$schema": "https://json-schema.org/draft/2020-12/schema",
                  "type": "object",
                  "description": "Template parameters collected in the wizard. Declare the properties your FreeMarker templates reference.",
                  "properties": {},
                  "additionalProperties": true
                }
                """;
    }

    private static String templateReadme(String name) {
        return """
                # ${project.name}

                Generated by ForgeX from the `%s` template. Replace this file's content with the
                real introduction to the generated project.
                """.formatted(name);
    }

    private static String authorReadme(String type, String id, String name) {
        return """
                # %s starter kit

                Generated by `forge-cli scaffold` for the %s package `%s`.

                1. Edit the manifest (`%s.yaml`) and the templates; the comments point at the fields
                   to customize.
                2. Validate offline with the exact server pipeline:
                   `java -jar forge-cli.jar validate --type %s .`
                3. Commit to a git repository and import through the platform's **From Git…** flow
                   pinned to a full commit SHA, or import a ZIP directly. Imported versions start
                   disabled and untrusted; enabling is an explicit operator action.
                4. Package versions are immutable — bump `version` for every change and never edit a
                   published version.
                """.formatted(name, type, id, type, type);
    }

    private static String humanName(String id) {
        String lastSegment = id.substring(id.lastIndexOf('.') + 1);
        String[] words = lastSegment.split("-");
        var builder = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append(' ');
            }
            builder.append(Character.toUpperCase(word.charAt(0)))
                    .append(word.substring(1).toLowerCase(Locale.ROOT));
        }
        return builder.length() > 0 ? builder.toString() : "Unnamed Package";
    }

    private static String valueOf(List<String> args, int index, String option, PrintStream err) {
        if (index >= args.size()) {
            err.println("Missing value for " + option);
            return null;
        }
        return args.get(index);
    }

    private static void usage(PrintStream stream) {
        stream.println("""
                ForgeX CLI — scaffold a provider/template starter kit (offline)

                Usage:
                  forge-cli scaffold --type provider --id org.example.myprovider <target-dir>
                  forge-cli scaffold --type template --id org.example.mytemplate <target-dir>

                Options:
                  --type           provider | template (required)
                  --id             reverse-DNS lowercase package id (required)
                  --name           display name (default: derived from the id)
                  --capability     capability id the provider implements (default: api-documentation)
                  --project-kind   template project kind (default: java-basic)
                  --help           show this help

                The skeleton passes `forge-cli validate` as-is and never overwrites an existing
                non-empty directory. Exit codes: 0 scaffolded, 2 usage or I/O error.
                """);
    }

    /** Convenience for tests and the dispatcher. */
    static int run(String[] args, PrintStream out, PrintStream err) {
        List<String> list = new ArrayList<>();
        for (String arg : args) {
            list.add(arg);
        }
        return run(list, out, err);
    }
}
