# Changelog

All notable changes to ForgeX are recorded here. Versions follow SemVer. Provider and template
packages have independent versions.

## Unreleased — Sprint 109: Migration surfacing completion (V3.5)

Template migration recipes are now part of the template version catalog API and the history
regenerate preview renders the same advisory block as the upgrade panel.

### Backend

- `PackageVersionView` / `PackageVersionDto` carry `migrations`: the template manifest's
  declarative `migrations` array exposed per installed version by
  `GET /api/v1/templates/{templateId}/versions` (empty array for provider versions or templates
  without recipes). Recipes stay data only and are never executed.

### Frontend

- New `TemplateMigrationNotes` component renders the advisory recipe block (ranges, notes,
  renamed/removed files, new parameters) and is shared by the history upgrade and regenerate
  panels; the regenerate preview now shows the same notes as the upgrade preview.
- `PackageVersion` types expose the manifest migration recipe shape.

### Tests

- `TemplateMigrationIntegrationTest`: the versions endpoint returns the `2.0.0` recipe fields and
  an empty `migrations` array for `1.0.0`.
- `GenerationHistoryView.spec`: regenerate preview renders the advisory migration notes.

### Verification (2026-12-25)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (exit code 0), 500 tests, 0 failures, 0 errors,
  2 skipped**; spotless check clean.
- **Frontend: vitest 202 tests passed (39 files)**, `vue-tsc --noEmit` and ESLint clean; changed
  files pass Prettier.

## Unreleased — Sprint 108: Deployment provider breadth (V3.5)

The opt-in Docker deployment provider now covers the remaining long-lived process families: the
.NET minimal API and the static TypeScript web app.

### Provider

- `deploy-docker` (`org.forgex.deploy.docker@1.0.0`) adds two build-system branches rendered through
  the existing `root-files` `deploy` slot:
  - `dotnet`: multi-stage `mcr.microsoft.com/dotnet/sdk:10.0` (`dotnet publish -c Release -o /out`)
    → `mcr.microsoft.com/dotnet/aspnet:10.0`, non-root (`USER $APP_UID`), `ASPNETCORE_URLS` on the
    configured port, `/dev/tcp` health check and `ENTRYPOINT ["dotnet", "<artifact>.dll"]`.
  - `npm`: `node:22-alpine` build (`npm install && npm run build`) → `nginxinc/nginx-unprivileged`
    serving `index.html` and `dist/` on port 8080 with an HTTP health check; Compose maps the
    configured host port to 8080 and the README run command matches.
- Provider compatibility lists `dotnet` (10.x) and `npm` (22.x) build tools, the
  `dotnet-web-api` and `web-typescript-app` templates and project families. CLI-style scaffolds
  (`node-ts-service`, `node-ts-event-service`, `python-pytest-service`) stay out because they exit
  after startup; no Docker daemon is contacted and Docker builds remain host runbook steps.
- `.dockerignore` additionally excludes `bin` and `obj`.

### Tests

- `DockerDeployProviderIntegrationTest`: .NET publish/runtime Dockerfile, Compose and README
  renderings plus determinism; nginx static-site Dockerfile, Compose and README renderings plus
  determinism.
- Harness fixtures `dotnet-web-api-docker.yaml` and `web-typescript-app-docker.yaml` generate end to
  end through `CompatibilityHarnessTest`.

### Verification (2026-12-25)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (exit code 0), 500 tests, 0 failures, 0 errors,
  2 skipped**; spotless check clean.
- Docker image builds are not claimed: they remain host runbook steps (no Docker daemon used).

## Unreleased — Sprint 107: Wizard build-system fidelity (V3.5)

The wizard, saved drafts and golden-path stacks now carry the selected template's build system and
toolchain version instead of assuming Maven, and the compatibility catalog exposes platform pins
keyed by build system.

### Catalog and compatibility API

- `catalog/compatibility.yaml` (authoring and classpath copies, schema updated) adds
  `platform.dotnet` (supported `10.x`, tested `10.0.405`) and `platform.build.gradle` (supported
  `8.14.x`, tested `8.14.2`); `updatedAt` moves to `2026-12-25`. `catalogVersion` stays `2026.12.3`
  (additive metadata, no breaking change).
- `CompatibilityCatalog` parses platform pins keyed by build system (`maven`, `gradle`, `npm`
  from `platform.node`, `pip` from `platform.python`, `go`, `dotnet`).
- `GET /api/v1/compatibility` includes the server-derived `platform.buildSystemPins` lookup so
  wizard hints come from catalog data; no client-side resolver rules were added.

### Frontend

- `WizardDraft.buildSystem` is the catalog build-system union (`maven`, `gradle`, `npm`, `pip`,
  `go`, `dotnet`). Choosing a template selects its declared build system (a select appears when a
  template declares several) and sets the tool version from the catalog pin; Maven flows keep their
  existing defaults and output.
- The runtime step shows the selected build system, its toolchain pin (tested versions) and the
  Kotlin pin for Kotlin templates, replacing the Maven-only hint.
- Saved profiles and golden-path stacks round-trip `build.system` / `toolVersion` without forcing
  Maven; the stacks editor offers all six catalog build systems.
- `GoldenPathService` accepts every catalog build system for approved stacks.

### Tests

- Backend: catalog build-system pin parsing, compatibility endpoint `platform.buildSystemPins`
  assertions, golden-path acceptance of all six build systems, override tests updated.
- Frontend: wizard helpers for build-system detection/default tool versions/template selection, a
  non-Maven template flow ending in a `dotnet` resolve spec, and a golden path carrying `dotnet`.

### Verification (2026-12-25)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (exit code 0), 496 tests, 0 failures, 0 errors,
  2 skipped**; spotless check clean.
- **Frontend: vitest 201 tests passed (39 files)**, `vue-tsc --noEmit` and ESLint clean; changed
  files pass Prettier.

## Unreleased — Sprint 106: V3.5 Architecture Review (discovery)

Documentation only — no runtime changes and no tests affected.

- `specs/V3_5_DISCOVERY.md`: inventory (wizard hard-codes Maven build system so non-Maven
  families cannot be generated end to end in the UI; catalog lacks `platform.dotnet` and a
  build-system pin lookup; `deploy-docker` covers only Spring Boot and Go; migration recipes are
  absent from the templates catalog API and regenerate panel), target architecture (template-
  derived build system + toolchain pins, honest deployment scope for long-lived processes only,
  advisory migration surfacing), invariants, risks and the Sprint 107–109 slices.
- `specs/DECISIONS.md`: ADR-049 records the V3.5 direction.
- `roadmap/ROADMAP.md`: new V3.5 section pointing at the review.

## 2.15.0 — 2026-12-24

.NET observability and tracing release: the `dotnet-web-api` template exposes a `source` slot
(`Services/`) and two opt-in providers implement `metrics` (`observability-dotnet`) and
`distributed-tracing` (`tracing-dotnet`) with C# modules — verified by real `dotnet build`
runs (0 warnings each). Details in Sprint 105 below.

### Release verification (2026-12-24)

- **Backend `./mvnw clean verify`: 494 tests green** (0 failures, 0 errors, 2 skipped; spotless
  applied and checked).
- **Frontend**: unchanged (last green run: vitest 194, `vue-tsc --noEmit`, ESLint and `vite build`
  clean from 2.12.0).
- **Toolchain smokes**: generated .NET observability and tracing projects — `dotnet build --nologo`
  with .NET SDK 10.0.405 (0 warnings, 0 errors each); prior .NET web API / CRUD / C# SDK and V3.4
  smokes remain green.

## Sprint 105: .NET Observability and Tracing Providers

The .NET family gains the opt-in observability surface already available to the Node, Python and
Go families: a template `source` slot plus two providers implementing `metrics` and
`distributed-tracing` with C# modules.

### Template

- `dotnet-web-api` template (builtin and examples copies) exposes a `source` files slot
  (`targetRoot: Services`) for provider-contributed C# sources; existing output is unchanged.

### Provider packages

- `org.forgex.observability.dotnet@1.0.0` implements `metrics` (primary, `health-metrics` +
  `custom-metrics`): contributes `Services/Observability/Observability.cs`
  (`ObservabilityRegistry`: `Increment`, `Gauge`, `Health()`, ordered Prometheus text
  `RenderPrometheus()`) and a README section.
- `org.forgex.tracing.dotnet@1.0.0` implements `distributed-tracing` (primary, `otel-export` +
  `trace-propagation`): contributes `Services/Tracing/Tracing.cs` (W3C `traceparent`
  parsing/formatting via `TraceContext`, parent-linking `Tracer`, OTLP payload builder and
  `OtlpHttpExporter` posting JSON to `/v1/traces` via `HttpClient`) and a README section.
- Harness fixtures `dotnet-web-api-observability.yaml` and `dotnet-web-api-tracing.yaml`.

### Tests

- `DotnetObservabilityTracingIntegrationTest`: opt-in absence for the plain .NET project, both
  modules' generated paths, content assertions and determinism.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 494 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Real .NET smoke**: generated observability and tracing projects — `dotnet build --nologo`
  with .NET SDK 10.0.405: 0 warnings, 0 errors each.
- Frontend untouched.

## 2.14.0 — 2026-12-24

.NET CRUD release: the `dotnet-web-api` family declares catalog `scaffoldingTypes` (C#/SQL
mapping) and the `crud-dotnet` provider renders the same plan `scaffolding` block as model,
in-memory repository and validating service classes per table under `Crud/` — verified by a real
`dotnet build` (0 warnings, 0 errors). Catalog stays 2026.12.3 (additive type-mapping
declaration). Details in Sprint 104 below.

### Release verification (2026-12-24)

- **Backend `./mvnw clean verify`: 491 tests green** (0 failures, 0 errors, 2 skipped; spotless
  applied and checked).
- **Frontend**: unchanged (last green run: vitest 194, `vue-tsc --noEmit`, ESLint and `vite build`
  clean from 2.12.0).
- **Toolchain smokes**: generated `dotnet-web-api-crud.zip` — `dotnet build --nologo` with .NET
  SDK 10.0.405 (0 warnings, 0 errors); prior .NET web API, C# SDK and V3.4 smokes remain green.

## Sprint 104: .NET CRUD Provider

The fifth scaffolding provider: the .NET family declares its own C# scaffolding type mapping and
`crud-dotnet` renders the same plan `scaffolding` block as a model class, in-memory repository
and validating service per table.

### Catalog

- `catalog/compatibility.yaml` (and the bundled copy): the `dotnet-web-api` family declares
  `scaffoldingTypes` (`language: csharp`; string → `string`, int → `int`, long → `long`,
  decimal → `decimal`, boolean → `bool`, date → `DateOnly`, timestamp → `DateTime`,
  uuid → `Guid`; generic SQL types). Java/Node/Python/Go plans are unchanged.

### Provider package — `examples/packages/providers/crud-dotnet`

- `org.forgex.scaffold.crud-dotnet@1.0.0`: implements `crud-scaffolding` (primary, features
  `entity-generation`/`crud-api`), scoped via `compatibility.projectFamilies: [dotnet-web-api]`
  and template `org.forgex.template.dotnet-web-api`; needs only the `documentation` slot.
- Per table: `Crud/${className}.cs` (namespace `ForgeX.Crud`) holding the model class
  (nullable annotations, non-nullable strings initialized), the in-memory repository (sorted
  `List`, `Find/Create/Update/Delete`, numeric/string/Guid primary-key `NextId` branches) and
  the validating service (required-string checks, `KeyNotFoundException` on missing records);
  plus a README documentation block.
- `examples/projects/dotnet-web-api-crud.yaml` fixture added to the compatibility harness.

### Tests

- `CatalogParsersCompatibilityTest`: the bundled catalog declares the C# mapping on the .NET
  family.
- `DotnetCrudProviderIntegrationTest`: resolves the fixture to `valid`, asserts the planned
  C# types from the .NET mapping, the generated model/repository/service contents and README,
  determinism, and writes the smoke ZIP.
- Compatibility harness: `dotnet-web-api-crud.yaml` generated end to end.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 491 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Real .NET smoke**: generated `dotnet-web-api-crud.zip` — `dotnet build --nologo` with .NET
  SDK 10.0.405: 0 warnings, 0 errors (Crud/Product.cs and Crud/Category.cs compile with the web
  app).
- Frontend untouched.

## 2.13.0 — 2026-12-24

C# client SDK release: the `api-sdk` provider gains a fourth typed client under `sdk/csharp/`
(net10.0 class library with `ForgeXClient` on HttpClient + System.Text.Json and a `ClientCheck`
self-check console) derived from the same scaffolding model as the OpenAPI contract and the
TypeScript, Python and Go clients — verified by a real `dotnet build` (0 warnings) and
`dotnet run` self-check. Details in Sprint 103 below.

### Release verification (2026-12-24)

- **Backend `./mvnw clean verify`: 489 tests green** (0 failures, 0 errors, 2 skipped; spotless
  applied and checked).
- **Frontend**: unchanged (last green run: vitest 194, `vue-tsc --noEmit`, ESLint and `vite build`
  clean from 2.12.0).
- **Toolchain smokes**: generated C# SDK `dotnet build Client.csproj` 0 warnings / 0 errors and
  `dotnet run --project ClientCheck` printed `SDK check passed`; prior .NET web API and V3.4
  smokes remain green.

## Sprint 103: C# Client SDK

The `api-sdk` provider gains a fourth language client: a typed C# client for the scaffolded CRUD
API, derived from the same resolved scaffolding model as the OpenAPI contract and the TypeScript,
Python and Go clients.

### Provider package — `examples/packages/providers/api-sdk`

- Five new `sdk`-slot contributions under `sdk/csharp/`:
  - `Client.csproj` — .NET 10 class library, nullable + implicit usings + warnings as errors,
    explicit compile item for `ForgeXClient.cs` (excludes the self-check folder);
  - `ForgeXClient.cs` — `ApiError` plus per-table model classes (types from the plan's normalized
    `sqlType`: `long`/`int`/`decimal`/`bool`/`string`, nullable annotations, non-nullable
    strings initialized) and `ForgeXClient` with `List/Get/Create/Update/Delete<Entity>Async`
    methods on `HttpClient` + `System.Text.Json` (no external packages);
  - `ClientCheck/` — a console self-check project (stub `HttpMessageHandler`, verifies request URLs
    for every table and a 404 `ApiError`) runnable with `dotnet run`;
  - `README.md` — usage, build and self-check commands.
- Documentation block and provider README mention the C# client.

### Tests

- `CrossLanguageSdkIntegrationTest`: asserts the C# files, the shared endpoints/fields across all
  four languages, C# client/model/self-check contents, and the updated README.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 489 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Real .NET smoke**: generated `sdk/csharp` — `dotnet build Client.csproj` (0 warnings,
  0 errors) and `dotnet run --project ClientCheck` printed `SDK check passed` (exit 0).
- Frontend untouched.

## 2.12.0 — 2026-12-24

.NET 10 family release: the fifth language family `dotnet-web-api` ships a built-in ASP.NET Core
minimal Web API template (net10.0 csproj, `/health` and `/greet` JSON endpoints, zero NuGet
dependencies) with the new `dotnet` build system wired through schemas, resolver gating, the
compatibility matrix, catalog controllers, the frontend filter and the CI provider — verified by a
real `dotnet build` (0 warnings) and live endpoint smoke. Catalog stays 2026.12.3 (additive family,
build-system and project-kind declarations). Details in Sprint 102 below.

### Release verification (2026-12-24)

- **Backend `./mvnw clean verify`: 489 tests green** (0 failures, 0 errors, 2 skipped; spotless
  applied and checked).
- **Frontend**: vitest 194 tests, `vue-tsc --noEmit`, ESLint and `vite build` clean.
- **Toolchain smokes**: generated `dotnet-web-api.zip` — `dotnet build --nologo` with .NET SDK
  10.0.405 (0 warnings, 0 errors) and live `/health` / `/greet` endpoint responses verified;
  V3.4 smokes (web app, Python/Go SDK clients, tracing providers) remain green.

## Sprint 102: .NET 10 Web API Family

The fifth language family (V3.0 target, ADR-044): `dotnet-web-api` — an ASP.NET Core minimal Web
API on the .NET 10 SDK with zero NuGet dependencies, verified by a real `dotnet build` and live
endpoint smoke.

### Build system and catalog

- New additive `dotnet` build system across both schema copies (project spec, generation plan,
  template manifest build systems/projectKind, provider buildTools, compatibility catalog schema),
  `CompatibilityMatrix`, `PackageCatalogController`, `CompatibilityMatrixController` and the
  templates page filter; the resolver gates it with `DOTNET_UNSUPPORTED` when no .NET family is
  recorded, mirroring npm/pip/go.
- New project family `dotnet-web-api` (15th family, catalog `verified` after a real dotnet smoke):
  built-in template `org.forgex.template.dotnet-web-api@1.0.0` (nine official templates), mirrored
  in `examples/packages/templates/`; CI provider compatibility extended with the family
  (`actions/setup-dotnet@v4` + `dotnet build --nologo`).
- `examples/projects/dotnet-web-api.yaml` fixture added to the compatibility harness.

### Template shape

- `${artifactId}.csproj` (`Microsoft.NET.Sdk.Web`, `net10.0`, nullable + implicit usings +
  warnings as errors, root namespace from the package name, assembly name from the artifact id),
  `Program.cs` (minimal API with `GET /health` and `GET /greet?name=...` JSON endpoints),
  `.gitignore` (`bin/`, `obj/`) and a README with commands/endpoints.
- Slots: `documentation`, `ci`, `sdk` and `deploy` (`root-files`).

### Tests

- `DotnetTemplateIntegrationTest`: resolves to `valid`, asserts the dotnet plan build block
  (`dotnet build --nologo`), the exact generated file set, csproj/Program.cs/README/.gitignore
  contents, determinism, and writes the smoke ZIP.
- `CiPipelineProviderIntegrationTest` gains the dotnet family; seeded counts updated
  (`PackageRegistryIntegrationTest` nine templates, `ProjectFamilyCatalogApiIntegrationTest` 15
  families, `PolicyReportApiIntegrationTest` eight blocked templates).

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 489 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Real .NET smoke**: generated `dotnet-web-api.zip` — `dotnet build --nologo` with .NET SDK
  10.0.405: 0 warnings, 0 errors; running the built DLL answered `/health` with
  `{"status":"ok","service":"dotnet-service"}` and `/greet?name=ForgeX` with
  `{"message":"Hello, ForgeX"}`.
- **Frontend**: vitest 194 passed, `vue-tsc --noEmit`, ESLint and `vite build` clean (templates
  filter now lists all supported build systems).

## 2.11.0 — 2026-12-24

Wizard scaffolding editor release: the project wizard can now declare CRUD scaffolding tables
directly on the Configuration step (tables/columns with logical types, single primary key radio,
nullable, string length, advisory validation hints matching the spec schema), with profile
round-trips and `buildSpec` emitting `spec.scaffolding` only when tables exist. Closes the
wizard-side gap left since Sprint 32. Details in Sprint 101 below.

### Release verification (2026-12-24)

- **Frontend**: vitest 194 tests passed (38 files), `vue-tsc --noEmit`, ESLint and `vite build`
  clean.
- **Backend**: unchanged since 2.10.0 (last green run: `./mvnw clean verify`, 486 tests, 0
  failures, 2 skipped).

## Sprint 101: Wizard Scaffolding Table Editor

Closes the wizard-side gap left since CRUD scaffolding (Sprint 32): table metadata can now be
declared in the project wizard instead of only through API/CLI specs.

### Frontend

- `wizard-spec.ts`: draft state gains `scaffolding` tables/columns (logical types `string`, `int`,
  `long`, `decimal`, `boolean`, `date`, `timestamp`, `uuid`); `buildSpec` serializes
  `spec.scaffolding.tables` only when tables are declared (column length emitted only when set);
  `scaffoldingHints` mirrors the spec schema as advisory validation (snake_case table names,
  duplicate tables/columns, exactly one primary key, string length 1–4000); `scaffoldingFromSpec`
  round-trips saved profiles.
- `ScaffoldingEditor.vue` (new): table/column editor with add/remove, name/type/nullable/primary
  key (radio per table)/length (string only, cleared when the type changes), and inline advisory
  hints; mounted on the Configuration step of the wizard.
- `ProjectWizardView.vue`: loads scaffold tables from profiles and blocks Continue on the
  configuration step while scaffolding hints remain (the backend resolver stays authoritative).

### Tests

- `wizard-spec.spec.ts`: spec serialization with and without tables, advisory hints, profile
  round-trip.
- `ScaffoldingEditor.spec.ts`: add/edit/remove tables and columns, primary-key switching, string
  length handling and hint visibility.

### Verification (2026-12-24)

- **Frontend**: vitest 193 tests passed (38 files), `vue-tsc --noEmit`, ESLint and `vite build`
  clean; changed files Prettier-formatted.
- Backend unchanged (last green run: `./mvnw clean verify`, 486 tests at 2.10.0).

## 2.10.0 — 2026-12-24

Observability follow-up release: the `distributed-tracing` capability is active and opt-in
`tracing-node` (Node service + event blueprint), `tracing-python` and `tracing-go` providers
contribute W3C `traceparent` propagation, a parent-linking `Tracer` and an OTLP/HTTP JSON
exporter (`/v1/traces`) with generated test suites — verified by real `npm test` and `pytest`
smokes (5 tests each) and `gofmt` checks for Go. Catalog stays 2026.12.3 (capability status
change only). Details in Sprint 100 below.

### Release verification (2026-12-24)

- **Backend `./mvnw clean verify`: 486 tests green** (0 failures, 0 errors, 2 skipped; spotless
  applied and checked).
- **Frontend**: vitest 187 tests, `vue-tsc --noEmit`, ESLint and `vite build` clean (unchanged
  since Sprint 99).
- **Toolchain smokes**: generated Node tracing project `npm test` 5 passed; generated Python
  tracing project `pytest` 5 passed; generated Go tracing files `gofmt -l` clean and `gofmt -e`
  parse clean (`go test` remains blocked by the local Go distribution issue).

## Sprint 100: Distributed Tracing Providers (V3.4, ADR-048)

The adoption-driven observability item from the V3.4 review: `distributed-tracing` is active and
three opt-in providers contribute trace-context propagation plus an OTLP/HTTP JSON exporter.

### Catalog

- `distributed-tracing` moves from `planned` to `active` in both capability catalogs (baseline
  `otel-export` + `trace-propagation`).

### Provider packages

- `org.forgex.tracing.node@1.0.0` (Node service + event blueprint), `org.forgex.tracing.python@1.0.0`
  (Python) and `org.forgex.tracing.go@1.0.0` (Go) implement `distributed-tracing` through the
  existing source/tests slots (opt-in only):
  - W3C `traceparent` parsing and formatting (`parseTraceparent`/`formatTraceparent` and
    language equivalents) with all-zero-id and malformed-header rejection;
  - a `Tracer` creating spans with parent links (inherited trace id, random 16/8-byte ids,
    decimal Unix-nanosecond timestamps, attributes);
  - an OTLP/HTTP JSON exporter posting `resourceSpans`/`scopeSpans`/`spans` (resource
    `service.name`, scope `forgex.tracing`) to `<endpoint>/v1/traces`;
  - generated test suites exercising header round-trips, parent linking and export payloads with
    stub transports (Node/Python) or `httptest` (Go).
- Harness fixtures `node-ts-service-tracing.yaml`, `python-pytest-service-tracing.yaml` and
  `go-http-service-tracing.yaml`; README sections appended to generated projects.

### Tests

- `TracingProviderIntegrationTest`: opt-in absence for plain Node projects, Node service and
  event-blueprint workspace slot placement, Python package/test generation, Go package/test
  generation with content and determinism assertions.
- Compatibility harness: three new tracing fixtures generated end to end.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 486 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Real toolchain smokes**: generated Node tracing project `npm test` — 5 tests passed;
  generated Python tracing project `python -m pytest` — 5 tests passed. Generated Go tracing
  files are `gofmt -l` clean and `gofmt -e` parse clean; `go test` remains blocked by the local
  Go distribution issue.
- Frontend untouched.

## 2.9.0 — 2026-12-24

Polyglot depth and browser-side generation release (V3.4, Sprints 96–99, ADR-048): Go CRUD
scaffolding from family catalog data; typed Python and Go client SDKs rendered from the same plan
model as the OpenAPI contract and the TypeScript client; and the `web-typescript-app` browser
application family — a zero-dependency static TypeScript app with a DOM-free tested module and a
real npm smoke. The Go family stays `declared` because the local Go toolchain cannot compile its
own standard library; its generated output is verified with `gofmt -l`/`gofmt -e` and content
assertions. Catalog stays 2026.12.3 (additive family, type-mapping and project-kind declarations).
Details in Sprints 96–99 below.

### Release verification (2026-12-24)

- **Backend `./mvnw clean verify`: 479 tests green** (0 failures, 0 errors, 2 skipped; spotless
  applied and checked).
- **Frontend**: vitest 187 tests, `vue-tsc --noEmit`, ESLint and `vite build` clean.
- **Toolchain smokes**: generated web app `npm test` 2 passed; Python SDK `pytest` 2 passed;
  TypeScript SDK strict `tsc` build exit 0; generated Go CRUD/SDK files `gofmt -l` clean and
  `gofmt -e` parse clean (`go test` remains blocked by the local Go distribution issue).

## Sprint 99: Web TypeScript App Family (V3.4, ADR-048)

The first browser application project family: `web-typescript-app` ships a built-in static
TypeScript application template with zero runtime dependencies and a real npm build/test smoke.

### Family, catalog and template

- New project family `web-typescript-app` (14th family, catalog `verified` after a real npm
  smoke): built-in template `org.forgex.template.web-typescript-app@1.0.0`, seeded with the other
  official templates (now eight) and mirrored in `examples/packages/templates/`.
- Template shape: `package.json` (`type: module`, build `tsc`, test `node --test` over compiled
  tests, pinned TypeScript 5.8.3 / `@types/node` 22.15.3), `tsconfig.json` (ES2022 + DOM libs,
  `dist/` output), `index.html` (minimal HTML shell loading `./dist/main.js`), `src/app.ts` (a
  DOM-free immutable todo-state module: `createState`, `addItem`, `toggleItem`, `remaining`),
  `src/main.ts` (DOM wiring for the task list) and `src/app.test.ts` (`node:test` suite covering
  id assignment, toggle and immutability) plus a README.
- Template slots: `source`, `documentation`, `ci`, `sdk` and `deploy` (`root-files`).
- Wiring: `web-typescript-app` added to both compatibility catalogs, both template-manifest
  schemas' `projectKind` enum, `PackageCatalogController` default kinds, the frontend templates
  fallback kinds and the manifest validator hint; the CI provider's template/family compatibility
  now includes the new family (npm workflow).
- `examples/projects/web-typescript-app.yaml` fixture added to the compatibility harness.

### Tests

- `WebTypescriptAppTemplateIntegrationTest`: resolves to `valid`, asserts the npm plan build block,
  the exact generated file set, package/tsconfig/HTML/app/main/test/README contents, determinism,
  and writes the ZIP for the smoke.
- `CiPipelineProviderIntegrationTest` gains the new family; seeded counts updated
  (`PackageRegistryIntegrationTest` eight templates, `ProjectFamilyCatalogApiIntegrationTest` 14
  families, `PolicyReportApiIntegrationTest` seven blocked templates).

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 479 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Real npm smoke**: generated `web-typescript-app.zip` — `npm test` exit 0, 2 tests passed
  (`tsc` compiled the DOM shell and the node:test suite, the built-in Node runner executed it).
- **Frontend**: vitest 187 passed, `vue-tsc --noEmit`, ESLint and `vite build` clean (fallback
  project-kind list updated).

## Sprint 98: Cross-Language SDK Clients (V3.4, ADR-048)

The `api-sdk` provider now renders typed Python and Go clients alongside the TypeScript client
from the same resolved scaffolding model as the OpenAPI contract — one capability selection, three
language clients, no second source of truth.

### Provider package — `examples/packages/providers/api-sdk`

- Eight new `sdk`-slot contributions (same provider, version 1.0.0 kept for the example package):
  - `sdk/python/`: `pyproject.toml` (pinned `pytest==8.3.4`, `pythonpath = ["src"]`),
    `src/forgex_client.py` (dataclasses per table + `ForgeXClient` with `list/get/create/update/delete`
    table methods, injectable `transport`, standard-library `urllib` default transport,
    `ApiError`), `tests/test_forgex_client.py` (stub-transport CRUD requests + 404 error test)
    and `README.md`.
  - `sdk/go/`: `go.mod` (`module example.com/<artifactId>-sdk`), `client.go` (`Client` with
    `BaseURL`, `HTTPClient`, `Headers`, `NewClient`, `APIError`, per-table structs and
    `List/Get/Create/Update/Delete` methods on `net/http`, gofmt-aligned fields),
    `client_test.go` (`httptest` server CRUD requests + 404 `APIError`) and `README.md`.
- Column types are derived from the plan's normalized `sqlType` values in every client
  (integer/number/boolean/string, nullable fields optional/pointer).
- Documentation block renamed to "API contract and client SDKs" and lists all three clients.

### Tests

- `CrossLanguageSdkIntegrationTest`: asserts every client covers the same endpoints
  (`/api/products`, `/api/categorys`) and fields, the Python/Go client and test contents, the
  updated README, determinism, and writes the smoke ZIP.
