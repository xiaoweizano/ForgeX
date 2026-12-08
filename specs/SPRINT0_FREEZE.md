# Sprint 0 Freeze Record

**Status:** Frozen  
**Date:** 2026-12-05  
**Baseline:** planning-baseline-1.0 -> sprint-0-frozen  
**Scope:** specifications, schemas, compatibility baseline, example packages, ADRs, coding
standards and CI. No product feature implementation is part of Sprint 0.

## 1. Deliverables

| Sprint 0 deliverable | Artifact |
|---|---|
| Provider and template manifest schemas | `schemas/manifest/provider-manifest.schema.json`, `schemas/manifest/template-manifest.schema.json` |
| Capability taxonomy | `catalog/capabilities.yaml`, `schemas/catalog/capability-catalog.schema.json` |
| Compatibility matrix | `catalog/compatibility.yaml`, `schemas/catalog/compatibility-catalog.schema.json`, `specs/COMPATIBILITY_BASELINE.md` |
| Project specification and plan schemas | `schemas/generation/project-spec.schema.json`, `schemas/generation/generation-plan.schema.json` |
| Domain model | `specs/DOMAIN_MODEL.md` |
| Resolver rules and diagnostics | `specs/RESOLVER_RULES.md` |
| API contract draft | `specs/API_CONTRACT.md`, `specs/openapi/forgex-v1.yaml` |
| UI wireframes and flow baseline | `specs/UI_WIREFRAMES.md` (Sprint 1 shell/dashboard/settings are implemented from it) |
| Security threat model and mandatory controls | `docs/SECURITY.md` (baseline), ADR-013..019, ADR-022 |
| ADRs and resolved open decisions | `specs/DECISIONS.md` ADR-011..025 and resolved-decision table |
| Sample Sa-Token provider representation | `examples/packages/providers/sa-token/` |
| Template with provider slots | `examples/packages/templates/spring-boot-web/` |
| Resolver conflict fixtures | `examples/conflicts/` |
| Project input fixture | `examples/projects/spring-boot-web-sa-token.yaml` |
| Schema usage and semantic rules | `schemas/README.md` |
| Coding standards | `docs/DEVELOPMENT.md`, `.editorconfig`, `.gitattributes` |
| CI | `.github/workflows/ci.yml` |

## 2. Phase 0 exit criteria

| Criterion | Evidence | Status |
|---|---|---|
| A sample Sa-Token provider can be represented declaratively | `examples/packages/providers/sa-token/provider.yaml` validates against the provider schema; contributions, config schema, dependency refs and compatibility are declared | Met (specification level) |
| A template can expose slots for provider contributions | `examples/packages/templates/spring-boot-web/template.yaml` declares dependency, config, source, resource, test and documentation slots; provider contributions validate against them | Met |
| Resolver can explain a known conflict | `specs/RESOLVER_RULES.md` diagnostics catalog plus `examples/conflicts/dual-primary-authentication.yaml` and `data-scope-without-mybatis-plus.yaml` define exact codes, severity, message and remediation | Met (spec level; executable evidence lands with Sprint 3 resolver tests) |
| Team agrees on V1 scope and acceptance criteria | Scope unchanged from `docs/PRODUCT.md`; gates remain `docs/TESTING_ACCEPTANCE.md`; choices frozen in `specs/DECISIONS.md` | Frozen; changes require an ADR |

## 3. Frozen decisions

All open items from the initial `DECISIONS.md` were resolved. The most consequential:

- Java 21 + Spring Boot 3.5.16, Maven 3.9.16, Node 22.14.0.
- Manifest schema v1 with fail-closed unknown fields; no package signatures in V1.
- Package trust: OFFICIAL / USER_APPROVED / UNTRUSTED; imports are disabled and untrusted until
  explicit enablement. Server-mode enabling requires an administrator.
- ZIP import only in V1; Git import is V1.1.
- Local mode has no platform login and binds to loopback; server mode requires authentication and
  fails closed until it exists.
- Build verification: constrained local subprocess; disabled in server mode until a sandbox worker.
- Artifact retention: 30 days by default; metadata forever; referenced package blobs protected.
- In-house checksummed JDBC migrations; Flyway/Liquibase not used in V1.
- No template inheritance or file-level conditionals in V1.
- Central compatibility catalog; no floating or uncataloged generated dependency versions by
  default.
- Deterministic generation: canonical JSON plan hash, sorted inventories, fixed ZIP timestamps.

## 4. Validation performed

On 2026-12-05:

- All six JSON Schemas compile as JSON Schema 2020-12 documents.
- `catalog/capabilities.yaml` validates against the capability catalog schema (34 capabilities,
  unique IDs).
- `catalog/compatibility.yaml` validates against the compatibility catalog schema; every
  `versionRef` used by the example packages exists.
- Both example package manifests validate against their schemas.
- Semantic checks pass: example sources exist, provider contributions target declared slots, file
  contributions have targets, non-file contributions do not, capability references exist.
- Project specification fixture and both conflict-fixture specs validate.
- `specs/openapi/forgex-v1.yaml` parses and validates as OpenAPI 3.1, including external schema
  references to `schemas/generation/`.

These checks are reproducible via the backend contract tests introduced in Sprint 1 and the commands
in `docs/DEVELOPMENT.md`.

### Sprint 1 implementation evidence (2026-12-05)

- `backend: ./mvnw clean verify` — 61 tests, 0 failures, 0 errors, 1 skipped (PostgreSQL
  Testcontainers test skipped locally because Docker is unavailable; CI executes it when Docker is
  present). Includes Spotless, Enforcer, JaCoCo, ArchUnit and the schema contract suite.
- `frontend: npm run lint && npm run typecheck && npm run test -- --run && npm run build` — 20
  Vitest tests passed; lint, typecheck, Prettier and production build clean.
- Live smoke test against the packaged backend and Vite dev server: health/info/storage/settings
  envelopes, trace ID propagation, security headers, Vite `/api` proxy, desktop and 390 px mobile
  rendering, navigation and local OpenAPI document.
- Tooling note: formatting is performed by Spotless 3.12.0 with Palantir Java Format 2.103.0
  (google-java-format was replaced during Sprint 1 because its Maven/JDK integration failed); the
  compatibility catalog records the formatter actually used.

## 5. Deliberate deferrals

- Executable resolver implementation and executable conformance fixtures: Sprint 3.
- Package import pipeline, archive safety, trust lifecycle: Sprint 2.
- Official Java Basic / Spring Boot / MyBatis-Plus / JPA / enterprise packages: Sprint 4-6.
- Git package import: V1.1.
- Signatures and publisher identity: future schema/release.
- Server authentication and team roles: later sprint / V2.
- Generated-project build verification evidence and promotion of matrix entries from `declared` to
  `verified`: Sprints 4-6 and V1 release gate.

## 6. Change control

Any change to a frozen schema, ADR, compatibility pin, trust rule, resolution rule or API
compatibility rule requires:

1. an ADR entry in `specs/DECISIONS.md` describing evidence and migration impact;
2. schema/catalog version handling as described in `schemas/README.md`;
3. updated contract tests and documentation;
4. a CHANGELOG entry.

Sprint 1 starts from this baseline.