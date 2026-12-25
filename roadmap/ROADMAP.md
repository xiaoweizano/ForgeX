# ForgeX Full Product Roadmap

This roadmap covers V1 and the planned evolution. Later releases are directional; each phase must pass discovery and architecture review before implementation. Do not interpret future scope as a promise to ship every item.

## Phase 0 — Product and architecture definition

**Goal:** remove ambiguity before implementation.

Deliver:
- PRD and user journeys.
- Core domain model.
- Provider and Template manifest schemas.
- Capability taxonomy.
- Dependency/compatibility resolution design.
- API contract draft.
- Security threat model.
- UI wireframes.
- ADRs and compatibility baseline.

Exit criteria:
- A sample Sa-Token provider can be represented declaratively.
- A template can expose slots for provider contributions.
- Resolver can explain a known conflict.
- Team agrees on V1 scope and acceptance criteria.

## V1.0 — Useful Java project generation platform

**Goal:** reliably generate and verify useful Java projects.

### V1.0 foundation
- Vue 3 + TypeScript Web app.
- Java 21/Spring Boot backend.
- Modular monolith.
- SQLite and PostgreSQL adapters.
- Project wizard and catalog.
- Java Basic, Spring Boot Web, MyBatis, JPA and enterprise templates.
- Maven first; Gradle only for verified combinations.
- FreeMarker rendering.
- ZIP download.

### V1.0 composition engine
- Capability/provider separation.
- Provider/template package registry.
- ZIP import.
- Manifest schema validation.
- Compatibility and dependency resolver.
- Conflict detection.
- File collision and structured merge rules.
- Preview from immutable generation plan.
- Generation report and history.

### V1.0 initial capabilities/providers
- Sa-Token and Spring Security authentication.
- RBAC baseline.
- MyBatis-Plus, MyBatis, JPA.
- MySQL/PostgreSQL.
- Redis/Caffeine.
- Unified response and global exception handling.
- Validation, logging and audit.
- OpenAPI, JUnit 5, Mockito, Docker.
- MyBatis-Plus Data Scope provider.

### V1.0 quality
- Generated project build verification.
- Secure archive handling.
- No executable provider scripts.
- Documentation and Docker deployment.

Exit criteria: all P0 acceptance criteria in `TESTING_ACCEPTANCE.md` pass.

## V1.1 — Better template and provider authoring

**Goal:** make extension authoring practical.

Features:
- Provider/template starter kits.
- Local package validation command.
- Better manifest diagnostics.
- Git source import pinned to commit hash.
- Package update and rollback UX.
- Compatibility test harness.
- Template inheritance (limited and deterministic).
- More structured merge adapters.
- Package signing metadata and publisher identity groundwork.
- Export/import of project profiles.

Exit criteria:
- An external developer can author, validate, import and use a provider using public docs without modifying ForgeX core.

## V1.2 — Project lifecycle and productivity

**Goal:** support repeatable project creation and maintenance.

Features:
- CLI using the same core engine.
- Save/share project profiles.
- Compare two generation plans.
- Regenerate selected configuration files with explicit diff preview.
- Generation history search and artifact retention policies.
- Git initialization and optional first commit (explicit opt-in).
- More build profiles and Gradle coverage.
- Database migration providers and CRUD scaffolding from schema metadata.
- Improved generated-project smoke tests.

Safety rule: regeneration must never silently overwrite user-modified files. Require diff preview, backup and per-file conflict decisions.

## V1.3 — Local Agent and IDE workflow

**Goal:** safely write generated projects to local directories.

Features:
- Local Agent with authenticated local communication.
- User-selected output folder.
- Preflight file collision detection.
- Diff/backup before write.
- Explicit approval before overwrite.
- CLI-to-agent integration.
- IDE launch/open-folder integration.
- Optional generate-into-existing-project mode with conservative rules.

Exit criteria:
- Agent cannot write outside approved workspace.
- Every overwrite is previewed and reversible.

## V2.0 — Team and organization platform

**Goal:** enable shared standards across development teams.