- `ApiSdkProviderIntegrationTest`: README assertion updated to the new heading.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 476 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Cross-language smokes** on the generated project: `sdk/python` — `python -m pytest` 2 tests
  passed; `sdk/typescript` — strict `tsc` build exit 0; `sdk/go` — `gofmt -l` clean and
  `gofmt -e` parse clean (`go test` remains unrunnable because the local Go toolchain cannot
  compile its own standard library).
- Frontend untouched.

## Sprint 97: Go CRUD Provider (V3.4, ADR-048)

The fourth scaffolding provider: the Go family declares its own scaffolding type mapping and
`crud-go` renders the same plan `scaffolding` block as a struct, in-memory repository, validating
service and go test suite per table.

### Catalog

- `catalog/compatibility.yaml` (and the bundled copy): `go-http-service` family declares
  `scaffoldingTypes` (`language: go`; string/date/timestamp/uuid → `string`, int/long → `int`,
  decimal → `float64`, boolean → `bool`; generic SQL types). The Go family remains `declared`.
- Java, Node and Python plans are unchanged.

### Provider package — `examples/packages/providers/crud-go`

- `org.forgex.scaffold.crud-go@1.0.0`: implements `crud-scaffolding` (primary, features
  `entity-generation`/`crud-api`), scoped via `compatibility.projectFamilies: [go-http-service]`
  and template `org.forgex.template.go-http-service`; needs only the `documentation` slot.
- Per table: `cmd/service/crud/${tableName}.go` holding the typed struct (gofmt-aligned fields
  and JSON tags), `${className}Repository` (in-memory map with deterministic sorted `List` and
  numeric/string primary-key branches) and `${className}Service` (required-string validation,
  errors on missing records); `cmd/service/crud/${tableName}_test.go` with a CRUD test and a
  required-field rejection test; plus a README documentation block.
- `examples/projects/go-http-service-crud.yaml` fixture added to the compatibility harness.

### Tests

- `CatalogParsersCompatibilityTest`: the bundled catalog declares the Go mapping on the Go family.
- `GoCrudProviderIntegrationTest`: resolves the fixture, asserts the planned `javaType`/`sqlType`
  columns come from the Go mapping, asserts the generated struct/repository/service/tests/README
  (whitespace-normalized), determinism, and blocks the provider on a Java template
  (`PROVIDER_COMPATIBILITY_MISMATCH`).
- Compatibility harness: `go-http-service-crud.yaml` generated end to end.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 475 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Go output verification**: generated `cmd/service/crud/*.go` files parse cleanly with
  `gofmt -e` and are `gofmt -l` clean (no formatting diff); `go test` still cannot run in this
  environment because the local Go toolchain cannot compile its own standard library (same
  pre-existing issue as Sprint 77/93) — the Go family stays `declared`.
- Frontend untouched.

## Sprint 96: V3.4 Architecture Review (discovery)

Documentation only — no runtime changes and no tests affected.

- `specs/V3_4_DISCOVERY.md`: inventory (Go family lacks `scaffoldingTypes`/CRUD provider; SDK
  clients are TypeScript-only; no browser application family; Go toolchain caveat), target
  architecture (Go scaffolding as family data + `crud-go`; Python/Go SDK clients from the same plan
  derivation; static TypeScript browser app as a project family; toolchain honesty as a gate),
  invariants, risks and the Sprint 97–99 slices.
- `specs/DECISIONS.md`: ADR-048 records the V3.4 direction.
- `roadmap/ROADMAP.md`: new V3.4 section pointing at the review.

## 2.8.0 — 2026-12-24

Operations and delivery release (V3.3, Sprints 91–95, ADR-047): an additive `root-files` slot kind
for project-root output; the opt-in Docker deployment provider (Maven/Gradle Spring Boot and Go);
activated `metrics` capability with opt-in observability providers for Node, Python and Go; and
declarative advisory template migration recipes surfaced in regenerate/upgrade previews with a
history-page display. Release drills are automated where possible (SQLite rollback drill test) and
documented as host runbooks (`scripts/ops-drills.sh` for SQLite/PostgreSQL/Docker) — the
PostgreSQL rollback and Docker clean-install drills stay open until executed on a capable host.
Catalog stays 2026.12.3 (additive slot kind, capability status and provider packages). Details in
Sprints 91–95 below.

### Release verification (2026-12-24)

- **Backend `./mvnw clean verify`: 472 tests green** (0 failures, 0 errors, 2 skipped; spotless
  applied and checked; includes the automated SQLite migration rollback drill).
- **Frontend**: vitest 187 tests, `vue-tsc --noEmit`, ESLint and `vite build` clean.
- **Toolchain smokes**: Node observability `npm test` 3 passed; Python observability `pytest` 3
  passed; generated Go observability files verified with `gofmt -e` (local Go toolchain cannot
  compile its own standard library); `scripts/ops-drills.sh` SQLite backup/restore exercised on a
  temporary database. V3.2 smokes (Node/Python CRUD, event blueprint, TypeScript SDK) remain green
  from 2.7.0.

## Sprint 95: Release Drills (V3.3, ADR-047)

The last V3.3 slice: the database rollback and Docker clean-install drills become automated
evidence where possible and explicit host runbooks where they need a host.

### Automated SQLite rollback drill

- `MigrationRollbackDrillTest` (forge-repository): applies migrations up to V010, seeds platform
  data (`platform_setting` plus a `package_source` row), backs up the SQLite file, upgrades to
  V011 (the `package_source` table rebuild accepts `REGISTRY`), restores the backup, verifies the
  schema is back at V010 with post-upgrade rows gone, and re-applies V011 cleanly and idempotently
  — the documented forward-only rollback procedure as executable evidence.

### Host runbooks

- `scripts/ops-drills.sh`: `sqlite-backup` / `sqlite-restore` (stopped-file copy with
  journal/WAL cleanup), `postgres-backup` / `postgres-restore` (`pg_dump`/`pg_restore` against the
  compose `postgres` service) and `docker-clean-install` (build default profile, start, wait for
  `/api/v1/system/health`). Syntax checked with `bash -n`; the SQLite subcommands were exercised
  on a temporary database; Docker/PostgreSQL commands require a host and are not claimed as run.
- `docs/DEPLOYMENT_OPERATIONS.md` §5.1 documents the rollback/restore and clean-install drills.
- `roadmap/RELEASE_PLAN.md`: checklist status refreshed for the V3.3 state — the SQLite rollback
  drill is automated, while the PostgreSQL rollback and Docker clean-install checkboxes remain open
  until executed on a capable host.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 472 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- `scripts/ops-drills.sh`: `bash -n` clean; `sqlite-backup`/`sqlite-restore` exercised end to
  end on a temporary SQLite database (restored value verified).
- Frontend untouched (last green run: vitest 187, typecheck/lint/build clean from Sprint 94).

## Sprint 94: Template Migration Recipes (V3.3, ADR-047)

Advisory, declarative template migration recipes: newer template versions can describe what
changed, and the regenerate/upgrade previews surface the matching recipe when a job's template
version crosses a range — recipes are data only and are never executed.

### Manifest schema and validation

- Template manifest schema (both copies): optional `migrations` array — each recipe has
  `from`/`to` version ranges, `notes`, optional `renamedFiles` (from → to), `removedFiles` and
  `newParameters` (name, description); paths validated by the existing output-path rules.
- `ManifestValidator` rejects unparseable `from`/`to` ranges at import with
  `MIGRATION_RANGE_INVALID`.

### Preview surfacing

- `TemplateMigration`: core matcher returning the recipes whose `from` range matches the job's
  previous template version and `to` range matches the newly resolved version (malformed ranges are
  ignored, equal versions yield nothing).
- `GenerationJobService.regenerate` and `UpgradeService.upgrade` return the applicable recipes;
  `POST /generations/{id}/regenerate` and `POST /generations/{id}/upgrade` responses carry
  `migrations` alongside the plan/file diff (no execution, no extra write path).
- History page upgrade panel renders the migration notes (ranges, notes, renamed/removed files,
  new parameters) explicitly labelled as advisory and never applied automatically.
- `docs/TEMPLATE_SPEC.md` documents the recipe shape with an example; `specs/API_CONTRACT.md`
  notes the preview fields.

### Tests

- `TemplateMigrationTest`: range crossing, wildcard ranges, same/non-matching versions, malformed
  ranges and null inputs.
- `TemplateMigrationIntegrationTest`: job on template 1.0.0 → previews empty; importing and
  enabling a 2.0.0 template with a recipe makes both regenerate and upgrade previews return the
  recipe fields; an unparseable range fails import with `MIGRATION_RANGE_INVALID`.
- `GenerationHistoryView.spec.ts`: upgrade preview renders the migration notes.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 471 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Frontend**: vitest 187 passed, `vue-tsc --noEmit`, ESLint and `vite build` clean.

## Sprint 93: Observability Providers and Metrics Capability (V3.3, ADR-047)

The `metrics` capability is active: opt-in, family-scoped health/metrics providers for the
non-Java families, plus the documented Java Actuator path.

### Catalog

- `metrics` moves from `planned` to `active` in both capability catalogs (baseline
  `health-metrics`, standard adds `custom-metrics`).

### Provider packages

- `org.forgex.observability.node@1.0.0`: implements `metrics` for `node-ts-service` and
  `node-ts-event-service`; contributes `observability/observability.ts` (`ObservabilityRegistry`:
  `increment`, `gauge`, `health()`, `metrics()`, Prometheus text `renderPrometheus()`) and a
  `node:test` suite through the `source` slot (resolves under `src/observability/` or
  `packages/service/src/observability/` respectively) plus a README section.
- `org.forgex.observability.python@1.0.0`: implements `metrics` for `python-pytest-service`;
  contributes `src/observability/` (`__init__.py`, `health.py` with `HealthReport`,
  `MetricsSnapshot`, `ObservabilityRegistry` and `render_prometheus()`) and
  `tests/observability/test_health.py` through the `source` and `tests` slots.
- `org.forgex.observability.go@1.0.0`: implements `metrics` for `go-http-service`; contributes
  `cmd/service/observability/observability.go` (`Registry` with mutex-protected counters/gauges,
  `Health()`, deterministic sorted `RenderPrometheus()`) and its `go test` suite.
- Harness fixtures `node-ts-service-observability.yaml`, `python-pytest-service-observability.yaml`
  and `go-http-service-observability.yaml`; Java Actuator remains the template-provided metrics
  path (documented in V3.3 discovery).

### Tests

- `ObservabilityProviderIntegrationTest`: opt-in absence for plain Node projects, Node service and
  event-blueprint workspace slot placement, Python package/test generation, Go package/test
  generation with content and determinism assertions.
- Compatibility harness: three new observability fixtures generated end to end.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 466 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Real toolchain smokes**: generated Node observability project `npm test` — 3 tests passed;
  generated Python observability project `python -m pytest` — 3 tests passed. The Go toolchain in
  this environment cannot compile its own standard library (`textflag.h`/cgo errors, the same
  pre-existing Go distribution issue recorded in Sprint 77), so the generated Go observability
  package was verified with `gofmt -e` (parses clean, formatting clean) rather than `go test`.
- Frontend untouched.

## Sprint 92: Root-Files Slot and Docker Deployment Provider (V3.3, ADR-047)

First V3.3 implementation sprint: project-root deployment files become opt-in provider output
rendered from the plan's build system.

### Engine — `root-files` slot kind

- Template manifest schema (both copies): new `root-files` slot kind — no `target`/`targetRoot` on
  the slot, `merge: create`; provider contributions name a project-relative `target` validated by
  the existing output-path guard (traversal, absolute paths, backslashes rejected).
- Generation plan schema (both copies): the slot kind enum gains `root-files`.
- Generated-project `project.buildSystem` is exposed to template/provider models (additive; no
  existing template output changes), so providers branch on the build system requested by the
  specification even when a template shares a project kind with another build system.
- Resolver output planning and Generator contribution rendering handle `root-files` directly
  (no `targetRoot` prefix); strategy rules match `files`.

### Provider package — `examples/packages/providers/deploy-docker`

- `org.forgex.deploy.docker@1.0.0`: implements the `docker` capability (primary, features
  `dockerfile`, `compose`, `healthcheck`) for the Maven/Gradle Spring Boot and Go HTTP templates.
- Contributes `Dockerfile`, `.dockerignore` and `docker-compose.yml` through the template `deploy`
  (`root-files`) slot, all templates now declare it; a README section documents build/run:
  - Maven Spring Boot: `maven:3.9-eclipse-temurin-21` build → `eclipse-temurin:21-jre` runtime,
    non-root user, port from `parameters.serverPort`, TCP healthcheck;
  - Gradle Spring Boot: `gradle:8.14-jdk21` build → slim JRE runtime, non-root user, healthcheck;
  - Go HTTP service: `golang:1.22-alpine` build → `alpine:3.20` runtime, non-root user, HTTP
    healthcheck against `/greet`.
- `examples/projects/spring-boot-web-docker.yaml` fixture added to the compatibility harness.

### Tests

- `DockerDeployProviderIntegrationTest`: Maven (custom `serverPort` 9090), Gradle (opt-in: absent
  without the capability) and Go Dockerfile/compose/dockerignore/README assertions plus
  determinism; root-file targets escaping the project (`../`, `/`, backslashes) are rejected at
  package import.
- Compatibility harness: `spring-boot-web-docker.yaml` generated end to end.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 459 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- Docker image builds are not run in tests (no Docker host); the rendered commands remain the
  documented runbook step.
- Frontend untouched.

## Sprint 91: V3.3 Architecture Review (discovery)

Documentation only — no runtime changes and no tests affected.

- `specs/V3_3_DISCOVERY.md`: inventory (deployment/observability capability status, the missing
  project-root file slot, absent template migration recipes, open release drills), target
  architecture (additive `root-files` slot kind; opt-in family-scoped deployment/observability
  providers; bundles as curation; declarative advisory migration recipes surfaced by the upgrade
  assistant; SQLite rollback drill automated while PostgreSQL/Docker stay host runbooks),
  invariants, risks and the Sprint 92–95 slices.
- `specs/DECISIONS.md`: ADR-047 records the V3.3 direction.
- `roadmap/ROADMAP.md`: new V3.3 section pointing at the review.

## 2.7.0 — 2026-12-24

Advanced generation and lifecycle automation release (V3.2, Sprints 82–90, ADR-046): family-scoped
scaffolding type mapping; the upgrade assistant (file-level preview, explicit per-change decisions,
backup-preserving execution) and read-only drift analysis with history-page UI; non-Java CRUD
scaffolding for Node/TypeScript and Python from the same language-neutral plan block; the opt-in
GitHub Actions CI pipeline provider; the OpenAPI contract + TypeScript SDK provider; and the
event-driven blueprint family (`node-ts-event-service`, multi-module npm workspaces template with
its own slots). Catalog stays 2026.12.3 (additive family/type/capability declarations). Details in
Sprints 82–90 below.

### Release verification (2026-12-24)

- **Backend `./mvnw clean verify`: 454 tests green** (0 failures, 0 errors, 2 skipped; spotless
  applied and checked).
- **Frontend**: vitest 187 tests, `vue-tsc --noEmit`, ESLint and `vite build` clean.
- **Real toolchain smokes**: generated Node CRUD project — npm test 6 passed; generated Python CRUD
  project — pytest 6 passed; generated event-driven blueprint — npm install, npm test (4 passed) and
  npm start; generated TypeScript SDK — strict tsc compile + stub-fetch runtime smoke.

## Sprint 90: Python CRUD Provider (V3.2, ADR-046)

The second non-Java CRUD provider: the Python family declares its own scaffolding type mapping and
`crud-python` renders the same plan `scaffolding` block as a dataclass model, in-memory repository,
validating service and pytest suite.

### Catalog

- `catalog/compatibility.yaml` (and the bundled copy): the `python-pytest-service` family declares
  `scaffoldingTypes` (`language: python`; string/date/timestamp/uuid → `str`, int/long → `int`,
  decimal → `float`, boolean → `bool`; SQL types mirror the Java defaults). Java and Node plans are
  unchanged.

### Provider package — `examples/packages/providers/crud-python`

- `org.forgex.scaffold.crud-python@1.0.0`: implements `crud-scaffolding` (primary, features
  `entity-generation`/`crud-api`), scoped via `compatibility.projectFamilies:
  [python-pytest-service]` and template `org.forgex.template.python-pytest-service >=1.0.0 <2.0.0`;
  needs the `source` and `documentation` slots only.
- Per table: `src/crud/${tableName}.py` holding the dataclass `${className}` (non-nullable fields
  first, nullable fields defaulting to `None`), `${className}Repository` (in-memory map keyed by the
  primary key with numeric or string id branches) and `${className}Service` (required-column
  validation, KeyError on missing records); `tests/crud/test_${tableName}.py` with a CRUD pytest and
  a required-column rejection test; a barrel `src/crud/__init__.py` contribution and a README
  documentation block.
- `examples/projects/python-pytest-service-crud.yaml` fixture added to the compatibility harness.

### Tests

- `CatalogParsersCompatibilityTest`: the bundled catalog declares the Python mapping on the Python
  family.
- `PythonCrudProviderIntegrationTest`: resolves the fixture to `valid`, asserts the planned
  `javaType`/`sqlType` columns come from the Python mapping, asserts the generated model, repository,
  service, pytest suites, barrel and README, determinism, and blocks the provider on a Java template
  (`PROVIDER_COMPATIBILITY_MISMATCH`).
- Compatibility harness: `python-pytest-service-crud.yaml` generated end to end.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 454 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Real Python toolchain smoke**: generated `python-pytest-service-crud.zip` executed with Python
  3.12.13 + pytest 8.3.4 — `python -m pytest` exit 0, 6 tests passed (2 template + 4 generated CRUD
  tests for `product` and `category`).
- Frontend untouched.

## Sprint 89: Event-Driven Blueprint Family (V3.2, ADR-046)

The final V3.2 slice: an event-driven/microservice blueprint arrives as a new project family — a
multi-module npm workspaces template with its own slots, no engine changes.

### Family, catalog and template

- New project family `node-ts-event-service` (13th family, catalog `verified` after a real npm
  smoke): built-in template `org.forgex.template.node-ts-event-service@1.0.0`, seeded with the
  other official templates (now seven) and mirrored in `examples/packages/templates/`.
- Template shape: npm workspaces monorepo — `packages/event-bus` (typed in-process `EventBus`:
  `subscribe` with unsubscribe handles, `publish` to every subscriber, error isolation with
  dead letters, `EventEnvelope` with UUID + timestamp; `node:test` suite) and `packages/service`
  (example `order.created` handlers in `src/handlers/order-handlers.ts`, `main.ts` demo flow and
  `require.main` guard; `node:test` suite), plus `tsconfig.base.json` and pinned TypeScript 5.8.3 /
  `@types/node` 22.15.3; no runtime dependencies. `npm test` builds both workspaces in order and
  runs every compiled `*.test.js`.
- Template slots: `handlers` (`packages/service/src/handlers`), `source`
  (`packages/service/src`), `documentation` (README blocks) and `ci` (`.github/workflows`).
- Catalog and kind wiring: `node-ts-event-service` added to both compatibility catalogs (with
  TypeScript `scaffoldingTypes` and npm `buildVerification`), both template-manifest schemas'
  `projectKind` enum, `PackageCatalogController` default kinds, the frontend templates fallback
  kinds and the manifest validator hint; the CI provider's template/family compatibility now
  includes the new family.
- `examples/projects/node-ts-event-service.yaml` fixture added to the compatibility harness.

### Tests

- `NodeEventServiceTemplateIntegrationTest`: resolves to `valid` against the catalog family,
  asserts the npm plan build block, the exact generated file set, package/workspace names,
  event-bus and handler source contents, determinism, and writes the ZIP for the smoke.
- `CiPipelineProviderIntegrationTest` gains the new family (opt-in CI workflow for npm).
- Seeded-package counts updated (`PackageRegistryIntegrationTest` seven templates,
  `ProjectFamilyCatalogApiIntegrationTest` 13 families, `PolicyReportApiIntegrationTest` six
  blocked templates).

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 451 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Real Node toolchain smoke**: generated `node-ts-event-service.zip` — `npm install` (exit 0),
  `npm test` (exit 0, 4 tests passed across both workspaces), `npm start` printed the demo event
  flow (delivered 2, failed 0, audit log 1).
- **Frontend**: vitest 187 passed (38 files), `vue-tsc --noEmit`, ESLint and `vite build` clean
  (fallback project-kind list updated).

## Sprint 88: OpenAPI Contract and TypeScript SDK Provider (V3.2, ADR-046)

SDK generation derived from the resolved model: an OpenAPI 3 contract and a typed TypeScript
client are rendered from the same plan `scaffolding` block that drives the Java CRUD scaffolder —
no second source of truth.

### Catalog and templates

- New `api-sdk` capability (`openapi-contract`, `typed-client`) in both capability catalogs.
- Every built-in and example template now exposes an `sdk` files slot (`targetRoot: sdk`, `merge:
  create`) for provider-contributed contracts and SDKs; existing generated output is unchanged.

### Provider package — `examples/packages/providers/api-sdk`

- `org.forgex.sdk.api-client@1.0.0`: implements `api-sdk` (primary), scoped to the seven Spring
  Boot web templates and five web project families; needs the `sdk` and `documentation` slots.
- Contributes `sdk/openapi.yaml` (OpenAPI 3.0.3): per scaffolding table the CRUD paths
  `/api/<table>s` (list/create) and `/api/<table>s/{id}` (get/update/delete) matching `crud-jpa`'s
  controllers, with per-table schemas derived from the plan's normalized `sqlType` (integer
  int32/int64, number, boolean, string, date, date-time, `maxLength`, `nullable`, required list).
- Contributes `sdk/typescript/`: `package.json` (pinned TypeScript 5.8.3 + `@types/node` 22.15.3,
  `"type": "module"`), `tsconfig.json` (strict ES2022), `src/client.ts` (`ForgeXClient`, `ApiError`
  and per-table `list/get/create/update/delete<Entity>` methods using `fetch`), and `README.md`;
  plus a README section in the generated project.
- `examples/projects/spring-boot-web-jpa-crud-sdk.yaml` fixture added to the compatibility harness.

### Tests

- `ApiSdkProviderIntegrationTest`: resolves the CRUD+SDK fixture, asserts the contract text and
  parses it as YAML (paths, operation ids, schema types/formats/maxLength/nullable/required),
  asserts the generated TypeScript client, package metadata and README section, determinism, and
  that nothing is generated unless the capability is selected.
- Compatibility harness: `spring-boot-web-jpa-crud-sdk.yaml` generated end to end.
- `ResolverIntegrationTest` updated for the 36 seeded capabilities.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 448 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Real TypeScript smoke**: the generated `sdk/typescript` package compiled with the pinned
  TypeScript 5.8.3 (exit 0) and the compiled `client.js` ran against a stub `fetch`
  (`listProduct`, `createProduct`, `deleteProduct`, `getCategory`, 404 `ApiError`) — exit 0.
- Frontend untouched.

## Sprint 87: Opt-in GitHub Actions CI Provider (V3.2, ADR-046)

CI pipeline definitions as plain, opt-in repository content: a provider wired through the normal
capability selection renders a workflow for the project family's recorded build system, and
nothing is generated unless the capability is selected.

### Templates and model

- Every built-in and example template now declares a `ci` files slot (`kind: files`, `targetRoot:
  .github/workflows`, `merge: create`) for provider-contributed CI workflow files; existing
  generated output is unchanged.
- The render model gains the resolved `build` block (`system`, `javaVersion`, `command`, …) from
  the plan so provider templates can branch on the build system without hard-coded rules.
- The `ci-pipeline` capability is now `active` in both capability catalogs.

### Provider package — `examples/packages/providers/ci-github-actions`

- `org.forgex.ci.github-actions@1.0.0`: implements `ci-pipeline` (primary, features
  `build-workflow`/`test-workflow`), compatible with all 13 official templates and 11 project
  families; needs the `ci` and `documentation` slots only.
- Contributes `.github/workflows/ci.yml` from `templates/ci/ci.yml.ftl`: checkout, then a
  build-system-specific recipe — Maven (`setup-java@v4`, `mvn -B -ntp verify`), Gradle
  (`gradle/actions/setup-gradle@v4`, `gradle build`), npm (`setup-node@v4`, `npm install`,
  `npm test`), pip (`setup-python@v5`, pinned `pytest==8.3.4`, `python -m pytest`) or Go
  (`setup-go@v5`, `go test ./...`) — plus an explicit failure step for an unknown build system,
  and a README section.
- `examples/projects/node-ts-service-ci.yaml` fixture added to the compatibility harness.

### Tests

- `CiPipelineProviderIntegrationTest` (5 parameterized families + opt-in assertion): without the
  capability selection no workflow is generated; with it, the workflow matches the recorded build
  system (`java-basic`, `kotlin-gradle-service`, `node-ts-service`, `python-pytest-service`,
  `go-http-service`), the README carries the CI section, and output is deterministic.
- Compatibility harness: `node-ts-service-ci.yaml` generated end to end alongside every other
  fixture.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 445 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- Frontend untouched.

## Sprint 86: Node TypeScript CRUD Provider (V3.2, ADR-046)

First non-Java CRUD provider: the same plan `scaffolding` block that `crud-jpa` renders now drives
a TypeScript scaffolder, with column types supplied by the Node family's catalog mapping.

### Catalog and template

- `catalog/compatibility.yaml` (and the bundled copy): the `node-ts-service` family declares
  `scaffoldingTypes` (`language: typescript`; string/date/timestamp/uuid → `string`, int/long/decimal
  → `number`, boolean → `boolean`; SQL types mirror the Java defaults) — no more legacy fallback for
  Node scaffolding plans. Java families unchanged (plan output still byte-identical).
- `node-ts-service` template (`builtin-packages` and `examples` copies): `npm test` now runs
  `node --test "dist/**/*.test.js"`, so provider-generated compiled test files execute alongside the
  template's own suite; `NodeTsTemplateIntegrationTest` updated accordingly.

### Provider package — `examples/packages/providers/crud-node`

- `org.forgex.scaffold.crud-node@1.0.0`: implements `crud-scaffolding` (primary, features
  `entity-generation`/`crud-api`), scoped via `compatibility.projectFamilies: [node-ts-service]` and
  template `org.forgex.template.node-ts-service >=1.0.0 <2.0.0`; needs the `source` and
  `documentation` slots only — scaffolding entries write directly per table.
- Per table, four templates under `src/crud/`: the model interface + input type
  (`${className}.ts`), an in-memory store keyed by the primary key (`${className}Store.ts`, numeric
  or string id branches), a validating CRUD service (`${className}Service.ts`, required-column
  checks) and a `node:test` suite (`${className}.test.ts`); plus a barrel `src/crud/index.ts`
  contribution and a README documentation block.
- `examples/projects/node-ts-service-crud.yaml` fixture added to the compatibility harness
  (`product` with long PK + required/non-required columns, `category` with uuid PK + nullable
  column).

### Tests

- `CatalogParsersCompatibilityTest`: the bundled catalog declares the TypeScript mapping on the
  Node family.
- `NodeCrudScaffoldingIntegrationTest`: resolves the fixture to `valid`, asserts the planned
  `javaType`/`sqlType` columns come from the Node mapping, asserts the generated TypeScript model,
  store, service, tests, barrel and README, determinism, and blocks the provider on a Java
  template (`PROVIDER_COMPATIBILITY_MISMATCH`).
- Compatibility harness: `node-ts-service-crud.yaml` generated end to end alongside every other
  fixture.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 439 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Real Node toolchain smoke**: generated `node-ts-service-crud.zip` compiled with the pinned
  TypeScript 5.8.3 and executed with Node 22.16.0 — `npm test` exit 0, 6 tests passed (2 template +
  4 generated CRUD tests for `product` and `category`).
- Frontend untouched.

## Sprint 85: Drift Analysis and Upgrade UI (V3.2, ADR-046)

Read-only project drift analysis plus the history-page UI for drift and the Sprint 84 upgrade
assistant.

### Backend — read-only drift analysis

- `ProjectDrift` (core, pure): compares a generation job's report checksums with the directory's
  local checksums; reports `MODIFIED`, `DELETED` and `ADDED` files (sorted, with expected/local
  SHA-256) and counts identical files in the summary; `inSync` is true when nothing differs.
- `DriftService` (core): local-mode read-only analysis — validates the job and target directory,
  walks the directory without following symbolic links, caps the file count, and ignores build,
  VCS, cache and platform-backup directories (`.git`, `target`, `build`, `out`, `node_modules`,
  `.venv`, `venv`, `.gradle`, `.idea`, `.vscode`, `__pycache__`, `.forgex-backup`) plus the
  generation report file itself; reported paths inside those directories are still compared.
  Nothing is written, deleted or executed.
- `POST /api/v1/generations/{id}/drift` (local runtime mode): request `{directory}`; returns
  `{jobId, planHash, directory, inSync, summary, files}`.

### Frontend — history page upgrade and drift panels

- `api/generation.ts` + `generation-types.ts`: typed `upgradeGeneration` and `analyzeDrift`
  clients and result types (upgrade diff entries/summary, write outcome, drift report).
- `GenerationHistoryView.vue`: an "Upgrade project" panel (directory input, preview with per-file
  state labels and replace/keep/merge-later selects for locally modified files, confirmation
  gated on complete decisions, outcome summary) and a read-only "Drift analysis" panel (directory
  input, in-sync message or modified/deleted/added summary with the differing file list).

### Tests

- `ProjectDriftTest`: modified/deleted/added classification, checksum fields, summary counts,
  in-sync baseline and all-deleted case.
- `DriftAnalysisIntegrationTest`: in-sync directory right after writing, modified/deleted/added
  detection, ignored build/dependency/backup directories and report file, read-only guarantee,
  invalid targets and unknown job.
