# Provider Package Specification

## 1. Purpose

A Provider is a versioned implementation package for one or more capabilities. It is not a running plugin in V1. It contributes declarative metadata, dependencies, configuration schemas, templates and generation rules.

Examples:
- Authentication: Sa-Token, Spring Security
- ORM: MyBatis-Plus, MyBatis, JPA
- Data scope: MyBatis-Plus Data Scope implementation
- API docs: Springdoc OpenAPI

## 2. Capability/provider distinction

Capability says *what* is needed, e.g. authentication.
Provider says *how* it is implemented, e.g. Sa-Token.

A capability may have multiple providers. A provider may implement several capabilities, but each capability implementation must declare its behavior and requirements independently.

Data scope is not automatically provided by authentication. Sa-Token and Spring Security must not be treated as data-row filtering implementations.

## 3. Package layout

```text
provider-auth-sa-token/
  provider.yaml
  README.md
  CHANGELOG.md
  dependencies.yaml
  compatibility.yaml
  conflicts.yaml
  capabilities/
    authentication.yaml
  schemas/
    configuration.schema.json
  templates/
    pom.xml.ftl
    config/
    source/
  tests/
    manifest-tests.yaml
    expected-files.yaml
  assets/
```

## 4. Manifest concept

A manifest should contain:
- `schemaVersion`
- `id` (stable reverse-DNS or namespace-qualified ID)
- `name`
- `version` (SemVer)
- `description`
- `category`
- `maintainers`
- `license`
- `tags` (optional discovery tags, ≤20 unique lowercase kebab tokens, used for catalog filtering)
- `capabilities`
- `compatibility.projectFamilies` (optional; the project families this provider supports — the
  resolver blocks selections against any other family instead of silently generating wrong code)
- `requires`
- `dependencies`
- `compatibility`
- `conflicts`
- `configurationSchema`
- `generation`
- `files`
- `minimumForgeXVersion`

A full versioned JSON Schema must be authored in Sprint 0. The above is a conceptual field list, not a final schema.

Example (illustrative only):

```yaml
schemaVersion: "1"
id: "org.forgex.auth.sa-token"
name: "Sa-Token Authentication"
version: "1.0.0"
category: "authentication"
capabilities:
  - id: "authentication"
    level: "implementation"
    features:
      - login
      - logout
      - token-validation
      - session-management
compatibility:
  java: [21]
  springBoot: ["3.x"]
requires:
  - capability: "web"
dependencies:
  - groupId: "cn.dev33"
    artifactId: "sa-token-spring-boot3-starter"
    versionRef: "satoken"
generation:
  templateRoot: "templates"
```

## 5. Dependency declaration

Dependencies must support:
- Maven coordinates.
- Version references into the ForgeX compatibility catalog.
- Scope and optional flags.
- Exclusions where necessary.
- BOM/import declarations.
- Dependency constraints.
- Runtime/build/test classification.

Provider packages must not silently override a version selected by another provider. Conflicting version requirements must be surfaced by Resolver.

## 6. Compatibility declaration

Declare supported ranges or exact compatibility entries for:
- ForgeX manifest schema.
- Java versions.
- Spring Boot versions.
- Build tools.
- ORM providers.
- Database providers.
- Other provider IDs and versions.

Prefer tested compatibility entries over broad optimistic ranges.

## 7. Conflict declaration

Conflicts can be:
- Explicit mutual exclusion (e.g. two authentication frameworks selected as primary).
- Incompatible versions.
- Competing generated files.
- Incompatible runtime models.
- Unsupported template/provider combination.

Conflicts must have severity, explanation and remediation guidance.

## 8. Generation contract

A provider may declare:
- Required template slots.
- Files to render.
- Files to merge using an explicitly supported merge strategy.
- Configuration fragments.
- Dependencies.
- Environment variables.
- Documentation fragments.
- Test fixtures.

V1 merge strategies should be intentionally limited:
- `create`: file must not already exist.
- `replace`: replace only a declared generated file with explicit precedence.
- `append-block`: append a uniquely marked managed block.
- `structured-merge`: merge supported formats such as YAML or Maven XML through parsers, not raw string concatenation.

Unknown merge strategies fail closed.

## 9. Import and lifecycle

Import pipeline:
1. Upload archive or fetch a pinned Git revision.
2. Enforce archive size and entry count limits.
3. Inspect archive paths without unsafe extraction.
4. Parse manifest.
5. Validate schema.
6. Validate package file inventory and checksums.
7. Check ForgeX compatibility.
8. Check dependency and conflict metadata.
9. Run static security checks.
10. Install as disabled/untrusted or trusted according to policy.
11. Enable only after explicit user action.

Lifecycle: import, validate, enable, disable, update, rollback, uninstall. Preserve historical references for existing generation records.

## 10. Trust model

V1 packages are declarative and non-executable. Do not run package scripts, annotation processors, build hooks or arbitrary Java code during import or generation. Generated projects may contain code supplied by the provider, but that code is output for the user to inspect; ForgeX must not execute it during generation.

## 11. Custom provider author experience

Provide:
- Provider starter template.
- Manifest schema and examples.
- Local validation command/tool.
- Fixture project and expected output tests.
- Compatibility test guidance.
- Security checklist.
- Versioning and migration guidance.

Later versions may support executable extensions only with a separate process boundary, explicit permissions, signed packages and user consent.
