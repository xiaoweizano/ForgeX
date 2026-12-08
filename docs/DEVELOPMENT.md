# Development Guide

This guide defines the coding standards, commands and quality gates for ForgeX. It complements
`CLAUDE.md` (implementation contract) and `schemas/README.md` (contract versioning).

## 1. Prerequisites

| Tool | Version |
|---|---|
| JDK | 21 (`JAVA_HOME` must point to JDK 21) |
| Maven | 3.9.16 via `backend/mvnw` |
| Node.js | 22.14.0 (22 LTS) |
| npm | 10.x (bundled with Node 22) |
| Docker | Optional; required for PostgreSQL Testcontainers tests |

Check:

```bash
"$JAVA_HOME/bin/java" -version  # 21
backend/mvnw -version               # Apache Maven 3.9.16, Java 21
node -v                             # v22.14.0
```

## 2. Build and test commands

### Backend

```bash
cd backend
./mvnw -B -ntp verify            # format check, architecture tests, unit + integration tests
./mvnw -B -ntp test              # tests only
./mvnw -B -DskipTests package    # build the executable jar
"$JAVA_HOME/bin/java" -jar forge-app/target/forge-app-0.1.0-SNAPSHOT.jar
./mvnw -B -ntp spotless:apply    # apply Palantir Java Format
```

The platform runs migrations and initializes storage before serving requests. Local mode uses
SQLite under `forgex.storage.root` (`./data` by default) and binds to `127.0.0.1`.

### Frontend

```bash
cd frontend
npm ci
npm run lint
npm run typecheck
npm run test -- --run
npm run build
npm run dev      # Vite dev server, proxies /api to 127.0.0.1:8080
```

### Full gate

```bash
cd backend && ./mvnw -B -ntp verify
cd ../frontend && npm ci && npm run lint && npm run typecheck && npm run test -- --run && npm run build
```

Do not report a gate as passing unless the command was actually executed and its output inspected.

## 3. Repository layout

```text
backend/                 Maven multi-module platform
  forge-common/          Spring-free primitives (IDs, error codes, trace sanitization)
  forge-core/            Domain and use cases; no Spring, HTTP or persistence code
  forge-repository/      JDBC repositories, dialects and migration runner
  forge-storage/         Filesystem package/artifact storage
  forge-api/             REST controllers, DTOs, filters, error handling
  forge-app/             Spring Boot bootstrap, configuration, wiring, integration tests
  forge-test/            Shared test support and contract tests
frontend/                Vue 3 + TypeScript application
schemas/                 Frozen JSON Schemas
catalog/                 Official capability and compatibility catalogs
examples/                Specification example packages and resolver fixtures
specs/                   ADRs, domain model, resolver rules, API contract, OpenAPI
docs/                    Product, architecture, operations and acceptance docs
```

Dependency direction:

```text
common <- core <- {repository, storage, api} <- app
                     \_______________________/
                              test support
```

Rules:
- `forge-core` must not depend on Spring, the web layer, JDBC, or filesystem APIs.
- `forge-api` depends on core ports, never on repository/storage implementation classes.
- Repository and storage adapters implement ports defined in core.
- Provider/template content is data; no package code is executed during import or generation.
- ArchUnit tests enforce these rules; violating them fails the backend build.

## 4. Java standards

- Java 21. Use records for immutable value objects and DTOs; sealed interfaces for closed result
  hierarchies when helpful.
- No Lombok in platform code. Explicit constructors/records keep the domain dependency-free and
  debuggable. Generated projects may use Lombok only when selected.
- Constructor injection; no field injection and no static service locators.
- Public API packages are documented; comments explain *why*, not restating code.
- Use `java.time` with an injected `Clock`. Never call `System.currentTimeMillis()`/`Instant.now()`
  in domain logic.
- IDs come from the `IdGenerator` port. Tests use deterministic generators.
- Money/version/critical identities are value objects, not bare strings, where practical.
- JSON: Jackson with explicit configuration. Canonical hashing uses RFC 8785.
- Exceptions: domain exceptions carry a stable code from `ApiErrorCode`; never leak internal
  messages, SQL, paths or stack traces to clients. Log server-side with the trace ID.