- `GenerationHistoryView.spec.ts`: upgrade preview → decision gating → confirmed execution with
  decisions; drift analysis rendering of summary and diff entries.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 436 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- **Frontend**: vitest 187 passed (38 files), `vue-tsc --noEmit`, ESLint and `vite build` clean
  (changed files Prettier-formatted).

## Sprint 84: Upgrade Assistant Backend (V3.2, ADR-046)

File-level upgrade path for projects already written from a generation job: compare the freshly
re-resolved plan against the real directory using the old generation report's checksums, preview
first, and never overwrite local user work silently.

### Backend — file-level upgrade diff and execution

- `UpgradeDiff` (core, pure): classifies every file the new plan adds or changes as `NEW`,
  `UNCHANGED_SINCE_GENERATION` (local content still matches the old report checksum),
  `USER_MODIFIED` (checksum mismatch or file unknown to the old generation — requires a decision),
  `UP_TO_DATE`, or `REMOVED_FROM_PLAN` (reported for awareness, never deleted). Files the new plan
  does not change are omitted; entries carry old/new/local SHA-256 plus a per-state summary.
- `UpgradeService` (core): preview re-resolves the job's persisted spec and renders the new plan
  without writing anything; `confirmed=true` requires an explicit `replace` / `keep` /
  `merge-later` decision for every `USER_MODIFIED` file (unknown targets, stale decisions and
  invalid values fail validation before a job is created), creates the new generation as an
  ordinary immutable job (the old artifact stays as backup), re-classifies against the directory
  right before writing, writes only the diff's files, and backs up every overwritten file under
  `.forgex-backup/<newJobId>-<timestamp>/`. Files dropped by the new plan are never deleted.
  Preview and execution are audited (`generation.upgrade.preview` / `.executed`).
- `POST /api/v1/generations/{id}/upgrade` (local runtime mode): request `{directory, confirmed,
  decisions, acknowledgedWarnings, clientRequestId}`; response carries the diff, structural plan
  diff, the new job and the write outcome (written/unchanged/skipped/backedUp).
- `ArchiveWriter.resolveEntry` is package-visible so the upgrade diff reuses the same path-escape
  guard as directory writes.

### Tests

- `UpgradeDiffTest`: all five states, old/new/local checksum fields, the `NEW`/added-file cases,
  empty diff, and decision attachment only to entries that require one.
- `UpgradeAssistantIntegrationTest`: preview with nothing written, automatic replacement of an
  untouched file with backup and old artifact still downloadable, `USER_MODIFIED` conflict before
  any job is created, `keep` / `merge-later` leaving local content untouched, `replace` with the
  user's version backed up, invalid targets and decisions rejected.

### Verification (2026-12-24)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 431 tests, 0 failures,
  0 errors, 2 skipped** (spotless applied and checked).
- Frontend untouched.

## Sprint 83: Family-Scoped Scaffolding Types (V3.2)

First ADR-046 implementation sprint: the logical-type → language-type mapping leaves resolver
code and becomes per-family catalog data, with the Java output proven unchanged.

### Backend — scaffoldingTypes on project families

- `CompatibilityCatalog.ProjectFamily` gains an optional `scaffoldingTypes` block (`language`,
  `types` logical→language type, `sqlTypes` logical→SQL template with `{length}`); parsed by
  `CatalogParsers` and validated by the catalog schema (`compatibility-catalog.schema.json`).
- Both compatibility catalogs declare the Java mapping on all eight Java families — exactly the
  table that used to be hard-coded (so Java plans stay byte-identical); non-Java families
  declare none yet (CRUD providers are Java-only).
- The resolver resolves the mapping from the template's project family and falls back to the
  embedded legacy default when a family declares none (old catalog compatibility); CRUD
  providers still consume the unchanged `javaType`/`sqlType` plan fields.

### Tests

- `ScaffoldingTypeMappingTest`: golden proof — every logical type (plus length rules and the
  unknown-type fallback) renders exactly the legacy `javaType|sqlType` values from the family
  data, and a family without the block falls back to the identical default output.
- `CatalogParsersCompatibilityTest`: bundled catalog declares the Java mapping on Java families
  and none on the Kotlin family.

### Verification (2026-12-22)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 423 tests, 0 failures,
  0 errors, 2 skipped** — includes the harness generating the JPA CRUD fixture end to end.
- Frontend untouched (last green run: vitest 185, build and ESLint clean).

## Sprint 82: V3.2 Advanced Generation Architecture Review (discovery)

Documentation only — no runtime changes and no tests affected.

- New `specs/V3_2_DISCOVERY.md`: the V3.2 discovery & architecture review. Inventories what
  exists (scaffolding data contract with Java-hardcoded type mapping, the `regenerate` two-phase
  plan-diff pipeline, provider composition, drift absence), defines the target model
  (language-neutral scaffolding with per-family type mapping, CRUD generators as family-scoped
  providers, upgrade assistant as file-level diff with per-file decisions over the regeneration
  pipeline, blueprints as project families, read-only drift analysis, opt-in CI output) and the
  sprint slices.
- New **ADR-046** in `specs/DECISIONS.md`: advanced generation and lifecycle automation.
- `roadmap/ROADMAP.md` V3.2 section now points at the review and ADR.

## 2.6.0 — 2026-12-22

Catalog refresh and AI-assisted design release (V3.0 completion + V3.1 first slices, Sprints
76–81): the compatibility catalog moves to **2026.12.3** with calibrated toolchain metadata; a
fourth language family ships (`go-http-service`, declared pending a trustworthy Go toolchain on
compromised networks); and the AI assistant arrives behind ADR-045's guardrails —
administrator-configured OpenAI-compatible endpoints, a schema-validated suggestion pipeline
re-validated by the ordinary resolver, wizard UI with explicit disclosures and per-item adoption,
and a display-only plan explanation re-resolved server-side. Requirements text is never stored;
audits carry hashes only. Details in Sprints 76–81 below.

### Release verification (2026-12-22)

- **Backend `./mvnw clean verify`: 420 tests green** (migrations V011 in both dialects); frontend
  vitest 185 tests, build and lint clean. Node (npm 10) and Python (3.12.13) smokes remain green
  from Sprints 74–75; the Go family smoke is documented as blocked by the compromised
  distribution path (family stays declared).

## Sprint 81: Plan Explanation (V3.1)

Third ADR-045 implementation sprint: plain-language explanation of a resolved plan.

### Backend — /api/v1/assistant/explain

- `AiAssistantAdapter.explain`: prose reply path over the same OpenAI-compatible endpoint (the
  suggestion path stays strict-JSON).
- `AiAssistantService.explain(ProjectSpec)`: **the spec is re-resolved server-side** — the caller
  cannot feed forged resolver output to the model — and only a compact derived summary (status,
  template, capabilities, dependency list, file count, diagnostics) is sent. Display-only:
  nothing is persisted; the audit event `assistant.explain` carries the plan hash, not the plan
  content.
- New API `POST /api/v1/assistant/explain` (spec in → `{explanation, metadata}` out;
  `AI_NOT_CONFIGURED` without an endpoint, `AI_UNAVAILABLE` on endpoint failures).

### Frontend — Explain plan in the wizard

- The wizard's resolve result header gains an **Explain plan** button (next to Re-check): it
  sends the current confirmed spec and renders the returned prose with model/prompt-version
  metadata and an explicit "non-deterministic advice, display-only" note. Errors surface
  inline (e.g. `AI_NOT_CONFIGURED`).

### Tests

- `AiAssistantAdapterTest.explainReturnsTheProseContent`; `AssistantApiIntegrationTest` extends
  the stub LLM to answer explain calls with prose and asserts the end-to-end explain flow
  (server-side re-resolve, prose out, plan-hash-only auditing).

### Verification (2026-12-22)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 420 tests, 0 failures,
  0 errors, 2 skipped.**
- **Frontend: vitest 185 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 80: Wizard AI Assistant Panel (V3.1)

Second ADR-045 implementation sprint: the wizard gains the assistant UI and the Settings page
gains AI endpoint management.

### Frontend — assistant panel and endpoint management

- New **AI design assistant** panel at the top of the project wizard: requirements intake, an
  explicit disclosure of what is sent (requirements text + catalog summary; nothing stored), the
  schema-validated suggestion (family, capability/provider picks with reasons), the dry-run
  resolver verdict with diagnostic codes, and per-item **Apply template / Adopt** actions that
  pre-fill the wizard draft (family → template mapping via the catalog-derived project families;
  groupId/artifactId defaults applied when empty). Everything stays user-editable; the panel
  states that suggestions are non-deterministic advice and plans remain resolver-owned.
- New **AI endpoints** panel in Settings (administrator): list without the API key,
  add/replace form and confirm-then-remove, mirroring the private-registry panel.
- New typed client `api/assistant.ts` (endpoints CRUD + `proposeAiDesign`).

### Tests

- `AiProposalPanel.spec.ts`: suggestion rendering with verdict and diagnostics, the
  `AI_NOT_CONFIGURED` hint, and adopt → template mapping via project families;
  `AiEndpointsPanel.spec.ts`: metadata-only rendering, member visibility, form save and
  confirm-remove.

### Verification (2026-12-22)

- Backend unchanged by this sprint (last green run: 419 tests, build success).
- **Frontend: vitest 185 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 79: AI Assistant Backend (V3.1)

First ADR-045 implementation sprint: the assistant propose pipeline — configuration, adapter,
suggestion bridge and API — with the resolver as the sole authority.

### Backend — endpoint settings, adapter and propose API

- New `AiEndpoint` / `AiEndpointService` (core): administrator-configured OpenAI-compatible
  endpoints stored as `ai.endpoint.<id>` settings (https base URL with loopback http allowed,
  API key stored and never returned, model, prompt version). Saves and deletes are audited
  (`settings.ai-endpoints` / `.delete`, audit without the key).
- New `AiAssistantAdapter` (pure JDK HTTP): OpenAI-compatible chat-completions call
  (RegistryClient discipline — timeouts, 1 MB response cap, never follow redirects). The prompt
  embeds a compact catalog summary (families, capability selection rules, enabled providers with
  family scoping) and the user requirements, hard-delimited as data. The reply must be one
  schema-valid JSON suggestion; markdown fences, prose or missing content are
  `AI_SUGGESTION_MALFORMED`, endpoint failures are `AI_UNAVAILABLE`.
- New `AiAssistantService`: suggestion → dry-run `ProjectSpec` → resolver (family and capability
  ids validated against the live catalog before resolve; plan never persisted). The audit event
  `assistant.proposal` records endpoint id, model, prompt version, prompt **hash** and outcome —
  never the requirements text.
- New API: `GET/PUT/DELETE /api/v1/settings/ai-endpoints` (admin writes, metadata-only reads)
  and `POST /api/v1/assistant/propose` (requirements in → `{suggestion, verdict, metadata}` out;
  `AI_NOT_CONFIGURED` without an endpoint). New error codes `AI_NOT_CONFIGURED` /
  `AI_UNAVAILABLE` / `AI_SUGGESTION_MALFORMED`.

### Tests

- `AiEndpointServiceTest` (validation, settings round-trip, audit without the key),
  `AiAssistantAdapterTest` (JDK HttpServer stub: chat-completions call with bearer key, strict
  parsing incl. >10 picks and malformed provider ids, HTTP errors), `AiAssistantServiceTest`
  (dry-run verdict, unknown family/capability rejection before the resolver, `AI_NOT_CONFIGURED`,
  metadata-only auditing), and `AssistantApiIntegrationTest` (server mode + RANDOM_PORT with a
  stub LLM: 503 gate, admin-only configuration, member proposal end to end, prompt-hash-only
  auditing).

### Verification (2026-12-22)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 419 tests, 0 failures,
  0 errors, 2 skipped.** Frontend untouched (last green run: vitest 178, build and ESLint clean).

## Sprint 78: V3.1 AI-Assisted Design Architecture Review (discovery)

Documentation only — no runtime changes and no tests affected.

- New `specs/V3_1_AI_DISCOVERY.md`: the V3.1 discovery & architecture review. Turns the roadmap's
  five guardrails into architectural enforcement (suggestion documents validated by the ordinary
  resolver path, no AI-only path into a plan, user-confirmed selections, opt-in and audited AI
  endpoints with prompt-hash-only auditing, deterministic plans independent of model output),
  inventories the missing contracts (endpoint settings, `AiAssistantPort`, suggestion schema and
  bridge, wizard panel, plan explanation) and proposes sprint slices.
- New **ADR-045** in `specs/DECISIONS.md`: AI-assisted project design — AI proposes, the resolver
  disposes; administrator-configured OpenAI-compatible endpoints with strict JSON suggestions.
- `roadmap/ROADMAP.md` V3.1 section now points at the review and ADR.

## Sprint 77: Go Family (V3.0)

The fourth non-Java project family (ADR-044): `go-http-service` — a standard-library Go service
(`net/http` handler, zero external modules) with table-driven go tests, laid out in the
conventional `cmd/service/` directory.

### Backend — go as a build system

- `go` joins the build-system gates exactly like `npm`/`pip`: catalog/template/plan/spec/provider
  schemas (both copies), the resolver's family gate (`GO_UNSUPPORTED` without a recorded,
  non-blocked go family), the organization matrix validation and the catalog API closed set.
- Compatibility catalog (both copies): new `go-http-service` family (build verification
  `go test ./...`) and a `platform.go` toolchain section (`1.22.x` supported, `1.27.5` tested).
  Status stays **declared**: see the verification note below.
- New built-in template `org.forgex.template.go-http-service` (go.mod at `go 1.22`,
  `cmd/service/main.go` with the standard-library handler, table-driven tests, source/documentation
  slots; examples copy + fixture so the harness covers it end to end).

### Frontend

- The Templates page fallback kind list gains `go-http-service` (authoritative list stays
  catalog-derived).

### Tests

- `GoHttpTemplateIntegrationTest`: catalog-driven plan build block (`go` / `go test ./...`),
  complete file set with rendered Go sources, byte-identical regeneration; seeded-package,
  policy-report and family-listing counts updated.

### Verification (2026-12-22)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 406 tests, 0 failures,
  0 errors, 2 skipped** — includes the compatibility harness running the new fixture.
- **Frontend: vitest 178 tests green; `vue-tsc` build and ESLint clean.**

### Known limitation — real go test smoke blocked (2026-12-22)

- The family stays `declared` because a real `go test ./...` smoke could not be completed
  honestly: the local Go 1.27.5 install at `F:\go` ships a non-standard source tree (its
  `crypto/tls` imports `golang.org/x/*` directly and gccgo-only C files break every build, even
  a hello world), the goproxy-downloaded `GOTOOLCHAIN` bundle and the **go.dev zip (whose
  downloaded SHA256 `2ceda0…` mismatches the published `72b8ba…`, stable across 5 downloads and
  both official domains)** show the same gccgo-style contamination — the network path to the Go
  distribution is systematically compromised on this host. Per the verification gate, declared is
  the honest status; the smoke upgrade to `verified` waits for a trustworthy toolchain (clean
  network or sandboxed worker).

## Sprint 76: Catalog 2026.12.3 (V3.0)

Catalog refresh following the multi-language releases, per the catalog immutability rule (ADR-024):
a content change means a new catalogVersion.

- **Catalog 2026.12.3** (both capabilities and compatibility catalogs, classpath and published
  copies): `platform.forgeXVersion` calibrated to 2.5.0 (was stale at 1.2.0), `platform.node`
  tested list calibrated with the actually-verified Node 22.16.0 (alongside 22.14.0),
  `catalogVersion` bumped to 2026.12.3 with `updatedAt` 2026-12-22.
- Platform defaults (`forgex.platform.catalog-version`) and the affected API assertions updated.
  The V3.0 family/toolchain additions from Sprints 70–75 were previously shipped inside
  2026.12.2 during development; 2026.12.3 is the first published snapshot of the multi-language
  state.

### Verification (2026-12-22)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 404 tests, 0 failures,
  0 errors, 2 skipped.** Frontend untouched (last green run: vitest 178, build and ESLint clean).

## 2.5.0 — 2026-12-22

Multi-language release (V3.0, Sprints 74–75): two more project families beyond Java —
`node-ts-service` (npm + tsc, TypeScript 5.8.3 pinned, node:test suite, verified by a real
`npm install && npm test`) and `python-pytest-service` (PEP 621 pyproject, pytest 8.3.4 pinned,
verified by a real `python -m pytest`). `npm` and `pip` join the build-system gates with the same
recorded-family rule as Gradle (`NPM_UNSUPPORTED` / `PIP_UNSUPPORTED`), and the catalog gains
`platform.python` alongside the existing toolchain pins. Three languages now generate end to end
through the identical pipeline, each verified by a real build of the generated project. Details
in Sprints 74–75 below.

### Release verification (2026-12-22)

- **Backend `./mvnw clean verify`: 404 tests green** (migrations V011 in both dialects); frontend
  vitest 178 tests, build and lint clean; the generated Node and Python projects verified with
  real npm 10 / Python 3.12.13 runs (both exit 0).

## Sprint 75: Python Family (V3.0)

The third non-Java project family (ADR-044): `python-pytest-service` — a plain Python service
tested with pytest, no framework dependencies.

### Backend — pip as a build system

- `pip` joins the build-system gates exactly like `npm`: catalog/template/plan/spec/provider
  schemas (both copies), the resolver's family gate (`PIP_UNSUPPORTED` without a recorded,
  non-blocked pip family), the organization matrix validation and the catalog API closed set.
- Compatibility catalog (both copies): new `python-pytest-service` family (build verification
  `python -m pytest`, status verified after a real run) and a `platform.python` toolchain section
  (`3.12.x` supported, `3.12.13` tested). The catalog schema gains the optional `platform.python`
  block mirroring `kotlin`/`node`.
- New built-in template `org.forgex.template.python-pytest-service` (PEP 621 `pyproject.toml`
  pinning pytest 8.3.4 as a dev extra with `pythonpath = ["src"]`, `greet` module + pytest suite,
  source/tests/documentation slots; examples copy + fixture so the harness covers it end to end).

### Frontend

- The Templates page fallback kind list gains `python-pytest-service` (authoritative list stays
  catalog-derived).

### Tests

- `PythonPytestTemplateIntegrationTest`: catalog-driven plan build block (`pip` /
  `python -m pytest`), complete file set with rendered Python, byte-identical regeneration;
  seeded-package, policy-report and family-listing counts updated.

### Real pytest verification (2026-12-22)

- The generated project was verified with **Python 3.12.13 / pytest 8.3.4** (real venv install +
  `python -m pytest`, exit 0): both tests pass. See `D:/forgex-smoke/python-smoke/pytest-run.log`
  on the build host.

### Verification (2026-12-22)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 404 tests, 0 failures,
  0 errors, 2 skipped** — includes the compatibility harness running the new fixture.
- **Frontend: vitest 178 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 74: Node.js/TypeScript Family (V3.0)

The second non-Java project family (ADR-044): `node-ts-service` — a plain Node.js/TypeScript
service built with npm and tsc, tested with the built-in node test runner, zero runtime
dependencies.

### Backend — npm as a build system

- `npm` joins `maven`/`gradle` everywhere a build system is enumerated: catalog/template/plan/
  spec/provider schemas (both copies), the resolver's build-system gate (`npm` requires a
  recorded, non-blocked npm family — `NPM_UNSUPPORTED` otherwise), the organization matrix
  validation and the catalog API closed set.
- Compatibility catalog (both copies): new `node-ts-service` family (Gradle-style build
  verification `npm test`, status verified after a real build; npm installs stay outside build
  verification until a sandboxed worker exists, per ADR-044).
- New built-in template `org.forgex.template.node-ts-service` (package.json pinning
  TypeScript 5.8.3 + @types/node 22.15.3, strict tsconfig, `greet` source + node:test suite,
  source/documentation slots; examples copy + `node-ts-service` fixture so the harness covers it
  end to end).

### Frontend

- The Templates page fallback kind list gains `node-ts-service` (authoritative list stays
  catalog-derived).

### Tests

- `NodeTsTemplateIntegrationTest`: catalog-driven plan build block (`npm` / `npm test`), complete
  file set with rendered TypeScript, byte-identical regeneration.
- Harness fixture `examples/projects/node-ts-service.yaml`; seeded-package and policy-report
  counts updated.

### Real npm verification (2026-12-22)

- The generated project was verified with **npm 10 / Node 22.16** (real `npm install` + `npm
  test`, exit 0): tsc compilation and both node:test tests pass. See
  `D:/forgex-smoke/node-smoke/npm-test.log` on the build host.

### Verification (2026-12-22)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 402 tests, 0 failures,
  0 errors, 2 skipped** — includes the compatibility harness running the new fixture.
- **Frontend: vitest 178 tests green; `vue-tsc` build and ESLint clean.**

## 2.4.0 — 2026-12-22

Governance release extending the V3.0 family model to organizations and providers (Sprints
72–73): providers can declare the project families they support and the resolver blocks
mismatches (`PROVIDER_FAMILY_MISMATCH`), while administrators can block whole project families in
the organization compatibility matrix (`blockedFamilies`, enforced as
`ORG_PROJECT_FAMILY_NOT_ALLOWED`). Wrong-language generation is now impossible at three layers:
the catalog decides what exists, providers scope what they serve, organizations gate what may be
generated. Details in Sprints 72–73 below.

### Release verification (2026-12-22)

- **Backend `./mvnw clean verify`: 400 tests green** (migrations V011 in both dialects); frontend
  vitest 178 tests, build and lint clean.

## Sprint 73: Organization Family Blocking (V3.0)

Extends the organization compatibility matrix (ADR-034) with a per-family dimension (ADR-044):
administrators can block whole project families, and the resolver refuses to generate them.

### Backend — compat.family.<id>.blocked

- `CompatibilityMatrix` gains `blockedFamilies`, parsed from
  `compat.family.<familyId>.blocked = true` platform settings; `familyBlocked(id)` exposes the
  gate and the new `ORG_PROJECT_FAMILY_NOT_ALLOWED` diagnostic is raised by the resolver's
  build-system/Java check when the template's project family is blocked.
- `GET/PUT /api/v1/settings/compatibility-matrix` carry `blockedFamilies` (family ids validated
  as lowercase kebab tokens; ids need not exist in the catalog yet). Updates are audited with the
  blocked list included.

### Frontend

- The Settings compatibility-matrix panel gains a **Blocked project families** field (one family
  id per line) and the typed matrix types carry `blockedFamilies`.

### Tests

- `CompatibilityMatrixTest.blockedFamiliesParseFromSettingsAndGateLookups` (parse, gating,
  disabled default).
- `ResolverScenarioTest.organizationMatrixCanBlockWholeProjectFamilies`: the same resolution is
  clean without the gate and blocked with `ORG_PROJECT_FAMILY_NOT_ALLOWED` when the family is
  blocked.
- `CompatibilityMatrixApiIntegrationTest`: family blocking end to end (resolver blocked, matrix
  round-trip, invalid family id 400, clearing restores resolution); the panel spec covers the
  new field.

### Verification (2026-12-22)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 400 tests, 0 failures,
  0 errors, 2 skipped.**
- **Frontend: vitest 178 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 72: Provider Family Scoping (V3.0)

Completes the ADR-044 architecture: providers can declare the project families they support, and
the resolver blocks mismatches with a clear diagnostic instead of silently generating wrong code.

### Backend — compatibility.projectFamilies

- Provider manifests accept an optional `compatibility.projectFamilies` array (≤20 unique
  lowercase kebab family ids); the manifest schemas (both copies) and
  `docs/PROVIDER_SPEC.md` document it. Omitting it keeps the provider universal — existing
  packages are unaffected.
- `Resolver.checkProviderCompatibility` receives the template's project family and blocks with
  `PROVIDER_FAMILY_MISMATCH` (naming the family and the declared list) when the provider
  declares families that exclude the template's family.

### Tests

- `ResolverScenarioTest.providerProjectFamilyMismatchIsBlocked`: a provider scoped to
  `spring-boot-web` resolves against the same-family template and blocks against a
  Kotlin-family template with the diagnostic naming both sides.

### Verification (2026-12-22)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 398 tests, 0 failures,
  0 errors, 2 skipped.** Frontend unchanged by this sprint (last green run: vitest 178, build and
  ESLint clean).

## 2.3.0 — 2026-12-22

First V3.0 release (Sprints 68–71): the platform generates non-Java projects without weakening
the core model. ADR-044 (reviewed in `specs/V3_DISCOVERY.md`) makes the project family the
extension point — build verification became catalog-driven with Java plans byte-identical, the
first Kotlin/JVM family ships as a built-in Gradle template verified by a real Gradle build, and
project kind lists are derived from the compatibility catalog so future languages arrive as data,
not code. Details in Sprints 68–71 below.

### Release verification (2026-12-22)

- **Backend `./mvnw clean verify`: 397 tests green** (migrations V011 in both dialects); frontend
  vitest 178 tests, build and lint clean; the generated Kotlin project builds with real Gradle
  8.14.2 (exit 0).

## Sprint 71: Catalog-Derived Project Families (V3.0)

Second V3.0 follow-up (ADR-044): project kind lists are no longer hard-coded — the active
compatibility catalog is the single authoritative source.

### Backend — families served from the catalog

- New `GET /api/v1/compatibility/project-families`: one entry per catalog family (id, build
  system, verification status, template reference and the catalog-driven build command), sorted
  by id.
- `GET /api/v1/templates` `projectKind` validation now derives its accepted set from the active
  catalog's project families (empty/no catalog falls back to the built-in Java + Kotlin kinds);
  new families become filterable without an API change.

### Frontend — kind lists are hints only

- The Templates page project-kind select loads its options from
  `/api/v1/compatibility/project-families`; failures keep the built-in hint list. The typed
  client gains `listProjectFamilies` / `ProjectFamilySummary`.

### Tests

- `ProjectFamilyCatalogApiIntegrationTest` (local mode): the directory lists all nine families
  (Kotlin family `gradle`/`verified`, Maven family `mvn` command); the catalog filter accepts
  catalog families and rejects unknown kinds with 400.
- `catalog.spec.ts`: the kind select renders catalog families and falls back to the hint list
  when the endpoint fails.

### Verification (2026-12-22)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 397 tests, 0 failures,
  0 errors, 2 skipped.**
- **Frontend: vitest 178 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 70: Kotlin/JVM Pilot Family (V3.0)

The first non-Java project family (ADR-044): `kotlin-gradle-service` — a plain Kotlin/JVM service
on Gradle (Kotlin DSL) with kotlin-test over JUnit 5, no framework dependencies.

### Backend — kotlin-gradle-service family

- Compatibility catalog (both the classpath copy and `catalog/`): new `kotlin-gradle-service`
  project family (Gradle build verification: `gradle build`, status verified after a real build)
  and a pinned `platform.kotlin` toolchain section (`2.1.21`, supported `2.1.x`).
- `schemas/catalog/compatibility-catalog.schema.json`: optional `platform.kotlin` block (same
  shape as `node`); `schemas/manifest/template-manifest.schema.json` (both copies) and the
  catalog API closed set accept the new project kind.
- `schemas/generation/generation-plan.schema.json` (both copies): plan `build.system` accepts
  `gradle` alongside `maven`.
- New built-in template `org.forgex.template.kotlin-gradle-service` (Gradle Kotlin DSL build
  script pinned to Kotlin 2.1.21 / JUnit 5.12.2, `Application.kt` + kotlin-test sources, standard
  source/resources/tests/documentation slots; examples copy + `kotlin-gradle-service` fixture so
  the compatibility harness exercises it end to end).

### Frontend

- Templates page project-kind filter and the compatibility catalog type gain
  `kotlin-gradle-service` / `platform.kotlin`.

### Tests

- `KotlinGradleTemplateIntegrationTest`: resolves with the Kotlin family, asserts the
  catalog-driven plan build block (`gradle` / `gradle build`), the complete file set with
  rendered Kotlin sources, and byte-identical regeneration.
- The compatibility harness picks up `examples/projects/kotlin-gradle-service.yaml` automatically.

### Real Gradle build verification (2026-12-22)

- The generated project was built with **Gradle 8.14.2** (real `gradle build`, exit 0,
  BUILD SUCCESSFUL in 2m5s): Kotlin compilation and the two kotlin-test/JUnit 5 tests pass. See
  `D:/forgex-smoke/kotlin-smoke/gradle-build.log` on the build host.

### Verification (2026-12-22)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 396 tests, 0 failures,
  0 errors, 2 skipped** — includes the compatibility harness running the new
  `kotlin-gradle-service` fixture end to end.
- **Frontend: vitest 177 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 69: Catalog-Driven Build Verification (V3.0)

First V3.0 implementation sprint (ADR-044): the generation plan's build command now comes from
the compatibility catalog instead of the resolver's hard-coded Maven command.

### Backend — per-family buildVerification in the compatibility catalog

- `ProjectFamily` (core) gains an optional `buildVerification` block (`tool` + `args`) parsed
  from `catalog/compatibility.yaml`; both the classpath copy and the published `catalog/` copy
  declare it for all eight families (Maven families: `mvn -B verify`; the verified Gradle family:
  `gradle build`).
- The resolver's frozen plan now emits `build.system` and `build.command` from the family's
  catalog block; families without a block keep the legacy `maven` / `mvn -B verify` default, so
  old catalogs render unchanged plans. **Behavior fix:** the `spring-boot-web-gradle` family's
  plan previously claimed the Maven command and system; it now correctly reports
  `gradle` / `gradle build`.
