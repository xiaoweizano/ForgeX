# ForgeX

**Build projects. Compose capabilities. Extend without limits.**

ForgeX is an extensible project-generation platform built around **templates**, **capabilities**,
**providers**, deterministic compatibility resolution and reproducible output. It is not a fixed
Java scaffold and not a Spring Initializr clone.

- **Capability** describes what a generated project can do (authentication, RBAC, data scope…).
- **Provider** supplies a declarative implementation of one or more capabilities.
- **Template** defines the project shape, build files and named extension slots.
- **Resolver** validates versions, compatibility and conflicts before anything is rendered.
- **Generator** renders, composes and packages the final project deterministically.
- **Web UI** configures and previews through backend APIs; it never owns generation logic.

![ForgeX Sprint 1 dashboard](docs/assets/sprint1-dashboard.png)

## Status

| Area | State |
|---|---|
| Sprint 0 — specification freeze | **Complete.** JSON Schemas, ADRs, compatibility baseline, example packages, resolver rules, API contract and CI are frozen. See [`specs/SPRINT0_FREEZE.md`](specs/SPRINT0_FREEZE.md). |
| Sprint 1 — platform foundation | **Implemented.** Modular backend, SQLite/PostgreSQL migrations, envelope/trace/error handling, system diagnostics, server-mode fail-closed guard, dashboard and settings UI. |
| Sprint 2 — package registry | **Implemented.** Safe ZIP import, manifest schema + semantic validation, archive safety limits, immutable versions with idempotent identical re-import, enable/disable/rollback/tombstone lifecycle, OFFICIAL builtin packages, live catalog pages. |
| Sprint 3 — resolver | **Implemented.** Seeded capability taxonomy and compatibility catalog, deterministic version/range resolution, capability and implied-provider expansion, dependency version-conflict detection, slot/file-collision diagnostics, immutable hashed generation plans. |
| Sprint 4 — generator | **Implemented.** Restricted FreeMarker rendering, YAML/POM structured merges, managed documentation blocks, plan-inventory verification, deterministic report + byte-identical ZIP; generated Spring Boot + Sa-Token project verified with a real Maven build and runtime boot. |
| Sprint 5 — web workflow | **Implemented.** Persisted generation jobs with immutable plan snapshots, preview and ZIP download APIs, `POST /generations` with idempotency, generation report, and a live History page with artifact links and file preview. |
| Sprint 6 — verification and enterprise providers | **Implemented.** Local build verification (sandboxed Maven, sanitized logs, API + UI) and a complete Sa-Token authentication provider plus a JPA template, verified by real generated-project builds and a live login/logout lifecycle. |
| Sprint 7 — project wizard | **Implemented.** Ten-step capability-first wizard (template → metadata → runtime → infrastructure → capabilities → providers → schema-driven configuration → resolver review → preview → generate), saved/resumable profiles, package-bundled configuration schema endpoints, and a result panel with download, plan hash and derived preview. Verified end to end in a real browser, and the wizard's ZIP builds with Maven. |

![ForgeX project wizard — resolver review](docs/assets/sprint7-wizard-review.png)

