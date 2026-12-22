# V3.0 Discovery & Architecture Review — Multi-language, multi-framework generation

Status: review document for the V3.0 phase. The roadmap gates every phase behind discovery and
architecture review; this document is that review. It inventories where the platform is
Java-coupled today, defines the adapter model that generalizes it, and proposes the sprint
slices. The decision is recorded as ADR-044 in `specs/DECISIONS.md`.

## 1. Goals and non-goals

Goals:

- Generate complete, buildable projects in languages other than Java without weakening the core
  model (profile → template/provider → resolver → plan → render → verify).
- Keep the existing Java catalog, resolver behavior and generated output byte-for-byte stable —
  V3.0 is additive; nothing existing may regress.
- Keep every V1/V2 invariant: deterministic generation, declarative packages only (no arbitrary
  execution), explicit enable/trust flow, server-side validation, audit.

Non-goals:

- No microservice split (ADR-002 modular monolith stays).
- No marketplace monetization (V2.2 scope note still applies).
- No per-language rewrite of the resolver or policy engine; they stay language-neutral already
  except for the two Java-specific seams found below.
- No AI assistance (V3.1) and no schema-driven CRUD (V3.2) in this phase.

## 2. Where the platform is Java-coupled today (contract inventory)

| Seam | Location | Coupling |
|---|---|---|
| Project family semantics | `CompatibilityCatalog.projectFamily(projectKind)` (forge-core resolver) | Families carry `springBootVersion`, `blocked`/`verified` flags; resolver reads them directly. |
| Build verification plan | `Resolver` plan output | Build command is hard-coded `mvn -B verify` plus `javaVersion`; ADR-016 allows Maven/Gradle subprocess only. |
| Closed project kinds | `PackageCatalogController.PROJECT_KINDS`, wizard UI lists | Java kinds (java-basic … spring-boot-enterprise) validated as a fixed set in API and UI. |
| Slot merge adapters | `maven-dependencies` (XML merge), `config-yaml`, `config-properties` | `config-*` adapters are language-neutral; the Maven XML adapter is JVM-specific but harmless when unused. |
| Identifier escaping | Template files and TEMPLATE_SPEC §5 | Java identifier/XML escaping guidance lives with Java templates, not in the engine — acceptable, must stay there. |
| Compatibility catalog | `catalog/compatibility.yaml` | `platform.java` and `platform.build.maven` are first-class; `node` exists already (agent tooling). `artifacts` are Maven coordinates with `versionRef` consumers. |
| Capability catalog | `catalog/capabilities.yaml` | Capability semantics (e.g. `web`, `authentication`) assume a JVM servlet stack in their standard/baseline features. |
| Trust/policy/reviews/catalog metadata | policy engine, signing, reviews, curated, registries | Already language-neutral (operate on package ids and manifests). No change needed. |

## 3. Target architecture

**Language families and toolchain adapters behind stable core contracts (ADR-044).**

1. **Project family is the extension point, not the language.** `projectKind` stays the single
   discriminator. A new language arrives as a new project family (e.g. `node-ts-web`,
   `python-fastapi`, `go-gin`, `kotlin-gradle-service`) with its own template/provider packages —
   the same manifest schemas, additive fields only.
2. **Build verification becomes catalog-driven.** The compatibility catalog gains a per-family
   `buildVerification` block (tool, args, environment requirements). The resolver writes the
   frozen plan from the catalog instead of hard-coding `mvn -B verify`; the existing Java families
   get the identical command emitted from the catalog, proving the refactor is behavior-neutral.
   ADR-016 constraints (local mode, explicit user action, timeouts, no network installs) extend
   per tool; package-manager installs (`npm install`, `pip sync`, `go mod download`) stay outside
   build verification until a sandboxed worker exists.
3. **Dependency logic stays per-ecosystem inside adapters.** The Maven `versionRef`/BOM machinery
   is an adapter for Maven-family artifacts. Other ecosystems declare pinned versions directly in
   their manifests against catalog entries of their own `kind` (e.g. `npm`, `pip`, `go-module`).
   The resolver consumes only the generic contract: artifact key → pinned version → license.
   Java-specific dependency logic must not leak into that contract.
4. **Capabilities are shared only where semantics truly match.** `authentication`,
   `audit-http`, `observability` style capabilities can be satisfied by providers of any language
   when their feature lists genuinely coincide. Where semantics diverge (e.g. `web` means servlet
   stack in Java but an HTTP server in Go), the capability keeps one id and providers declare the
   project families they support; the resolver already filters providers by template family
   through `requires`/compatibility, so no capability fork is introduced in V3.0.
5. **The engine never learns a language.** FreeMarker rendering, output assembly, archive safety,
   visibility, review, curation and registry flows are language-blind. Language knowledge lives in
   template/provider packages and the compatibility catalog — data, not code (architecture rule 3
   of CLAUDE.md).

## 4. Invariants that must survive (acceptance gates for every V3.0 sprint)

- Existing Java catalogs generate byte-identical plans (golden-plan comparison tests).
- Deterministic generation for the same inputs and package versions.
- No execution of package-supplied scripts during import; build verification only on a generated
  project after explicit user action; no network installs in V3.0.
- Malicious archive/path traversal suite stays green; schema drift contract tests stay green.
- Local SQLite and PostgreSQL parity; audit and policy reports unchanged.

## 5. Risks and mitigations

| Risk | Mitigation |
|---|---|
| Build-verification refactor changes Java plans | Golden-plan tests assert identical JSON before/after; the command comes from the same catalog values. |
| Capability semantics drift between languages | Providers must declare supported project families; resolver blocks mismatches with a clear diagnostic instead of guessing. |
| Ecosystem version sprawl | Non-JVM artifacts enter the same pinned compatibility catalog with an explicit `kind`; no "latest" versions anywhere. |
| Wizard/API closed sets reject new families | Replace fixed sets with catalog-derived family listings (served by the backend; UI hints stay non-authoritative). |
| Toolchain availability on hosts | Family build blocks declare environment requirements; verification reports them instead of failing silently. |

## 6. Proposed sprint slices

- **Sprint 68 (this document + ADR-044):** discovery & architecture review accepted.
- **Sprint 69 — catalog-driven build verification:** per-family `buildVerification` in the
  compatibility catalog; resolver emits the plan build command from the catalog; golden-plan
  tests prove Java behavior unchanged.
- **Sprint 70 — first non-JVM project family (target TBD):** pilot template + providers for the
  chosen ecosystem, new project family in the catalog, build adapter for its tool, wizard/API
  family listing from the catalog, end-to-end generation tests.
- **Sprint 71+ — second family, capability family-scoping diagnostics, organization matrix
  extension per family** as adoption proves out.

First non-JVM target candidates (product decision): Kotlin/JVM (lowest infrastructure risk —
same JVM, Gradle toolchain), Node.js/TypeScript, Python/FastAPI, Go/Gin. The compatibility
catalog already carries a tested `node` toolchain version.