- No consumer of plan execution changes: local build verification still runs its own
  administrator-controlled command (ADR-016); the plan field is the frozen, user-visible
  contract for what the generated project expects.

### Tests

- `ResolverScenarioTest.planBuildVerificationComesFromTheCatalogProjectFamily`: Maven family
  emits the legacy-identical command from the catalog; the Gradle family emits `gradle build`
  with `build.system = gradle`.
- `CatalogParsersCompatibilityTest`: bundled catalog declares the blocks; a family without a
  block keeps the legacy default.
- `schemas/catalog/compatibility-catalog.schema.json` gains the `buildVerification` block
  (bounded tool token, ≤20 args) so the SpecificationContractTest schema validation stays green.

### Verification (2026-12-22)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 394 tests, 0 failures,
  0 errors, 2 skipped.** Frontend unchanged by this sprint (last green run: vitest 177, build and
  ESLint clean).

## Sprint 68: V3.0 Architecture Review (discovery)

Documentation only — no runtime changes and no tests affected.

- New `specs/V3_DISCOVERY.md`: the V3.0 discovery & architecture review. Inventories every
  Java-coupled seam (project family semantics, hard-coded `mvn -B verify` build plan, closed
  project-kind sets, slot adapters, capability semantics), defines the target adapter model
  (project families as the extension point, catalog-driven build verification, per-ecosystem
  dependency adapters, capability sharing only where semantics match) and lists the invariants
  and sprint slices.
- New **ADR-044** in `specs/DECISIONS.md`: language families and toolchain adapters — project
  family is the extension point, the engine never learns a language, build verification becomes
  catalog-driven with Java behavior proven byte-identical by golden-plan tests.
- `roadmap/ROADMAP.md` V3.0 section now points at the review and ADR.

## 2.2.0 — 2026-12-22

Ecosystem and marketplace release (V2.2, Sprints 62–67): catalog discovery metadata (license,
publisher, deprecation) with metadata filters and `PACKAGE_DEPRECATED` resolution warnings;
publisher profiles and a publisher directory; discovery tags with a `tag` filter; curated
official packages with curated-first ordering; community package reviews with administrator
moderation and rating aggregates on catalog cards; and optional private package registries —
ForgeX servers list and pull each other's enabled shared catalogs through the normal import
pipeline. Completes the V2.2 roadmap. Details in Sprints 62–67 below.

### Release verification (2026-12-22)

- **Backend `./mvnw clean verify`: 391 tests green** (migrations V011 in both dialects);
  frontend vitest 177 tests, build and lint clean.

## Sprint 67: Private Package Registries (V2.2)

### Backend — registries as another ForgeX server

- New `PrivateRegistry` / `PrivateRegistryService` (core): administrator-configured remote ForgeX
  registries stored as `package.registry.<id>` settings (name, https base URL with loopback http
  allowed, account + password). Validation rejects credentials/query/fragment in the URL;
  configuration saves and deletes are audited (`settings.registries` /
  `settings.registries.delete`); the stored password is never returned by the API.
- `RegistryClient` (core, pure JDK HttpClient): logs in on the remote with the configured account
  (session cookie), fetches the listing and archives. Redirects are never followed; the listing
  is capped at 2 MB and archives at the configured package size limit
  (`REGISTRY_UNAVAILABLE` / `PAYLOAD_TOO_LARGE` on failure).
- Serving side `RegistryServingService` + `GET /api/v1/registry/packages` and
  `GET /api/v1/registry/{providers|templates}/{id}/versions/{version}/archive`: this server acts
  as a registry for peers, exposing only ENABLED + SHARED versions with archive checksums behind
  the normal session login.
- `PrivateRegistryImportService` + endpoints `GET /api/v1/settings/registries` (members),
  `PUT/DELETE /api/v1/settings/registries/{id}` (administrators), `GET
  /api/v1/registries/{id}/packages` (proxied listing) and `POST /api/v1/registries/{id}/import`
  (pull one version, optional pinned checksum). Pulls run the standard import pipeline with
  `REGISTRY` provenance (migration V011 for SQLite rebuild + PostgreSQL constraint) and arrive
  DISABLED + UNTRUSTED (members: private submission). Every pull is audited
  (`registry.package.import`).

### Frontend — registry configuration and pull UI

- Settings page: administrator **Private package registries** panel (list, add/replace, confirm-
  then-remove; secrets never displayed).
- Templates and Providers pages: **Pull from a private registry** panel with a registry picker,
  the remote package listing filtered by page type and a confirm-then-pull button carrying the
  pinned checksum.

### Tests

- `PrivateRegistryServiceTest` (core): configuration validation (id/name/url/credentials),
  loopback http allowance, settings round-trip, audit without secrets, delete.
- `RegistryClientTest` (core, JDK HttpServer stub): login + session cookie, listing parse,
  archive fetch, size cap, login failure and HTTP errors surfaced as `REGISTRY_UNAVAILABLE`.
- `PrivateRegistryApiIntegrationTest` (server mode, RANDOM_PORT): the test server acts as its own
  registry over a real loopback connection — admin configures it, member browse/pull through the
  proxy, checksum pin enforced, invalid configs 400, member moderation 403, audit counts.
- Migration assertions bumped to V011 (`ClasspathMigrationSourceTest`, `DatabaseMigratorTest`,
  `SystemApiIntegrationTest`).
- `PackageRegistriesPanel.spec.ts` and `RegistryImportPanel.spec.ts` (configuration, pull with
  pinned checksum, empty state, member visibility).

### Documentation

- ADR-043 in `specs/DECISIONS.md`; registry endpoints in `docs/DATA_MODEL_API.md`.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 391 tests, 0 failures,
  0 errors, 2 skipped** (forge-core 171, repository 29, storage 7, api 22, app 118, cli 19,
  agent 9, contract 12, common 4).
- **Frontend: vitest 177 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 66: Community Package Reviews (V2.2)

### Backend — reviews, moderation and rating aggregates

- New `CommunityReview` / `CommunityReviewService` (core) and `CommunityReviewRepository` port
  with a JDBC implementation over a `package_reviews` table (migration V010 for SQLite and
  PostgreSQL): 1–5 rating, optional comment (≤1000 chars), one review per account per package,
  package must be installed. Local mode reviews as `local-operator`.
- Members create/replace and delete only their own review; administrators remove any review.
  All three actions are audited (`package.review.save` / `package.review.delete` /
  `package.review.moderate`, the last capturing the removed content). Reviews are advisory —
  they never change trust levels or resolver/policy outcomes.
- New endpoints `GET/PUT/DELETE /api/v1/providers|templates/{id}/reviews` plus
  `DELETE /api/v1/packages/reviews/{reviewId}` (administrator only). Catalog summaries now carry
  `reviewCount` and `averageRating` (nulls omitted when unreviewed).

### Frontend — reviews panel and card ratings

- New `PackageReviewsPanel`: review list with stars and comments, aggregate `★ average (n)`
  summary, submit/update/delete own review form, and administrator Remove buttons with
  confirm-then-act moderation.
- Package cards show the rating aggregate and a `Reviews (n)` link; the Templates and Providers
  pages open the panel per package and refresh the catalog after changes.

### Tests

- `CommunityReviewServiceTest` (core): upsert/replace keeping created-at, validation (rating
  bounds, comment length, unknown package, blank actor), own delete, moderation, per-package
  stats.
- `CommunityReviewRepositoryTest` (SQLite migrations): upsert conflict path, newest-first
  listing, delete, grouped stats.
- `CommunityReviewApiIntegrationTest` (server mode): two members review the built-in provider,
  replace/delete own review, summary and catalog aggregates, validation 400/404, member 403 on
  moderation, admin moderation, audit counts for save/moderate.
- `PackageReviewsPanel.spec.ts` and `PackageCard.spec.ts` review rendering, submission,
  own-delete and moderation.

### Documentation

- ADR-042 in `specs/DECISIONS.md`; community review endpoints in `docs/DATA_MODEL_API.md`.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS (real Maven exit code 0), 383 tests, 0 failures,
  0 errors, 2 skipped** (forge-core 164, repository 29, storage 7, api 22, app 117, cli 19,
  agent 9, contract 12, common 4). Includes the palantir-format normalization of the Sprint 65
  files that had failed the spotless check, and the migration/schema-version assertions bumped
  to V010 (`ClasspathMigrationSourceTest`, `DatabaseMigratorTest`, `SystemApiIntegrationTest`).
- **Frontend: vitest 170 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 65: Discovery Tags (V2.2)

### Backend — manifest discovery tags

- Provider and template manifest schemas (both `schemas/manifest/` and the classpath copies in
  forge-core) accept an optional `tags` array: at most 20 unique tokens, each a lowercase kebab
  token (`^[a-z0-9][a-z0-9-]{0,31}$`). Unknown fields stay rejected; manifests without tags are
  unaffected.
- `PackageMetadata` (core) parses manifest `tags`; catalog summaries and version views expose
  `metadata.tags` and the API `PackageMetadataDto` carries `tags`.
- `GET /api/v1/templates` and `GET /api/v1/providers` accept a `tag` filter (exact manifest tag,
  matched case-insensitively), combined with the publisher/license/curated filters and applied
  with them after the SQL filters so totals stay exact. Non-token values are rejected with 400.

### Frontend — tag filter and tag chips

- The Templates and Providers pages add a **tag** filter input; the typed API clients send `tag`.
- Package cards render the package's discovery tags as `#tag` chips.

### Tests

- `PackageMetadataTest` (core): tag extraction from the manifest, empty tag list without tags,
  and the catalog tag filter (case-insensitive, unknown tag matches nothing).
- `CatalogMetadataApiIntegrationTest` (server mode): summary/version `metadata.tags`, `tag`
  filter narrowing (case-insensitive), unknown tag yields nothing, invalid tags 400 for both
  providers and templates.
- `catalog.spec.ts`: tag filter is sent by both pages and tags render on cards;
  `PackageCard.spec.ts`: tag chips render and the row disappears without tags.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: test suites passed (374 tests, 0 failures, 0 errors, 2 skipped)
  but the spotless format check FAILED** — the Sprint 65 edits left format violations in
  `PackageCatalogService`, `PackageMetadata` and `PackageMetadataTest`, so the build did not pass
  clean verification (the `EXIT=0` first read came from the log pipeline, not Maven — build result
  was misread at the time). Palantir-format normalization of those files ships with Sprint 66.
- **Frontend: vitest 163 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 64: Curated Official Packages (V2.2)

### Backend — curated (featured) packages

- New `CuratedPackages` (core): administrator-marked package ids stored as
  `curated.package.provider.<id>` / `curated.package.template.<id>` platform settings (value
  `true`); empty means nothing curated.
- New endpoints `GET/PUT /api/v1/settings/curated-packages` (members read, administrators write;
  audited `settings.curated-packages`; every package id must be installed; empty lists clear
  curation for that type).
- Catalog summaries (template and provider) carry `curated`; curated packages sort first
  (ties keep package-id order for deterministic paging) and `GET /api/v1/templates|providers`
  accept a `curated=true|false` filter alongside the publisher/license filters.

### Frontend — curation UI

- Package cards show a **Curated** badge; the Templates and Providers pages add a curation filter
  select; the Settings page gains an administrator **Curated packages** panel with provider and
  template id lists.

### Tests

- `CuratedPackagesTest` (core): setting parsing, curated flag and curated-first ordering, the
  curated filter.
- `CuratedPackageApiIntegrationTest` (server mode): member read-only and 403 on write, admin
  PUT/GET, invalid/unknown ids 400, catalog `curated` flag and filter for providers and
  templates, audit event, clearing restores plain ordering.
- `CuratedPackagesPanel.spec.ts` and `PackageCard.spec.ts` curation badge.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 368 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 157, repository 26, storage 7, api 22, app 116, cli 19, agent 9, contract 12).
- **Frontend: vitest 160 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 63: Publisher Profiles (V2.2)

### Backend — publisher directory

- New `PublisherProfile` / `PublisherProfileService` (core): administrator-authored publisher
  profiles (display name, description, homepage, contact email) keyed by reverse-DNS publisher id,
  stored as `publisher.profile.<id>` platform settings. Validation: id pattern, display name
  required (≤120), homepage https (loopback http allowed) without credentials/query/fragment,
  contact email format. Saves and deletes are audited (`publisher.profile.save` /
  `publisher.profile.delete`).
- The directory combines three sources into one list: authored profiles, publishers with a
  registered signing key (`PublisherKeyService`), and publishers referenced by installed
  packages' manifest `signing.publisherId`. Each entry reports key registration status and the
  number of provider/template packages the publisher owns.
- New endpoints `GET /api/v1/publishers` and `GET /api/v1/publishers/{publisherId}` (members) plus
  `PUT/DELETE /api/v1/publishers/{publisherId}` (administrators only via the role matrix and the
  controller check).

### Frontend — publishers page

- New `/publishers` page (sidebar "Publishers"): cards show display name, publisher id, key
  status, homepage, contact and package counts; administrators can add/edit profiles and delete
  them with confirmation. Members see the directory without curation controls.

### Tests

- `PublisherProfileServiceTest` (core): directory combining manifest publishers with profiles,
  audit events, delete semantics, validation rejections (id, display name, homepage, email).
- `PublisherProfileApiIntegrationTest` (server mode): member read-only and 403 on write, admin
  PUT/GET/DELETE, 400 on invalid profiles, audit event, 404 after deletion.
- `PublishersView.spec.ts`: directory rendering, create flow, validation errors, delete
  confirmation, member hiding.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 364 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 154, repository 26, storage 7, api 22, app 115, cli 19, agent 9, contract 12).
- **Frontend: vitest 155 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 62: Catalog Discovery Metadata (V2.2)

### Backend — license, publisher and deprecation metadata on catalog surfaces

- New `PackageMetadata` (core) derived from each package manifest: `license`, signing
  `publisherId`, and the `deprecation` block (`status`, `message`, `replacementId`). Provider and
  template summaries and every version view now carry `metadata`.
- Catalog discovery filters: `GET /api/v1/templates` and `GET /api/v1/providers` accept
  `publisher` (exact manifest signing publisher id) and `license` (case-insensitive identifier);
  malformed filter values are rejected (400). Filtering runs after the SQL filters and the
  result is paged in memory so totals stay exact.
- Deprecated packages still resolve, with a `PACKAGE_DEPRECATED` warning that names the declared
  replacement and is part of the plan diagnostics.
- Discovery metadata appears in the catalog responses, version listings and the resolver report.

### Frontend — metadata on cards and discovery filters

- Package cards show publisher · license metadata and a `DEPRECATED → replacement` badge with
  the deprecation message; the Templates and Providers pages add publisher and license filter
  inputs.

### Tests

- `PackageMetadataTest` (core): manifest metadata extraction, empty metadata defaults, catalog
  publisher/license filters.
- `CatalogMetadataApiIntegrationTest` (server mode): summaries and version listings carry
  metadata; license/publisher filters narrow the catalog; malformed publisher 400; resolving a
  deprecated provider yields the `PACKAGE_DEPRECATED` warning with the replacement.
- `PackageCard.spec.ts` metadata rendering; `catalog.spec.ts` filter wiring.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 361 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 152, repository 26, storage 7, api 22, app 114, cli 19, agent 9, contract 12).
- **Frontend: vitest 150 tests green; `vue-tsc` build and ESLint clean.**

## 1.9.0 — 2026-12-21

Enterprise governance release (V2.1, Sprints 52–61): the policy engine extended to catalogued
dependencies and SPDX licenses with a compliance report; approved technology stacks (golden
paths) with wizard pre-fill; configurable audit retention; package signing enforcement with a
publisher key registry; an organization-level compatibility matrix; offline / air-gapped catalog
bundles; private dependency mirrors; custom organization template files; and OIDC single sign-on.
Details in Sprints 52–61 below.

### Release verification (2026-12-21)

- **Backend `./mvnw clean verify`: 357 tests green** (migrations V009 in both dialects);
  frontend vitest 147 tests, build and lint clean.

## Sprint 61: OIDC Single Sign-On (V2.1)

### Backend — OIDC authorization-code login

- New `OidcSettings` / `OidcTokenVerifier` / `OidcService` / `OidcController` /
  `OidcSettingsController` (forge-api, JDK-only crypto — no new dependencies):
  - `GET /api/v1/settings/sso-oidc` and `PUT /api/v1/settings/sso-oidc` (administrators write,
    audited `settings.sso-oidc`): issuer, client id, authorization/token endpoints, JWKS URI,
    username claim, default role, auto-provision, redirect URI. Endpoints must be https (http for
    localhost only); the client secret comes from `forgex.security.oidc-client-secret` and is never
    stored or returned.
  - `GET /api/v1/auth/oidc/status` (public probe for the sign-in page),
    `GET /api/v1/auth/oidc/start` (redirects to the provider with state + nonce),
    `GET /api/v1/auth/oidc/callback` (state/nonce check, code exchange, ID-token verification,
    account mapping, regular session cookie, redirect back to the app; failures redirect to
    `/login?oidcError=…`).
  - ID tokens are verified with RS256/384/512 and ES256/384/512 against the provider's JWKS
    (fetched with a bounded timeout and cached briefly); `none`/HMAC algorithms, bad signatures,
    wrong issuer/audience/nonce and expired tokens are rejected (401).
  - Accounts are mapped by the configured username claim (email / preferred_username / sub
    fallbacks) to a normalized platform username; with auto-provisioning the first sign-in creates
    the account (`UserService.provisionExternal`) with the default role (the very first account
    becomes ADMIN), otherwise unknown identities are rejected. Disabled accounts cannot sign in.
  - The OIDC endpoints are public in `AuthenticationFilter`/`ServerModeGuardFilter`; the callback
    shares the login rate limit.
- New `UserService.provisionExternal` for externally authenticated accounts (random, unusable
  password hash).

### Frontend — sign-in and settings surfaces

- The login page shows a **Sign in with single sign-on (OIDC)** link when the deployment enables
  OIDC (status probe) and surfaces the callback error from `?oidcError=`.
- The Settings page gains an administrator **Single sign-on (OIDC)** panel: enable toggle,
  endpoints, claim, default role, auto-provision and the client-secret status.

### Tests

- `OidcSettingsTest` (forge-api): parsing/validation, https-only (loopback http allowed), setting
  map round-trip.
- `OidcTokenVerifierTest` (forge-api): valid RS256 token, tampered payload, wrong nonce/issuer/
  audience/expiry, audience arrays, `none`/HS256 rejection, unknown kid, unreachable JWKS.
- `OidcSsoApiIntegrationTest` (server mode, loopback identity provider): member 403 on config,
  admin PUT/GET + invalid URL 400, start redirect with state/nonce, callback verifies the token
  and starts a MEMBER session for the auto-provisioned account, repeated logins reuse the account,
  unknown state redirects with an error, disabling closes the start endpoint, audit event.
- `LoginView.spec.ts` (OIDC link shown/hidden, callback error) and `OidcSettingsPanel.spec.ts`.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 357 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 149, repository 26, storage 7, api 22, app 113, cli 19, agent 9, contract 12).
- **Frontend: vitest 147 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 60: Custom Organization Templates (V2.1)

### Backend — organization files injected into every generated project

- New `OrganizationTemplate` (core): administrator-defined files every generated project receives
  (standard `CODEOWNERS`, license notes, org README fragments…), stored as the
  `organization-template` platform setting. Limits: 20 files, each ≤ 32 768 chars, 128 K total;
  paths are safe project-relative paths (generator rules).
- New endpoints `GET /api/v1/settings/organization-template` (members read) and
  `PUT /api/v1/settings/organization-template` (administrators write; audited
  `settings.organization-template`; validation 400; empty list clears).
- The resolver freezes the files into new plans (`organizationFiles: [{path, content}]`) and
  blocks the plan when an organization file collides with a template/provider output
  (`ORG_TEMPLATE_COLLISION`). Existing plans stay immutable.
- The generator renders each organization file through the restricted FreeMarker renderer with
  the regular project model (`${project.artifactId}`, `${project.groupId}`, …) and writes it into
  the generated project; the plan file inventory accounts for the organization files.

### Frontend — organization template editor

- The Settings page gains an administrator **Organization template files** panel: editable
  path/content list, add/remove files, save with backend validation surfacing, file count badge.

### Tests

- `OrganizationTemplateTest` (core): validation/sorting, path safety rules, settings round-trip,
  file-count cap, malformed settings.
- `OrganizationTemplateInjectionTest` (core): files frozen into the plan, rendered with the
  project model (`${project.artifactId}` → demo-service), deterministic output, collision blocks
  the plan, plans without the template unchanged.
- `OrganizationTemplateApiIntegrationTest` (server mode): member read-only, admin PUT/GET, unsafe
  paths 400, a generation carries both rendered files in its ZIP, audit event, clearing restores
  empty.
- `OrganizationTemplatePanel.spec.ts`: rendering, add/save/reload, remove-then-save, backend error
  surfacing, member hiding.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 346 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 149, repository 26, storage 7, api 12, app 112, cli 19, agent 9, contract 12).
- **Frontend: vitest 140 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 59: Private Artifact and Dependency Mirrors (V2.1)

### Backend — organization mirror configuration frozen into plans

- New `DependencyMirrors` (core): private Maven/Gradle repository mirrors declared by
  administrators as `mirror.repository.<id>` platform settings (id `^[a-z0-9][a-z0-9-]{0,31}$`,
  plain http(s) URLs without credentials, query strings or fragments). Up to 10 mirrors, sorted
  by id.
- New endpoints `GET /api/v1/settings/dependency-mirrors` (members read) and
  `PUT /api/v1/settings/dependency-mirrors` (administrators write; full replacement; audited
  `settings.dependency-mirrors`; empty list clears).
- The resolver freezes configured mirrors into the generation plan (`dependencyMirrors`), keeping
  plans immutable and reproducible — existing plans without mirrors are byte-identical to before.
  The plan schema (both copies) gained the optional `dependencyMirrors` property.
- The generator injects the frozen mirrors into generated build files: Maven POMs receive
  `<repositories>` and `<pluginRepositories>` blocks (before `<build>`), Gradle build files gain
  `maven { url = uri("...") }` entries at the top of `repositories { }`; injection is
  deterministic and idempotent.

### Frontend — dependency mirrors editor

- The Settings page gains an administrator **Dependency mirrors** panel: one mirror per line
  (`<id> <url>`), save with backend validation surfacing, active mirror count.

### Tests

- `DependencyMirrorsTest` (core): parsing/sorting, unsafe URL rejection (file/ftp/credentials/
  query/fragment), id validation, count cap.
- `DependencyMirrorInjectionTest` (core): mirrors frozen into the plan, injected into POM and
  Gradle build files in the right positions, byte-identical repeat generation, plans without
  mirrors unchanged.
- `DependencyMirrorApiIntegrationTest` (server mode): member read-only, admin PUT/GET,
  invalid mirrors 400, a generation created with mirrors produces a pom.xml carrying the
  repositories, audit event, clearing restores empty.
- `DependencyMirrorPanel.spec.ts`: rendering, save round-trip, malformed-line rejection, backend
  error surfacing, member hiding.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 337 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 141, repository 26, storage 7, api 12, app 111, cli 19, agent 9, contract 12).
- **Frontend: vitest 135 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 58: Offline / Air-gapped Package Catalog (V2.1)

### Backend — deterministic catalog bundles

- New `OfflineCatalogService` (core): exports every enabled, valid, non-tombstoned provider and
  template version into one deterministic ZIP — `catalog.json` (format `forgex.offline-catalog`,
  format version 1, per-package type/id/version/archive SHA-256/path) plus
  `packages/<type>/<id>/<version>.zip` — and imports such bundles through the regular package
  pipeline. Each archive keeps its own outcome (`OK`/`FAILED`, idempotent flag, signature
  status); a missing or malformed manifest rejects the whole bundle.
- New endpoints: `GET /api/v1/packages/offline-catalog/export` (administrator-only; attachment
  `forgex-offline-catalog.zip` with `X-Bundle-SHA256` and `X-Package-Count` headers) and
  `POST /api/v1/packages/offline-catalog/import` (member submission path — imported archives
  arrive DISABLED + UNTRUSTED, shared catalog).
- Migration V009 (both dialects) adds `OFFLINE_CATALOG` to the `package_source.source_type`
  check (SQLite table rebuild / PostgreSQL constraint swap); provenance records the new source
  type.

### Frontend — offline catalog panel

- Providers and Templates pages gain an administrator **Offline catalog** panel: one-click
  bundle export link, bundle upload, and the per-package result summary with failed entries.

### Tests

- `OfflineCatalogApiIntegrationTest` (server mode): member export 403; deterministic bundle with
  manifest + archives and a byte-identical second export; idempotent re-import; a new package in
  a bundle arrives DISABLED + UNTRUSTED; a tampered archive checksum fails only that package; a
  missing manifest or non-ZIP upload is rejected (400).
- `OfflineCatalogPanel.spec.ts`: export link, import summary and failed listing, error
  surfacing, member hiding.
- Migration assertions updated for V009 in both dialects.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 330 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 135, repository 26, storage 7, api 12, app 110, cli 19, agent 9, contract 12).
- **Frontend: vitest 130 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 57: Organization Compatibility Matrix (V2.1)

### Backend — organization bounds layered on the compatibility catalog

- New `CompatibilityMatrix` (core): organization bounds stored as platform settings —
  `compat.java` (allowed Java versions), `compat.build-systems` (allowed build systems) and
  `compat.dependency.<catalogKey>` (accepted version ranges). Empty dimensions are unrestricted.
- `GET/PUT /api/v1/settings/compatibility-matrix` (members read, administrators write, audited
  `settings.compatibility-matrix`). GET returns the effective matrix: bounds plus every catalog
  artifact with its catalog version, license, organization range and compliance flag. PUT
  validates Java versions, build systems (maven/gradle) and catalog keys/ranges.
- Resolver enforcement: Java and build-system checks against the organization bounds
  (`ORG_JAVA_NOT_ALLOWED`, `ORG_BUILD_SYSTEM_NOT_ALLOWED`) and version ranges on every catalogued
  dependency (`ORG_DEPENDENCY_NOT_ALLOWED`). Catalog pins and the V2.0 artifact overrides still
  decide which version exists; the matrix decides whether it is accepted.

### Frontend — matrix editor

- The Settings page gains an administrator **Organization compatibility matrix** panel: allowed
  Java versions, allowed build systems, dependency ranges, a catalog summary and the artifacts
  outside the organization ranges.

### Tests

- `CompatibilityMatrixTest` (core): setting parsing, Java/build-system bounds, dependency range
  grammar and the malformed-range fallback.
- `CompatibilityMatrixApiIntegrationTest` (server mode): the default matrix is fully compliant;
  members get 403; Java/build/dependency bounds block the fixture resolution with the stable
  codes; a matching matrix resolves; invalid inputs are rejected (400); changes are audited;
  clearing restores unrestricted resolution.
- `CompatibilityMatrixPanel.spec.ts`: rendering with violations, saving bounds/ranges, backend
  validation surfacing, member hiding.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 329 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 135, repository 26, storage 7, api 12, app 109, cli 19, agent 9, contract 12).
- **Frontend: vitest 126 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 56: Package Signing Enforcement (V2.1)

### Backend — publisher key registry and signing policy

- New `PublisherKeyService` (core): administrators register the Base64 X.509 SubjectPublicKeyInfo
  of a publisher's public key (validated as RSA/EC/Ed25519, stored as `publisher.key.<id>`
  settings); registration and removal are audited (`publisher-key.register` /
  `publisher-key.delete`). Endpoints: `GET /api/v1/settings/publisher-keys` and
  `PUT/DELETE /api/v1/settings/publisher-keys/{publisherId}` (writes administrator-only).
- New `SigningPolicy` (core): `signing.required` rejects unsigned imports and
  `signing.allowed-publishers` restricts signed imports to approved publishers.
  `GET/PUT /api/v1/settings/package-signing` (administrators write; audited
  `settings.package-signing`).
- Import pipeline: signature verification resolves publisher keys from the static configuration
  first and then the registry. Required signatures reject unsigned non-builtin imports with
  `SIGNATURE_REQUIRED`; a publisher allowlist rejects other publishers with
  `SIGNATURE_PUBLISHER_NOT_APPROVED`; built-in official packages stay exempt. Every non-GET under
  `/api/v1/settings/**` is administrator-only.
- Import responses report the signature evaluation (`signature: {publisherId, keyId, status,
  keySource}`; omitted for unsigned imports).

### Frontend — signing settings panel

- The Settings page gains an administrator **Package signing** panel: required toggle, allowed
  publishers, publisher key registration and the registry list with confirmed removal. The import
  report shows a `SIGNED · publisher` / `UNSIGNED` badge.

### Tests

- `SigningPolicyTest` and `PublisherKeyServiceTest` (core): setting parsing, allowlist semantics,
  key validation, registry round-trip, audit events.
- `PackageSigningPolicyApiIntegrationTest` (server mode): publisher key registration + list,
  required signatures reject unsigned imports (`SIGNATURE_REQUIRED`), a signed import verifies
  through the registry (`VERIFIED`, `keySource: REGISTRY`), the publisher allowlist rejects
  others (`SIGNATURE_PUBLISHER_NOT_APPROVED`), invalid ids/keys/policies 400, members 403,
  every policy change audited, clearing restores unsigned imports, key removal works.
- `PackageSigningPanel.spec.ts`: policy rendering/saving, key registration, confirmation flow,
  member hiding.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 323 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 130, repository 26, storage 7, api 12, app 108, cli 19, agent 9, contract 12).
- **Frontend: vitest 122 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 55: Audit Retention (V2.1)

### Backend — configurable retention window and purge

