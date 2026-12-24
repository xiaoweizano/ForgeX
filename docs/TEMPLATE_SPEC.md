# Template Package Specification

## 1. Role

A Template defines the base shape of a generated project: directory layout, build files, baseline source files, named slots and required parameters. Templates should not own provider-specific business implementations.

## 2. Initial template catalog

- `java-basic`
- `java-multi-module`
- `spring-boot-web`
- `spring-boot-mybatis`
- `spring-boot-jpa`
- `spring-boot-enterprise`

## 3. Package layout

```text
spring-boot-web/
  template.yaml
  README.md
  schemas/
    parameters.schema.json
  files/
    pom.xml.ftl
    src/main/java/Application.java.ftl
    src/main/resources/application.yml.ftl
  slots/
    dependencies/
    application-config/
    source-packages/
  tests/
    expected-tree.yaml
```

## 4. Manifest fields

- schema version, stable ID, name, version, description, license
- optional discovery tags (≤20 unique lowercase kebab tokens, used for catalog filtering)
- supported project kinds and build systems
- required and optional capabilities
- parameter schema
- compatibility matrix
- file inventory and output path declarations
- named extension slots
- inheritance/parent template reference where supported
- minimum ForgeX version

## 5. Rendering

Use FreeMarker with a restricted data model. Do not expose arbitrary Java objects, reflection, filesystem access or application services to templates. Template output paths must be declared and normalized under the workspace.

Parameters are validated using JSON Schema before rendering. Escape values according to target context. Avoid inserting arbitrary user input into Java identifiers, XML element names or YAML keys.

Literal `${...}` that must survive into the output (Spring `@Value("${app.x}")`, shell scripts,
Kubernetes manifests) must be escaped as `${"$"}{app.x}` or wrapped in `<#noparse>`; otherwise
FreeMarker interprets it as an expression. Document this in every template README.

## 6. Composition

Templates expose stable slots. Providers contribute to those slots. A template may declare:
- dependency slot
- configuration slot
- Java package slot
- resource slot
- test slot
- documentation slot
- project-root file slot (`root-files`, no `targetRoot`): providers name a project-relative target such as `Dockerfile` or `.dockerignore` (V3.3, ADR-047)

Do not rely on fragile textual replacement of arbitrary files. Use structured merge adapters for
Maven XML (`maven-dependencies`), YAML (`config-yaml`) and Java `.properties` files
(`config-properties`) where possible.

## 7. Inheritance and versioning

V1 may support simple template inheritance only if precedence is deterministic and tested. Avoid complex multi-parent inheritance. Template upgrades must not silently mutate existing generation records.

## 7.1 Template migrations (V3.3)

Templates may declare advisory migration recipes in their manifest (`migrations`): each recipe has
`from`/`to` version ranges, `notes`, optional `renamedFiles` (`from` → `to`), `removedFiles`
and `newParameters` (`name`, `description`). Recipes are never executed: the regenerate and
upgrade previews surface every recipe whose ranges match the job's old template version and the
newly resolved version, alongside the real plan/file diff; the user applies changes through the
ordinary preview → per-file decision → backup flow.

```yaml
migrations:
  - from: ">=1.0.0 <2.0.0"
    to: ">=2.0.0 <3.0.0"
    notes: "Configuration moved into config/."
    renamedFiles:
      - from: src/main/resources/application.yml
        to: config/application.yml
    removedFiles:
      - config/legacy.properties
    newParameters:
      - name: serverPort
        description: "HTTP port; defaults to 8080."
```

## 8. Validation

- Manifest schema valid.
- All declared source files exist.
- No undeclared output path.
- No duplicate target paths unless merge is explicit.
- FreeMarker rendering succeeds for fixture parameters.
- Generated output matches expected tree.
- Generated Maven project builds where applicable.
