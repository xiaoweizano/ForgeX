# Example: Spring Boot Web template package

This directory is a **specification example**, not a released official template package.
It exists so the manifest schema, slot model and fixture format can be contract-tested from
Sprint 0 onward. The official `org.forgex.template.spring-boot-web` package is implemented in
Sprint 4 and may differ in supporting files while preserving the contract demonstrated here.

## What it demonstrates

- A template declares its `projectKind`, supported build systems and capabilities it provides
  (`web`).
- Base output files are declared explicitly with `source`, `target` and `strategy: create`; there
  are no implicit or undeclared output paths.
- Named slots expose stable extension points:
  - `dependencies` — Maven dependency entries (structured merge into `pom.xml`)
  - `application-config` — YAML fragments merged into `application.yml`
  - `source` / `resources` / `tests` — provider files rooted under the matching directory
  - `documentation` — managed blocks appended to `README.md`
- Template parameters are validated by `schemas/parameters.schema.json` before rendering.
- `tests/fixture-parameters.yaml` and `tests/expected-tree.yaml` freeze a conformance fixture.

## Rendering context

The restricted FreeMarker data model provides only these roots:

| Root | Contents |
|---|---|
| `project` | validated groupId, artifactId, name, description, packageName, version, javaVersion |
| `parameters` | template parameters validated by `parametersSchema` |
| `javaVersion` | validated Java version string (`21`) |
| `springBootVersion` | exact Spring Boot version selected from the compatibility catalog |
| `dependencies` | resolved dependency list for project-aware templates |
| `environment` | non-secret environment variable descriptions |

`${packagePath}` in output paths is expanded by the platform from the validated package name
(`com.acme.demo` -> `com/acme/demo`). Templates must not construct filesystem paths from raw user
input.

### Escaping literal `${...}` in templates

FreeMarker treats `${...}` as interpolation. When the generated file itself needs a literal
`${...}` — Spring `@Value("${app.timeout}")`, shell scripts, Kubernetes manifests — escape the
dollar sign:

```ftl
@Value("${"$"}{app.timeout}")
```

or wrap the block in `<#noparse>…</#noparse>`. Unescaped Spring placeholders are interpreted as
FreeMarker expressions and either fail rendering or, worse, expand into unexpected text.

## Known Sprint 0 limitations (frozen in ADR-021)

- No template inheritance.
- No file-level conditional rendering; parameters affect rendered content only.
- No BOM fetching during resolution.
- The Maven Wrapper is added when the official package is built in Sprint 4; this example is
  verified with Maven 3.9.16 from the environment.