Features:
- User accounts and organization/workspace model.
- Roles and permissions for catalog administration.
- Shared templates/providers and private catalogs.
- Approved package policies.
- Organization compatibility baselines.
- Project profile sharing.
- Audit logs and admin activity.
- Review/approval workflow for package publication.
- Team generation history.
- PostgreSQL-first production profile.

Not included automatically: hosted SaaS billing or public marketplace transactions.

## V2.1 — Enterprise governance

**Goal:** standardize and control project generation at scale.

Features:
- Policy engine (allowed providers, versions, dependencies, licenses).
- Approved technology stacks and golden paths.
- Custom organization templates.
- Dependency/license/security policy reports.
- Package signing and verification.
- SSO/OIDC and LDAP/AD integration.
- Audit export and retention.
- Offline/air-gapped package catalog.
- Private artifact and dependency mirrors.
- Organization-level compatibility matrix.

## V2.2 — Ecosystem and marketplace

**Goal:** grow a safe extension ecosystem.

Features:
- Public/community provider and template catalog.
- Publisher profiles.
- Search, categories, tags and compatibility filters.
- Version history and deprecation status.
- Security and license metadata.
- Community review and moderation.
- Curated official packages.
- Optional private registries.

Marketplace monetization, payments and commercial licensing are separate business decisions and require legal/security review.

## V3.0 — Multi-framework and multi-language generation

**Goal:** generalize the platform beyond Java without weakening the core model.

**Status:** discovery & architecture review accepted (`specs/V3_DISCOVERY.md`, ADR-044); first
implementation sprint is catalog-driven build verification, then a first non-JVM project family.

Potential targets (implemented so far: Kotlin/JVM, Node.js/TypeScript, Python, Go, a static TypeScript
frontend family and .NET 10):
- Kotlin/JVM.
- Quarkus.
- Micronaut.
- Node.js/TypeScript.
- Python/FastAPI.
- Go/Gin.
- .NET.
- Frontend application templates.

Architecture requirement:
- Language/framework-specific generators are adapters behind stable core contracts.
- Capability definitions may be shared only where semantics truly match.
- Do not force Java-specific dependency logic into generic abstractions.

## V3.1 — AI-assisted project design

**Goal:** help users translate intent into a validated generation plan.

**Status:** discovery & architecture review accepted (`specs/V3_1_AI_DISCOVERY.md`, ADR-045);
first implementation sprint is the assistant backend (endpoint settings, suggestion schema and
the resolver-validated propose API).

**Goal:** help users translate intent into a validated generation plan.

Features:
- Natural-language requirements intake.
- Recommended project type and capabilities.
- Provider comparison and explanation.
- Compatibility-aware plan proposals.
- Explain generated architecture and key files.
- Suggest optional capabilities and security considerations.

Guardrails:
- AI proposes; Resolver validates.
- AI cannot bypass conflicts or security policy.
- User confirms all material selections.
- No hidden network upload of proprietary project requirements.
- Record the final deterministic plan independently of model output.

## V3.2 — Advanced generation and lifecycle automation

**Status:** discovery & architecture review accepted (`specs/V3_2_DISCOVERY.md`, ADR-046);
implemented: family-scoped scaffolding type mapping (Sprint 83), the upgrade assistant backend
(Sprint 84), read-only drift analysis with the history-page upgrade/drift UI (Sprint 85), the
first non-Java CRUD provider with the Node family's TypeScript scaffolding mapping (Sprint 86),
the opt-in GitHub Actions CI pipeline provider (Sprint 87), the OpenAPI contract + TypeScript SDK
provider (Sprint 88), the event-driven blueprint family (Sprint 89) and the Python CRUD provider
(Sprint 90); shipped in release 2.7.0. Remaining potential items arrive as adoption requires.

Potential features:
- Schema-driven CRUD and domain scaffolding.
- API/client SDK generation.
- Event-driven and microservice blueprints.
- Observability and deployment bundles.
- Upgrade assistant for generated projects.
- Template migration tools.
- Project architecture drift analysis.
- Optional CI pipeline integration.

## V3.3 — Operations bundles, template migrations and release drills