| Sprint 8 — RBAC and data scope | **Implemented.** MyBatis-Plus enterprise stack (`sa-token` 2.2.0, `rbac` 1.2.0, `data-scope` 1.1.0) delivered as real, buildable, behavior-verified packages: five row-level strategies through a data-permission interceptor (exempting identity tables, fail-closed by default), RBAC admin API with idempotent grants, and a generated-project strategy test. Verified end to end: generated `scoped-service` builds with Maven and the runtime HTTP flow (login, permission checks, grant idempotency, logout revocation) behaves correctly. |
| Sprint 9 — import UX, Docker and security suite | **Implemented.** Package import flow in the catalog pages (ZIP → validation report → explicit enable, per the frozen wireframe), Docker deployment files (backend image, nginx frontend, compose profiles for local SQLite and server PostgreSQL), a security test suite completing the mandatory V1 control coverage, the official Java Basic template (second built-in), a MySQL database profile for the MyBatis-Plus template, and the scheduled artifact retention cleanup. Docker image builds and the two new family acceptance builds still need one validation pass on a host with Docker/working Central access. |
| Sprint 10 — Spring Security authentication | **Implemented.** The second authentication provider (`org.forgex.auth.spring-security` 1.0.0, session-based, JPA templates) completing the dual-implementation matrix; both providers declare their mutual exclusion, and a resolver parsing bug that silently deduplicated competing primaries was fixed — the dual-primary conflict now blocks correctly through the real API (acceptance scenario 10). Also delivered the remaining roadmap providers — springdoc API documentation, an authentication-agnostic HTTP audit trail, and Caffeine caching — all generated and integration-tested. |
| Sprint 11 — rate limits and browser E2E | **Implemented.** Sliding-window rate limits on imports and generation (429 `RATE_LIMITED`, closing the last unimplemented SECURITY.md control) and an automated Playwright E2E of the full browser wizard (`scripts/run-e2e.sh`, headless Edge). |
| Sprint 12 — Web+JPA and multi-module templates | **Implemented.** `spring-boot-web-jpa` (web + JPA + embedded H2, reusing every existing provider) and `java-multi-module` (aggregator + core + app) templates, both generated and integration-tested; the multi-module test also covers nested-layout output determinism and `projectKind` gained an additive schema value. |
| Sprint 13 — enterprise template and ORM-mismatch acceptance | **Implemented.** The `spring-boot-enterprise` template (HikariCP pool, graceful shutdown, Actuator probes, Dockerfile, CI) now composes the full V1 capability set with deterministic output, and acceptance scenario 11 (data scope on a non-MyBatis-Plus ORM is blocked) is covered through the real API. Seven templates ship: java-basic, java-multi-module, spring-boot-web, spring-boot-web-jpa, spring-boot-jpa, spring-boot-mybatis and spring-boot-enterprise. |
| Sprint 14 — author tooling | **Implemented.** `forge-cli` validates a provider/template ZIP or source directory offline with the server's exact pipeline (exit codes + JSON report for CI), and `docs/PROVIDER_AUTHOR_GUIDE.md` documents authoring, validation and import — the V1.1 exit criterion. |
| Sprint 15 — E2E capability/provider coverage | **Implemented.** The Playwright suite now also drives capability selection → provider assignment → schema-driven configuration → review → generation and asserts the provider-contributed sources appear in the preview (2/2 scenarios). |
| Sprint 16 — package signature groundwork | **Implemented.** Manifests may declare a detached signature (publisher id, key id, JCA algorithm) over the canonical manifest; the import pipeline verifies it against publisher keys registered under `forgex.publishers` and blocks invalid signatures. Unsigned packages still import (mandatory enforcement lands in V2.1 with a full trust model). |
| Sprint 18 — template inheritance | **Implemented.** Limited, deterministic single-level inheritance: `extends` layers child files/slots/dependencies on top of an installed parent (child wins per target, parent-only base preserved), the plan records the parent digest for integrity, double-level inheritance is blocked, and an example child template (`spring-boot-web-plus`) demonstrates the feature. |
| Sprint 19 — compatibility harness | **Implemented.** A fixture-driven harness resolves and generates every project fixture in `examples/projects` automatically (importing the needed packages, enabling the fixture's exact versions, writing artifacts for acceptance builds). New combinations join the suite by adding a fixture file. |
| Sprint 20 — Git source import | **Implemented.** Providers/templates import directly from a Git repository pinned to a full commit SHA (`POST /api/v1/packages/git-import`, ADR-015): constrained `git` subprocess (no credential prompts, timeout, size limits, process-tree kill), verified resolved SHA, deterministic archive into the unchanged validation pipeline, `GIT` provenance recording, and a "From Git…" flow in the catalog pages. `file://` sources are local-mode only. |
| Sprint 21 — package update/rollback UX | **Implemented.** Catalog summaries reflect the version actually in effect (the enabled one) instead of the newest installed one; summaries carry `installedVersions` and `updateAvailable` (newer valid disabled version). The catalog pages show an "Update available" badge, a `Versions (N)` button per card, and a versions panel with two-step Enable/Roll-back actions — exposing the existing single-active-version lifecycle without moving any rule into the frontend. |
| Sprint 22 — profile export/import | **Implemented.** Wizard drafts export as bare versioned JSON documents (`format: forgex.profile`, version 1) and import back through the same schema validation as a direct save, with an optional name override for conflicts — moving a draft between ForgeX instances needs no database access. |
| Sprint 23 — starter kits and diagnostics | **Implemented.** `forge-cli scaffold` generates minimal provider/template skeletons that validate as-is (comments guide the edits; never overwrites), completing the author loop scaffold → validate → git → import. Manifest diagnostics gained a locale fix (messages no longer follow the host JVM language) and concrete remediations: per-field hints for missing required fields, format examples for id/version, and spelling suggestions for unknown fields. |
| Sprint 24 — properties merge adapter | **Implemented.** Third structured-merge slot kind `config-properties` for Java `.properties` targets (additive schema v1 change): deterministic key-sorted merge with later-fragment-override semantics and standard escaping, wired through the manifest schema, generation plan schema, resolver and generator; blocking diagnostics for malformed content. This closes the V1.1 feature list. |
| Sprint 25 — CLI project generation (V1.2) | **Implemented.** `forge-cli generate` renders a project ZIP offline from local template/provider packages and a spec file using the same resolver, generator and bundled catalogs as the server; spec schema validation, resolver diagnostics on stderr/stdout, blocked resolution exits 1, existing outputs are never overwritten, `--json` summary for scripting. |
| Sprint 26 — plan comparison | **Implemented.** Structural `PlanDiff` over two immutable plan documents (template, capabilities with frozen configuration, dependencies, files); exposed as `GET /api/v1/generations/{id}/compare/{otherId}` and as `forge-cli compare-plans` with `generate --emit-plan` for offline workflows — the groundwork for the regeneration diff preview. |
| Sprint 27 — regeneration with diff preview | **Implemented.** Two-phase regeneration on the job's persisted spec: preview re-resolves and diffs the plan (nothing created), confirmation executes through the regular create path with the old artifact kept as the backup; diff shown per file in the history UI. Regeneration into existing projects stays a V1.3 Local-Agent capability. |
| Sprint 28 — git initialization (opt-in) | **Implemented.** `forge-cli generate --out-dir` expands the project into a new/empty directory (never overwritten, safe extraction) with explicit opt-in `--git-init` / `--git-commit "<message>"` running local git as a constrained subprocess; `--git-config` supplies identity. Server-side writes into existing projects remain V1.3. |
| Sprint 29 — history search | **Implemented.** `GET /api/v1/generations?q=…` filters case-insensitively over artifactId, groupId, template id and client request id in SQL (SQLite + PostgreSQL), combinable with the status filter; the history page gains a matching search box. Retention policies were already in place (Sprint 9), completing the roadmap item. |
| Sprint 30 — release hardening (1.2.0) | **Implemented.** First real smoke builds of generated projects (4 representative fixtures, real Maven builds) surfaced and fixed a genuine defect: both RBAC providers generated their repositories/mappers as nested interfaces that Spring Data and `@MapperScan` never register — now four top-level interfaces each. History/regen browser E2E added (suite 3/3). Platform version reports **1.2.0** (released as 1.2.1 after Sprints 31–33). |
| Sprint 31 — Flyway migration provider | **Implemented.** First implementation of the reserved `database-migration` capability: `org.forgex.migration.flyway` contributes the pinned flyway-core dependency, merged `spring.flyway` configuration, a baseline migration in `db/migration` and documentation; the capability is now `active` in catalog 2026.12.2. Smoke-verified: the generated enterprise-flyway project starts with Flyway applying the migration on H2. |
| Sprint 32 — CRUD scaffolding | **Implemented.** Specs may declare `scaffolding.tables` (typed columns, primary keys); the resolver validates and normalizes them into the plan (class names, Java/SQL types) and the generator exposes per-table models to providers. `org.forgex.scaffold.crud-jpa` renders a complete JPA CRUD slice per table (entity, repository, service, REST controller) plus a Flyway `V2__scaffold.sql` migration. Smoke-verified: the generated CRUD project compiles and starts with Flyway creating the scaffolded tables. Table metadata is API/CLI-supplied; a wizard table editor is future work. |
| Sprint 33 — Gradle coverage (ADR-010) | **Implemented.** Gradle build specs are accepted only for catalog-recorded families; the resolver enforces template/build-system agreement (`BUILD_SYSTEM_MISMATCH`). New `GradleBuildSupport` merges plan dependencies into `build.gradle` at a marker (scope mapping, exclusions, deterministic order). New `spring-boot-web-gradle` template family, verified by a real Gradle 8.14.2 build (compile/test/bootJar) of the generated project. |
| Sprint 34 — local directory writes (V1.3 core) | **Implemented.** Preflighted, reversible writes into a user-selected directory (local runtime mode): `POST /generations/{id}/write/preview` reports NEW/UNCHANGED/CONFLICT per file without writing; `write` requires explicit overwrite/skip decisions per conflict and backs up every overwrite under `.forgex-backup/<jobId>-<timestamp>/`. Boundary rules: existing absolute directory only, per-entry path-escape checks, filesystem root rejected. The authenticated local agent transport remains a later V1.3 step. |
| Sprint 35 — local write UI | **Implemented.** The history detail panel drives the V1.3 write flow: enter an existing absolute directory, preflight (new/unchanged/conflicts), decide each conflict (overwrite with backup / skip), write, and see written/skipped/backed-up counts. The backend remains authoritative for all safety checks. |
| Sprint 36 — local agent process | **Implemented.** Standalone loopback-only `forge-agent` (JDK HttpServer, bearer-token auth, `--allow` workspaces, fail-closed) writes browser-supplied artifacts into approved folders with the same preflight/decision/backup rules as local mode — both surfaces share the extracted `ArchiveWriter` core. Process-smoked: 401 without a token, workspace writes succeed, 403 outside. |
| Sprint 37 — agent mode UI and IDE launch | **Implemented.** The write panel switches between the local API and the local agent (URL + token, Connect shows approved workspaces, artifact handed over Base64); conflicts keep the same decisions; `POST /v1/open` opens the project in the agent-configured IDE (`--open-cmd`, workspace-checked, never request-supplied) with an **Open in IDE** button after a write. |
| Sprint 38 — CLI-to-agent write | **Implemented.** `forge-cli write` writes a downloaded artifact through a running local agent: preflight first (conflicts without decisions exit 1 with the exact `--decisions` lines to rerun), `--preview` writes nothing, `--json` for scripts. Tests drive it end-to-end against a live agent.
| Sprint 39 — server-mode authentication (V2.0 foundation) | **Implemented.** Single-administrator authentication per ADR-017: PBKDF2 credentials via `forge-cli hash-password`, HttpOnly session cookie with CSRF double-submit, static bearer API tokens, login rate limiting, audited logins — and unconfigured servers keep the `SERVER_MODE_NOT_READY` fail-closed behavior. |
| Sprint 40 — sign-in UI and sessions | **Implemented.** `/login` page + auth store (local mode needs no login; server mode probes the session or explains an unconfigured server), CSRF auto-attach on state-changing requests, 401-driven re-login with redirect, and a sidebar session card with CSRF-protected sign-out. Process-smoked end to end against a real server-mode jar. |
| Sprint 41 — account database | **Implemented.** ADR-026 foundations: `organization` + `app_user` tables (V004, both dialects), legacy admin config as first-start bootstrap, database-backed login with role snapshots, immediate session invalidation on disable/reset, last-admin protection, and administrator-only `/api/v1/users` management with auditing. |
| Sprint 42 — role enforcement and ownership | **Implemented.** `AuthorizationFilter` enforces the ADMIN/MEMBER matrix (packages, users, settings writes are administrator-only; catalog reads and generation stay open); profiles carry `owner_id` (V005) so members see only their own; generation jobs record the authenticated actor. |
| Sprint 43 — user management UI | **Implemented.** `/users` page for administrators (list/create/role toggle/disable/reset password with inline error surfacing) and role-aware navigation: the Users entry and session role show only for administrators, members see an explicit notice. |
| Sprint 44 — audit log API and UI | **Implemented.** Administrator-only `GET /api/v1/audit` (paged, newest first; free-text `q` over event type/actor/subject/trace plus exact `eventType`/`actor` filters) and an `/audit` page with search, page navigation and role gating. |
| Sprint 45 — audit export | **Implemented.** `GET /api/v1/audit/export?format=csv|json` streams the filtered events newest first (RFC 4180 CSV with formula neutralization, or a JSON array, capped at 10 000); the audit page adds Export CSV/JSON links carrying the active filters. |
| Sprint 46 — shared profiles | **Implemented.** Migration V006 adds `project_profile.shared`; members see their own plus shared profiles (admins all), sharing/cloning via `POST /projects/{id}/share` and `/clone` (clone names auto-suffix), owner-only edit/delete preserved; the drafts list gains Share/Unshare, Clone and a shared tag. |
| Sprint 47 — organization compatibility baseline | **Implemented.** Admin-only `GET/PUT /api/v1/settings/catalog-overrides` pins catalogued artifacts to exact alternate versions (stored in `platform_setting`, audited); the resolver applies the overrides to the active catalog at every resolution (unknown keys ignored, unknown keys/non-exact versions rejected on PUT). |
| Sprint 48 — package publishing review | **Implemented.** Members may submit packages through the import endpoints (arriving DISABLED + UNTRUSTED); admins review via `GET /api/v1/packages/review/pending` and `POST .../approve` (enable) or `.../reject` (tombstone), both audited; lifecycle actions stay admin-only; the import controller now records the authenticated submitter instead of `local-operator`. |
| Sprint 49 — team generation history | **Implemented.** Migration V007 adds `generation_job.requested_by`; create/regenerate record the acting account and every job DTO exposes `requestedBy`; `GET /api/v1/generations` accepts an exact `actor` filter, and the history page shows a Requested by column plus a member filter. |
| Sprint 50 — private package catalogs | **Implemented.** Migration V008 adds package `visibility`: member imports (ZIP and Git) enter the submitter's private catalog (PRIVATE + DISABLED + UNTRUSTED), administrators approve in the review queue which publishes to the shared team catalog, owners withdraw pending submissions, catalog/version reads and the resolver stay visibility-scoped, and the Providers/Templates pages gain My submissions and Review queue panels. |
| Sprint 51 — approved package policies | **Implemented.** Admin-only `GET/PUT /api/v1/settings/package-policy` stores provider/template allowlists with version ranges (audited `settings.package-policy`); the resolver blocks unapproved or out-of-range selections with `TEMPLATE_NOT_APPROVED` / `PROVIDER_NOT_APPROVED`; the Settings page gains an allowlist editor, and every `/api/v1/settings/**` write is administrator-only. |
| Sprint 52 — policy engine: dependencies and licenses (V2.1) | **Implemented.** The organization policy now also allowlists compatibility-catalog dependencies (with version ranges) and SPDX licenses (`policy.approved.dependency.*` / `policy.allowed-license.*`); dependency keys are validated against the active catalog, and the resolver blocks with `DEPENDENCY_NOT_APPROVED` / `LICENSE_NOT_APPROVED`; the Settings editor gains both lists. |
| Sprint 53 — policy compliance report (V2.1) | **Implemented.** `GET /api/v1/settings/package-policy/report` evaluates the policy with the resolver's checks over enabled packages and every catalog artifact (summaries, items, violations with stable codes); the Settings policy editor shows the report and refreshes it after each save. |
| Sprint 54 — approved technology stacks / golden paths (V2.1) | **Implemented.** `GET/PUT/DELETE /api/v1/stacks` curates validated golden paths (template + ranges, build system, capability→provider selections, parameters; `golden-path.<id>` settings, audited, admin-only writes); the new `/stacks` page lists them and “Use in wizard” pre-fills `/create?stack=<id>` — the resolver stays authoritative. |
| Sprint 55 — audit retention (V2.1) | **Implemented.** `GET/PUT /api/v1/settings/audit-retention` configures a 1–3650-day retention window (or keep-forever, the default; audited) and `POST .../run` purges older events; the hourly sweeper enforces the same window; the Settings page gains an Audit retention panel. |
| Sprint 56 — package signing enforcement (V2.1) | **Implemented.** `GET/PUT /api/v1/settings/package-signing` (require signed imports, allowed publishers) and `GET/PUT/DELETE /api/v1/settings/publisher-keys` (validated X.509 public keys, audited, admin-only writes); imports verify signatures via the registry and report `signature` status; Settings gains a Package signing panel. |
| Sprint 57 — organization compatibility matrix (V2.1) | **Implemented.** `GET/PUT /api/v1/settings/compatibility-matrix` bounds allowed Java versions, build systems and per-dependency catalog ranges (audited, admin-only writes); the resolver blocks violations with `ORG_JAVA_NOT_ALLOWED` / `ORG_BUILD_SYSTEM_NOT_ALLOWED` / `ORG_DEPENDENCY_NOT_ALLOWED`; the Settings page gains a matrix editor with compliance summary. |
| Sprint 58 — offline / air-gapped package catalog (V2.1) | **Implemented.** `GET /api/v1/packages/offline-catalog/export` (admin) builds a deterministic bundle of every enabled package (manifest + archives); `POST .../import` re-runs the regular pipeline per archive (arriving DISABLED + UNTRUSTED, provenance `OFFLINE_CATALOG`, V009); Providers/Templates pages gain an Offline catalog panel. |
| Sprint 59 — private artifact and dependency mirrors (V2.1) | **Implemented.** `GET/PUT /api/v1/settings/dependency-mirrors` declares org mirror repositories (`mirror.repository.<id>`, http(s) URLs, audited); mirrors are frozen into new generation plans (`dependencyMirrors`) and injected into generated Maven `<repositories>/<pluginRepositories>` and Gradle `repositories` blocks; Settings gains a mirror editor. |
| Sprint 60 — custom organization templates (V2.1) | **Implemented.** `GET/PUT /api/v1/settings/organization-template` (admin writes, audited) defines files every generated project receives; they freeze into new plans (`organizationFiles`), render through the restricted FreeMarker renderer with the project model, and block on path collisions (`ORG_TEMPLATE_COLLISION`); Settings gains an organization template editor. |
| Sprint 61 — OIDC single sign-on (V2.1) | **Implemented.** `GET/PUT /api/v1/settings/sso-oidc` configures an OpenID Connect provider (admin, audited; client secret from `forgex.security.oidc-client-secret`); `/api/v1/auth/oidc/start|callback` run the authorization-code flow with state/nonce and JDK-only ID-token verification (RS/ES, JWKS) and start the regular session for the mapped/auto-provisioned account; the login page gains an SSO link and Settings an OIDC panel. |
| Sprint 62 — catalog discovery metadata (V2.2) | **Implemented.** Package summaries and version views expose manifest `metadata` (license, publisher, deprecation); `GET /api/v1/templates|providers` accept `publisher` and `license` filters; deprecated packages resolve with a `PACKAGE_DEPRECATED` warning; package cards show publisher · license and a deprecation badge with the replacement, and the catalog pages gain publisher/license filters. |
| Sprint 63 — publisher profiles (V2.2) | **Implemented.** `GET/PUT/DELETE /api/v1/publishers` curates publisher profiles (display name, homepage, contact; audited, admin-only writes) and lists the publisher directory combining profiles, registered signing keys and manifest publishers with package counts; new `/publishers` page with profile editor. |
| Sprint 64 — curated official packages (V2.2) | **Implemented.** `GET/PUT /api/v1/settings/curated-packages` marks installed packages as curated (audited, admin-only writes); summaries carry `curated`, curated packages sort first, and `GET /api/v1/templates|providers` accept a `curated` filter; cards show a Curated badge, catalog pages a curation filter and Settings a curated-packages panel. |
| Sprint 65 — discovery tags (V2.2) | **Implemented.** Manifests accept an optional `tags` array (≤20 lowercase kebab tokens); `GET /api/v1/templates|providers` accept a case-insensitive `tag` filter; catalog summaries and version views expose `metadata.tags`; cards render `#tag` chips and the catalog pages gain a tag filter. |
| Sprint 66 — community package reviews (V2.2) | **Implemented.** Members rate installed packages 1–5 (optional ≤1000-char comment, one per account per package), delete their own review, and administrators moderate any review — all audited; `GET/PUT/DELETE /api/v1/providers|templates/{id}/reviews` plus `DELETE /api/v1/packages/reviews/{reviewId}`; catalog summaries carry `reviewCount`/`averageRating`, cards show the rating and a Reviews panel handles submission and moderation. |
| Sprint 67 — private package registries (V2.2) | **Implemented.** Administrators configure remote ForgeX registries (`GET/PUT/DELETE /api/v1/settings/registries`, audited, secrets never returned); this server serves its enabled shared catalog as a registry (`GET /api/v1/registry/...`, checksum-pinned); members browse proxied listings and pull through the normal import pipeline (`POST /api/v1/registries/{id}/import`, audited, arrives disabled + untrusted); Settings registry panel and catalog pull panels. |
| Sprint 68–69 — V3.0 architecture review + catalog-driven build verification (V3.0) | **Implemented.** `specs/V3_DISCOVERY.md` + ADR-044 (project family as the extension point; per-family `buildVerification` blocks in the compatibility catalog now drive the plan's `build.system`/`build.command`, with the Gradle family correctly emitting `gradle build`); Java families render byte-identical plans. |
| Sprint 70 — Kotlin/JVM pilot family (V3.0) | **Implemented.** New `kotlin-gradle-service` project family: built-in Gradle Kotlin DSL template (`org.forgex.template.kotlin-gradle-service`, Kotlin 2.1.21 + JUnit 5.12.2), catalog `platform.kotlin` toolchain pin, plan-schema and manifest-schema support, wizard/templates kind listings, harness fixture and end-to-end generation test; verified by a real Gradle 8.14.2 build of the generated project (exit 0). |
| Sprint 71 — catalog-derived project families (V3.0) | **Implemented.** `GET /api/v1/compatibility/project-families` serves the authoritative family list (id, build system, status, catalog-driven build command) from the active catalog; the templates `projectKind` filter validates against catalog families (built-in kinds as fallback) and the Templates page loads its kind options from the endpoint — UI lists are hints only. |
| Sprint 72 — provider family scoping (V3.0) | **Implemented.** Provider manifests accept an optional `compatibility.projectFamilies` list; the resolver blocks selections whose template family is not declared (`PROVIDER_FAMILY_MISMATCH` naming both sides) instead of silently generating wrong code — completing ADR-044. |
| Sprint 73 — organization family blocking (V3.0) | **Implemented.** The organization compatibility matrix gains a family dimension: administrators block whole project families (`blockedFamilies` on the matrix API and Settings panel), and the resolver refuses blocked families with `ORG_PROJECT_FAMILY_NOT_ALLOWED`. |
| Sprint 74 — Node.js/TypeScript family (V3.0) | **Implemented.** Second non-Java family: built-in `node-ts-service` template (npm + tsc, TypeScript 5.8.3 pinned, node:test suite), `npm` accepted across all build-system gates (`NPM_UNSUPPORTED` without a recorded family), catalog family verified by a real `npm install && npm test` of the generated project (exit 0); harness fixture end to end. |
| Sprint 75 — Python family (V3.0) | **Implemented.** Third non-Java family: built-in `python-pytest-service` template (PEP 621 pyproject, pytest 8.3.4 pinned, `pythonpath = ["src"]`), `pip` accepted across all build-system gates (`PIP_UNSUPPORTED` without a recorded family), catalog `platform.python` toolchain pin and family verified by a real `python -m pytest` run of the generated project (exit 0); harness fixture end to end. |
| Sprint 76 — catalog 2026.12.3 (V3.0) | **Implemented.** Catalog refresh per the immutability rule: `platform.forgeXVersion` calibrated to 2.5.0 (was stale at 1.2.0), `platform.node` tested list gains the verified 22.16.0, both catalogs bumped to 2026.12.3 with platform defaults and API assertions updated. |
| Sprint 77 — Go family (V3.0) | **Implemented.** Fourth non-Java family: built-in `go-http-service` template (standard-library `net/http`, zero external modules, `cmd/service/` layout, table-driven go tests), `go` accepted across all build-system gates (`GO_UNSUPPORTED` without a recorded family), catalog `platform.go` pin. Family status stays **declared** — the real `go test` smoke is blocked by a compromised network path to the Go distribution (downloaded SHA256 mismatches the published value), tracked for upgrade to `verified`. |
| Sprint 78 — V3.1 architecture review (V3.1) | **Implemented (docs).** `specs/V3_1_AI_DISCOVERY.md` + ADR-045: the five roadmap guardrails turned into architecture (AI proposes / resolver disposes, opt-in audited endpoints, strict JSON suggestions, prompt-hash-only auditing, plans independent of model output); ROADMAP V3.1 points at the review. |
| Sprint 79–80 — AI assistant (V3.1) | **Implemented.** `ai.endpoint.<id>` settings + OpenAI-compatible adapter (RegistryClient discipline, strict suggestion schema), suggestion bridge with dry-run resolver validation, `POST /api/v1/assistant/propose`, wizard AI panel (disclosure, verdict, per-item adopt) and Settings AI-endpoints panel; audits carry prompt hashes only. |
| Sprint 81 — plan explanation (V3.1) | **Implemented.** `POST /api/v1/assistant/explain` (spec re-resolved server-side, derived summary sent, prose display-only, plan-hash-only audit) and the wizard **Explain plan** button with non-deterministic-advice labeling. |
| Sprint 82–83 — V3.2 review + family-scoped scaffolding types (V3.2) | **Implemented.** `specs/V3_2_DISCOVERY.md` + ADR-046; the logical→language scaffolding type mapping left resolver code and is declared per project family in the catalog (`scaffoldingTypes`, `{length}` SQL templates) with golden-plan proof of byte-identical Java output and legacy fallback for older catalogs. |
| Sprint 84 — upgrade assistant backend (V3.2) | **Implemented.** `UpgradeDiff` classifies every changed file against the old generation report checksums and the directory (`NEW`, `UNCHANGED_SINCE_GENERATION`, `USER_MODIFIED`, `UP_TO_DATE`, `REMOVED_FROM_PLAN`); `POST /api/v1/generations/{id}/upgrade` previews first and on `confirmed=true` requires explicit replace/keep/merge-later decisions for locally modified files, creates a new immutable job, backs up overwrites under `.forgex-backup/` and never deletes plan-dropped files. |
| Sprint 85 — drift analysis and upgrade UI (V3.2) | **Implemented.** Read-only `POST /api/v1/generations/{id}/drift` reports `MODIFIED`/`DELETED`/`ADDED` files against the report checksums (build/VCS/cache/backup directories and the report file ignored, symlinks not followed); the history page gains an Upgrade project panel (preview, per-file decisions, confirmation) and a Drift analysis panel. |
| Sprint 86 — Node TypeScript CRUD provider (V3.2) | **Implemented.** The Node family declares catalog `scaffoldingTypes` (TypeScript/SQL mapping); the `crud-node` provider package consumes the same plan `scaffolding` block and generates a TypeScript model, in-memory store, validating service and `node:test` suite per table under `src/crud/` plus a barrel module and README block; family-scoped to `node-ts-service`, template `npm test` now runs all compiled test files, verified by a real `npm test` of the generated project (6 tests, exit 0). |
| Sprint 87 — opt-in GitHub Actions CI provider (V3.2) | **Implemented.** Every template exposes a `ci` files slot (`.github/workflows`); the `ci-github-actions` provider implements `ci-pipeline` as plain repository content, rendering `.github/workflows/ci.yml` from the plan's recorded build system (Maven, Gradle, npm, pip, Go) plus a README section — absent unless the capability is selected, and the platform never calls CI provider APIs; the render model gains the resolved `build` block, and `ci-pipeline` is marked active in the capability catalog. |
| Sprint 88 — OpenAPI contract and TypeScript SDK provider (V3.2) | **Implemented.** New `api-sdk` capability and `sdk` files slot; the `api-sdk` provider renders `sdk/openapi.yaml` and a typed TypeScript client package (`sdk/typescript/`) from the same plan `scaffolding` block that drives `crud-jpa` — endpoints `/api/<table>s`, schema types/formats derived from the plan's normalized `sqlType`, opt-in only, verified by a real strict TypeScript compile and a stub-fetch runtime smoke. |
| Sprint 89 — event-driven blueprint family (V3.2) | **Implemented.** New `node-ts-event-service` project family: built-in multi-module npm workspaces template (typed in-process `EventBus` with dead letters + service wiring example handlers) with its own `handlers`/`source`/`documentation`/`ci` slots, catalog-verified by a real `npm install && npm test && npm start` smoke; family/kind wiring across catalogs, schemas, API defaults and frontend hints, CI provider extended to the new family. |
| Sprint 90 — Python CRUD provider (V3.2) | **Implemented.** The Python family declares catalog `scaffoldingTypes` (Python/SQL mapping); the `crud-python` provider consumes the same plan `scaffolding` block and generates a dataclass model, in-memory repository, validating service and pytest suite per table under `src/crud/` and `tests/crud/` plus a barrel package and README block; family-scoped to `python-pytest-service`, verified by a real `python -m pytest` run of the generated project (6 tests, exit 0). |
| Sprint 91 — V3.3 architecture review (V3.3) | **Implemented (docs).** `specs/V3_3_DISCOVERY.md` + ADR-047: additive `root-files` slot for project-root deployment output, opt-in family-scoped Docker/observability providers, bundles as curation (no runtime concept), declarative advisory template migration recipes surfaced by the upgrade assistant, and release drills (automated SQLite rollback drill; PostgreSQL/Docker runbooks); proposed Sprint 92–95 slices. |
| Sprint 92 — root-files slot and Docker deployment provider (V3.3) | **Implemented.** New additive `root-files` slot kind (schemas, resolver output planning, generator) with project-root target validation; `project.buildSystem` exposed to provider templates; the `deploy-docker` provider renders `Dockerfile`, `.dockerignore` and `docker-compose.yml` from the build system (Maven/Gradle Spring Boot, Go) with non-root users and real healthchecks — opt-in only, never contacting a Docker daemon. |
| Sprint 93 — observability providers and metrics capability (V3.3) | **Implemented.** `metrics` capability activated; `observability-node` (Node service + event blueprint), `observability-python` and `observability-go` contribute a health/metrics registry with Prometheus rendering and its test suite through existing source slots (opt-in), verified by real `npm test` / `pytest` smokes (3 tests each) and `gofmt` for Go. |
| Sprint 94 — template migration recipes (V3.3) | **Implemented.** Template manifests accept advisory `migrations` recipes (range → range, notes, renamed/removed files, new parameters) with range validation at import (`MIGRATION_RANGE_INVALID`); regenerate and upgrade previews return the applicable recipes and the history upgrade panel displays them as advisory notes — never executed. |
| Sprint 95 — release drills (V3.3) | **Implemented.** Automated SQLite rollback drill test (V010 → backup → V011 → restore → re-apply, data preserved), `scripts/ops-drills.sh` runbook (SQLite backup/restore, PostgreSQL pg_dump/restore against the compose service, Docker clean install + health wait), `DEPLOYMENT_OPERATIONS.md` §5.1 and `RELEASE_PLAN.md` status refresh — Docker/PostgreSQL drills stay open until run on a host. |
| Sprint 96 — V3.4 architecture review (V3.4) | **Implemented (docs).** `specs/V3_4_DISCOVERY.md` + ADR-048: Go `scaffoldingTypes` + `crud-go` provider, Python/Go SDK clients derived from the same plan model, a static TypeScript browser application family (`web-typescript-app`), and toolchain honesty (Go stays `declared`, verified via `gofmt`) as a gate; proposed Sprint 97–99 slices. |
| Sprint 97 — Go CRUD provider (V3.4) | **Implemented.** The Go family declares catalog `scaffoldingTypes`; the `crud-go` provider consumes the same plan `scaffolding` block and generates a typed struct, deterministic in-memory repository, validating service and `go test` suite per table under `cmd/service/crud/` plus a README block; generated Go is `gofmt -l` clean and parses cleanly (`gofmt -e`); `go test` remains unrunnable locally (Go family stays `declared`). |
| Releases | **v1.2.0, v1.2.1, v1.3.0, v1.4.0, v1.5.0, v1.6.0, v1.7.0, v1.8.0, v1.9.0, v2.2.0, v2.3.0, v2.4.0, v2.5.0, v2.6.0, v2.7.0 and v2.8.0 cut** (V1 core + V1.1 tooling + V1.2 lifecycle + V1.3 local writes and agent + V2.0/V2.1 governance + V2.2 ecosystem + V3.0 multi-language groundwork, family governance, Java/Kotlin/Node/Python/Go generation + V3.1 AI-assisted design + V3.2 upgrade assistant, drift analysis, Node/Python CRUD, CI and SDK providers, event-driven blueprint + V3.3 root-files slot, Docker deployment and observability providers, template migration recipes, release drills, catalog 2026.12.3). Remaining release-management items: Docker clean-install validation on a Docker host and a database migration rollback drill (see `roadmap/RELEASE_PLAN.md`).

What runs today:

- `GET /api/v1/system/health`, `/info`, `/storage` and `GET /api/v1/settings`.
- Package registry: `POST /api/v1/packages/{providers|templates}/import`, `POST /api/v1/packages/git-import` (pinned to a full commit SHA), catalog lists and versions under `GET /api/v1/templates...` / `GET /api/v1/providers...`, and lifecycle `validate`/`enable`/`disable`/`rollback`/`DELETE` with audit events.
- Resolver: `POST /api/v1/generations/resolve` returns valid/warning/blocked diagnostics plus a hashed immutable plan; `GET /api/v1/capabilities` and `GET /api/v1/compatibility` serve the seeded catalogs.
- Generation jobs: `POST /api/v1/generations` (idempotent by `clientRequestId`), list/detail, `/preview`, `/download` (ZIP + `X-Artifact-SHA256`) and `/report`.
- Upgrade assistant and drift analysis (local mode): `POST /api/v1/generations/{id}/upgrade` (preview-first file-level diff, explicit replace/keep/merge-later decisions, immutable new job, backups) and read-only `POST /api/v1/generations/{id}/drift`.
- Build verification: `POST /api/v1/generations/{id}/verify-build` and `GET …/build-verification` (local mode; server mode disabled).
- Uniform `{code, message, data, traceId}` envelope, trace propagation, validation/exception mapping
  and security headers.
- SQLite local mode and PostgreSQL migrations (checksummed migration runner, advisory lock).
- Local loopback binding; server-mode API fails closed until authentication exists.
- Vue 3 dashboard, settings and live Templates/Providers/Capabilities catalog pages backed by backend APIs;
  planned features are honest placeholders, not fake data.
- OpenAPI UI at `/swagger-ui.html` (Springdoc) and the frozen contract in
  [`specs/openapi/forgex-v1.yaml`](specs/openapi/forgex-v1.yaml).

## Technology baseline (frozen)

Java 21 · Spring Boot 3.5.16 · Maven 3.9.16 (wrapper) · SQLite 3.54.1.0 / PostgreSQL 42.7.11 ·
FreeMarker 2.3.34 · Vue 3.5.47 · TypeScript 5.9.3 · Vite 7.3.8 · Element Plus 2.14.9 · Pinia 3.0.4
· Vitest 3.2.7. The machine-readable pin list is [`catalog/compatibility.yaml`](catalog/compatibility.yaml).

## Quick start

Prerequisites: JDK 21 on `JAVA_HOME`, Node.js 22.14, npm 10.

```bash
# Backend (localhost:8080)
cd backend
./mvnw -B -DskipTests package
"$JAVA_HOME/bin/java" -jar forge-app/target/forge-app-0.1.0-SNAPSHOT.jar

# Frontend (second terminal, localhost:5173)
cd frontend
npm ci
npm run dev
```

Open <http://127.0.0.1:5173>. Vite proxies `/api` to `http://127.0.0.1:8080`. Local data is stored
under `./data` relative to the backend process; override with `FORGEX_DATA_DIR`.

### Tests

```bash
cd backend && ./mvnw -B verify
cd frontend && npm run lint && npm run typecheck && npm run test -- --run && npm run build
```

PostgreSQL migration tests use Testcontainers and skip cleanly when Docker is unavailable. Do not
treat a skipped test as a pass.

### Server mode

Server mode is not production-ready until authentication is implemented. It is wired for PostgreSQL
and fails closed: only liveness health is reachable.

```bash
SPRING_PROFILES_ACTIVE=server \
FORGEX_DB_URL=jdbc:postgresql://localhost:5432/forgex \
FORGEX_DB_USERNAME=forgex \
FORGEX_DB_PASSWORD=... \
"$JAVA_HOME/bin/java" -jar forge-app/target/forge-app-0.1.0-SNAPSHOT.jar
```

## Repository layout

```text
backend/            Modular monolith: common, core, repository, storage, api, app, cli, test
frontend/           Vue 3 feature-oriented application
schemas/            Frozen JSON Schemas (manifests, catalogs, spec, plan)
catalog/            Official capability taxonomy and pinned compatibility catalog
examples/           Specification example packages, project fixture and conflict fixtures
specs/              ADRs, domain model, resolver rules, API contract, OpenAPI, Sprint 0 freeze
docs/               Product, architecture, provider/template specs, security, operations, development
roadmap/            Product roadmap and release gates
```

Dependency direction is inward: `common <- core <- {repository, storage, api} <- app`. ArchUnit tests
in `forge-app` enforce framework-free core/common and no upward adapter dependencies.

## Documentation

| Start here | Purpose |
|---|---|
| [`CLAUDE.md`](CLAUDE.md) | Non-negotiable implementation contract |
| [`specs/SPRINT0_FREEZE.md`](specs/SPRINT0_FREEZE.md) | Frozen Sprint 0 baseline and evidence |
| [`specs/DECISIONS.md`](specs/DECISIONS.md) | ADR-001…025, resolved open decisions |
| [`specs/DOMAIN_MODEL.md`](specs/DOMAIN_MODEL.md) | Aggregates, states, trust, invariants |
| [`specs/RESOLVER_RULES.md`](specs/RESOLVER_RULES.md) | Deterministic resolution and diagnostics |
| [`specs/UI_WIREFRAMES.md`](specs/UI_WIREFRAMES.md) | Frozen navigation, wizard, resolver and preview wireframes |
| [`schemas/README.md`](schemas/README.md) | Schema validation and versioning policy |
| [`docs/DEVELOPMENT.md`](docs/DEVELOPMENT.md) | Coding standards, commands, CI |
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | Module boundaries and ports/adapters |
| [`docs/PROVIDER_SPEC.md`](docs/PROVIDER_SPEC.md) · [`docs/TEMPLATE_SPEC.md`](docs/TEMPLATE_SPEC.md) · [`docs/PROVIDER_AUTHOR_GUIDE.md`](docs/PROVIDER_AUTHOR_GUIDE.md) | Package author contracts and the step-by-step author guide (with the offline validation CLI) |
| [`docs/SECURITY.md`](docs/SECURITY.md) | Threat model and mandatory V1 controls |
| [`docs/TESTING_ACCEPTANCE.md`](docs/TESTING_ACCEPTANCE.md) | V1 acceptance gates |
| [`roadmap/ROADMAP.md`](roadmap/ROADMAP.md) · [`roadmap/RELEASE_PLAN.md`](roadmap/RELEASE_PLAN.md) | Delivery sequence |
| [`CHANGELOG.md`](CHANGELOG.md) | Delivered changes by sprint |

## Security posture

Package content is untrusted data. ForgeX validates archive paths, manifests and output paths,
never executes package scripts, and resolves versions only through the central compatibility
catalog. Generated dependencies are pinned; generated projects never receive real secrets. Build
verification runs only on explicit user action, in a disposable workspace with a scrubbed
environment, timeout and sanitized logs, and stays disabled in server mode until a sandbox worker
exists. Server mode fails closed until authentication lands.

## License

ForgeX is licensed under the [Apache License 2.0](LICENSE). Generated project code is owned by the
user; see ADR-019 in [`specs/DECISIONS.md`](specs/DECISIONS.md).