- Administrators can keep audit events forever (the default, V1 behavior) or configure a retention
  window of 1–3650 days, stored as the `audit.retention-days` platform setting. New endpoints:
  `GET/PUT /api/v1/settings/audit-retention` (members read, administrators write; audited
  `settings.audit-retention`) and `POST /api/v1/settings/audit-retention/run` (administrator-only
  purge returning `{configured, retentionDays, cutoff, deleted}`).
- `AuditEventRepository.deleteOlderThan(cutoff)` is the single sanctioned deletion path for the
  otherwise append-only audit log (JDBC: `DELETE FROM audit_event WHERE occurred_at < ?`, both
  dialects). A manual purge always writes an `audit.retention.purge` event; the hourly scheduled
  sweeper writes it only when events were actually removed.
- Every non-GET request under `/api/v1/settings/**` is administrator-only (including the purge
  POST) via the role matrix.

### Frontend — retention panel

- The Settings page gains an administrator **Audit retention** panel: retention days (blank =
  keep forever), save and “Run purge now” with the deleted count and cutoff; hidden from members.

### Tests

- `AuditRetentionServiceTest` (core): default keep-forever, configuration round-trip, range
  validation, cutoff-based purge + audit event, silent scheduled purge, malformed setting.
- `AuditRetentionApiIntegrationTest` (server mode): member restrictions, admin PUT/GET, invalid
  windows 400, a seeded old event is purged (`deleted: 1`) and disappears from the audit list,
  config changes and purge runs are audited, clearing restores keep-forever.
- `AuditRetentionPanel.spec.ts`: load, save/clear, client-side validation, purge message, member
  hiding.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 315 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 123, repository 26, storage 7, api 12, app 107, cli 19, agent 9, contract 12).
- **Frontend: vitest 116 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 54: Approved Technology Stacks (Golden Paths, V2.1)

### Backend — golden path registry

- New `GoldenPath` / `GoldenPathService` (core): administrators curate named golden paths
  (template + version range, build system, capability→provider selections with ranges and
  configuration, default parameters), stored as `golden-path.<id>` platform settings.
- Writes validate against the installed catalog: known template package, capability present in
  the capability catalog, installed provider that actually declares the capability, valid version
  ranges, unique capability ids. Saves/deletes are audited (`golden-path.save` /
  `golden-path.delete`).
- New endpoints `GET /api/v1/stacks` and `GET /api/v1/stacks/{id}` (members) plus
  `PUT /api/v1/stacks/{id}` and `DELETE /api/v1/stacks/{id}` (administrators only via the role
  matrix + controller check).

### Frontend — golden paths page and wizard pre-fill

- New `/stacks` page (sidebar “Golden Paths”): lists curated stacks with template/provider
  details, lets administrators create, edit and delete them (capabilities and parameters as
  JSON) and lets any member open the wizard pre-filled via “Use in wizard”
  (`/create?stack=<id>`).
- The project wizard applies `?stack=<id>` on mount — template, build system, capability
  providers and parameters; the resolver remains authoritative.

### Tests

- `GoldenPathServiceTest` (core): round-trip through platform settings, validation rejections
  (unknown template/provider/capability, provider not implementing the capability, invalid range,
  invalid id), delete + audit, malformed stored documents skipped.
- `GoldenPathApiIntegrationTest` (server mode): members read stacks but cannot write/delete;
  admin save + delete; 400 validation; audit event; 404 after deletion.
- `StacksView.spec.ts`; `ProjectWizardView.spec.ts` covers applying a stack from the query string.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 308 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 117, repository 26, storage 7, api 12, app 106, cli 19, agent 9, contract 12).
- **Frontend: vitest 111 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 53: Policy Compliance Report (V2.1)

### Backend — report endpoint

- New `PolicyReportService` (core): evaluates the organization policy with the exact
  `PackagePolicy` checks the resolver applies, over every enabled template/provider version and
  every artifact pinned in the active compatibility catalog. Returns per-kind summaries
  (total / approved / blocked), every evaluated item and the violations with stable diagnostic
  codes (`TEMPLATE_NOT_APPROVED`, `PROVIDER_NOT_APPROVED`, `DEPENDENCY_NOT_APPROVED`,
  `LICENSE_NOT_APPROVED`).
- New `GET /api/v1/settings/package-policy/report`, readable by members like the policy itself.

### Frontend — report in the policy editor

- The Settings policy editor loads the compliance report with the policy and refreshes it after
  every save: per-kind approval badges plus the violation list (kind, id@version, license, code,
  reason).

### Tests

- `PolicyReportApiIntegrationTest` (server mode): an empty policy reports zero violations;
  package and dependency allowlists produce matching summaries and violations; a license-only
  policy flags pins under other licenses with `LICENSE_NOT_APPROVED`; members can read the
  report; clearing the policy restores a clean report.
- `PackagePolicyPanel.spec.ts` covers the report rendering and refresh after save.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 303 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 113, repository 26, storage 7, api 12, app 105, cli 19, agent 9, contract 12).
- **Frontend: vitest 105 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 52: Policy Engine — Dependencies and Licenses (V2.1)

### Backend — dependency and license policy dimensions

- The organization package policy now also covers **catalogued dependencies** and **licenses**:
  `policy.approved.dependency.<catalogKey>` (version range) and `policy.allowed-license.<id>`
  platform settings, alongside the existing provider/template allowlists.
- `GET/PUT /api/v1/settings/package-policy` carry `dependencies` and `allowedLicenses`; dependency
  keys must exist in the active compatibility catalog, license ids are validated, de-duplicated
  case-insensitively and stored sorted. Writes stay administrator-only and audited.
- The resolver enforces the new dimensions: an unlisted dependency or a version outside its
  approved range blocks with `DEPENDENCY_NOT_APPROVED`; a dependency without a catalog key blocks
  whenever a dependency allowlist exists; dependency-pin licenses and the selected template's /
  providers' manifest licenses outside the allowed set block with `LICENSE_NOT_APPROVED`.

### Frontend — policy editor extension

- The Settings policy editor gains **Dependencies (catalog keys)** and **Allowed licenses** lists
  (SPDX ids, one per line) and surfaces backend validation errors inline.

### Tests

- `PackagePolicyTest` extended: catalog-key dependency allowlists, uncataloged dependencies,
  license case-insensitivity, missing license metadata and the combined dependency+license check.
- `PackagePolicyApiIntegrationTest` extended: a dependency allowlist blocks the plan with
  `DEPENDENCY_NOT_APPROVED`, a GPL-only license policy blocks with `LICENSE_NOT_APPROVED`, an
  Apache-2.0 allowlist resolves cleanly, and unknown dependency keys / invalid ranges / invalid
  license ids are rejected (400).
- `PackagePolicyPanel.spec.ts` covers the two new lists and validation-error surfacing.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 302 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 113, repository 26, storage 7, api 12, app 104, cli 19, agent 9, contract 12).
- **Frontend: vitest 104 tests green; `vue-tsc` build and ESLint clean.**

## 1.8.0 — 2026-12-21

Organization catalog governance release (Sprints 50–51): private package catalogs (member
submissions stay private until an administrator approves them into the shared team catalog, with
an owner withdrawal path) and organization approved-package policies (per-type allowlists with
version ranges enforced by the resolver, editable from the Settings page). Details in Sprints 50–51
below.

### Release verification (2026-12-21)

- **Backend `./mvnw clean verify`: 299 tests green** (migrations V007–V008 in both dialects);
  frontend vitest 102 tests, build and lint clean.

## Sprint 51: Approved Package Policies (V2.0)

### Backend — organization allowlists enforced by the resolver

- New `PackagePolicy` (core): per-type allowlists of package ids with version ranges, stored as
  `policy.approved.provider.<id>` / `policy.approved.template.<id>` platform settings. An empty
  allowlist leaves that package type unrestricted; the policy is active when any entry exists.
- `GET /api/v1/settings/package-policy` (readable by members) and
  `PUT /api/v1/settings/package-policy` (administrator-only, audited
  `settings.package-policy`). Writes replace the full document; every package id must be installed
  and every range must parse (`*`, exact, wildcard, `^`, `~`, comparator sets).
- The resolver enforces the policy after version selection: an unlisted package or an out-of-range
  version blocks the plan with `TEMPLATE_NOT_APPROVED` / `PROVIDER_NOT_APPROVED` and a
  remediation. Existing plan snapshots remain immutable.
- Settings writes are now administrator-only for every `/api/v1/settings/**` PUT (previously only
  the exact `/api/v1/settings` path), closing the authorization gap for sub-resource writes.

### Frontend — policy editor

- The Settings page gains an administrator **Approved package policy** editor: one entry per line
  (`<package-id> <version-range>`, a bare id means `*`) for providers and templates, with the
  active/no-policy state, inline validation errors and a saved confirmation.

### Tests

- `PackagePolicyTest` (core): setting parsing, per-type empty allowlists, unlisted packages,
  range coverage and the malformed-range fallback.
- `PackagePolicyApiIntegrationTest` (server mode): allowlisted resolution stays valid, provider
  range violations and unlisted templates block with the stable diagnostics, unknown packages /
  blank / malformed ranges are rejected (400), members get 403 on write, every change is audited,
  and clearing the policy restores resolution.
- `PackagePolicyPanel.spec.ts`: rendering, saving both lists, bare-id defaulting and member hiding.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 299 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 110, repository 26, storage 7, api 12, app 104, cli 19, agent 9, contract 12).
- **Frontend: vitest 102 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 50: Private Package Catalogs (V2.0)

### Backend — shared catalog vs. private submissions

- Migration V008 (both dialects) adds `visibility` (`SHARED` default / `PRIVATE`) to
  `template_package` and `provider_package`; existing rows stay in the shared catalog.
- Server-mode **member imports** (ZIP and Git) now arrive `PRIVATE` + `DISABLED` + `UNTRUSTED`,
  owned by the submitting account; administrator and local-mode imports stay `SHARED`.
- Catalog reads are viewer-scoped: version listings hide other members' private versions, members
  see their own, administrators see everything. The resolver only resolves `SHARED` versions as
  defense in depth.
- New `GET /api/v1/packages/submissions` (members list their own private versions; administrators
  list every private version awaiting review) and `POST /api/v1/packages/submissions/withdraw`
  (the owner withdraws a pending private submission — logical tombstone, audited
  `package.submission.withdraw`; non-owners get 404).
- Enabling/rolling back a private version publishes it (`visibility → SHARED`), so review approve
  publishes into the shared catalog; the review queue now reports visibility alongside the
  submitter.
- Fixed: the login response now returns the account role, so a member session is recognized as
  MEMBER immediately instead of defaulting to ADMIN until the next session probe.

### Frontend — submissions and review surfaces

- Providers and Templates pages gain a **My submissions** panel (the member's private catalog with
  review state and a confirmed Withdraw) and an administrator-only **Review queue** (Approve
  publishes to the team, Reject tombstones).
- Version lists and import reports show the SHARED/PRIVATE badge.

### Tests

- `PrivateCatalogApiIntegrationTest` (server mode): member imports stay private, other members
  cannot see or withdraw them, administrators see the review queue with submitter/visibility, the
  owner withdraws a pending version (logical tombstone), approval publishes it to everyone, and
  published versions can no longer be withdrawn.
- New component specs for the submissions and review panels; auth store spec covers the
  login-time role.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 291 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 103, repository 26, storage 7, api 12, app 103, cli 19, agent 9, contract 12).
- **Frontend: vitest 98 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 49: Team Generation History (V2.0)

### Backend — jobs record the requesting account

- Migration V007 (both dialects) adds `generation_job.requested_by` with an index; jobs created
  before this sprint keep NULL (surfaced as "—").
- `GenerationJobRecord` carries `requestedBy`; job creation and regeneration store the acting
  account (the authenticated user in server mode, `local-operator` locally) — the same actor that
  audit events already record.
- `GET /api/v1/generations` gains an exact `actor` filter (blank is ignored); the job DTO and the
  create/detail responses expose `requestedBy`, so the team-wide history shows who requested each
  job.

### Frontend — team history

- The history page adds a Requested by column, a matching detail entry and a member filter input
  (sent as `actor` alongside the existing status and free-text filters).

### Tests

- `TeamGenerationHistoryApiIntegrationTest` (server mode): a member and the administrator generate
  projects; both jobs carry the correct requester in the team-wide list, `actor` narrows the
  history to a single member, unknown accounts match nothing and blank filters are ignored.
- `GenerationWorkflowTest` asserts local mode labels jobs `local-operator`; the migration source
  test covers V007.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 290 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 103, repository 26, storage 7, api 12, app 102, cli 19, agent 9, contract 12).
- **Frontend: vitest 91 tests green; `vue-tsc` build and ESLint clean.**

## Sprint 48: Package Publishing Review (V2.0)

### Backend — members submit, administrators review

- Members may now **submit** packages through the regular import endpoints (provider/template ZIP
  upload and the Git import); the role filter allows only those three POST paths while every
  lifecycle action (enable/rollback/disable/delete) stays administrator-only. Submitted versions
  arrive VALID + DISABLED + UNTRUSTED, as before.
- `PackageReviewService` (core): the pending list collects every VALID + DISABLED + UNTRUSTED,
  non-tombstoned version across providers and templates, newest first, carrying the submitter.
  `approve` enables the version (disabling any other active version) and `reject` tombstones it
  (retained for history, ADR-018); both audit `package.review.approve` / `package.review.reject`,
  and approving a version that is not pending is a 409.
- New endpoints `GET /api/v1/packages/review/pending`, `POST /api/v1/packages/review/approve`
  and `POST /api/v1/packages/review/reject` (administrator-only).
- Fixed: the import controller recorded `local-operator` as `installed_by` even in server mode; it
  now records the authenticated account (local mode keeps the legacy label).

### Tests

- `PackageReviewApiIntegrationTest` (server mode): a member submits a package (arrives DISABLED +
  UNTRUSTED), the pending list is admin-only and shows the submitter, members get 403 on
  approve/reject/enable, the admin approves (2xx, version ENABLED, trust USER_APPROVED, drops out
  of pending), a second submission is rejected and disappears from pending and the version list,
  and approving a non-pending version conflicts.

### Verification (2026-12-21)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 289 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 103, repository 26, storage 7, api 12, app 101, cli 19, agent 9, contract 12).

## 1.7.0 — 2026-12-21

Team collaboration release (Sprints 46–47): shared project profiles (visible to and cloneable by
the team, owner-only editing) and organization-level compatibility baseline overrides
(administrators pin catalogued artifacts to exact alternate versions, applied by the resolver).
Details in Sprints 46–47 below.

### Release verification (2026-12-21)

- **Backend `./mvnw clean verify`: 288 tests green** (migrations V006 in both dialects); frontend
  vitest 90 tests, build and lint clean.

## Sprint 47: Organization Compatibility Baseline Overrides (V2.0)

### Backend — settings-level artifact version pins applied by the resolver

- The `platform_setting` table (present since V001, unused until now) gained a repository port with
  a JDBC implementation (`put`/`delete`/`findAll`, both dialects). Overrides live under
  `catalog.artifact.<key>.version`.
- `CompatibilityCatalogOverrides` applies the overrides on top of the active compatibility catalog
  inside the resolver's catalog load: **only catalogued artifact keys can be overridden** (unknown
  keys are ignored), and an override is only applied when it differs from the catalog's own pin.
- New API: `GET /api/v1/settings/catalog-overrides` (list) and `PUT` (replace the full override
  map; administrator only via the role matrix + controller check, audited). Unknown keys and
  non-exact versions are rejected (400); an empty map clears all overrides. Members get 403.
- The resolver reads the overrides on every resolution, so a change applies immediately to new
  plans (existing plan snapshots and generation history stay immutable).

### Tests

- `CompatibilityCatalogOverridesTest` (core): setting-key parsing, catalogued-key-only
  application, identity when no override changes anything.
- `CatalogOverrideApiIntegrationTest` (server mode): admin sets an override → the resolve endpoint
  returns plan dependencies carrying the overridden version; unknown key / non-exact version
  400; member 403; clearing restores the catalog pin.

### Verification (2026-12-19)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 288 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 103, repository 26, storage 7, api 12, app 100, cli 19, agent 9, contract 12).

## Sprint 46: Shared Project Profiles (V2.0)

### Backend — shareable profiles with owner-only editing and cloning

- Migration V006 adds `project_profile.shared` (SQLite integer / PostgreSQL boolean, default
  false). Members now list their own profiles **plus every shared profile**; administrators keep
  seeing everything.
- Visibility vs ownership are separate: a shared profile is readable by any member, but updating,
  deleting, exporting or changing its sharing state remains owner-only (administrators can do all).
- New endpoints: `POST /projects/{id}/share` (`{"shared": true|false}`) to toggle team visibility,
  and `POST /projects/{id}/clone` to copy any visible profile into a fresh draft owned by the
  caller — the name defaults to `<name> (copy)` with an automatic numeric suffix on collision.

### Frontend — draft sharing controls

- Each draft in the wizard's Drafts list gains a **Share/Unshare** toggle and a **Clone** button;
  shared drafts carry a `shared` tag. Messages surface the result or the backend error inline.

### Tests

- `UserManagementApiIntegrationTest.sharedProfilesAreVisibleToMembersButOnlyTheOwnerCanEditOrDelete`:
  a shared admin profile appears in the member's list and is readable, the member cannot delete it
  (404), cloning produces a private `<name> (copy)` draft the member owns, and cleanup passes.
- Migration assertions updated for V006 in both dialects.

### Verification (2026-12-19)

- **Backend `./mvnw clean verify`: BUILD SUCCESS** (totals recorded below after the final run).
- **Frontend: vitest 90 tests, build and lint clean.**

## 1.6.0 — 2026-12-19

Audit visibility release (Sprints 44–45): administrators can now inspect and export the
append-only audit trail — a paged/filtered read API with an `/audit` page, plus CSV/JSON export
with RFC 4180 escaping and spreadsheet-formula neutralization. Details in Sprints 44–45 below.

### Release verification (2026-12-19)

- **Backend `./mvnw clean verify`: 283 tests green**; **frontend vitest 90 tests, build and lint
  clean.**

## Sprint 45: Audit Export (CSV and JSON)

### Backend — filtered audit export endpoint

- `GET /api/v1/audit/export?format=csv|json&q=…&eventType=…&actor=…` (administrator-only): streams
  the filtered audit events newest first as an RFC 4180 CSV attachment (`forgex-audit.csv`) or a
  JSON array (`forgex-audit.json`), capped at 10 000 events per export. CSV fields are quoted and
  spreadsheet-formula characters (`= + - @` and leading whitespace) are neutralized with a leading
  quote so exported details cannot execute as formulas.

### Frontend — export links

- The `/audit` page gains **Export CSV** and **Export JSON** links carrying the active search and
  event-type filters (plain browser downloads; the backend enforces administrator access).

### Tests

- `AuditCsvTest`: header/row rendering, RFC 4180 quoting and formula neutralization.
- `AuditLogApiIntegrationTest`: CSV attachment + filename, JSON array content, invalid format 400,
  member 403.
- `AuditView.spec.ts`: export links carry the active filters.
- Frontend: vitest 90 tests passed (20 files), build and lint clean.

### Verification (2026-12-19)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 283 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 100, repository 26, storage 7, api 12, app 98, cli 19, agent 9, contract 12).

## Sprint 44: Audit Log API and UI (V2.0)

### Backend — administrator-only audit log read API

- `GET /api/v1/audit` (administrator-only, enforced by the role filter): paged audit events newest
  first with a free-text `q` (case-insensitive over event type, actor, subject and trace id) plus
  exact `eventType` and `actor` filters. Implemented in SQL on both dialects via
  `AuditEventRepository.list`; the append-only write path is unchanged.

### Frontend — `/audit` page

- Administrator-only page with search and exact-filter inputs, paging, event/actor/subject/trace
  columns and role gating (members see an explicit notice and no request is made); sidebar gains an
  **Audit Log** entry for administrators.

### Tests

- `AuditLogApiIntegrationTest`: events produced by a failed login and an account creation are
  listed, filtered by exact event type and by free-text, and members receive 403.
- `AuditView.spec.ts`: list rendering, search argument assertions (query + exact event type),
  error surfacing and non-administrator gating.
- Frontend: vitest 89 tests passed (20 files), build and lint clean.

### Verification (2026-12-19)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 281 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 100, repository 26, storage 7, api 10, app 98, cli 19, agent 9, contract 12).

## 1.5.0 — 2026-12-19

Team accounts and roles release (Sprints 41–43) — the V2.0 team foundation. Users now live in the
database (`app_user`, `organization`), the legacy admin configuration only bootstraps the first
administrator, two roles are enforced across the API surface (ADMIN manages the catalog, accounts
and settings; MEMBER generates with owned profiles), and administrators manage accounts from the
UI. Details in Sprints 41–43 below.

### Release verification (2026-12-19)

- **Backend `./mvnw clean verify`: 280 tests green** (migrations V004/V005 in both dialects);
  **frontend vitest 86 tests, build and lint clean.**
- Role enforcement, profile ownership and the last-administrator guard are covered end to end in
  `UserManagementApiIntegrationTest`; the server-mode login smoke from 1.4.0 still holds.

## Sprint 43: User Management UI and Role-Aware Navigation

### Frontend — account administration page

- New `/users` page (administrators only): lists accounts with role and status, creates accounts
  (username, optional display name, password, role), toggles roles and active/disabled status and
  resets passwords, surfacing backend errors such as the last-administrator guard inline.
- The auth store tracks the session role (`isAdmin` = local mode or ADMIN session); the sidebar
  shows the Users entry and the session role only for administrators, and the users page hides the
  whole management surface with an explicit notice for members. The backend remains authoritative
  for every authorization decision.

### Tests

- `UsersView.spec.ts`: list rendering, account creation with the exact request and refresh, role
  and status toggles, last-administrator failure surfaced, non-administrator view hidden without
  any API call. Auth store spec asserts the role from the session response.
- Frontend: vitest 86 tests passed (19 files), `vue-tsc --noEmit` + `vite build` clean, ESLint
  clean. (No backend changes in this sprint.)

## Sprint 42: Role Enforcement and Profile Ownership (V2.0)

### Backend — administrator/member authorization matrix (ADR-026)

- New `AuthorizationFilter` (server mode, after authentication): the administrator surface —
  everything under `/api/v1/packages/`, `/api/v1/users` and `PUT /api/v1/settings` — answers 403
  for members; reading the catalog, settings and generation remains open to members. Bearer API
  tokens act as administrators.
- Profiles are owned: migration V005 adds `project_profile.owner_id`; creating a profile records
  the authenticated account, members list only their own, and reading, updating, deleting or
  exporting someone else's profile is a 404 for them (administrators see everything). Local mode
  keeps unowned drafts.
- Generation jobs record the real actor: the authenticated username becomes the job's audit actor
  in server mode (local mode keeps `local-operator` across create, regenerate and directory write).

### Tests

- `UserManagementApiIntegrationTest.memberRoleIsEnforcedAcrossTheAdministratorSurfaceAndProfileOwnership`:
  members get 403 on package import/enable and settings writes, keep read access to catalog and
  settings, see only their own profiles (admin sees both) and cannot fetch another user's profile
  (404).
- Migration assertions updated for V005 in both dialects.

### Verification (2026-12-19)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 280 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 100, repository 26, storage 7, api 10, app 97, cli 19, agent 9, contract 12).

## Sprint 41: Account Database and Authentication Migration (V2.0)

### Backend — database-backed accounts (ADR-026)

- Migration V004 (SQLite + PostgreSQL): a single-row `organization` table and `app_user` (ULID,
  org, unique username, PBKDF2 hash, display name, `ADMIN`/`MEMBER` role, `ACTIVE`/`DISABLED`
  status). The database is authoritative for authentication from now on.
- The legacy `forgex.security.admin-*` configuration became a **bootstrap** input: on server start
  with an empty user table it creates the first ADMIN (logged once); afterwards it is ignored. A
  server with neither accounts nor credentials still fails closed with `SERVER_MODE_NOT_READY`
  (decided at startup via `ServerAuthState`, keeping the guard semantics intact).
- `UserService`: account creation with a 10-character password policy and username rules, updates
  that refuse to remove the last active administrator, password resets, and idempotent bootstrap.
  Sessions snapshot the user identity/role; role or status changes and password resets invalidate
  the affected user's sessions immediately (`SessionStore.invalidateByUser`).
- `POST/GET /api/v1/users`, `PUT /api/v1/users/{id}` and `POST /api/v1/users/{id}/password`
  (administrator-only, enforced from the authenticated role; every change audited). Bearer API
  tokens act as administrators (backend integrations).
- `GET /api/v1/auth/session` now reports the account's username and role.

### Tests

- `UserServiceTest` (core): hashed creation, validation/unique usernames, last-administrator
  protection, password reset, bootstrap-once behavior.
- `UserManagementApiIntegrationTest` (server mode with bootstrap credentials): admin creates a
  member, the member signs in but is denied administration (403), disabling the member ends their
  session and blocks login with the disabled message, and demoting the last admin conflicts.
- Existing `ServerAuthenticationIntegrationTest` and `ServerModeGuardIntegrationTest` pass
  unchanged against the database-backed flow.

### Verification (2026-12-19)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 279 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 100, repository 26, storage 7, api 10, app 96, cli 19, agent 9, contract 12;
  migration tests now cover V004).
- Note: the PostgreSQL migration ships with the same dialect coverage as V001–V003; a live
  PostgreSQL run still requires a Docker host (Testcontainers suite skipped locally, as before).

## 1.4.0 — 2026-12-19

Server-mode authentication release (Sprints 39–40): the platform can now run as an authenticated
single-administrator server (ADR-017) — PBKDF2 credentials, session login with CSRF double-submit,
bearer API tokens and login rate limiting on the backend, plus a sign-in page and full session
handling in the UI. Unconfigured servers keep failing closed with `SERVER_MODE_NOT_READY`. This is
the foundation for the V2.0 team platform. Details in Sprints 39–40 below.

### Release verification (2026-12-19)

- **Backend `./mvnw clean verify`: 272 tests green**; frontend vitest 81 tests, build and lint
  clean.
- **Server-mode process smoke**: real jar with configured credentials — health public, unauth 401,
  login issuing cookie + CSRF, CSRF-missing writes 403, CSRF-valid writes passing the filter,
  logout then 401.

## Sprint 40: Sign-in UI and Session Handling

### Frontend — server-mode login and credential plumbing

- New `/login` page and an auth store: on load the app checks liveness health for the runtime mode —
  local mode needs no login; server mode probes the session and either proceeds, asks for sign-in,
  or explains that the server has **no credentials configured** (`SERVER_MODE_NOT_READY`, where a
  login cannot succeed either). Login follows the `?redirect=` target; failures (wrong credentials,
  unconfigured server) surface inline.
- `apiRequest` now attaches the stored CSRF token (`X-CSRF-Token`) to state-changing requests and,
  on any 401, clears the token and broadcasts an event that the router turns into a redirect to
  `/login` (preserving the current path). The layout sidebar shows the signed-in administrator with
  a **Sign out** action (logout is CSRF-protected).

### Tests

- `auth.spec.ts`: local/server branches, existing-session acceptance, login-required, unconfigured
  server, login/logout with CSRF storage, single check per page load.
- `LoginView.spec.ts`: redirect after sign-in, inline credential failure, unconfigured-server hint.
- `http.spec.ts`: CSRF header only on state-changing requests; 401 clears the token and fires the
  event.
- **Process smoke (2026-12-19)**: real server-mode jar with configured credentials — health public,
  unauth settings 401, login issuing cookie + CSRF, session GET 200, CSRF-missing write 403,
  CSRF-valid write reaching validation, logout then 401.

### Verification (2026-12-19)

- **Frontend: vitest 81 tests passed (18 files), `vue-tsc --noEmit` + `vite build` clean, ESLint
  clean.** (No backend changes in this sprint.)

## Sprint 39: Server-Mode Authentication (V2.0 foundation)

### Backend — single-administrator authentication (ADR-017)

- Server mode no longer has to run blind: configuring `forgex.security.admin-password-hash`
  (and/or `api-token-hash`) turns on authentication while an unconfigured server keeps failing
  closed with `SERVER_MODE_NOT_READY` (the existing guard is untouched for that case). Hashes are
  PBKDF2-HMAC-SHA256 (600 000 iterations, per-hash salt) — `forge-cli hash-password <secret>`
  generates them; nothing new is added to the dependency list.
- UI sessions: `POST /api/v1/auth/login` verifies the administrator (constant-time username and
  password checks, failed logins audited) and issues an in-memory session (12 h TTL) via a
  `FORGEX_SESSION` HttpOnly + SameSite=Strict cookie; state-changing requests must echo the
  session's CSRF token in `X-CSRF-Token` (double-submit). `GET /api/v1/auth/session` describes the
  session; `POST /api/v1/auth/logout` ends it (also CSRF-protected) and audits.
- API clients use a static bearer token (`forgex.security.api-token-hash`); login attempts are
  rate-limited per client (default 10/min) on top of the existing import/generation limits.
- `forge-cli hash-password` prints the PBKDF2 hash for credentials and API tokens.

### Tests

- `PasswordHashesTest`: round-trip, unique salts, malformed/missing hash rejection.
- `ServerAuthenticationIntegrationTest` (server mode): 401 without credentials, login success and
  failure with cookie + CSRF issuance, CSRF-missing state changes rejected with 403, bearer token
  authorization, logout invalidating the session; `ServerModeGuardIntegrationTest` still proves the
  unconfigured fail-closed path.