**Status:** discovery & architecture review accepted (`specs/V3_3_DISCOVERY.md`, ADR-047);
implemented: the `root-files` slot kind and the opt-in Docker deployment provider (Sprint 92),
the observability providers and the activated `metrics` capability (Sprint 93), declarative
template migration recipes surfaced in regenerate/upgrade previews (Sprint 94) and the release
drills — automated SQLite rollback drill plus host runbooks (Sprint 95); shipped in release 2.8.0.
Docker/PostgreSQL host drills remain open in `roadmap/RELEASE_PLAN.md` until executed on a
capable host.

Goals: make generated projects deployable and observable through opt-in, family-scoped providers;
make template evolution previewable through declarative migration recipes; close the remaining
release-plan drills with automated evidence or honest host runbooks.

Potential features:
- Deployment bundle provider (`Dockerfile`, `.dockerignore`, compose healthcheck) for non-Java
  families.
- Observability bundle (health/metrics surface) with the `metrics` capability activated.
- Declarative template migration recipes surfaced in upgrade previews.
- Automated SQLite migration rollback drill; PostgreSQL and Docker clean-install runbooks.

Non-goals: no bundle runtime concept (curation only), no package code execution, no new language
family in this phase.

## V3.4 — Polyglot depth and browser-side generation

**Status:** discovery & architecture review accepted (`specs/V3_4_DISCOVERY.md`, ADR-048);
implemented: Go `scaffoldingTypes` and the `crud-go` provider (Sprint 97), the Python/Go SDK
clients beside TypeScript (Sprint 98; C# client added in Sprint 103), the `web-typescript-app` browser application family
(Sprint 99) shipped in release 2.9.0, and the opt-in distributed-tracing providers (Sprint 100)
shipped in release 2.10.0. Further items (more blueprints, additional toolchains) arrive as
adoption requires.

Goals: complete the CRUD matrix for the Go family; extend generated client SDKs to Python and Go
from the same resolved scaffolding model; add a static TypeScript browser application project
family — keeping the honest toolchain boundary for unverified toolchains.

Potential features:
- `scaffoldingTypes` on the Go family and a `crud-go` provider (struct, store, service, tests).
- Python and Go client SDK packages under `sdk/python/` and `sdk/go/` from the API SDK provider.
- `web-typescript-app` project family with zero runtime dependencies and a real npm smoke.
- Distributed-tracing provider and further blueprints as adoption requires.

Non-goals: no new JVM/CLR toolchains, no new engine concepts, no package code execution.

## V3.5 — Polyglot delivery polish

**Status:** discovery & architecture review accepted (`specs/V3_5_DISCOVERY.md`, ADR-049); Sprint
107 implemented (wizard, profiles and golden-path stacks are template-derived across all catalog
build systems; catalog exposes `platform.dotnet` and `platform.buildSystemPins`); Sprint 108
implemented (`deploy-docker` covers the long-lived .NET minimal API and static TypeScript web app
with harness fixtures and content/determinism tests); Sprint 109 implemented (template version
catalog API exposes manifest `migrations`; the history regenerate preview renders the advisory
recipe block). V3.5 implementation slices are complete; host-only drills and adoption-driven
Node/Python HTTP service templates remain open.

Goals: make the wizard, profiles and stacks faithful to every catalog build system; complete
catalog toolchain metadata; extend opt-in deployment output to the long-lived .NET and static web
families; finish surfacing template migration recipes in the catalog API and regenerate UI.

Potential features:
- Template-derived build system and tool versions across the wizard, profiles and stacks.
- `platform.dotnet` catalog pin and build-system pin lookup for UI hints.
- `deploy-docker` recipes for `dotnet-web-api` and `web-typescript-app`.
- Template migrations exposed in the catalog API and rendered in the regenerate panel.

Non-goals: no new families or engine plan changes, no client-side resolver rules, no host-drill
claims.

## Long-term product direction

ForgeX can evolve from a Java project builder into a governed project engineering platform. The stable foundation remains:
**Project model + Template + Capability + Provider + Resolver + Generator.**

Do not build a generic workflow engine, online IDE or arbitrary code execution platform unless real user demand justifies the complexity.
