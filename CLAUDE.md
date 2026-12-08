# CLAUDE.md — ForgeX implementation contract

You are implementing ForgeX, an extensible project-generation platform. Read this file and all relevant documents in `docs/`, `roadmap/` and `specs/` before making architectural changes.

## 1. Product truth

ForgeX generates complete, buildable software projects. It is not itself a Java starter project and must not become a hard-coded collection of one-off scaffolds.

The core abstractions are:
- Project profile
- Template
- Capability
- Provider
- Version/compatibility metadata
- Dependency and conflict resolver
- Generation plan
- Renderer and output assembler
- Validation/build verification

The platform UI must use these abstractions through backend APIs. Do not embed provider-specific generation rules in Vue components.

## 2. Non-negotiable architecture rules

1. Use a **modular monolith** for V1. Do not split into microservices.
2. Keep the generation engine independent from HTTP controllers and UI.
3. Keep provider packages and templates as data-driven packages, not hard-coded branches.
4. Capability and Provider are separate concepts. A capability can have multiple providers; a provider may implement multiple capabilities.
5. Authentication and data-scope authorization are separate capabilities.
6. A project template must not force unrelated dependencies into a project.
7. Resolve dependencies and conflicts before rendering files.
8. Keep dependency versions in a central, validated compatibility catalog.
9. Generation must be deterministic for the same inputs and package versions.
10. Generated projects must contain real implementations, not TODOs, placeholder methods or fake endpoints presented as complete features.
11. Never silently overwrite an existing output directory.
12. Do not execute arbitrary code from imported provider/template packages in V1.
13. Every security-sensitive operation must be validated on the server, even if the UI already validates it.
14. Every completed sprint must include tests and updated documentation.

## 3. Suggested technology baseline

- Backend: Java 21, Spring Boot 3.x, Maven
- Frontend: Vue 3, TypeScript, Vite, Element Plus, Pinia, Vue Router
- Template rendering: FreeMarker
- Package metadata: YAML
- Schema validation: JSON Schema
- Platform persistence: SQLite and PostgreSQL adapters
- ZIP handling: Java standard APIs or a maintained library with safe extraction
- Tests: JUnit 5, Mockito, Testcontainers where appropriate; Vitest and Playwright for frontend/E2E
- Packaging/deployment: Docker Compose for self-hosting

Exact dependency versions must be pinned in a compatibility matrix and verified together. Do not guess “latest” versions at implementation time.

## 4. Backend module boundaries

Use a structure equivalent to:

```text
backend/
  forge-app/
  forge-api/
  forge-common/
  forge-core/
    project/
    template/
    provider/
    capability/
    resolver/
    generator/
    validator/
    security/
  forge-storage/
  forge-repository/
  forge-test/
```

The names may be refined, but dependency direction must remain inward:
- API/app may depend on core.
- Core must not depend on controllers, HTTP request objects or frontend concepts.
- Storage adapters implement repository/storage ports.
- Provider package loading must not grant arbitrary execution privileges.

## 5. Frontend boundaries

Organize by feature, not by an unstructured collection of pages:

```text
frontend/src/
  app/
  api/
  components/
  layouts/
  router/
  stores/
  features/
    dashboard/
    project-wizard/
    templates/
    providers/
    capabilities/
    generation-history/
    settings/
```

Use typed API clients. Do not duplicate resolver rules in the frontend. The UI may provide immediate hints, but backend resolution is authoritative.

## 6. Required implementation sequence

Follow the roadmap:
- Sprint 0: specifications, schemas, ADRs and compatibility baseline.
- Sprint 1: platform foundation.
- Sprint 2: provider/template package registry and validation.
- Sprint 3: resolver and generation engine.
- Sprint 4: first useful templates and providers.
- Sprint 5: project wizard, preview and ZIP delivery.
- Sprint 6: custom packages, build verification and history.
- Sprint 7: security hardening, docs and V1 release.

Do not implement all features in one giant change. Keep each sprint independently buildable.

## 7. Provider and template safety

- Validate archive entry paths before extraction.
- Reject absolute paths, `..` traversal, symlinks unless explicitly and safely supported, duplicate normalized paths and oversized archives.
- Validate manifests against versioned schemas.
- Enforce package size, file count and rendered output limits.
- Restrict template output paths to the generation workspace.
- Do not evaluate arbitrary expressions or scripts from packages.
- Escape/validate values according to output context.
- Treat imported README text and metadata as untrusted content.
- Never execute shell, Java, Gradle, Maven or PowerShell scripts supplied by a provider during package import.
- Build verification is performed only on a generated project after explicit user action, in a constrained process/environment.

## 8. Quality gates

For every sprint:
- Unit tests for domain rules.
- Integration tests for persistence and package loading.
- Contract tests for manifests and APIs.
- Frontend component/store tests for new interactions.
- No regression in existing tests.
- Static analysis and formatting.
- Update docs and changelog where applicable.

Before release:
- Generate representative Java Basic, Spring Boot Web, MyBatis-Plus and enterprise multi-module projects.
- Run Maven build verification on generated projects.
- Verify custom provider import and provider conflict handling.
- Run malicious archive/path traversal tests.
- Verify local SQLite and server PostgreSQL modes.
- Verify Docker deployment from a clean environment.

## 9. Git and delivery conventions

- Use concise Chinese commit messages describing the actual change, unless repository policy specifies otherwise.
- Do not trigger expensive full workflows after every trivial edit. Batch coherent changes and run the full workflow at agreed checkpoints.
- Never claim a test passed unless it was actually executed and its result inspected.
- Keep README English as primary and provide `README.zh-CN.md`.
- Maintain `CHANGELOG.md`, API docs, provider author guide and template author guide.
- Do not claim a feature is complete until its acceptance criteria are met.

## 10. Definition of done

A feature is done only when:
1. It works through the actual Web/API flow.
2. It persists or generates correct data as applicable.
3. It has automated tests.
4. It handles invalid input and failure cases.
5. It is documented.
6. It does not violate the architecture or security constraints.
7. The relevant acceptance criteria pass.