- `ForgeXCliTest.hashPasswordPrintsAVerifiablePbkdf2Hash`.

### Verification (2026-12-19)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 272 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 95, repository 26, storage 7, api 10, app 94, cli 19, agent 9, contract 12).

## 1.3.0 — 2026-12-19

V1.3 release (Sprints 34–38): safe writing of generated projects into local directories. The
platform's local mode gained preflighted, reversible writes into user-selected directories; a
standalone **local agent** now serves the same operations over authenticated loopback communication
for any deployment; the write UI drives both channels with explicit conflict decisions and
automatic backups; and the CLI can write artifacts through the agent. Both V1.3 exit criteria hold:
the agent cannot write outside its approved workspaces, and every overwrite is previewed and
reversible. Per-sprint details follow below.

### Release verification (2026-12-19)

- **Backend `./mvnw clean verify`: 264 tests green** across ten modules (agent included; 92 core, 26 repository, 7 storage, 10 api, 90 app, 18 cli, 9 agent, 12 contract).
- **Frontend: vitest 70 tests, build and lint clean.**
- **Process smoke**: packaged agent — 401 without a token, workspace-scoped preflight/write
  (six files), 403 outside; the CLI write round-trip and conflict-decision refusal were driven
  end-to-end against a live agent in tests.

## Sprint 38: CLI-to-Agent Write

### forge-cli — `write` command

- `forge-cli write --agent <url> --token <token> --zip <artifact.zip> --dir <absolute-dir>
  [--decisions <path>=overwrite|skip]... [--preview] [--json]` writes a downloaded artifact
  through a running local agent. Preflight runs first: conflicts without decisions exit 1 and
  print the exact `--decisions` invocations needed; `--preview` reports and writes nothing. The
  agent remains authoritative for its workspace boundary, decisions and backups.
- Tests drive the command end-to-end against a real agent served by `AgentMain.createServer`
  (now public): new-file write, conflict refusal + decision-driven overwrite with backup, and the
  outside-workspace 403 mapping.

### Verification (2026-12-19)

- **Backend `./mvnw clean verify`: BUILD SUCCESS** (totals in the 1.3.0 block).

## Sprint 37: Agent Mode in the UI and IDE Launch

### Frontend — drive the local agent from the write panel

- The generation-history write panel gains a **Local API / Local Agent** channel switch. In agent
  mode the user enters the agent URL and bearer token, **Connect** verifies them and shows the
  approved workspaces; preflight downloads the artifact in the browser, Base64-encodes it and
  hands it to the agent (`POST /v1/write/preview`), conflicts keep the same explicit
  overwrite/skip decisions and the write goes through `POST /v1/write`. URL/token persist in
  session storage only. A typed client (`@/api/agent`) talks to the agent directly — no platform
  envelope, no client-side safety rules.

### Agent — open the project in the configured IDE

- `POST /v1/open` opens a path after the **workspace check** in the agent's configured IDE
  (`--open-cmd "<command>"`, default: the system file manager). The command is fixed at agent
  startup — never taken from the request — and the launch goes through an injected launcher so the
  boundary logic is testable. The write panel exposes **Open in IDE** after a successful agent
  write.

### Tests

- `AgentCoreTest.openOnlyApprovedPathsThroughTheConfiguredCommand`: the IDE command is built and
  handed to the launcher only for approved paths; outside paths fail with `FORBIDDEN` and nothing
  launches.
- `GenerationHistoryView.spec.ts`: full agent flow — connect with workspaces, Base64 artifact
  hand-off, preflight, write, and Open in IDE (exact arguments asserted at every step).
- Frontend: vitest 70 tests passed; build and lint clean.

### Verification (2026-12-19)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 261 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 92, repository 26, storage 7, api 10, app 90, cli 15, agent 9, contract 12).
- **Frontend: vitest 70 tests passed (16 files), `vue-tsc --noEmit` + `vite build` clean, ESLint
  clean.**

## Sprint 36: Local Agent Process

### Backend — loopback agent with authenticated writes

- New `forge-agent` module: a standalone local process (JDK `HttpServer`, no framework) bound to
  **127.0.0.1 only** that writes generated projects into user-approved workspaces (V1.3). The
  bearer token is required for every request (random by default and printed on startup, or
  `--token`/`FORGEX_AGENT_TOKEN`); approval is explicit via `--allow <directory>` and the agent
  **fails closed** — no workspaces means every write is rejected.
- Endpoints: `GET /v1/info` (version, approved workspaces), `POST /v1/write/preview`, `POST
  /v1/write` — the browser supplies the artifact ZIP (Base64) and receives the same
  NEW/UNCHANGED/CONFLICT preflight plus explicit overwrite/skip decisions and automatic
  `.forgex-backup/` backups as the platform's local mode. CORS is answered for browser use; request
  bodies are capped at 32 MB.
- The V1.3 write safety rules were extracted into a transport-free core `ArchiveWriter` shared by
  `DirectoryWriteService` (platform local mode) and the agent, so both surfaces enforce identical
  boundary, preflight, decision and backup semantics; workspace membership is checked on the real
  (symlink-resolved) path.

### Tests

- `AgentCoreTest` (4): constant-time token check, fail-closed without workspaces, writes allowed
  only inside an approved workspace, the conflict-decision contract with backups.
- `AgentHttpTest` (4): live loopback server — 401 without/with a wrong token, info with
  workspaces, preflight/write round-trip inside the workspace with 403 outside, CORS preflight.
- **Process smoke (2026-12-19)**: packaged agent started with `--allow`; `info` returned the
  workspace, an unauthenticated request got 401, a Base64 ZIP preflighted all-NEW, wrote six files
  into the approved folder, and a preview outside the workspace got 403.

### Verification (2026-12-19)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 260 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 92, repository 26, storage 7, api 10, app 90, cli 15, agent 8, contract 12; the
  reactor now includes the local agent).

## Sprint 35: Local Write UI Flow

### Frontend — write a completed generation into a local directory

- The generation history detail panel gains a **Write to local directory** section (COMPLETED jobs):
  enter an existing absolute directory, **Preflight** shows the file counts (new/unchanged/conflicts
  from the V1.3 preflight API), every conflicting file requires an explicit
  `overwrite (backup first)`/`skip` decision before **Write project** becomes enabled, and the
  outcome reports written/unchanged/skipped/backed-up counts. Errors (server mode rejection,
  invalid directory, undecided conflicts) surface inline.
- Typed API functions `previewDirectoryWrite` / `writeGenerationToDirectory`; no client-side rules —
  the backend remains authoritative for every safety check.

### Tests

- `GenerationHistoryView.spec.ts`: preflight renders counts and conflicts, the write button stays
  disabled until every conflict is decided, and execution sends exactly the per-file decisions and
  shows the outcome.
- Frontend: vitest 69 tests passed (16 files), `vue-tsc --noEmit` + `vite build` clean, ESLint
  clean. (No backend changes in this sprint.)

## Sprint 34: Local Directory Writes (V1.3 core)

### Backend — preflighted, reversible writes into a user-selected directory

- `DirectoryWriteService` (core) implements the V1.3 safety rules without any transport
  assumptions: the target must be an **existing absolute directory** (the filesystem root is
  rejected), every archive entry is path-checked to stay inside it (no `..`, no absolute entries,
  no escapes after normalization), and files are compared byte-wise against the target before
  anything happens.
- Two-phase API for local runtime mode: `POST /generations/{id}/write/preview` reports
  `NEW`/`UNCHANGED`/`CONFLICT` per file (writing nothing); `POST /generations/{id}/write` executes
  with an explicit per-file decision map — every `CONFLICT` needs `overwrite` or `skip`
  (`CONFLICT` 409 otherwise), unknown decision paths/values fail validation up front, and every
  overwrite is **backed up first** under `<target>/.forgex-backup/<jobId>-<timestamp>/` so it is
  reversible. Unchanged files are never touched. Server mode rejects the endpoints with `FORBIDDEN`
  (the authenticated local agent ships in a later release); writes are audited.
- This is the V1.3 exit-criteria core: "agent cannot write outside approved workspace" (boundary
  checks) and "every overwrite is previewed and reversible" (preflight + decisions + backups).

### Tests

- `DirectoryWriteIntegrationTest`: NEW-only preflight with nothing written, conflict detection
  after a local edit, rejection of a conflicted write without decisions, overwrite with a backup
  containing the previous content, skip leaving the file untouched, and rejection of relative /
  nonexistent targets and unknown decision paths.

### Verification (2026-12-19)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 252 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 92, repository 26, storage 7, api 10, app 90, cli 15, contract 12).

## 1.2.1 — 2026-12-19

V1.2 completion release (Sprints 31–33): the `database-migration` and `crud-scaffolding`
capabilities with their first providers, schema-metadata-driven CRUD generation, and the first
catalog-verified Gradle family. Catalog version 2026.12.2; the compatibility harness now covers 12
fixtures. The platform and generator versions report as `1.2.1`.

### Release verification (2026-12-19)

- **Smoke builds**: enterprise-flyway (Flyway applying migrations on H2), enterprise + sa-token +
  RBAC (`contextLoads` after the RBAC top-level-interface fix), spring-boot-web-jpa-crud (Flyway
  creating scaffolded tables from spec metadata) and spring-boot-web-gradle (**real Gradle 8.14.2
  build**: compile/test/bootJar) — all BUILD SUCCESS.
- **Backend `./mvnw clean verify`: 250 tests green**; frontend 68 tests; browser E2E 3/3.

## Sprint 33: Gradle Build Coverage (ADR-010)

### Engine — catalog-gated Gradle support and a Gradle dependency adapter

- Build systems: the spec schema, generation-plan schema and resolver accept `gradle` when — and
  only when — the compatibility catalog records a non-blocked Gradle family (ADR-010). A new
  `BUILD_SYSTEM_MISMATCH` diagnostic rejects specs whose build system the selected template does
  not declare (`buildSystems`), so Maven templates can no longer be paired with a Gradle spec by
  accident.
- `GradleBuildSupport` (new adapter): resolved plan dependencies merge into the template's
  `build.gradle` at a `// FORGEX_DEPENDENCIES` marker — sorted by coordinates, scopes mapped to
  Gradle configurations (`implementation`/`runtimeOnly`/`testImplementation`/`compileOnly`),
  exclusions rendered as `exclude` blocks, classifiers appended to coordinates. Missing/duplicate
  markers and BOM imports fail with `GRADLE_MERGE_FAILED`. The generator dispatches by target file
  (`.gradle` → Gradle adapter, anything else → the Maven POM adapter), so dependency injection is
  build-system aware without touching the slot model.

### Template + catalog — the first verified Gradle family

- New `org.forgex.template.spring-boot-web-gradle` 1.0.0: the Spring Boot Web family built with
  Gradle — `build.gradle` (Spring Boot plugin, Java 21 toolchain, marker-based dependency slot),
  `settings.gradle`, and the same sources/tests/config as the Maven variant; `buildSystems:
  [gradle]`, compatibility `gradle 8.x`.
- Catalog: `spring-boot-web-gradle` family added and marked **verified** after a real Gradle
  8.14.2 build of the generated project; fixture `spring-boot-web-gradle.yaml` joins the
  compatibility harness (12 fixtures).

### Verification (2026-12-18)

- **Gradle smoke build**: the generated Gradle project built with Gradle 8.14.2 — `compileJava`,
  `test` (`contextLoads`) and `bootJar` all passed (`BUILD SUCCESSFUL`, 7 tasks). The generated
  `build.gradle` was asserted (sorted, scope-mapped dependency block replacing the marker).
- `GradleBuildSupportTest` (core): marker replacement, scope mapping, determinism, exclusions,
  missing/duplicate marker and BOM-import rejections.
- **Backend `./mvnw clean verify`: BUILD SUCCESS, 250 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 92, repository 26, storage 7, api 10, app 88, cli 15, contract 12; the harness now
  covers 12 fixtures).

## Sprint 32: CRUD Scaffolding from Schema Metadata

### Engine — table metadata flows through the plan to provider templates

- Project specs gain an additive `scaffolding.tables` section (schema v1): tables with columns
  typed by a logical type set (`string`, `int`, `long`, `decimal`, `boolean`, `date`, `timestamp`,
  `uuid`), nullability, primary keys and optional string lengths. The frozen spec schema validates
  the shape; the resolver enforces exactly one primary key per table plus unique table/column names
  (`SCAFFOLD_PRIMARY_KEY_MISSING` / `_MULTIPLE`, `SCAFFOLD_DUPLICATE_TABLE` / `_COLUMN`).
- The resolver normalizes each table into the plan (`scaffolding` array, generation-plan schema
  v1 additive): derived `className` (PascalCase), per-column `camelName`, mapped `javaType`
  (String/Integer/Long/BigDecimal/Boolean/LocalDate/LocalDateTime/UUID) and `sqlType`
  (VARCHAR(n)/INTEGER/BIGINT/DECIMAL(19,4)/BOOLEAN/DATE/TIMESTAMP). Scaffolding outputs join the
  plan inventory like any other file, so the generator's inventory verification still holds.
- Provider manifests gain an additive `generation.scaffolding` section: templates rendered once
  per table with the table exposed as `table` in the model and `${className}`/`${tableName}`
  placeholders in the target path; the generator exposes the full table list as `scaffolding` for
  aggregate templates. The manifest validator applies the same source-path rules as contributions.
  CRUD code rendering stays entirely provider-driven (no ORM branches in the engine).

### Provider — `org.forgex.scaffold.crud-jpa` 1.0.0

- First implementation of the new `crud-scaffolding` capability (catalog 2026.12.2): for every
  table generates a JPA entity (with `@GeneratedValue` identity keys), a Spring Data repository, a
  transactional service and a REST controller (`/api/<table>s`, full CRUD), plus one Flyway
  migration (`V2__scaffold.sql`) creating all tables. Supported templates: spring-boot-web-jpa,
  spring-boot-jpa, spring-boot-enterprise.
- New fixture `spring-boot-web-jpa-crud.yaml` (two tables) joins the compatibility harness (11
  fixtures).
- Scope note: table metadata is supplied through the API/CLI spec today; a dedicated wizard UI for
  editing tables is not part of this sprint.

### Verification (2026-12-18)

- **Smoke build**: the generated CRUD project builds; `contextLoads` starts the context with
  **Flyway applying both the baseline and the scaffold migration** on embedded H2 (product and
  category tables created from the spec metadata); the generated `V2__scaffold.sql` was asserted
  (BIGINT primary keys, VARCHAR lengths, DECIMAL(19,4), TIMESTAMP, NOT NULL).
- **Backend `./mvnw clean verify`: BUILD SUCCESS, 245 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 88, repository 26, storage 7, api 10, app 87, cli 15, contract 12; the harness now
  covers 11 fixtures).

## Sprint 31: Flyway Database Migration Provider

### Provider — first implementation of the `database-migration` capability

- New `org.forgex.migration.flyway` 1.0.0 provider implementing the reserved
  `database-migration` capability (features `versioned-migrations`, `schema-history`): declares the
  `flyway-core` dependency (pinned at 11.7.2, matching the Spring Boot BOM), merges
  `spring.flyway` configuration (enabled, `classpath:db/migration`, baseline-on-migrate) into the
  application config through the structured merge, and contributes a baseline
  `V1__baseline.sql` into `db/migration` plus a documentation block. Supported templates:
  spring-boot-web-jpa, spring-boot-jpa, spring-boot-enterprise, spring-boot-mybatis.
- Catalog: `flyway-core` added to the compatibility catalog, `database-migration` capability
  status `planned` → `active`, catalog version bumped to **2026.12.2** (both frozen copies synced;
  drift contract test green).
- New fixture `spring-boot-enterprise-flyway.yaml` joins the compatibility harness automatically
  (now 10 fixtures).

### Verification (2026-12-18)

- **Smoke build**: the generated enterprise-flyway project builds and its `contextLoads` passes —
  meaning the application context starts with **Flyway actually applying the baseline migration**
  against the embedded H2 database; the merged `spring.flyway` configuration and the `flyway-core`
  dependency were asserted in the generated files. BUILD SUCCESS.
- **Backend `./mvnw clean verify`: BUILD SUCCESS, 244 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 88, repository 26, storage 7, api 10, app 86, cli 15, contract 12; the harness now
  covers 10 fixtures).

## 1.2.0 — 2026-12-18

First tracked platform release. It covers the V1.0 core platform (Sprints 0–13: registry, resolver,
generator, web workflow, enterprise providers, security suite), V1.1 author tooling (Sprints
14–24: offline CLI validation, signatures, template inheritance, compatibility harness, Git import,
update/rollback UX, profile export/import, starter kits, diagnostics, properties merge) and the
V1.2 lifecycle features (Sprints 25–29: CLI generation, plan comparison, regeneration with diff
preview, opt-in git initialization, history search). Per-sprint details follow below. The platform
and generator versions report as `1.2.0` (`forgex.platform.version`, `forgex.platform.generator-version`).

Note: the changelog numbering skips Sprint 17 — no independent delivery was recorded for that
number; its scope shipped within the surrounding sprints.

### Release verification (2026-12-19)

- **Generated-project smoke builds** (real Maven builds with live dependency resolution):
  `java-basic` BUILD SUCCESS; `spring-boot-web-sa-token` BUILD SUCCESS; `spring-boot-enterprise`
  BUILD SUCCESS (after the RBAC provider fix below); `spring-boot-mybatis-sa-token-rbac` BUILD
  SUCCESS. The enterprise run surfaced and fixed a real defect — see Sprint 30.
- **Browser E2E: 3/3 passed** — full wizard walk, capability/provider composition flow, and the
  new history search + two-phase regeneration scenario.
- Backend `./mvnw clean verify` (243 tests) and frontend vitest (68 tests) green.
- Known open item: Docker clean-environment deployment validation still requires a Docker host
  (tracked in `roadmap/RELEASE_PLAN.md`).

## Sprint 30: Smoke Builds, RBAC Provider Fix and E2E Coverage

### Fixed — nested repository interfaces in the RBAC providers

- The first real smoke builds of generated enterprise projects exposed that both RBAC providers
  generated their Spring Data repositories / MyBatis-Plus mappers as **interfaces nested inside a
  final container class** (`RbacRepositories$AccountRoleRepository`). Spring Data and `@MapperScan`
  do not register nested interfaces, so generated RBAC applications failed to start
  (`NoSuchBeanDefinitionException`; `contextLoads` failed while plain unit-level generation tests
  passed). Both providers now contribute four **top-level** interfaces each
  (`RoleRepository`, `PermissionRepository`, `AccountRoleRepository`, `RolePermissionRepository` /
  the four `*Mapper` equivalents) and every consumer references the top-level types.
- This regenerates identically for both families; the compatibility harness and all 85 app tests
  pass unchanged against the new layout.

### Added — history/regeneration browser E2E

- `zz-history.e2e.spec.ts`: the history list, free-text search narrowing to one job, the detail
  panel's regeneration preview ("resolves to the same plan") and the confirmed regeneration
  creating a fresh COMPLETED job that appears in the list. Suite is 3/3 green.

### Verification (2026-12-18)

- **Backend `./mvnw clean verify`: BUILD SUCCESS** (totals in the 1.2.0 block).
- **Smoke builds**: 4 representative fixtures BUILD SUCCESS (see 1.2.0 block).
- **Browser E2E: 3/3 passed.**

## Sprint 29: Generation History Search

### Backend — free-text history filter

- `GET /api/v1/generations` gains a `q` parameter: case-insensitive substring match (via `LOWER(...)
  LIKE`) over the artifactId, groupId, template id and client request id, combinable with the
  status filter. Blank queries behave like no filter. Implemented in the
  `JdbcGenerationJobRepository` so the filter runs in SQL on both SQLite and PostgreSQL; the
  repository port signature carries the query so all adapters share the contract.

### Frontend — search box in generation history

- The history page gains a search input next to the status filter (Enter or the Search button
  applies; the page resets to 1) with the same input styling as the catalog pages.

### Tests

- `GenerationWorkflowTest.searchFiltersJobsByFreeTextQuery`: two jobs with distinct artifact ids —
  the query isolates one job, a non-matching query returns zero, and a blank query acts as no
  filter.
- Frontend build/lint/tests green.

### Verification (2026-12-18)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 243 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 88, repository 26, storage 7, api 10, app 85, cli 15, contract 12; spotless clean).
- **Frontend: vitest 68 tests passed (16 files), `vue-tsc --noEmit` + `vite build` clean, ESLint
  clean.**

## Sprint 28: Git Initialization (Opt-in)

### forge-cli — expand to a directory and initialize git

- `forge-cli generate --out-dir <dir>` expands the generated project into a directory instead of a
  ZIP. The directory must be new or empty — it is never overwritten (CLAUDE.md rule 11) — and the
  extraction applies the same workspace-safety checks as the build verifier before any file touches
  disk. `--out` (ZIP) and `--out-dir` are mutually exclusive.
- `--git-init` runs `git init` in the expanded project; `--git-commit "<message>"` stages everything
  and creates the first commit (implies `--git-init`). Both are explicit opt-ins requiring
  `--out-dir`; git runs as a constrained local subprocess (60 s timeout, capped output,
  `--git-config key=value` repeatable for identity). A failing commit keeps the project files and
  reports remediation (configure `user.name`/`user.email` or pass `--git-config`).
- This is the V1.2 "Git initialization and optional first commit (explicit opt-in)" feature; the
  server-side Local Agent stays in V1.3.

### Tests

- `GenerateCommandTest`: expansion into a new directory with no `.git` by default, refusal to
  overwrite a non-empty directory, an explicit `--git-commit` run producing a repository whose
  first commit message and clean status are asserted via git commands, and the
  `--git-init`-without-`--out-dir` / `--out`+`--out-dir` usage rejections.

### Verification (2026-12-18)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 242 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 88, repository 26, storage 7, api 10, app 84, cli 15, contract 12; spotless clean).

## Sprint 27: Regeneration with Diff Preview

### Core — two-phase regeneration on the job service

- `GenerationJobService.regenerate(jobId, confirmed, ...)`: re-resolves the job's **persisted spec**
  against the current packages/catalogs and diffs the new resolution against the job's immutable
  plan snapshot through `PlanDiff`. `confirmed=false` (the default) is a pure preview — nothing is
  created; `confirmed=true` executes through the regular create path (idempotent by
  `clientRequestId`, blocked resolutions recorded as blocked jobs) and the new job carries the same
  diff. Artifacts are immutable, so the previous generation always stays available as the backup;
  the diff lists every file the new plan would change — the basis for per-file decisions when
  regeneration writes into existing projects (V1.3). Both phases write audit events
  (`generation.regenerate.preview` / `generation.regenerate.executed`).

### API — `POST /generations/{id}/regenerate`

- Body `{confirmed?: boolean, acknowledgedWarnings?: string[], clientRequestId?: string}`;
  preview by default. Returns `{mode, status, diff, job?, diagnostics}` — `diff` is null when the
  old job has no snapshot or the new resolution is blocked (the diagnostics then explain why).

### Frontend — regenerate flow in generation history

- The job detail panel gains a Regenerate section: **Preview regeneration** renders the plan diff
  as a plain line list (template/capability/dependency/file changes) or states that the plan is
  unchanged/blocked; **Confirm regenerate** (only after a preview and only when not blocked)
  executes, refreshes the history and selects the new job.

### Tests

- `GenerationWorkflowTest.regeneratePreviewsDiffThenCreatesANewJobOnConfirmation`: preview returns
  mode/status/identical diff without a job, unknown ids 404, confirmation creates a fresh COMPLETED
  job while the original stays intact.
- Frontend: vitest/build/lint green (68 tests, 16 files).

### Verification (2026-12-17)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 239 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 88, repository 26, storage 7, api 10, app 84, cli 12, contract 12; spotless clean).
- **Frontend: vitest 68 tests passed (16 files), `vue-tsc --noEmit` + `vite build` clean, ESLint
  clean.**

## Sprint 26: Generation Plan Comparison

### Core — structural `PlanDiff`

- `PlanDiff.diff(left, right)` compares two immutable plan documents structurally: the template
  (id/version), selected capabilities keyed by `capability|selection` (with their frozen
  configuration compared as canonical JSON), Maven dependencies keyed by
  `groupId:artifactId[:classifier]` (version/scope/optional changes reported), and output files
  keyed by path (strategy/slot changes reported). Pure function over the two documents; plan ids
  and diagnostic ordering are ignored. Each change carries `added`/`removed`/`changed` — the same
  logic will back the regeneration diff preview (V1.2) and the compare API.

### API — `GET /generations/{id}/compare/{otherId}`

- Compares the immutable plan snapshots of two generation jobs through `PlanDiff` and returns the
  structured diff (identical flag, template, capabilities, dependencies, files). Missing snapshots
  return 404.

### forge-cli — `compare-plans` and `generate --emit-plan`

- `generate --emit-plan <plan.json>` writes the resolved plan verbatim (pretty-printed, never
  overwritten) alongside the artifact.
- `forge-cli compare-plans <left.json> <right.json> [--json]` reports the structural differences in
  a human-readable line list or machine-readable JSON. Exit codes: 0 identical, 1 different, 2
  usage/IO.

### Tests

- `PlanDiffTest` (core): identical plans, template + dependency changes, added/removed dependencies
  and files, configuration changes as capability changes.
- `GenerateCommandTest` (cli): `--emit-plan` + `compare-plans` end-to-end — identical plans exit 0,
  a different provider configuration exits 1 with a `CAPABILITY CHANGED` line, and `--json` emits
  `identical:false`.
- `GenerationWorkflowTest` (app): two jobs with different frozen configurations compare with the
  template unchanged, the capability changed (left/right configuration asserted) and empty
  dependency/file diffs; an unknown job id returns 404.

### Verification (2026-12-17)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 238 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 88, repository 26, storage 7, api 10, app 83, cli 12, contract 12; spotless clean).

## Sprint 25: CLI Project Generation (V1.2)

### forge-cli — `generate` command

- `forge-cli generate --template <dir|zip> [--provider <dir|zip>]... --spec <spec.json> [--out
  <project.zip>] [--json]` renders a project ZIP locally with the **same core engine as the
  server**: local packages are validated through the exact archive/manifest pipeline, held in an
  in-memory store (`LocalPackageStore`), resolved against the bundled capability and compatibility
  catalogs (so compatibility rules match the platform), and rendered by the same generator into a
  deterministic ZIP.
- The spec file is validated against the frozen `project-spec.schema.json` (with the same explicit
  US-locale diagnostics) before `ProjectSpec.parse`; resolver diagnostics are printed line by line
  and a blocked resolution exits 1. The output file is never overwritten (exit 2); `--json` emits a
  machine-readable summary (artifact path, file count, SHA-256, plan hash).
- No database, no persistence, nothing from a package is executed — the CLI is the first V1.2
  lifecycle entry point and stays fully offline.

### Tests

- `GenerateCommandTest`: end-to-end generation from the shipped spring-boot-web template +
  sa-token provider and a spec file (asserting the ZIP entries and the summary output), refusal to
  overwrite an existing artifact, an incompatible template/provider combination resolving to
  `blocked` with exit 1, and usage errors exiting 2.

### Verification (2026-12-17)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 232 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 84, repository 26, storage 7, api 10, app 82, cli 11, contract 12; spotless clean).

## Sprint 24: Properties Structured-Merge Adapter

### Core — `config-properties` slot kind (V1.1 merge adapters)