- Logging: SLF4J. Never log passwords, tokens, secrets, authorization headers or full package
  contents. Use parameterized logging.
- Threads: prefer virtual threads/Boot defaults; any background job must propagate trace IDs and
  close resources. Build verification must use process-tree termination.
- Formatting: Palantir Java Format via Spotless. CI runs `spotless:check`.
- Tests: JUnit 5, AssertJ where useful, Mockito for boundaries. Name tests by behavior. Use
  `@TempDir` for filesystem/SQLite tests. Tag Docker-dependent tests and skip cleanly when Docker is
  unavailable rather than claiming success.

## 5. Frontend standards

- Vue 3 Composition API with `<script setup lang="ts">`; TypeScript strict mode.
- Feature-oriented folders (`src/features/<feature>`); shared UI in `src/components`, layouts in
  `src/layouts`, HTTP in `src/api`, state in `src/stores`.
- All API calls go through the typed client in `src/api/http.ts`; no `fetch` in components.
- Never duplicate resolver or validation rules in Vue. Show backend diagnostics; do not invent
  compatibility decisions client-side.
- State: Pinia setup stores. Views own loading/error/empty states; errors are visible in the page,
  not only in toasts.
- Accessibility: keyboard navigation, visible focus, semantic headings, labels for inputs,
  `aria-current` for navigation, no destructive action without confirmation.
- Styling: design tokens in CSS variables; scoped component styles. Avoid generic admin-dashboard
  patterns; the product is a precise developer tool.
- Tests: Vitest + Vue Test Utils for stores/client/components; Playwright (headless Edge, no
  browser download) for the end-to-end wizard flows. Run E2E with `scripts/run-e2e.sh [jar]`,
  which starts the packaged backend and the Vite dev server against a throwaway data directory.
- Lint/format: ESLint flat config + Prettier. CI fails on warnings (`--max-warnings=0`).

## 6. Contract and schema changes

- Schemas are frozen at version `1`. Additive optional fields are allowed with a sufficient
  `minimumForgeXVersion`; breaking changes require schema version `2`.
- Catalogs are immutable; publish a new `catalogVersion` instead of editing a released one.
- Every manifest/catalog/example change must be validated by the contract tests.
- Update `schemas/README.md`, `specs/RESOLVER_RULES.md`, `specs/COMPATIBILITY_BASELINE.md` and the
  OpenAPI draft together with behavior changes.
- Run `specs/openapi/forgex-v1.yaml` through an OpenAPI validator when changing the contract.

## 7. Security coding rules

- Validate on the server; UI checks are advisory.
- Normalize and validate every path; reject absolute paths, drive letters, `..`, duplicate
  normalized paths, symlinks and oversized archives.
- Never interpolate untrusted values into SQL, shell commands, FreeMarker templates, log patterns or
  YAML keys without context-appropriate escaping.
- FreeMarker gets a restricted data model; no `Object`/reflection exposure, no filesystem access and
  bounded execution.
- Generated projects never contain real secrets; use environment references and placeholders.
- Server mode fails closed until authentication exists.
- When build verification is implemented (Sprint 6), it runs only after explicit action, in a
  constrained workspace, with no platform secrets and process-tree termination.
- Do not add executable plugin hooks or run package scripts in V1.

## 8. Git and delivery

- Concise Chinese commit messages describing the actual change, for example:
  `Sprint 1: 搭建后端模块骨架与健康诊断接口`.
- Keep sprints independently buildable. Do not mix unrelated refactors into a sprint deliverable.
- Update `CHANGELOG.md` for user-visible changes and compatibility pins.
- Definition of done: works through the real Web/API flow, persists/generates correct data, has
  automated tests, handles failure cases, is documented, respects architecture/security constraints
  and passes the sprint acceptance criteria.

## 9. CI

`.github/workflows/ci.yml` runs:

1. Backend: Java 21, Maven wrapper, `verify` (includes Spotless check, ArchUnit, unit/integration
   tests and schema contract tests).
2. Frontend: Node 22, `npm ci`, lint, typecheck, Vitest, production build.

PostgreSQL Testcontainers tests run when Docker is available on the runner and are skipped
otherwise; skip output must be visible in the test summary.