# Provider Author Guide (V1)

This guide is for writing a ForgeX provider or template **without modifying ForgeX core**. A
package is a ZIP with a YAML manifest, JSON Schemas and declarative content. V1 packages are
**data only**: no scripts, plugins or executable code are ever run by the platform (ADR-013).

## 1. Layout

Provider ZIP:

```text
provider.yaml            # manifest
schemas/configuration.schema.json
templates/config/<name>.yml.ftl          # structured configuration fragment
templates/source/<Name>.java.ftl         # file contributions
templates/documentation/README.snippet.md.ftl
tests/expected-files.yaml                # optional author fixture (documentation value)
```

Template ZIP uses `template.yaml`, a `parametersSchema`, `files/` and the same slot model.

Start from a shipped example that matches your target family:

| Goal | Start from |
|---|---|
| A capability provider | `examples/packages/providers/springdoc` (small, no persistence) |
| A provider with config + persistence | `examples/packages/providers/rbac` (JPA) |
| A template | `examples/packages/templates/spring-boot-web` |

## 2. Manifest essentials

- `id` is a dotted, lowercase package id (`org.example.capability.vendor`).
- `version` is immutable SemVer 2.0.0; publish a new version to change content.
- `capabilities[].features` are checked against the capability's baseline in the catalog: missing
  baseline features produce a warning (`CAPABILITY_FEATURE_GAP`) the user must acknowledge.
- `requires` declares capability dependencies. Name provider ids only when the implementation is
  tied to a specific one; a template's structural capability does **not** satisfy a named provider
  requirement (this is what blocks ORM-specific providers on the wrong family).
- `conflicts` declares mutual exclusions; verify them with a test.
- `minimumForgeXVersion` gates platform compatibility.
- Provider configuration and template parameters must validate against the JSON Schemas you ship.

## 3. Slots and safety

- Contributions target template slots (`dependencies`, `application-config`, `source`, `resources`,
  `tests`, `documentation`); the resolver validates slot kinds and strategies.
- `target` is project-relative. The manifest schema rejects `..`, absolute paths and backslashes,
  and the platform re-validates every expanded path (`OUTPUT_PATH_INVALID`).
- Template data is escaped per output context (`${x?xml}`, `${x?json}`); numbers use a machine
  format and booleans a plain format so generated files parse on any locale.
- To emit a literal `${...}` in a generated file use `${"$"}{...}` or `<#noparse>`.
- Generated projects must contain real implementations — no TODOs or placeholder endpoints.

## 4. Generate a starter kit (the CLI)

Build the CLI once:

```bash
cd backend && ./mvnw -q package -DskipTests -pl forge-cli -am
```

Generate a minimal, valid package skeleton instead of starting from a blank directory:

```bash
java -jar backend/forge-cli/target/forge-cli-0.1.0-SNAPSHOT.jar scaffold --type provider \
    --id org.example.capability.myprovider ./my-provider
java -jar backend/forge-cli/target/forge-cli-0.1.0-SNAPSHOT.jar scaffold --type template \
    --id org.example.template.mytemplate ./my-template
```

Options: `--name` (display name; derived from the id otherwise), `--capability` (the capability id
the provider implements, default `api-documentation`), `--project-kind` (template project kind,
default `java-basic`). The skeleton passes `validate` as-is, carries comments pointing at the
fields to customize, and never overwrites a non-empty directory.

## 5. Validate offline (the CLI)

```bash
java -jar backend/forge-cli/target/forge-cli-0.1.0-SNAPSHOT.jar validate --type provider ./my-provider
java -jar backend/forge-cli/target/forge-cli-0.1.0-SNAPSHOT.jar validate --type template --json ./my-template.zip
```

Exit codes: `0` valid, `1` invalid, `2` usage/IO error. The CLI runs the **same** archive and
manifest pipeline as the server import — no database, no installation, no code execution. A
directory is packed with the deterministic ZIP builder, so validating a source tree matches the
published archive. Use `--json` in CI and fail the build on a non-zero exit.

## 6. Import and test on a running platform

1. Import the ZIP on **Templates** or **Providers** (validation report is shown). Alternatively use
   **From Git…** to import straight from your repository — see §6.1.
2. The version arrives `DISABLED` + `UNTRUSTED`; **Enable** it explicitly.
3. Use it in the **Create Project** wizard; read resolver diagnostics on the review step.
4. Build the generated project (`mvn -B verify`) and, for providers with behavior, exercise it at
   runtime. Record the evidence; only then is the family/provider "verified".

### 6.1 Importing from a Git repository

You can skip the manual ZIP step by importing a package directly from a Git repository pinned to a
commit (ADR-015):

- The commit must be a **full 40- or 64-character hexadecimal SHA** — resolve your branch or tag
  first (`git rev-parse HEAD`) and pin that. Branch names, tags and short SHAs are rejected so the
  imported content is always immutable.
- `https://` repositories work everywhere; `file://` URLs are accepted in local runtime mode only.
- URLs must not embed credentials (`user:pass@host`) — configure a git credential helper for the
  ForgeX service user instead. Public repositories need no configuration.
- The platform clones read-only in a constrained subprocess with a timeout and size limits, checks
  out the pinned commit, verifies the resolved SHA and runs the same validation pipeline as a ZIP
  upload. Nothing in the repository is executed.
- Every pushed commit needs a manual import: versions are immutable, so a new commit that changes
  the manifest `version` is a new package version, and re-importing the same commit is idempotent.

## 7. Compatibility and verification

- Declare the templates your provider supports under `compatibility.templates`. A provider on an
  undeclared template is blocked (`PROVIDER_COMPATIBILITY_MISMATCH`).
- The platform marks families `declared` vs `verified` in the compatibility catalog; run the
  acceptance build before claiming verification.
- Do not use `latest` versions — reference the compatibility catalog's pinned versions.

## 8. Security checklist for authors

- Never embed secrets; reference environment variables and list secret names with
  `sensitive: true`.
- Mask sensitive values before logging.
- Validate and quote all values you write into generated files.
- Keep packages small and declare every file your manifest references (the validator enforces it).
- Prefer the standard servlet/Spring contracts over depending on a specific authentication
  provider; conflicts should be declared rather than discovered at runtime.