- Templates can now declare a third structured-merge slot kind: `config-properties`, for Java
  `.properties` targets (the standard Spring Boot `application.properties` shape). Providers
  contribute FreeMarker-rendered properties fragments; the generator merges base and fragments
  deterministically — keys sorted, later fragments overriding earlier values (standard properties
  override semantics, matching the YAML slot's scalar handling), standard
  `java.util.Properties` escaping (backslashes, control characters, delimiters; every space in a
  key escaped, a leading space in values), comments and blank lines not preserved. Malformed
  `\uXXXX` escapes block generation with `MERGE_FAILED`.
- Additive schema change (schema v1): the template manifest and generation plan schemas accept
  `config-properties` beside `config-yaml`; the manifest constrains the kind to the
  `structured-merge` strategy, and the resolver rejects any other strategy for it.
- The generator previously escaped only a leading space in keys; the merge implementation now
  escapes every space in keys (unescaped spaces would silently truncate the key on re-parse) —
  covered by a round-trip test.
- Frozen schemas updated in both copies (authoring source and the runtime bundle the validator
  loads); the drift contract test guards the sync.

### Tests

- `PropertiesMergeSupportTest`: override semantics with sorted deterministic output, byte-identical
  repeat merges, escaping round-trip (delimiters, newlines, spaced keys), malformed `\uXXXX`
  rejection, empty base.
- `GeneratorTest.rendersPlanIntoDeterministicProjectZip`: the fixture template gains an
  `application.properties` base file and a `config-properties` slot, the fixture provider
  contributes a properties fragment; the generated file contains base keys (rendered parameters),
  provider keys and key-sorted ordering.

### Verification (2026-12-17)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 229 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 84, repository 26, storage 7, api 10, app 82, cli 8, contract 12; spotless clean).

## Sprint 23: Starter Kits and Manifest Diagnostics

### forge-cli — `scaffold` command (starter kits)

- `forge-cli scaffold --type provider|template --id <package-id> <target-dir>` generates a minimal
  package skeleton that passes `validate` as-is: a commented manifest (id, name, capability
  declaration, compatibility, one documentation-slot contribution), the referenced template files
  and, for templates, a parameters schema. Options `--name`, `--capability`,
  `--project-kind` prefill the rest; the target directory is never overwritten. The generated
  README walks the author through edit → validate → git commit → "From Git…" import — completing
  the author loop scaffold → validate → git → platform import.
- Usage errors (bad id format, unknown project kind, occupied target) exit 2.

### Backend — actionable manifest diagnostics

- **Locale fix:** the schema library localized its validation messages to the JVM default locale
  (e.g. Chinese on zh_CN hosts), so diagnostic text drifted per host. The validator now pins the
  locale to US English explicitly — reports and CLI output are stable everywhere.
- Schema violations now carry a concrete fix instead of a generic "align with schema v1":
  missing required fields name the field plus a field-specific hint (version → SemVer example,
  category → the taxonomy list, parametersSchema → a path example, …); malformed `id`/`version`
  patterns get format examples; unknown top-level fields get an edit-distance spelling suggestion
  ("Did you mean 'capabilities'?"). The raw schema message is kept as the diagnostic message, so
  nothing is lost. `forge-cli validate` and the server import report both benefit.

### Tests

- `ForgeXCliTest`: scaffolded provider and template skeletons validate with exit 0 (the core
  acceptance — the kit must be valid as generated); non-empty targets and bad input exit 2.
- `ManifestValidatorTest`: concrete remediation for a missing `version` and a spelling suggestion
  for `capabilitiez`.

### Verification (2026-12-17)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 223 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 79, repository 26, storage 7, api 10, app 82, cli 8, contract 12; spotless clean).

## Sprint 22: Project Profile Export/Import

### Backend — portable profile documents

- `GET /api/v1/projects/{id}/export` returns a bare, versioned JSON document (`format:
  forgex.profile`, `formatVersion: 1`, `exportedAt`, `name`, `spec`) — deliberately not the API
  envelope, so the file is self-contained for exchange between instances — with a
  `Content-Disposition` attachment filename (`forgex-profile-<ulid>.json`, derived from the ULID id
  so the header never carries user-controlled text).
- `POST /api/v1/projects/import` (multipart, max 1 MiB) accepts an export document and creates the
  profile through the **same** `ProjectSpecValidator` schema validation as a direct save; nothing
  from the file is trusted as structure. Unknown format markers or format versions are rejected
  with precise messages. An optional `name` request part overrides the document name, useful when
  the original name already exists (name conflicts remain `CONFLICT`).
- Imported profiles get fresh ids and timestamps; the export document carries no identity, so re
  -importing the same file is intentionally additive (no clobbering of an existing draft).

### Frontend

- The wizard Drafts section gains **Import…** (hidden file input, failures surfaced through the
  existing draft error line) and an **Export** action on every draft that downloads the export
  document via the attachment filename. A hint explains that drafts export as portable
  `forgex.profile` JSON documents importable on any ForgeX instance.

### Tests

- `ProjectWizardApiIntegrationTest.profileExportImportRoundTripCreatesIndependentProfile`: create →
  export (bare document + attachment header asserted) → same-name import conflicts → import with
  name override creates an independent profile with the same spec; and
  `invalidProfileImportsAreRejected`: empty file, non-JSON, wrong format marker, unknown format
  version, and an invalid spec all rejected with the expected codes.
- Frontend: wizard spec gains an import scenario (file selection calls `importProfile`, list
  refreshes, message shown); the profiles API mock factory covers the new functions.

### Verification (2026-12-17)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 219 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 77, repository 26, storage 7, api 10, app 82, cli 5, contract 12; spotless clean).
- **Frontend: vitest 68 tests passed (16 files), `vue-tsc --noEmit` + `vite build` clean, ESLint
  clean.**

## Sprint 21: Package Update and Rollback UX

### Backend — catalog summaries reflect the version in effect

- Fixed a misleading summary behavior: catalog listings used to show the **newest** installed
  version with that version's lifecycle status, so after importing a newer (disabled) version the
  card displayed the wrong version and a wrong "Disabled" badge while the enabled version was still
  the one in effect. Summaries now reflect the version actually in effect — the enabled version
  when one exists, otherwise the latest non-tombstoned one.
- `TemplateSummary`/`ProviderSummary` (and their DTOs, additive) carry two new fields:
  `installedVersions` (non-tombstoned versions of the package id) and `updateAvailable` (a newer
  valid, not-yet-enabled version is installed, compared by SemVer). The catalog lists remain
  enabled-only (ADR-014); pending updates are discovered through the badge and the versions panel.

### Frontend — versions panel and update badges

- New `PackageVersionsPanel` (Providers and Templates pages): the installed versions of one package
  with validation/trust/lifecycle status per version, the active version marked, and a two-step
  inline confirmation before **Enable** (when nothing is enabled) or **Roll back here** (when
  another version is currently enabled). Failures surface the API error code; every action reloads
  the list and refreshes the catalog cards.
- `PackageCard` shows a "Update available" badge next to the trust level when
  `updateAvailable` is true and a `Versions (N)` button that opens the panel.
- All backend lifecycle rules are unchanged (single enabled version per id, automatic disable of
  the others, immutable versions, audit events) — this sprint exposes them in the UI without
  duplicating any resolver/lifecycle rule in the frontend.

### Tests

- `PackageRegistryIntegrationTest.catalogSummaryReflectsEnabledVersionAndPendingUpdates`: enabled
  summary version stays put when a newer version is imported (`installedVersions` grows,
  `updateAvailable` flips), and rollback to the official version reports `updateAvailable=true`
  while the newer valid version stays installed.
- Frontend: `PackageVersionsPanel.spec.ts` (5 scenarios: render with active marker, two-step
  rollback calling `rollbackPackage`, enable path when nothing is enabled, no action for invalid
  versions, error surfacing) and `PackageCard.spec.ts` (update badge, versions button event).

### Verification (2026-12-17)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 217 tests, 0 failures, 0 errors, 2 skipped**
  (forge-core 77, repository 26, storage 7, api 10, app 80, cli 5, contract 12; spotless clean).
- **Frontend: vitest 67 tests passed (16 files), `vue-tsc --noEmit` + `vite build` clean, ESLint
  clean.**

## Sprint 20: Git Source Import (Pinned Commits)

### Backend — constrained Git fetch feeding the regular import pipeline (ADR-015)

- Providers and templates can now be imported directly from a Git repository pinned to an immutable
  commit: `POST /api/v1/packages/git-import` with `{type, repositoryUrl, commit}`. The fetcher does
  a full clone (`--no-checkout`) in a fresh temp workspace, does a detached checkout of the pinned
  SHA, verifies `git rev-parse HEAD` against the requested SHA, packs the working tree (excluding
  `.git` and non-regular files) with the deterministic ZIP builder, and hands the archive to the
  unchanged import pipeline — archive inspection, manifest/schema validation, signing verification
  and immutability all apply as for an upload. Provenance is recorded with source type `GIT`, the
  repository URL and the pinned commit (`package_source`), plus an audit event.
- Source policy (`GitSource`): only `https://` and — in local runtime mode only — `file://` are
  accepted; embedded credentials (`user:pass@host`), query strings and fragments are rejected so
  URLs stay safe to store in provenance and audit records. The commit must be a full 40- or
  64-character hexadecimal SHA (branch names, tags and short SHAs are rejected with remediation
  hints). Server mode additionally rejects `file://` (local path reads).
- Fetch constraints (`GitCliPackageFetcher`): scrubbed subprocess environment (`GIT_TERMINAL_PROMPT=0`
  so git can never hang on a credential prompt, `GIT_CONFIG_NOSYSTEM=1`, proxy variables only),
  strict per-command timeout, capped output capture with a stderr tail in the error, working-tree
  file-count and total-size limits, process-tree termination and unconditional workspace cleanup.
  Nothing from the repository is ever executed.
- Configuration: `forgex.git.enabled` (default `true`), `forgex.git.timeout-seconds` (default 120),
  `forgex.git.executable` (default `git`), `forgex.git.max-files` (default 20 000),
  `forgex.git.max-total-bytes` (default 256 MB). New API error code `GIT_SOURCE_UNAVAILABLE` (503)
  for unreachable repositories, unknown commits, timeouts and size-limit rejections.
- The runtime Docker image now includes `git`.

### Frontend

- The package import panel gains a "From Git…" mode next to the ZIP upload: repository URL and
  commit inputs, a fetch-and-validate action with the same report/diagnostics/enable flow as the
  upload path, and a note explaining that the fetch is read-only, sandboxed and never executes
  repository content.

### Tests

- `GitSourceTest` (core): scheme allow-list, credential/query rejection, SHA-format enforcement,
  `file://` mode gating.
- `GitPackageImportServiceTest` (core): disabled feature, source validation before fetching,
  fetched-HEAD mismatch, source normalization before the fetch.
- `GitCliPackageFetcherTest` (app, real git, hermetic): deterministic archive for a pinned commit
  (identical bytes across two fetches), case-insensitive SHA handling, unknown commit and
  non-repository targets mapping to `GIT_SOURCE_UNAVAILABLE`.
- `GitPackageImportApiIntegrationTest` (app): end-to-end provider and template imports from local
  git repositories through the API with `GIT` provenance assertions on `package_source`, plus the
  branch-name, plain-http, unknown-type and unknown-commit rejections.

### Verification (2026-12-17)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 216 tests, 0 failures, 0 errors, 2 skipped**
  (spotless clean; new git tests: 16 in forge-core, 10 in forge-app).
- **Frontend: vitest 59 tests passed (14 files), `vue-tsc --noEmit` + `vite build` clean, ESLint
  clean** with `--max-warnings=0`.

## Sprint 19: Compatibility Test Harness

### Backend — fixture-driven compatibility harness

- Added `CompatibilityHarnessTest`: a parameterized harness that automatically discovers every
  project fixture in `examples/projects/*.yaml`, imports the templates and providers it needs
  (provider id + version range → examples directory registry), re-enables the exact versions the
  fixture selects (the registry keeps a single enabled version per id), resolves, generates, and
  writes every artifact ZIP to `target/compatibility/` for optional Maven acceptance builds.
- Adding a new family, template or provider combination now automatically joins the compatibility
  suite by dropping a fixture file — no hand-written integration test required. All nine shipped
  fixtures (java-basic through the full enterprise combination) pass through the harness.

## Sprint 18: Template Inheritance (Limited and Deterministic)

### Resolver / Generator — single-level template inheritance

- Template manifests may declare `extends: {id, versionRange}` (schema v1, additive). Semantics
  are deliberately limited:
  - Exactly one parent; a parent that extends another template is blocked
    (`TEMPLATE_INHERITANCE_TOO_DEEP`).
  - The parent must be installed, enabled and its canonical manifest digest must match the plan
    (`TEMPLATE_PARENT_MISSING` / `PACKAGE_INTEGRITY_FAILED` otherwise); the plan records
    `parentTemplate` (id, version, digest, trust) so the generator verifies integrity at render
    time.
  - Effective manifest merge rules: files — the child wins per target, parent-only files are the
    base; dependencies — merged by group/artifact with the child winning duplicates; slots — child
    entries win by id, parent-only slots stay available to providers; `providesCapabilities` and
    `optionalCapabilities` are unioned (child first).
- The generator layers the parent's rendered files as the base and lets the child override the
  same targets; source lookup falls back to the parent package for inherited entries, and slot
  lookups use the merged effective manifest.
- New example child template `org.forgex.template.spring-boot-web-plus` 1.0.0 (extends the Spring
  Boot Web template, overrides the README, adds an operations runbook and a container image) with
  `examples/projects/spring-boot-web-plus.yaml`.
- `TemplateInheritanceIntegrationTest` covers the layered render (parent-only files inherited,
  child override wins, untouched parent files intact), the plan's parent digest binding, and the
  `TEMPLATE_INHERITANCE_TOO_DEEP` block for a grandchild template.

## Sprint 16: Package Signature Groundwork

### Backend — signing metadata (V1.1/V2.1 groundwork)

- Added the optional manifest `signing` block (provider/template schema v1, additive): publisher
  id, key id, JCA algorithm (`SHA256withRSA`, `SHA256withECDSA`, `SHA256withEd25519`) and a
  Base64 signature over the canonical manifest with the signing block removed — so the signature
  covers the package identity without being self-referential.
- `PackageSignatureVerifier` (core) verifies the detached signature with the JDK
  (`KeyFactory`/`Signature`; RSA, EC and Ed25519). Any malformed metadata, unusable key or failing
  verification maps to `SIGNATURE_INVALID` and blocks the import.
- `PackageImportService` verifies a declared signature against publisher public keys registered
  under `forgex.publishers[0..].{id,public-key}` (Base64 X.509 SubjectPublicKeyInfo). Unsigned
  packages keep importing normally; enforcement becomes mandatory in V2.1 per the roadmap.
- Tests: `PackageSignatureVerifierTest` (valid signature, tampered archive hash, wrong key,
  malformed metadata) and `PackageSignatureImportTest` (unsigned import, correctly signed import,
  tampered signing block rejected, unregistered publisher rejected).

## Sprint 15: E2E Coverage of Capability and Provider Selection

### Frontend

- Extended the Playwright suite with a second scenario: selecting the `authentication` capability,
  assigning the built-in Sa-Token provider, confirming the provider's schema-driven configuration
  form renders, acknowledging the resolver warning, and generating — with assertions that the
  review lists the provider-backed capability and the preview contains the provider-contributed
  `SaTokenAuthenticationConfig.java`. This closes the browser coverage gap for the capability and
  provider steps that the first scenario deliberately skipped.

### Verification (2026-12-08)

- **Browser E2E: 2/2 passed** through `scripts/run-e2e.sh` against the packaged jar (7.5 s + 5.5 s
  test bodies, 18.5 s total), headless Edge at 1440×900.

## Sprint 14: Author Tooling (Offline Package Validation CLI)

### Backend — `forge-cli`

- Added a new `forge-cli` module with a dependency-light command-line tool for package authors:
  `java -jar forge-cli.jar validate --type provider|template <zip|dir> [--json]`. It reuses the
  server's exact validation pipeline (`ArchiveInspector` + `ManifestValidator` + SemVer check) with
  no database, storage or Spring context, and installs/executes nothing from the package.
- A directory argument is packed with the platform's deterministic ZIP builder, so validating a
  source tree matches validating the published archive. Exit codes: 0 valid, 1 invalid, 2 usage/IO.
  `--json` emits a machine-readable report for CI.
- Packaging uses an executable jar with the runtime classpath and dependencies copied under
  `lib/` (no shade plugin, whose manifest-transform configuration proved unreliable here).
- `ForgeXCliTest` covers: validating shipped provider/template examples (valid), an invalid
  manifest (exit 1), the JSON report, and usage errors (exit 2).

### Documentation

- Added `docs/PROVIDER_AUTHOR_GUIDE.md`: package layout, manifest essentials, slot/output safety
  rules, offline validation with the CLI, import/enable/test workflow on a running platform,
  compatibility/verification and an author security checklist. This is the V1.1 exit criterion —
  "an external developer can author, validate and import a provider using public docs".

### Verification (2026-12-08)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 175 tests, 0 failures, 0 errors, 2 skipped**
  (the reactor now includes `forge-cli`).
- **CLI smoke on the packaged jar**: validated `examples/packages/providers/spring-security` and
  `examples/packages/templates/java-basic` → `Result: VALID`, exit 0; invalid input → exit 1;
  usage errors → exit 2.

## Sprint 13: Enterprise Template and ORM-Mismatch Acceptance

### Templates

- Added `org.forgex.template.spring-boot-enterprise` 1.0.0, previously only a declared placeholder:
  web + Spring Data JPA with an explicitly configured HikariCP pool, graceful shutdown, Actuator
  health probes, batched JDBC, a trace-id log pattern, and generated `Dockerfile` (multi-stage,
  non-root) and GitHub Actions CI. The full V1 capability set (authentication, RBAC, audit,
  caching, API documentation) composes onto it unchanged; the generated output is deterministic.
  Project fixture: `examples/projects/spring-boot-enterprise.yaml`.
- Registered the family in `catalog/compatibility.yaml` (already present, now backed by a real
  template) and declared the new template in the JPA-variant providers (RBAC 1.0.0, and the JPA
  authentication/audit/cache/documentation providers already listed it).

### Acceptance — scenario 11 (data scope without its ORM)

- `DataScopeOrmMismatchTest` now covers TESTING_ACCEPTANCE scenario 11 through the real API: a
  data-scope provider selected on the JPA template is blocked (`PROVIDER_COMPATIBILITY_MISMATCH`),
  because a template's structural `orm` capability never satisfies an implementation that names
  specific providers. The provider's `requires` stays a capability requirement (a template that
  structurally provides `orm` is valid on the matching family).

### Verification (2026-12-08)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 170 tests, 0 failures, 0 errors, 2 skipped**
  (new: `EnterpriseTemplateIntegrationTest`, `DataScopeOrmMismatchTest`).
- The enterprise combination (five providers on one template) generates through the real resolver
  and generator with a byte-identical second ZIP; its runtime Maven acceptance build shares the
  corporate-proxy limitation noted for the other pending families.

## Sprint 12: Web+JPA and Multi-Module Templates

### Templates

- Added `org.forgex.template.spring-boot-web-jpa` 1.0.0: web + Spring Data JPA + embedded H2 in
  one family (the H2 form of the "Spring Boot with ORM" acceptance scenario). It reuses every
  existing provider unchanged; the JPA template's datasource configuration survives the providers'
  structured configuration merge. Project fixture: `examples/projects/spring-boot-web-jpa.yaml`.
- Added `org.forgex.template.java-multi-module` 1.0.0: an aggregator parent with shared
  `dependencyManagement`, a `core` library module and an executable `app` module depending on it.
  This exercises and now guards a previously untested generator concern — files placed in nested
  module directories, with byte-identical output for the same plan.
- `projectKind` gained the additive `spring-boot-web-jpa` value in the template manifest schema
  (schema version 1 compatibility kept; a JSON Schema `enum` is a validation contract, so the
  addition is documented here and in the schema description). The runtime schema copy, the API
  project-kind filter and the frontend filter list were updated together.

### Catalog

- Registered the new family `spring-boot-web-jpa` in `catalog/compatibility.yaml` and declared the
  new template in the Spring Security provider's compatibility list. The catalog version is not
  bumped yet because the family is `declared`, not build-verified.

### Verification (2026-12-08)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 168 tests, 0 failures, 0 errors, 2 skipped**
  (new: `WebJpaTemplateIntegrationTest`, `MultiModuleTemplateIntegrationTest`).
- Both new templates were generated through the real resolver/generator from their example
  fixtures; the multi-module test additionally asserts nested-layout determinism. Their runtime
  Maven acceptance builds have the same corporate-proxy limitation as the other pending families.

## Sprint 11: Rate Limits and Browser E2E

### Backend — rate limits (SECURITY.md §3)

- Added `SlidingWindowRateLimiter` (core): per-client sliding-window burst protection, keyed by the
  forwarded/remote address, with window expiry and independent keys.
- Added `RateLimitFilter` (api) over the expensive write endpoints — package imports and generation
  creation — returning the standard `429 RATE_LIMITED` envelope with the request trace id.
  Counters include requests that later fail validation, so malformed floods cannot bypass the cap.
  Configurable through `forgex.rate-limit.{enabled,imports-per-hour,generations-per-hour}`
  (defaults 30/h and 60/h).
- This closes the last unimplemented mandatory control in `docs/SECURITY.md`; the remaining items
  there (server-mode sandboxed build verification) are documented roadmap work.

### Frontend — automated browser E2E (TESTING_ACCEPTANCE §1)

- Added Playwright (`@playwright/test` 1.56.1, headless Edge channel — no browser download) with
  `frontend/e2e/wizard.e2e.spec.ts`: the complete browser acceptance walk — template selection,
  metadata, runtime pins, capabilities, resolver review with the unverified-family warning
  acknowledgement, preview, generation, and the artifact download link — previously only run
  manually is now a repeatable suite.
- Added `scripts/run-e2e.sh`: starts the packaged jar against a fresh SQLite data directory, starts
  the Vite dev server, runs Playwright and tears everything down (handles Windows/MSYS temp paths).
- `frontend/package.json` gains `test:e2e`; the E2E directory is excluded from the Vitest glob.

### Verification (2026-12-08)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 166 tests, 0 failures, 0 errors, 2 skipped**
  (new: `SlidingWindowRateLimiterTest`, `RateLimitIntegrationTest`).
- **Browser E2E: 1/1 passed** through `scripts/run-e2e.sh` against the packaged jar (10.5 s test
  body, 17.5 s including stack startup), headless Edge at 1440×900.

## Sprint 10: Spring Security Authentication

### Examples — the second authentication implementation

- Added the complete `org.forgex.auth.spring-security` 1.0.0 provider for JPA/enterprise templates:
  JSON login storing an authenticated Spring Security context in the HTTP session (the
  `FORGEX_SESSION` cookie is the token, `HttpOnly`/`SameSite=Lax` with the configured timeout),
  logout with session invalidation, `GET /api/auth/me` session validation, BCrypt password hashing,
  failed-attempt lockout, a password policy, a first-run administrator bootstrap
  (`FORGEX_ADMIN_PASSWORD` or a one-time random password) and JSON 401/403 exception mapping.
  Features cover the full authentication baseline (`login`, `logout`, `token-validation`,
  `session-management`, `login-lockout`, `password-policy`).
- Both authentication providers now declare the mutual-exclusion conflict: selecting Sa-Token and
  Spring Security as primary authentication at the same time is blocked with
  `CAPABILITY_MULTIPLE_PRIMARY` plus the providers' declared conflict message and remediation
  (TESTING_ACCEPTANCE scenario 10). `sa-token-full` is bumped to 2.0.1 for the conflict declaration
  and the JPA fixture pins the new version.
- **Fixed a resolver bug uncovered while writing that test**: `ProjectSpec.parse` keyed capability
  selections by `capability#kind`, so two primaries for the same capability silently overwrote each
  other and the frozen single-primary conflict rule could never fire through the HTTP API (it only
  worked in unit tests that construct the spec directly). Selections are now keyed by
  capability + kind + provider id, which lets identical entries still deduplicate while competing
  primaries reach the resolver and block as designed. This is the first correct end-to-end coverage
  of the dual-primary authentication conflict through the real API path.

### Examples — three more platform providers

- **`org.forgex.documentation.springdoc` 1.0.0**: interactive API documentation on springdoc-openapi
  (OpenAPI 3 JSON + Swagger UI, central `OpenApiDocumentationConfig` with project metadata, sort
  and UI-path configuration). Compatible with every Spring MVC template.
- **`org.forgex.audit.http` 1.0.0**: request-scoped audit trail on JPA templates — an interceptor
  records every mutating API call and the login endpoint outcome into an `audit_record` table
  (actor via the standard servlet remote user), `GET /api/audit/records` is the auditor-facing
  masked query API, and credential-style fragments are masked before persistence. The provider is
  authentication-agnostic: it works with Sa-Token and Spring Security through the standard servlet
  contract instead of depending on either.
- **`org.forgex.cache.caffeine` 1.0.0**: process-local caching on the Spring cache abstraction
  (`@EnableCaching`, bounded Caffeine cache manager with configurable maximum size and TTL).
  With these, every capability the V1 roadmap lists as an initial provider-backed capability —
  authentication (×2), API documentation, audit trail and caching — has a real, generated-and-
  tested implementation.

### Verification (2026-12-08)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 161 tests, 0 failures, 0 errors, 2 skipped**
  (PostgreSQL Testcontainers without local Docker and the opt-in real-build test). Includes the
  new `SpringSecurityProviderIntegrationTest` (import, enable, JPA-template resolution with the
  `spring-boot-starter-security` dependency, generation, and the dual-primary block), the
  springdoc/audit/caffeine provider integration tests and the Sprint 9 suites. The runtime
  acceptance build/behavior run for the generated Spring Security project remains blocked by the
  corporate proxy (see the known gaps).

## Sprint 9: Import UX, Docker and Security Suite

### Templates — Java Basic and the MySQL database profile

- Added the official `org.forgex.template.java-basic` 1.0.0 template: a plain Java 21 console
  application with JUnit 5, no framework dependencies and no forced persistence. It is seeded as a
  built-in OFFICIAL + ENABLED package (the second official template) and resolves to a `valid`
  plan modulo the unverified-family warning. Ships with fixture, expected tree, generated test
  sources and a project fixture (`examples/projects/java-basic.yaml`).
- Added a MySQL database profile to the MyBatis-Plus template (1.2.0): the new `database` template
  parameter (`h2` default, `mysql`) switches the datasource to MySQL with the production driver
  (`mysql-connector-j` pinned to the compatibility catalog version) while generated test JVMs keep
  running on an embedded H2 through the new `application-test.yml` profile file
  (`@ActiveProfiles("test")`). Project fixture: `examples/projects/spring-boot-mybatis-mysql.yaml`.
  The data-scope provider (1.2.0) activates the same profile in its generated strategy test.
- `BuiltinPackageSeeder` now supports multiple built-in packages: per-package subdirectories
  (`builtin-packages/<type>/<package>/...`) are seeded as separate archives; the original
  single-package layout remains compatible. `FrozenAssetDriftTest` guards every built-in package
  against its authoring source in `examples/packages`.

### Frontend — package import UX

- Added a typed package-management API client (`src/api/packages.ts`): import, validate, enable,
  disable, rollback, version listing and tombstone deletion.
- Added the shared `PackageImportPanel` and integrated it into the Providers and Templates catalog
  pages, implementing the frozen wireframe flow: choose a ZIP → validation report (archive SHA-256,
  file/entry counts, diagnostics with severity and remediation) → the package is shown as
  `DISABLED` + `UNTRUSTED` → an explicit, audited `Enable` action → `ENABLED`/`USER_APPROVED`.
  Identical re-imports are labelled as such; failed imports show the error code and message; the
  panel states that V1 packages are declarative and ForgeX never executes package scripts.

### Deployment — Docker

- Added `Dockerfile` (multi-stage Maven build with a cached dependency layer, JRE 21 runtime with
  Maven for local-mode build verification, non-root user, `HEALTHCHECK` on
  `/api/v1/system/health`), `frontend.Dockerfile` (nginx serving the built SPA with history
  fallback and proxying `/api/` to the backend, `deploy/nginx-frontend.conf`), `docker-compose.yml`
  (default profile: local mode with SQLite on a persistent volume; `server` profile: PostgreSQL 16
  plus the nginx frontend) and `.dockerignore`.
- `docs/DEPLOYMENT_OPERATIONS.md` §4 now documents the deployment files, migration/backup notes and
  container resource limits. The Docker images have **not** been built in the development
  environment (no Docker daemon available); `docker compose build && up` must be validated in CI or
  on the deployment host before a release is cut.

### Security — test suite hardening

- Added `GeneratorSecurityTest` (core): package-declared output targets that escape the generation
  workspace (`../`, absolute, backslash) are rejected by manifest validation; YAML merge payloads
  with global tags (`!!javax.script…`) are blocked before execution; multi-document fragments
  cannot inject configuration keys (only the first document merges); hostile scalar values
  (embedded newlines, quote escapes, YAML indicators) round-trip as values and never materialize as
  sibling keys.
- Coverage now spans every mandatory V1 control in `docs/SECURITY.md`: archive safety
  (traversal/absolute/duplicate/bomb/limits — `ArchiveInspectorTest`), manifest injection
  (`ManifestValidatorTest`), output containment and value escaping (new), log redaction
  (`BuildLogSanitizerTest`), server-mode fail-closed (`ServerModeGuardIntegrationTest`), and the
  declarative-only package model (no executable package code by construction).

### Backend — artifact retention cleanup

- Added the scheduled retention sweeper (Sprint 5 known gap): `ArtifactRetentionCleaner` (core)
  deletes expired, unpinned artifacts in bounded batches (blob first, then the row; pinned
  artifacts are never removed); the repository and storage ports gained `findExpiredBefore`,
  `deleteById` and `delete`; a `@Scheduled` sweeper in `forge-app` runs hourly with a short
  initial delay and never takes the application down on failure.

### Verification (2026-12-08)

- **Backend `./mvnw clean verify`: BUILD SUCCESS, 156 tests, 0 failures, 0 errors, 2 skipped**
  (PostgreSQL Testcontainers without local Docker and the opt-in real-build test). New: Java Basic
  and MySQL-profile generation tests (`EnterpriseGenerationTest`), the multi-package seeder
  integration, security tests and retention-cleaner unit/JDBC tests.
- **Frontend**: lint, typecheck, Prettier, production build and **58 Vitest tests** pass
  (`PackageImportPanel.spec.ts` covers import reporting, the explicit enable step and failure
  rendering without an enable action).
- **Generated-project builds pending**: the Java Basic and MySQL-profile projects generate
  correctly through the API (both `COMPLETED`, file trees verified by the integration tests) and
  their Maven builds were attempted end to end, but the corporate proxy currently terminates TLS
  to Maven Central (and the enterprise firewall intercepts direct connections), so the final
  `mvn verify` for these two families could not complete on this machine. Running
  `mvn -B verify` inside the downloaded projects and then marking the families `verified` in the
  compatibility catalog (new catalogVersion) is the remaining acceptance step.

### Known gaps in Sprint 9

- Docker image builds are unverified locally (no Docker daemon); the compose files and health
  checks need one CI/deployment-host validation pass.
- The Java Basic and MySQL families are `declared` in the compatibility catalog; they become
  `verified` after the acceptance builds complete on a machine with working Central access.
- Rate limits for imports and generation (SECURITY.md §3) are not implemented yet; size/count
  limits are enforced instead.
- Release-version promotion (0.8.0/1.0.0 tags, published checksums) is a release-management step
  outside the repository work in this sprint.

