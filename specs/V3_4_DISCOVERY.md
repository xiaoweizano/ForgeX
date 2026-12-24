# V3.4 Discovery & Architecture Review — Polyglot depth and browser-side generation

Status: review document for the V3.4 phase. The roadmap gates every phase behind discovery and
architecture review; this document is that review, and the decision is recorded as ADR-048 in
`specs/DECISIONS.md`.

## 1. Goals and non-goals

Goals for the next phase:

- Complete the CRUD scaffolding matrix for the Go family (the only remaining service family
  without a scaffolder) on the same language-neutral plan block.
- Extend generated client SDKs beyond TypeScript: Python and Go clients derived from the same
  resolved scaffolding/OpenAPI model, so Java APIs ship clients for other ecosystems.
- Add a browser application project family (static TypeScript SPA) as a first-class template with
  its own slots and a real npm build/test smoke — giving the platform a frontend target beyond
  service scaffolds.
- Keep the honest toolchain boundary: families stay `declared` until a trustworthy distribution
  compiles generated projects; output for such families is verified with content assertions and
  `gofmt`-level parsing, never claimed as a `go test` pass.

Non-goals for this phase:

- No new JVM/CLR toolchains (.NET, Quarkus, Micronaut); each needs a validated dependency/toolchain
  matrix first.
- No new engine concepts: CRUD generators and SDK clients remain ordinary family/template-scoped
  providers; a frontend family is a template + catalog family (the V3.0 extension point).
- No package code execution, no network access during generation, no CI/Docker/registry calls.
- Host-only release drills (PostgreSQL rollback, Docker clean install) stay tracked in
  `roadmap/RELEASE_PLAN.md` and are not part of this phase.

## 2. What already exists (inventory)

| Capability | State |
|---|---|
| CRUD scaffolding | `crud-jpa` (Java/JPA), `crud-node` (TypeScript, Node service + event blueprint) and `crud-python` (Python) consume the plan's `scaffolding` block. `scaffoldingTypes` mappings exist for the 8 Java families, `node-ts-service`, `node-ts-event-service` and `python-pytest-service`. **The Go family (`go-http-service`) declares no `scaffoldingTypes` and has no CRUD provider.** The Kotlin family is a plain JVM service with no web/ORM template, so it has no scaffolder. |
| Client SDK generation | `org.forgex.sdk.api-client` (`api-sdk` capability) renders `sdk/openapi.yaml` plus a typed **TypeScript** client for the seven Spring Boot web templates, deriving contract types from the plan's normalized `sqlType` values. No Python or Go clients exist. |
| Project families | 13 catalog families: 8 Java templates, `kotlin-gradle-service`, `node-ts-service`, `node-ts-event-service`, `python-pytest-service`, `go-http-service`. **No browser/frontend application family.** |
| Observability | `metrics` is active with opt-in providers for Node (service + event blueprint), Python and Go; Java uses template Actuator. `distributed-tracing` remains `planned` (no provider). |
| Toolchain verification | Node 22 + TypeScript 5.8.3, Python 3.12 + pytest 8.3.4 and Maven/Gradle families have real smokes. **The local Go 1.27.5 toolchain cannot compile its own standard library** (`textflag.h`/cgo errors, recorded in Sprint 77/93), so Go output is verified by `gofmt -e` and content assertions only; the Go family stays `declared`. |

## 3. Target architecture

1. **Go scaffolding is family data, like Node and Python.**
   `go-http-service` gains `scaffoldingTypes` (`language: go`; string/uuid/date/timestamp → `string`,
   int/long → `int`, decimal → `float64`, boolean → `bool`; generic SQL types). A `crud-go`
   provider scoped to the Go family renders per table a typed struct, an in-memory store, a
   validating service and a `_test.go` suite under `cmd/service/crud/`, plus a README block.
   Existing plans stay byte-identical (golden tests); Go family status stays `declared` until the
   toolchain problem is resolved.
2. **Cross-language SDK clients share one derivation.**
   The OpenAPI contract and every client SDK are rendered from the same plan `scaffolding` block
   (never a second source of truth). The `api-sdk` provider family grows Python and Go client
   packages under `sdk/python/` and `sdk/go/` next to the existing `sdk/typescript/`, each with its
   own `README`/package metadata; capability selection stays `api-sdk` (one selection produces the
   contract plus the configured/available language clients). Cross-language contract tests assert
   that all clients cover the same table/column operations.
3. **The browser application is a project family.**
   A new `web-typescript-app` family ships a built-in template for a static TypeScript browser
   application with zero runtime dependencies: pinned TypeScript dev dependencies, a minimal HTML
   shell, a DOM-independent application module with a `node:test` suite (so tests run without a
   browser), and the same standard slots (`source`, `tests`, `documentation`, `ci`, `deploy`,
   `sdk` as applicable). Catalog family + `projectKind` additive schema value + built-in/examples
   template + wizard/template kind hints, verified by a real `npm install && npm test` smoke.
4. **Toolchain honesty is a gate.**
   Every new provider/family declares its compatibility and joins the harness. Output for families
   whose toolchain cannot run locally is checked structurally (`gofmt -e`, schema/content
   assertions) and the limitation is recorded in CHANGELOG/RELEASE_PLAN — never presented as a
   toolchain test pass.

## 4. Invariants and gates for every V3.4 sprint

- Existing Java/Node/Python plans stay byte-identical (golden-plan tests); `planHash` semantics
  unchanged; catalog changes additive (`scaffoldingTypes`, family entries).
- New outputs stay deterministic (byte-identical ZIP tests) and declarative.
- Every provider is family- and template-scoped; every new family/provider gains a harness fixture.
- SDK clients derive only from the resolved plan model; contract tests compare languages.
- No package code execution; no network calls during generation.

## 5. Risks and mitigations

| Risk | Mitigation |
|---|---|
| Go toolchain cannot compile generated output locally | Keep Go family `declared`; verify with `gofmt -e`, package/stdlib-only code and content assertions; document the open toolchain item. |
| Client SDKs drift between languages | One derivation (plan `scaffolding`/OpenAPI); a cross-language contract test asserts identical tables, endpoints and field sets. |
| Frontend family adds dependency/bundler surface | Zero runtime dependencies, pinned TypeScript + `node:test`, DOM-free tests, real `npm install && npm test` smoke. |
| Scope creep across ecosystems | Slices stop after Go CRUD, Python/Go SDK clients and the frontend family; further languages stay adoption-driven. |

## 6. Proposed sprint slices

- **Sprint 96 (this document + ADR-048):** discovery & architecture review accepted.
- **Sprint 97 — Go CRUD scaffolding:** `go-http-service` `scaffoldingTypes` + `crud-go` provider
  (struct, store, service, `_test.go`), harness fixture, tests including `gofmt -e` checks.
- **Sprint 98 — Python and Go SDK clients:** extend the API SDK provider outputs with
  `sdk/python/` and `sdk/go/` clients derived from the same scaffolding model, with cross-language
  contract tests and real smokes where the toolchain is healthy.
- **Sprint 99 — frontend application family:** new `web-typescript-app` family + built-in template
  + catalog/schema/kind wiring + real npm smoke + harness fixture.
- **Sprint 100+ (adoption-driven):** distributed-tracing provider, further blueprints; host-only
  release drills remain in `roadmap/RELEASE_PLAN.md`.