## Sprint 8: RBAC and Data Scope Delivery

### Enterprise providers (examples) — now generated, built and behavior-verified

- Delivered the full MyBatis-Plus enterprise stack for real generation: `org.forgex.auth.sa-token`
  2.2.0 (MyBatis-Plus variant), `org.forgex.authorization.rbac` 1.2.0 (MyBatis-Plus mappers, admin
  API, Sa-Token `StpInterface`, permission cache invalidation, bootstrap) and
  `org.forgex.data-scope.mybatis-plus` 1.1.0 (all five row-level strategies through a MyBatis-Plus
  data-permission interceptor). Fixes applied while verifying them with real builds and runtime
  behavior:
  - The MyBatis-Plus template no longer pins a `@MapperScan` package; mappers register through
    MyBatis-Plus auto-configuration so providers can contribute `@Mapper` interfaces from any
    sub-package. The previous fixed `**.mapper` scan silently missed the Sa-Token and RBAC mappers
    and made generated projects fail on startup.
  - Provider-bundled schemas now drive SQL initialization: the Sa-Token and RBAC providers
    contribute `schema-sa-token.sql`/`schema-rbac.sql` and merge `spring.sql.init.schema-locations`
    into the application configuration (structured list merge). Previously the generated project
    had no tables for the seeded accounts, roles and permissions.
  - The data-scope interceptor is now a per-table `MultiDataPermissionHandler`: identity
    infrastructure tables (configured via the new `exemptTables` option, defaulting to the
    authentication and RBAC tables) are never scope-filtered, `@DataScopeIgnore` endpoints set a
    bypass flag so their queries run unscoped, and every other business query fails closed when no
    scope is resolved. Previously the fail-closed rule also intercepted the application's own
    authentication/RBAC queries (login itself returned 401) and `@DataScopeIgnore` had no effect.
  - `@SaCheckPermission` on the RBAC admin API now uses the literal `rbac:admin` code: annotation
    values are compile-time constants, so the previous `${...}` placeholder was checked verbatim
    and denied every request.
  - RBAC grants are idempotent (`grantRole`/`grantPermission` skip existing rows) instead of
    failing with a duplicate-key 500 on repeated calls.
  - `DataScopeConditionBuilder` is compatible with the JSqlParser shipped by
    `mybatis-plus-jsqlparser` 3.5.19 (5.4 AST): `Parenthesis` uses the list API and `IN` predicates
    render via `ParenthesedExpressionList`.
  - `org.forgex.authorization.rbac` 1.0.0 (JPA entities) no longer declares compatibility with the
    MyBatis-Plus template; it targets the JPA template only (authoring correction). The JPA
    variant's admin controller and idempotent grants received the same fixes.
- The data-scope provider now contributes a real behavior test into the generated project:
  `DataScopeStrategiesTest` seeds a demo table and asserts all five strategies (`all-data`,
  `current-department`, `department-and-descendants`, `explicit-department-set`, `own-records`),
  fail-closed behavior when no scope is set, and the identity-table exemption, through the actual
  MyBatis-Plus interceptor (`tests` slot contribution).
- Example fixtures bumped to the new package versions
  (`spring-boot-mybatis-sa-token-rbac.yaml`: template 1.1.0, sa-token 2.2.0, rbac 1.2.0,
  data-scope 1.1.0).

### Backend

- `EnterpriseGenerationTest.generatesMybatisProjectWithRbacAndDataScope` now asserts the schema
  resources, the merged `schema-locations` configuration, the auto-configured mapper entry point
  and the generated data-scope strategy test, so the fixes above stay regression-guarded in CI.

### Verification (2026-12-08)

- **Backend `./mvnw clean verify`: BUILD SUCCESS** (146 tests, 0 failures, 0 errors, 2 skipped,
  including the hardened enterprise generation test).
- **Enterprise project generated, built and verified end to end**: imported the MyBatis-Plus
  template 1.1.0 plus the three updated providers into a clean local instance, resolved the frozen
  fixture (`warning` with the acknowledged RBAC feature gap), generated `scoped-service` and built
  it with Maven 3.9.16/JDK 21 — `mvn verify` compiled the project and ran the generated
  `DataScopeStrategiesTest` (7/7: all five strategies, fail-closed, identity-table exemption)
  together with the generated `ApplicationTests`.
- **Generated-project runtime behavior verified over HTTP**: bootstrap created the `admin` account
  from `FORGEX_ADMIN_PASSWORD` and seeded roles/permissions; login issued a Sa-Token session;
  `GET /api/admin/rbac/roles` returned 200 for `admin` (granted `rbac:admin`); role and permission
  grants returned 204 and repeated grants stayed idempotent; a registered `tester` account granted
  `USER` + `user:read` could call the data-scope endpoint (200, `OWN_RECORDS` default) but was
  correctly `403` on the RBAC admin API; logout returned 204 and the revoked token was rejected
  with 401.

### Known gaps in Sprint 8

- The JPA + RBAC 1.0.0 combination resolves and renders (RBAC feature gap acknowledged); a real
  runtime RBAC behavior run against the JPA variant is not re-verified this sprint.
- The data-scope provider demonstrates strategies on a demo table contributed by its test;
  business tables and department trees remain the generated project's responsibility.
- The exempt-tables list defaults to the official identity tables; projects with custom identity
  schemas must extend it through configuration.
- Build verification, package import UX, Docker deployment and the V1 release candidate remain on
  the roadmap (Sprint 8 in the release plan).

## Sprint 7: Project Wizard

### Backend — wizard support APIs

- Added the project profile API (`GET/POST /api/v1/projects`, `GET/PUT/DELETE /api/v1/projects/{id}`):
  saved, schema-validated `ProjectSpec` drafts for the wizard, persisted in the `project_profile`
  table from the initial schema (`spec_json` + `spec_sha256`; `description`/`optimistic_version`
  columns are reserved for V1.1). Names are unique (`CONFLICT` on duplicates), ids are ULID-validated
  (`404` otherwise), and every write re-validates the spec against the frozen project-spec schema.
- Added `GET /api/v1/providers/{id}/configuration-schema` and
  `GET /api/v1/templates/{id}/parameters-schema`: the JSON Schema documents bundled inside installed
  packages, served for wizard configuration forms. Only the active enabled version is exposed;
  entries are read from the stored archive with strict path normalization (`..`/absolute/backslash
  rejected) and a 512 KiB cap; packages without a declared schema return 404. Schemas are served as
  data, never executed (ADR-013).
- New `PackageSchemaService` (core) with the archive-entry reader, `ProjectProfileService` and
  `JdbcProjectProfileRepository` (SQLite/PostgreSQL), wired in `forge-app`.

### Frontend — project wizard (`/create`)

- Replaced the placeholder with the live ten-step wizard in four visible phases (frozen
  `UI_WIREFRAMES.md` §3): Project type → Metadata → Runtime & build → Infrastructure → Capabilities
  → Providers → Configuration → Review → Preview → Generate.
- Template selection from the live catalog with project-kind/trust badges; metadata forms with
  schema-pattern hints (advisory only — backend validation stays authoritative); runtime step shows
  the compatibility catalog pins (Java 21, Maven 3.9.x) and blocks nothing on its own.
- Capability-first selection: infrastructure (database/cache/deployment) and other capabilities on
  separate steps, template-provided capabilities shown and locked, "selecting authentication never
  selects data scope" stated explicitly, single-primary rules shown per capability.
- Provider step lists enabled providers per selected capability with trust badges and
  primary/supporting selection; unassigned selections stay allowed and surface as resolver
  diagnostics instead of client-side blocks.
- Configuration step renders provider configuration and template parameter forms from the bundled
  JSON Schemas (defaults applied recursively; secrets remain environment references at runtime).
- Review step runs `POST /generations/resolve` and renders the resolver report with severity
  badges, impact, remediation, related selections and explicit acknowledgement checkboxes for
  warnings; blocked diagnostics disable generation. Preview step shows plan hash, template pins,
  file/dependency counts and outstanding diagnostics.
- Generate step creates the job (`clientRequestId` per attempt), polls to a terminal state and shows
  the artifact with download link, plan hash, SHA-256, expiry, derived file-tree preview and build
  command; failed/blocked jobs show their diagnostics with remediation.
- Drafts: save/update/load/delete named profiles from the wizard at any point after template
  selection; loading a profile restores the full draft including capability selections and
  configuration.
- Extracted the shared `GenerationPreviewPanel` component now used by both the generation history
  and the wizard result; the footer no longer advertises a stale sprint name.

### Verification (2026-12-08)

- **Backend `./mvnw clean verify`: 146 tests, 0 failures, 0 errors, 2 skipped** (PostgreSQL
  Testcontainers without local Docker and the opt-in real-build test). New: `JdbcProjectProfileRepositoryTest` (CRUD, ordering,
  exact-name matching, delete) and `ProjectWizardApiIntegrationTest` (profile lifecycle with unique
  names, duplicate-name `CONFLICT`, invalid-spec `VALIDATION_FAILED` on create and update, ULID
  `404`s, and the schema endpoints serving the builtin Sa-Token configuration schema and
  Spring Boot Web parameter schema).
- **Frontend**: lint, typecheck, Prettier, production build and **55 Vitest tests** pass. New
  `wizard-spec.spec.ts` (frozen step list, package-name derivation, spec assembly with sorted
  configuration keys, schema-default application) and `ProjectWizardView.spec.ts` (catalog
  rendering, full step walk to the resolver report, warning acknowledgement, blocked generation
  disabled, completed artifact with preview, draft saving).
- **Browser walkthrough (headless Edge, 1440 px)**: the ten steps were driven end to end against
  the packaged jar — template selection, metadata, runtime pins, infrastructure/capabilities
  pickers, Sa-Token provider assignment, schema-driven configuration, resolver review with two
  acknowledged warnings, plan preview and a `COMPLETED` generation showing the download link, plan
  hash, artifact SHA-256, nine-file preview (including the provider-contributed
  `SaTokenAuthenticationConfig.java`) and `mvn -B verify`; no console errors.
- **Wizard output builds for real**: the generated project ZIP was downloaded from the running
  instance and built with Maven 3.9.16/JDK 21 — `mvn verify` compiled it, started the generated
  `ApplicationTests` with the wizard-supplied Sa-Token configuration (`tokenName=forge-token`,
  `timeout=86400`, `tokenStyle=uuid`) and exited 0.
- HTTP smoke against the packaged jar: profile create/list with summary extraction, both schema
  endpoints, resolver `warning` outcome and the `CONFIG_INVALID` rejection path for configuration
  fields the provider schema does not declare.

### Known gaps in Sprint 7

- Generation jobs still complete synchronously inside the request; the wizard polls, so async
  workers slot in without UI changes.
- Build verification stays in the history detail panel; surfacing it inside the wizard result is
  future polish.
- The wizard offers the enabled catalog as-is; a curated "recommended stack" quick-start and the
  package import UX (Sprint 8) are not included.
- Profile names are unique by application rule (checked per write), not enforced by a database
  constraint; concurrent duplicate saves in one local instance are the only realistic race.

## Sprint 6: Build Verification and Enterprise Providers

### Backend — build verification

- Added the build verification domain (`BuildVerificationStatus`, records, policy), ports
  (`BuildVerifier`, `BuildVerificationRepository`, `BuildLogStore`) and `BuildVerificationService`:
  explicit action only, completed jobs only, artifacts never mutated, audit events per attempt.
- Added `LocalProcessBuildVerifier`: extracts the artifact into a fresh temp workspace (entry-count
  and path-escape checks), runs the configured build with a scrubbed environment (only
  `JAVA_HOME`/proxy/`PATH` etc. forwarded), strict timeout, capped stdout/stderr capture,
  process-tree termination and unconditional workspace cleanup. Maven is resolved from an explicit
  path, `MAVEN_HOME`/`M2_HOME`, or `PATH`; an optional settings file is injected via `-s`.
- Added `BuildLogSanitizer`: redacts credentials in URLs, bearer/authorization headers,
  password/token/API-key pairs, common token formats, platform workspace paths, and truncates
  oversized logs (head+tail).
- Added `BuildVerificationController`: `POST /generations/{id}/verify-build` (202) and
  `GET /generations/{id}/build-verification`; JDBC repository and filesystem log store.
- Local mode now reports `buildVerification.enabled=true`, isolation `subprocess`; server mode still
  rejects verification (`BUILD_VERIFICATION_UNAVAILABLE`) until a sandbox worker exists (ADR-016).

### Examples — enterprise providers and templates

- Added the complete `org.forgex.auth.sa-token` 2.0.0 provider: real login (BCrypt verification,
  Sa-Token session), logout with revocation, registration/password change with policy, failed-login
  lockout, exception→401/403 mapping and a first-run administrator bootstrap
  (`FORGEX_ADMIN_PASSWORD` or one-time random password). Declared features cover the full
  authentication baseline.
- Added the `org.forgex.template.spring-boot-jpa` template: Spring Data JPA + embedded H2 as
  template-provided `orm` and `database` capabilities, with slots for provider contributions.
- Added `examples/projects/spring-boot-jpa-sa-token.yaml` and a provider conformance fixture.
- Catalog: added `h2` (2.3.232, Boot-managed) and marked `orm`/`database` as satisfiable by a
  template (they may be structurally provided, while data scope remains provider-only).
- Documented the FreeMarker literal-`${...}` escaping rule (`${"$"}{...}` or `<#noparse>`) in the
  template spec and example README.

### Frontend

- The generation history detail panel now shows and runs build verification: status badge,
  command, exit code, duration and a collapsible sanitized log excerpt.

### Verification (2026-12-07)

- **Backend `./mvnw clean verify`: 137 tests, 0 failures, 0 errors, 2 skipped** (PostgreSQL
  Testcontainers and the opt-in real-build test without Docker/network). New unit tests:
  `BuildLogSanitizerTest`, `BuildVerificationServiceTest` (success, server-mode rejection, non-
  completed and unknown jobs, verifier crash).
- **Real build verification exercised end-to-end**: `BuildVerificationIntegrationTest` (opt-in via
  `FORGEX_IT_BUILD_VERIFY=true`) generated a project, ran Maven in the sandboxed workspace and
  recorded `PASSED`/exit 0 and `BUILD SUCCESS`; also verified live through the HTTP API against the
  packaged jar (`PASSED`, 6.4 s).
- **Enterprise project built and run for real**: imported the JPA template and full Sa-Token
  provider, generated `secure-service`, then `mvn verify` compiled it, ran the generated
  `ApplicationTests` (1/1) and produced a jar. Booting the jar demonstrated the full auth lifecycle:
  unauthenticated `/api/**` → **401**, login returned a token, an authenticated request passed the
  interceptor, logout → **204**, and the revoked token → **401**.
- **Frontend**: lint, typecheck, Prettier, production build and **36 Vitest tests** pass.

### Known gaps in Sprint 6

- RBAC and MyBatis-Plus Data Scope providers are **not** delivered in this sprint. The architecture
  keeps them as distinct capabilities/providers (ADR-004, ADR-009); the authentication provider
  explicitly does not claim them. They remain on the roadmap.
- The full provider targets the JPA templates; a MyBatis-Plus variant is a separate provider.
- Build verification runs in-process in local mode; per-template CPU/memory limits rely on the OS
  and a wall-clock timeout.
- Server-mode build verification remains disabled pending a container sandbox worker.

## Sprint 5: Web Workflow (Generation Jobs, Preview, Download)

### Backend

- Added generation job persistence: `V003` migration extends `generation_job` with
  `diagnostics_json` and `report_storage_key`; job rows, immutable plan snapshots and generated
  artifacts are stored with dialect-aware timestamps.
- Added `GenerationJobService`: create (resolve → persist plan snapshot → render → package),
  idempotent by `clientRequestId`, `BLOCKED`/`FAILED` persistence with diagnostics and audit
  events, synchronous completion behind the frozen `202 Accepted` contract.
- Added preview derived read-only from the immutable plan snapshot + artifact: file tree, bounded
  content for the first 20 files, dependency/capability tables, diagnostics, configuration
  checklist, environment requirements and build command.
- Added download with `Content-Disposition` and `X-Artifact-SHA256`, expiration handling
  (`ARTIFACT_EXPIRED`), and the generation report endpoint.
- Added `POST /api/v1/generations`, `GET /api/v1/generations`, `GET /api/v1/generations/{id}`,
  `…/preview`, `…/download`, `…/report`; ULID path validation returns 400 for malformed ids and 404
  for unknown jobs.
- Added `FileSystemGeneratedArtifactStore` with platform-generated keys and traversal-checked reads.
- JDBC adapters: `JdbcGenerationJobRepository`, `JdbcPlanSnapshotRepository`,
  `JdbcGeneratedArtifactRepository`.

### Frontend

- Replaced the Generation History placeholder with a live view: status filter, pagination, job
  table (project, template version, status, created, artifact size), ZIP download links, and a
  side panel with plan hash, artifact SHA-256, diagnostics/remediation and the plan preview
  (expandable important files, build command). Blocked jobs show their error banner and request
  no preview.

### Verification (2026-12-07)

- **Backend `./mvnw clean verify`: 127 tests, 0 failures, 0 errors, 1 skipped** (PostgreSQL
  Testcontainers without local Docker). New `GenerationWorkflowTest` covers create→detail→preview
  →download→report, idempotency by client request id, blocked-job persistence and conflict on
  download/preview, list filtering/pagination, and 400/404 id handling.
- **Frontend**: lint, typecheck, Prettier, production build and **35 Vitest tests** pass
  (`GenerationHistoryView.spec.ts` covers list rendering, preview loading, blocked jobs, empty and
  error states).
- Live smoke on the packaged jar: created a COMPLETED job from the frozen fixture, fetched detail,
  preview (9 files, `mvn -B verify`), download (ZIP 4.9 kB, SHA-256 header) and report; history page
  in Edge at 1440 px showed the job with a working ZIP link and file preview, no overflow.

### Known gaps in Sprint 5

- Jobs run synchronously inside the request. The API shape is async-ready, but a worker queue and
  long-running job polling are not implemented.
- The wizard (Sprint 7 in the release train) is still a placeholder; project specs are supplied via
  the API for now.
- Build verification (`POST /generations/{id}/verify-build`) is Sprint 6 scope; server mode remains
  fail-closed.
- Artifact retention cleanup is recorded per artifact (`expires_at`) but no scheduled cleanup job
  exists yet.

## Sprint 4: Generator

### Backend

- Added the deterministic generation engine (`dev.forgex.core.generator`):
  - restricted FreeMarker renderer: string templates only, no API built-ins, no class resolution,
    no includes, bounded output size, machine number format (no locale digit grouping) and plain
    boolean format so generated YAML stays parseable on any locale;
  - plain-Java rendering model (project fields, normalized parameters, provider configuration,
    resolved dependencies, environment requirements) — no framework objects exposed;
  - provider configuration and template parameters validated against the package-bundled JSON
    Schemas with recursive default application; invalid values block generation (`CONFIG_INVALID`);
  - provider contributions by slot kind: rendered files (`create`/`replace` with base-file
    requirement), YAML config fragments (structured deep merge, lists deduplicated, scalar
    conflicts block via `CONFIG_MERGE_CONFLICT`), documentation managed blocks appended with
    unique begin/end markers;
  - Maven POM dependency injection through a secure namespace-aware DOM parser (DOCTYPE and
    external entities disabled); hard-coded template POM versions that conflict with the plan
    block generation (`POM_DEPENDENCY_CONFLICT`);
  - plan-inventory verification: rendered files must exactly match the plan's file list
    (`PLAN_FILE_MISMATCH`), with per-file/total/ZIP size limits and `OUTPUT_PATH_INVALID`
    containment checks on every expanded path;
  - deterministic report (`forgex-generation-report.json`) with plan hash, package digests,
    dependency list, diagnostics and per-file SHA-256 checksums;
  - ZIP assembly via the deterministic ZIP builder (sorted entries, fixed 1980 timestamps) so the
    same plan produces byte-identical archives.
- Plan schema extended additively: optional `parameters` on the plan and optional `configuration`
  per resolved capability, so the generator renders with exactly the frozen inputs.
- Added the `Generator` bean wiring in `forge-app`.

### Verification (2026-12-07)

- **Backend `./mvnw clean verify`: 122 tests, 0 failures, 0 errors, 1 skipped** (PostgreSQL
  Testcontainers without local Docker). Includes `GeneratorTest` (deterministic byte-identical
  ZIP, POM/YAML merge, managed documentation blocks, config defaults and invalid-config blocks,
  file-collision plan block) and `GeneratorEndToEndTest` (frozen fixture → resolver → generator →
  ZIP with report entry).
- **Real Maven verification of the generated project**: the generated Spring Boot Web project (with
  the Sa-Token provider) was extracted from the smoke ZIP and built with Maven 3.9.16/JDK 21 —
  `mvn verify` compiled the project, ran the generated `ApplicationTests` (1/1 passed) and
  produced the executable jar; the generated application then **started successfully** on a local
  port (Spring Boot 3.5.16 + Sa-Token 1.46.0).
- Frontend unchanged in Sprint 4 (catalog pages from Sprint 3; 30 Vitest tests remain green).

### Known gaps in Sprint 4

- Generation is engine-level only: HTTP job creation, persistence, preview and ZIP download APIs
  plus history are the web-workflow sprints (Sprint 5-6) per the roadmap.
- YAML lists merge by concatenation with dedupe; key-level list strategies (replace/append
  policies per key) can be added later if providers need them.
- FreeMarker rendering runs in-process with bounded output; a hard per-template timeout is not
  enforced (recursion-free string templates keep runtime bounded) and can be added with the
  preview API if needed.

## Sprint 3: Resolver

### Backend

- Added the official capability registry: `catalog/capabilities.yaml` (34 capabilities) is seeded
  into `capability_definition` on startup, idempotent per catalog version.
- Added the compatibility catalog snapshot store: `catalog/compatibility.yaml` is published to
  `compatibility_catalog` with canonical JSON + SHA-256; a newer catalog version moves the ACTIVE
  flag, and `GET /api/v1/compatibility` serves the active pins, licenses and project families.
- Added deterministic version-range parsing (`exact`, `x`-wildcard, `^`, `~`, comparator sets,
  prerelease rules) used for template/provider selection — no silent arbitrary version choice.
- Added the Resolver engine:
  - template resolution by id + range among enabled/valid versions (highest SemVer, info
    diagnostic when a range had multiple candidates);
  - capability satisfaction: template-provided structural capabilities, explicit primary/supporting
    selections, single-primary enforcement, supporting policy, capability-implementation checks;
  - provider requirement expansion to a fixed point with implied providers (info) and
    unsatisfied/ambiguous/cycle-style blocks (`PROVIDER_REQUIREMENT_*`);
  - feature coverage: baseline gaps → warning (`CAPABILITY_FEATURE_GAP`), template-required features
    → blocked (`CAPABILITY_FEATURE_REQUIRED`);
  - declared provider conflict rules mapped to blocked/warning diagnostics;
  - dependency resolution through catalog `versionRef` keys with same-coordinate version-conflict
    detection, deduplication and uncataloged-version blocking (`UNCATALOGED_VERSION`) unless the
    operator explicitly allows uncataloged versions;
  - selection compatibility checks (Java, template id, build system — Gradle blocked in V1);
  - slot/output planning: provider `requiresSlots`, strategy↔slot-kind matching, `${packagePath}` /
    `${artifactId}` expansion, path validation, create collisions and replace-without-base blocks;
  - compatibility family status: `blocked` → blocked, `declared` → `COMPATIBILITY_UNVERIFIED`
    warning, missing family → warning.
- Added the immutable GenerationPlan: deterministic JSON with template/provider digests, capability
  table, dependency provenance, sorted file plan, slots, diagnostics, build metadata, environment
  requirements and acknowledged warnings. The plan hash is SHA-256 over canonical JSON excluding
  `planId`/`createdAt`; repeated runs produce the same hash.
- Added `POST /api/v1/generations/resolve` (JSON Schema-validated spec, structured
  valid/warning/blocked result with plan hash), `GET /api/v1/capabilities` (paged/filterable by
  domain/status) and `GET /api/v1/compatibility`.
- Added JDBC capability/compatibility repositories and capability-based enabled-provider lookup.
- Added `ForgeX canonical JSON` usage for plan hashing and catalog snapshot digests.

### Frontend

- Replaced the Capabilities placeholder with a live catalog page: domain/status filters, selection
  rules (single primary / supporting), satisfaction mode, release badge and baseline feature
  chips; errors/empty states remain inline and actionable.

### Contracts and docs

- `ResolutionResult.template`, `projectKind` and `buildSystem` are now explicitly nullable for
  unresolvable-template blocks (additive v1 response relaxation, documented in `API_CONTRACT.md`).
- Resolver rules document updated with the executed conformance tests.

### Verification (2026-12-07)

- **Backend `./mvnw clean verify`: 118 tests (Sprint 3 scope), 0 failures, 0 errors, 1 skipped**
  (PostgreSQL Testcontainers without local Docker; CI executes with Docker). Includes:
  - `VersionRangeTest` (grammar, prereleases, invalid input),
  - `ResolverScenarioTest` (valid plan + feature-gap warning, dual-primary block, Gradle block,
    unknown capability, acknowledgements),
  - `ResolverIntegrationTest` (seeded catalogs 34 items, compatibility endpoint, fixture resolves to
    a warning plan with `spring-boot-starter-web:3.5.16` and `sa-token:1.46.0`, stable plan hash,
    schema-violation 400, blocked template),
  - `GenerationPlanSchemaTest` (plan validates against the frozen generation-plan JSON Schema),
  - `FrozenAssetDriftTest` (schema/catalog/builtin copies byte-identical to authoring sources).
- **Frontend**: lint, typecheck, Prettier, production build and **30 Vitest tests** pass.
- Live smoke: catalog seeding logs (34 capabilities, active compatibility catalog), and endpoints
  (`/capabilities`, `/compatibility`) verified against the packaged jar.

### Known gaps in Sprint 3

- The resolver result is not persisted as a generation job yet; preview/download/build verification
  arrive with the generator and history sprints (Sprints 4–6).
- Capability/provider compatibility ranges are enforced via enabled/valid package checks, Java,
  template ids and build system; full version-range cross-checks between providers/templates and
  the platform version are minimal until the generator sprint hardens them.
- Wizard/review UI for resolver diagnostics is Sprint 5/7 scope; the API is authoritative today.
- Server mode remains fail-closed until authentication lands.

## Sprint 2: Package Registry

### Backend

- Added the package registry domain: installed provider/template version records with immutable
  `(id, version)` identity, per-file SHA-256 inventories, provenance (`UPLOAD`/`BUILTIN`; `GIT`
  reserved for V1.1) and append-only audit events.
- Added the archive safety pipeline: size/entry/per-file/total limits, compression-ratio bomb
  detection, CRC integrity checks, path character-set enforcement, traversal/absolute/backslash/
  duplicate-path rejection — no disk extraction, no symlink materialization (ADR-013).
- Added manifest validation: JSON Schema v1 for provider and template manifests plus the semantic
  rules a schema cannot express.
- Added the import use case with canonical-manifest hashing, immutability enforcement with
  identical-content idempotency, and atomic installation (package row + file inventory + provenance
  + audit).
- Added the lifecycle use cases: enable (single active version per package id, trust upgrade),
  disable, rollback, logical tombstone, re-validation with auto-disable on INVALID.
- Added JDBC repositories (SQLite/PostgreSQL) with V002 migration (`capabilities_json`,
  `tombstoned`), the filesystem package blob store and the package/catalog REST endpoints.
- Added builtin official sample packages (Sa-Token provider, Spring Boot Web template), seeded
  OFFICIAL + ENABLED and idempotent across restarts.

### Frontend

- Live Templates and Providers catalog pages with search, filters, trust/lifecycle badges,
  pagination and honest empty/error states.

### Verification (2026-12-07)

- Backend `./mvnw clean verify` — 98 tests, 0 failures, 1 skipped (PostgreSQL Testcontainers
  without local Docker).
- Frontend — 28 Vitest tests plus lint/typecheck/build/Prettier.
- Live smoke: packaged jar seeding, provider ZIP import (DISABLED + UNTRUSTED), idempotent
  re-import, enable/rollback/revalidate lifecycle, restart seeding skip.

## 2026-12-05 — Sprint 1: Platform Foundation

- Backend modular-monolith skeleton (`forge-common`, `forge-core`, `forge-repository`,
  `forge-storage`, `forge-api`, `forge-app`, `forge-test`).
- SQLite and PostgreSQL migrations with checksummed JDBC migration runner.
- API envelope, trace ID propagation, validation/exception handling, security headers.
- Health, system info and storage diagnostics endpoints; read-only safe settings view.
- Vue 3 dashboard, navigation and diagnostics views with typed API client.
- Server-mode fail-closed guard until authentication is implemented.

## 2026-12-05 — Sprint 0: Specification Freeze

- Added JSON Schema v1 for provider manifests, template manifests, capability catalog,
  compatibility catalog, project specification and generation plan.
- Added official capability taxonomy and pinned compatibility catalog (Java 21, Spring Boot 3.5.16,
  Maven 3.9.16, Node 22.14.0).
- Added domain model, resolver rules/diagnostics, API contract and OpenAPI 3.1 draft.
- Added declarative Sa-Token provider example, Spring Boot Web template with slots, project fixture
  and conflict fixtures.
- Added ADR-011 through ADR-025 and resolved all Sprint 0 open decisions.
- Added development standards, EditorConfig, Git attributes and CI workflow.
- Validated all schemas, catalogs, example manifests and the OpenAPI document; these checks are now
  automated as backend contract tests.