# Initial Architecture Decisions (ADRs)

Status values: Accepted, Proposed, Deferred. Revisit only with documented evidence and migration impact.

## ADR-001: ForgeX is a project-generation platform, not a fixed scaffold
**Status:** Accepted  
The product generates projects through templates, capabilities and providers. This preserves flexibility and avoids a single opinionated application skeleton.

## ADR-002: Modular monolith for V1
**Status:** Accepted  
A modular monolith keeps deployment and development manageable while preserving domain boundaries. Microservices are deferred.

## ADR-003: Web UI delegates to an independent generation core
**Status:** Accepted  
Core generation logic must be reusable by future CLI, local agent and integrations.

## ADR-004: Capability and Provider are separate
**Status:** Accepted  
Capabilities define outcomes; providers implement them. This is essential for alternatives such as Sa-Token and Spring Security.

## ADR-005: Declarative provider/template packages in V1
**Status:** Accepted  
No arbitrary code execution during import or generation. Executable plugins require a separate future security design.

## ADR-006: FreeMarker for initial rendering
**Status:** Accepted (frozen Sprint 0)  
Use FreeMarker 2.3.34 with a restricted data model and explicit slots. Re-evaluate only if real template requirements exceed it.

## ADR-007: SQLite and PostgreSQL storage modes
**Status:** Accepted  
SQLite supports local single-user usage; PostgreSQL supports server deployments. Both use the same repository contracts.

## ADR-008: ZIP download first; local agent later
**Status:** Accepted  
ZIP delivery is the simplest safe V1 output. Direct filesystem writes require a local agent and explicit overwrite protections.

## ADR-009: MyBatis-Plus Data Scope is a distinct provider
**Status:** Accepted  
Data scope is separate from authentication and ORM-agnostic claims must not be made without implementation-specific validation.

## ADR-010: Maven-first delivery
**Status:** Accepted (frozen Sprint 0); Gradle enablement implemented in Sprint 33  
Maven 3.9.x is the only supported V1 build system. Gradle may be represented in package metadata but the resolver blocks it in V1. Gradle is enabled only after verified compatibility entries exist in a later release.

*Update (V1.2, Sprint 33):* Gradle specs are accepted only when the compatibility catalog records a non-blocked Gradle family (first: `spring-boot-web-gradle`, verified by a real Gradle 8.14.2 build). The resolver additionally requires the selected template to declare the spec's build system (`BUILD_SYSTEM_MISMATCH` otherwise). Dependency injection into `build.gradle` is marker-based (`GradleBuildSupport`); BOM imports are not supported through the slot.

---

# Sprint 0 frozen decisions

The ADRs below resolve every open decision listed in the initial draft. The machine-readable pins live in `catalog/compatibility.yaml`; the human-readable statement lives in `specs/COMPATIBILITY_BASELINE.md`.

## ADR-011: Java and Spring Boot baseline
**Status:** Accepted  
- Java 21 LTS is the only supported Java target for ForgeX V1 and all V1 generated projects.
- Spring Boot 3.5.16 (the latest 3.5.x patch verified at freeze time, 2026-12-05) is the baseline. Spring Boot 4.x is out of scope for V1.
- Spring Framework, Spring Security, Jackson, JUnit, Testcontainers and other members of the Spring Boot BOM are used at the versions managed by `spring-boot-dependencies:3.5.16` unless the compatibility catalog explicitly overrides them.
- Patch updates require a catalog change, a changelog entry and a full test-matrix run. The platform never resolves floating versions.

## ADR-012: Toolchain pinning
**Status:** Accepted  
- Maven 3.9.16 is pinned through the Maven Wrapper for platform builds; generated Maven projects target Maven 3.9.x and ship the same wrapper version.
- Node.js 22.14.0 (22 LTS line) is the frontend build/runtime baseline at freeze time.
- Java, Maven and Node versions are recorded in the compatibility catalog and checked by health/diagnostics output.

## ADR-013: Manifest schema v1 and package integrity
**Status:** Accepted  
- Provider and template manifests are YAML documents validated against JSON Schema 2020-12. The schema version is the string `"1"`.
- Unknown fields are rejected (`additionalProperties: false`); new optional fields are additive within v1 and must be accompanied by a sufficient `minimumForgeXVersion`. Breaking changes require schema version `"2"`.
- Package integrity is computed by the platform at import time (archive size, entry count, per-file SHA-256, package SHA-256) and stored server-side. Manifests do not self-certify trust or integrity.
- Package signatures are not verified in V1. A `signature` field is reserved for a future schema revision and is not accepted by v1.

## ADR-014: Package trust states and approval
**Status:** Accepted  
- Trust levels: `OFFICIAL` (shipped with ForgeX), `USER_APPROVED` (explicitly enabled by the operator), `UNTRUSTED` (imported, never enabled).
- Lifecycle: imported packages start `DISABLED` + `UNTRUSTED`; enabling is an explicit action that requires a valid manifest and a valid package scan. Disabling is immediate.
- Local mode: the local operator is the administrator and may enable imported packages.
- Server mode: only an authenticated administrator may enable packages; the role system is implemented with server authentication before server mode is declared production-ready.
- Trust is never inferred from manifest content. Official packages ship `OFFICIAL` and `ENABLED`; self-hosted operators may disable them.

## ADR-015: Git package import pinned to commits
**Status:** Accepted (V1.1 — implemented in Sprint 20)  
V1 accepted provider/template ZIP uploads only; the `package_source` table and API model reserved the
source type. V1.1 adds Git import with these constraints:
- Sources are `https://` URLs, or `file://` in local runtime mode only (server mode never reads local
  paths). Embedded credentials, query strings and fragments are rejected so the URL is safe to store
  in provenance and audit records.
- The revision must be a full 40- or 64-hex commit SHA; branches, tags and short SHAs are rejected so
  the import always pins immutable content.
- The fetch runs `git` in a constrained subprocess (scrubbed environment, no credential prompts, per
  -command timeout, output cap, working-tree size limits, process-tree termination, workspace
  cleanup). Nothing from the repository is executed; the checkout is packed deterministically and
  enters the unchanged untrusted import pipeline.
- The fetched HEAD is verified against the requested SHA; provenance records source type `GIT` with
  the URL and commit. No submodule recursion, no credential handling — public repositories and
  operator-configured git credential helpers only.

## ADR-016: Build verification isolation
**Status:** Accepted  
- Build verification always requires an explicit user action and runs only on a freshly generated workspace.
- Local mode: a constrained child process with a dedicated workspace, allow-listed environment (no platform secrets), configurable timeout (default 600 s), output cap (default 1 MiB), process-tree termination and workspace cleanup. Network access is configurable; the default follows the operator's Maven settings.
- Server mode: build verification is disabled by default and returns a structured "unavailable" response until a container/sandbox worker is implemented. The API process must not run untrusted Maven/Gradle builds at scale.
- Generated project scripts from packages are never executed during import.

## ADR-017: Runtime modes and authentication
**Status:** Accepted; single-administrator server authentication implemented in Sprint 39  
- Local mode: single user, SQLite, filesystem storage, binds to `127.0.0.1` by default, no platform authentication, ZIP download only.
- Server mode: PostgreSQL, shared storage, authentication and authorization are mandatory. V1 server authentication is a single administrator account over TLS (session cookie for the UI, bearer API token for API clients); team roles arrive in V2.
- Until server authentication is implemented, server mode fails closed: every endpoint except liveness health returns a structured `SERVER_MODE_NOT_READY` response unless an explicit, warned-about local-experiment flag is set. This prevents an unauthenticated server deployment.
- CORS is disabled by default; the Vite development server proxies `/api`, so local development needs no CORS.

*Update (Sprint 39):* authentication turns on when `forgex.security.admin-password-hash` and/or
`forgex.security.api-token-hash` is configured (PBKDF2, generated by `forge-cli hash-password`);
unconfigured servers keep the `SERVER_MODE_NOT_READY` fail-closed behavior. Sessions are in-memory
(restart invalidates them), the cookie is HttpOnly + SameSite=Strict (`forgex.security.secure-cookies`
defaults to true), and state-changing session requests require the `X-CSRF-Token` double-submit.
Login attempts are rate-limited per client. Multi-user accounts and roles remain a V2.0 feature.

## ADR-018: Retention defaults
**Status:** Accepted  
- Generated ZIP artifacts expire after 30 days by default; the value is configurable and individual artifacts can be pinned.
- Generation metadata, plan snapshots and reports are retained indefinitely in V1 (no automatic deletion).
- Package blobs are retained while any generation record references that package version. Package "deletion" is a logical disable/tombstone; blobs referenced by history are not removed.
- Build logs follow artifact retention. Audit events are retained indefinitely in V1.
- Cleanup jobs are explicit/administrative and never delete data that a generation record still references.

## ADR-019: License policy
**Status:** Accepted  
- ForgeX itself is licensed Apache-2.0. Official templates/providers are Apache-2.0 unless documented otherwise.
- Generated project code is owned by the user; ForgeX does not force a license header into generated source. Templates may render license text only when the user selects it (later feature); V1 does not.
- Only permissively licensed dependencies are allowed in the official compatibility catalog, except the MySQL Connector/J driver, which is declared as a Maven dependency (not bundled or redistributed by ForgeX) and carries its upstream license. Restricted drivers (Oracle, Dameng, etc.) are not included in V1.
- Every catalog artifact records its license. A license policy engine is V2.1 scope.

## ADR-020: Database migrations
**Status:** Accepted  
- V1 uses a small in-house JDBC migration runner instead of Flyway/Liquibase. Reason: SQLite support in Flyway is not part of its community edition, and the additional licensing/module surface is not justified for the small V1 schema.
- Migrations live in dialect-specific directories (`sqlite/`, `postgresql/`), are applied in version order, are checksummed, transactional and recorded in a `schema_migration` table. PostgreSQL migrations take an advisory lock.
- SQLite runs in WAL mode with foreign keys and a single-connection pool; PostgreSQL uses a normal pool. Domain code sees the same repository contracts.

## ADR-021: Template composition scope for V1
**Status:** Accepted  
- V1 templates are single-level and deterministic. Multi-parent or multi-level template inheritance is deferred to V1.1.
- File-level conditional rendering is deferred; V1 parameters influence rendered content and validated configuration, not arbitrary file presence.
- Composition uses declared slots and the merge strategies `create`, `replace`, `append-block`, `structured-merge` (YAML and Maven XML). Unknown strategies fail closed.
- BOM imports are supported only through catalog-declared BOM entries with explicit managed-version data; ForgeX never fetches POMs from the network during resolution.

## ADR-022: Determinism contract
**Status:** Accepted  
- Canonical JSON for hashing follows RFC 8785 (JCS) with sorted object keys and no insignificant whitespace.
- A generation plan records exact template/provider versions, package SHA-256 digests, compatibility catalog version, generator version, normalized inputs and the resolved dependency list.
- Plan hashes exclude `planId` and `createdAt`; all other plan content is included.
- File inventories are sorted by normalized path. ZIP entries are sorted, use a fixed timestamp (1980-01-01T00:00:00Z) and normalized permissions. Generated content contains no build timestamps or random identifiers unless they are explicit inputs.
- A generation manifest is included in every artifact and lists the same data needed to reproduce the plan.

## ADR-023: Identifiers and storage
**Status:** Accepted  
- Platform entities use ULID identifiers (26-character Crockford Base32), generated through a port so tests can be deterministic.
- Package identity is `(type, id, version)`; each installed package version also has an immutable ULID `instance_id` used by foreign keys and generation snapshots.
- Storage keys are generated by the platform and are never derived directly from user input. The storage root layout follows `docs/DEPLOYMENT_OPERATIONS.md`; absolute paths are never returned by server-mode APIs.

## ADR-024: Version compatibility policy
**Status:** Accepted  
- `catalog/compatibility.yaml` is the single source of truth for generated dependency versions and the supported toolchain matrix.
- Provider/template dependencies reference catalog keys (`versionRef`). Direct Maven versions are accepted by the schema but blocked by the resolver unless an operator explicitly enables uncataloged versions; official packages must always use catalog references.
- A combination is "verified" only after its build/test evidence is recorded in the catalog. The Sprint 0 catalog marks combinations as `declared`, not `verified`.

## ADR-025: API contract
**Status:** Accepted  
- All APIs are versioned under `/api/v1`. Responses use the envelope `{code, message, data, traceId}` with proper HTTP status codes and never expose stack traces, SQL, absolute filesystem paths or secrets.
- Resolver outcomes are structured diagnostics (blocked/warning/info) with a stable code and remediation, not a generic error string.
- The OpenAPI draft in `specs/openapi/forgex-v1.yaml` is the frozen contract draft for Sprint 0. Additive changes are allowed within v1; breaking changes require `/api/v2`.
- Validation is authoritative on the server; UI validation is advisory.

## ADR-026: Team accounts, organization and roles (V2.0)
**Status:** Accepted — implemented incrementally in Sprints 41+  
- **One organization per server instance.** A single-row `organization` table gives the schema room
  to grow (multi-organization stays out of V2.0 scope) while behavior remains one shared workspace.
- **Users live in the database.** `app_user` (ULID id, org id, unique username, PBKDF2 password
  hash, display name, role, ACTIVE/DISABLED status). The legacy single-administrator configuration
  (`forgex.security.admin-*`) becomes a **bootstrap** input only: on first server start with an
  empty user table it creates one ADMIN account; afterwards the database is authoritative and the
  configuration may be removed. A server with neither users nor bootstrap credentials keeps failing
  closed (`SERVER_MODE_NOT_READY`).
- **Two roles in V2.0.** ADMIN: catalog administration (package import/enable/disable/rollback/
  delete), user management and settings. MEMBER: read the catalog, resolve/generate/download
  projects, manage their own profiles and view team history. Authorization is enforced server-side
  per endpoint; the UI hides actions but never decides access.
- **Ownership and team history.** Authenticated requests record the acting user: generation jobs
  gain `created_by` and profiles gain `owner_id` (MEMBER sees only their own profiles; ADMIN sees
  all; generation history is shared within the organization). Local mode keeps operating as today
  (no accounts, operator-only writes).
- **Package publication stays approval-based** (ADR-014): imports arrive disabled + untrusted, and
  only an ADMIN may enable — that remains the V2.0 review/approval workflow; no separate approval
  queue is introduced until organizations can have multiple administrators with varying policies.
- **Sessions belong to users.** The in-memory session store keys sessions by user id; disabling a
  user invalidates their sessions immediately. Server mode remains PostgreSQL-first; SQLite stays
  the local-mode database. Migrations ship in both dialects and are covered by the existing
  migration tests.

## ADR-027: Shared templates/providers and private catalogs (V2.0)
**Status:** Accepted — implemented in Sprint 50  
- **Two visibility states per package version.** `SHARED` versions belong to the organization
  catalog; `PRIVATE` versions are a submission's private draft. Built-ins, administrator imports
  and local-mode imports are `SHARED`; server-mode **member imports are `PRIVATE`**, owned by the
  importing account (`installed_by`).
- **Private drafts are invisible to other members.** Catalog listings, version listings, the
  resolver and the submission endpoints only surface `PRIVATE` versions to their owner and to
  administrators. A member can list their private catalog (`GET /api/v1/packages/submissions`) and
  withdraw a still-pending submission (logical tombstone, audited).
- **Approval publishes.** Enabling a version (administrator `enable`/`rollback` or review
  `approve`) sets it `SHARED`, so the resolver invariant "ENABLED ⇒ SHARED" holds and private
  drafts can never be generated from, even defensively. Rejected versions are tombstoned
  (ADR-018).
- **Publication stays approval-based.** Members cannot enable their own submissions; the review
  queue (Sprint 48) is the path into the shared catalog. Visibility is a read-reachability rule,
  not a second trust level: trust remains OFFICIAL / USER_APPROVED / UNTRUSTED.

## ADR-028: Approved package policies (V2.0)
**Status:** Accepted — implemented in Sprint 51  
- **Per-type allowlists, stored as settings.** `policy.approved.provider.<packageId>` and
  `policy.approved.template.<packageId>` hold version ranges (the resolver's documented range
  grammar: `*`, exact, wildcard, `^`, `~`, comparator sets). An empty allowlist for a package type
  means that type is unrestricted; the policy is active when at least one entry exists.
- **Administrator-authored, audited.** `PUT /api/v1/settings/package-policy` replaces the full
  document: every package id must be installed (any non-tombstoned version) and every range must
  parse. Changes are audited as `settings.package-policy`. Members may read the policy but never
  change it. Local mode's operator acts as the administrator (ADR-014).
- **Enforced by the resolver.** After version selection, the chosen template and every selected
  provider must be listed and covered by their range; otherwise resolution blocks with
  `TEMPLATE_NOT_APPROVED` / `PROVIDER_NOT_APPROVED` and a remediation pointing at the policy.
  Plans already persisted as snapshots stay immutable; the policy applies to new resolutions.
- **Approval is not implicit.** Enabling a package (review approve) publishes it to the shared
  catalog; organisations that run an allowlist must add the package to the policy explicitly.

## ADR-029: Policy engine — dependency and license rules (V2.1)
**Status:** Accepted — implemented in Sprint 52  
- **Two more policy dimensions.** ADR-028's package allowlists are extended with
  `policy.approved.dependency.<catalogKey>` (version range) and `policy.allowed-license.<licenseId>`
  settings. The same rules apply: empty means unrestricted, and all dimensions are replaced as one
  document by `PUT /api/v1/settings/package-policy` (administrator-only, audited).
- **Catalog keys are validated on write.** Dependency allowlist keys must exist in the active
  compatibility catalog; the catalog remains the single source of pinned versions (ADR-024).
  Whenever a dependency allowlist exists, dependencies without a catalog key are unapproved.
- **Licenses are SPDX-style and case-insensitive.** The allowlist applies to dependency-pin
  licenses and to the selected template/provider manifest `license` fields. Missing license
  metadata is treated as not allowed.
- **Stable diagnostics.** Blocking codes are `DEPENDENCY_NOT_APPROVED` and
  `LICENSE_NOT_APPROVED`, alongside ADR-028's `TEMPLATE_NOT_APPROVED` / `PROVIDER_NOT_APPROVED`;
  stored plan snapshots stay immutable and the policy applies to new resolutions only.

## ADR-030: Policy compliance report (V2.1)
**Status:** Accepted — implemented in Sprint 53  
- `GET /api/v1/settings/package-policy/report` evaluates the organization policy with the same
  `PackagePolicy` checks the resolver uses, against what a new resolution could pick: the
  enabled + valid template/provider versions and every artifact pinned in the active
  compatibility catalog. Report violations and resolution diagnostics therefore share the same
  stable codes (ADR-028/029).
- The report is read-only and advisory; it mutates nothing, is readable wherever the policy is
  readable (members included), and only administrators change the policy that produces it.

## ADR-031: Approved technology stacks / golden paths (V2.1)
**Status:** Accepted — implemented in Sprint 54  
- **Golden paths are curated spec fragments.** A golden path names a template (+ range), a build
  system, capability selections with concrete providers (+ ranges and configuration) and default
  parameters; stored as `golden-path.<id>` platform settings in the same shape as the
  corresponding ProjectSpec fragments.
- **Validated on write, advisory on use.** Administrators save stacks only when every referenced
  package is installed, every capability exists in the capability catalog and its provider
  declares it, and every range parses. Stacks pre-fill the wizard (`/create?stack=<id>`); the
  resolver stays authoritative and the policy rules (ADR-028/029) still apply to any plan built
  from a stack.
- **Role split.** Members browse and apply stacks; creating, replacing and deleting are
  administrator-only (filter matrix + controller check) and audited as `golden-path.save` /
  `golden-path.delete`.

## ADR-032: Audit retention (V2.1)
**Status:** Accepted — implemented in Sprint 55  
- **Configurable window, keep-forever default.** `audit.retention-days` (1–3650) enables purging
  of events older than the window; absent means events are kept forever (the V1 default of
  ADR-018). Administrators set or clear it via `PUT /api/v1/settings/audit-retention`; members may
  read the policy.
- **One sanctioned deletion path.** `AuditEventRepository.deleteOlderThan(cutoff)` is the only
  way events are removed; the audit log remains append-only otherwise. A manual purge
  (`POST /api/v1/settings/audit-retention/run`) always records `audit.retention.purge`; the hourly
  scheduled sweeper records it only when events were removed. Configuration changes are audited
  as `settings.audit-retention`.
- **Export before purge.** Export (Sprint 45) remains the way to retain evidence beyond the
  window; the purge never touches events at or after the cutoff.

## ADR-033: Package signing verification and policy enforcement (V2.1)
**Status:** Accepted — implemented in Sprint 56  
- **Publisher key registry.** Administrators register a publisher's public key (Base64 X.509
  SubjectPublicKeyInfo, validated as RSA/EC/Ed25519) as `publisher.key.<publisherId>`. Private
  keys never reach the platform. The import pipeline resolves keys from the static
  `forgex.publishers` configuration first, then the registry.
- **Signing policy, optional by default.** `signing.required` rejects unsigned non-builtin imports
  with `SIGNATURE_REQUIRED`; `signing.allowed-publishers` (when non-empty) restricts signed
  packages to those publishers (`SIGNATURE_PUBLISHER_NOT_APPROVED`). Built-in official packages
  are always exempt. Without policy the V1 semantics stay: a present signature must verify, an
  absent one is accepted (ADR-013/016 groundwork).
- **Administrator-only and audited.** Setting changes (`settings.package-signing`), publisher key
  registration (`publisher-key.register`) and removal (`publisher-key.delete`) are audited;
  members may read policies and the key registry (public data) but every non-GET under
  `/api/v1/settings/**` is administrator-only.
- **Visible outcomes.** Successful imports report `signature: {publisherId, keyId, status,
  keySource}`; rejected imports carry the stable diagnostic codes above in the validation report.

## ADR-034: Organization-level compatibility matrix (V2.1)
**Status:** Accepted — implemented in Sprint 57  
- **Organization bounds layered on the catalog.** The central compatibility catalog (ADR-024,
  with V2.0 overrides) decides which artifact versions exist; the organization matrix decides
  which of them are accepted: `compat.java` (allowed Java versions), `compat.build-systems`
  (maven/gradle) and `compat.dependency.<catalogKey>` (version ranges). Empty dimensions are
  unrestricted.
- **Enforced by the resolver.** Java and build-system checks block with `ORG_JAVA_NOT_ALLOWED`
  / `ORG_BUILD_SYSTEM_NOT_ALLOWED`; catalogued dependencies outside their organization range
  block with `ORG_DEPENDENCY_NOT_ALLOWED`. Existing plan snapshots stay immutable.
- **Administrator-only and audited.** `PUT /api/v1/settings/compatibility-matrix` replaces the
  bounds (validating Java versions, build systems and catalog keys/ranges), is audited as
  `settings.compatibility-matrix`, and GET exposes the effective matrix including per-artifact
  compliance for the Settings editor.

## ADR-035: Offline / air-gapped package catalog bundles (V2.1)
**Status:** Accepted — implemented in Sprint 58  
- **One deterministic bundle.** `GET /api/v1/packages/offline-catalog/export` (administrator-only)
  produces a deterministic ZIP with `catalog.json` (`format: forgex.offline-catalog`, version 1;
  per-package type, id, version, archive SHA-256, path) and `packages/<type>/<id>/<version>.zip`
  for every enabled, valid, non-tombstoned package version. Exporting the same catalog twice is
  byte-identical.
- **Import re-runs the regular pipeline.** `POST /api/v1/packages/offline-catalog/import` feeds
  each archive through the unchanged import pipeline (archive safety, manifest validation,
  signature and policy checks); imported versions arrive DISABLED + UNTRUSTED in the shared
  catalog and provenance records `source_type = OFFLINE_CATALOG` (migration V009). Each package
  keeps its own outcome; a missing/malformed manifest or checksum mismatch fails the package or
  bundle explicitly.
- **Role split.** Exports are administrator-only; imports follow the member submission path (the
  same rule as upload and Git imports).

## ADR-036: Private artifact and dependency mirrors (V2.1)
**Status:** Accepted — implemented in Sprint 59  
- **Mirrors are organization settings.** Administrators declare private Maven/Gradle repository
  mirrors as `mirror.repository.<id>` platform settings (plain http(s) URLs without credentials,
  query strings or fragments; up to 10). `GET/PUT /api/v1/settings/dependency-mirrors` reads and
  replaces the full list, with writes audited as `settings.dependency-mirrors`.
- **Frozen into plans.** Configured mirrors are written into the generation plan
  (`dependencyMirrors`), so plans remain immutable and reproducible; existing plans and plans
  created without mirrors do not change.
- **Injected into generated builds.** The generator writes the mirrors into generated build
  files: `<repositories>`/`<pluginRepositories>` in Maven POMs and `maven { url = uri(...) }`
  entries at the top of Gradle `repositories { }` blocks — deterministic and idempotent.

## ADR-037: Custom organization templates (V2.1)
**Status:** Accepted — implemented in Sprint 60  
- **Organization files, not full templates.** "Custom organization templates" are
  administrator-defined files (standard `CODEOWNERS`, license notes, org README fragments…) added
  to every generated project — not separate template packages (private catalogs already cover
  those). Stored as the `organization-template` platform setting; limits: 20 files, 32 768 chars
  each, 128 K total.
- **Frozen into plans, rendered at generation.** The resolver freezes path+content into the plan
  (`organizationFiles`) so plans stay immutable and reproducible; the generator renders the
  content through the restricted FreeMarker renderer with the regular project model
  (`${project.artifactId}`, `${project.groupId}`, …).
- **No collisions.** A path colliding with a template/provider output blocks the plan
  (`ORG_TEMPLATE_COLLISION`) at resolution time and again defensively at generation; the plan file
  inventory includes the organization files.
- **Governance split.** Members read the overlay definition; only administrators change it
  (audited `settings.organization-template`).

## ADR-038: OIDC single sign-on (V2.1)
**Status:** Accepted — implemented in Sprint 61  
- **Authorization-code flow, JDK-only crypto.** OIDC login uses the authorization-code flow with
  `state` and `nonce` protection; ID tokens are verified with the JDK's RSA/ECDSA implementations
  against the provider's JWKS (RS256/384/512, ES256/384/512; `none`/HMAC rejected). Claims
  checked: `iss`, `aud`, `exp`/`nbf` (60 s leeway), `nonce`, non-empty `sub`.
- **Configuration vs secrets.** Provider endpoints and the account mapping live in
  `sso.oidc.*` platform settings (administrators write, audited `settings.sso-oidc`; https only,
  loopback http allowed). The client secret comes from `forgex.security.oidc-client-secret` and
  is never stored in settings or returned by the API.
- **Identity mapping.** The configured username claim (email / preferred_username / sub
  fallbacks) is normalized into a platform username. With auto-provisioning the first sign-in
  creates the account (`UserService.provisionExternal`) with the default role — the very first
  account becomes ADMIN; without it unknown identities are rejected. Disabled accounts cannot
  sign in.
- **Public endpoints.** `/api/v1/auth/oidc/status|start|callback` are public (they produce the
  session); the callback shares the login rate limit; failures redirect to `/login?oidcError=…`.

## ADR-039: Catalog discovery metadata (V2.2)
**Status:** Accepted — implemented in Sprint 62  
- **Metadata comes from manifests.** `license`, the signing `publisherId` and the optional
  `deprecation` block (`status`, `message`, `replacementId`) are surfaced on every catalog
  summary and version view as `metadata`; absent fields stay null.
- **Discovery filters.** The template and provider catalog endpoints accept exact `publisher`
  and case-insensitive `license` filters (bounded tokens, malformed values 400). Metadata
  filtering runs after the SQL filters and the result is paged in memory so page totals stay
  exact.
- **Deprecation is a warning, not a block.** A package whose manifest declares a deprecation
  resolves with a `PACKAGE_DEPRECATED` warning naming the replacement; plans still build so
  existing profiles keep working.

## ADR-040: Publisher profiles and directory (V2.2)
**Status:** Accepted — implemented in Sprint 63  
- **One directory, three sources.** The publisher directory merges administrator-authored
  profiles (`publisher.profile.<id>` settings), publishers with a registered signing key
  (`PublisherKeyService`) and publishers referenced by installed package manifests
  (`signing.publisherId`). Each entry carries key-registration status and provider/template
  package counts.
- **Profiles are curated and audited.** `PUT/DELETE /api/v1/publishers/{publisherId}` are
  administrator-only (audited `publisher.profile.save` / `publisher.profile.delete`); members
  read the directory. Validation covers the publisher id pattern, display name, homepage (https,
  loopback http allowed) and contact email.
- **Profiles never grant trust.** A profile is descriptive identity metadata; it does not
  register signing keys or affect trust levels (ADR-014, ADR-033).

## ADR-041: Curated official packages (V2.2)
**Status:** Accepted — implemented in Sprint 64  
- **Curation is an administrator list.** Installed package ids marked curated live in
  `curated.package.provider.<id>` / `curated.package.template.<id>` settings; `PUT
  /api/v1/settings/curated-packages` replaces the list (ids must be installed, audited
  `settings.curated-packages`). Members read the list and the resulting catalog state.
- **Promotion in the catalog.** Summaries carry `curated`; curated packages sort first within the
  catalog listing (ties keep package-id order so paging stays deterministic), and the catalog
  endpoints accept a `curated=true|false` filter next to publisher/license.
- **Advisory, not trust.** Curation is a discovery signal only — it does not change trust levels
  or bypass the resolver/policy checks.

## ADR-042: Community package reviews (V2.2)
**Status:** Accepted — implemented in Sprint 66  
- **Members review installed packages.** A review is a 1–5 rating with an optional comment
  (≤1000 chars), one per account per package; the package id must be installed. Stored in the
  `package_reviews` table (migration V010). Local mode has a single `local-operator` reviewer.
- **Reviews are advisory discovery feedback.** Aggregate count and average ride on catalog
  summaries and card UI, but reviews never change trust levels, curated state or resolver/policy
  outcomes.
- **Moderation is administrator-only and audited.** Members save/replace and delete only their
  own review (`package.review.save` / `package.review.delete`); administrators may remove any
  review via `DELETE /api/v1/packages/reviews/{reviewId}` (`package.review.moderate`, details
  capture the removed content for accountability). Removal is a hard delete; the audit log is
  the retention mechanism.

## ADR-043: Optional private package registries (V2.2)
**Status:** Accepted — implemented in Sprint 67  
- **A registry is another ForgeX server.** Administrators configure registries as
  `package.registry.<id>` settings (name, base URL, account, password); the base URL must be
  https (loopback http accepted for testing) without credentials/query/fragment. Configuration
  changes are audited (`settings.registries` / `settings.registries.delete`) and the stored
  password is never returned by the API.
- **Peer servers speak the normal protocol.** The serving side (`GET /api/v1/registry/packages`,
  `GET /api/v1/registry/{providers|templates}/{id}/versions/{version}/archive`) exposes only
  ENABLED + SHARED versions with archive checksums, behind the standard session login. The
  consuming side logs in with the configured account (session cookie), proxies listings
  server-side and never follows redirects; response and archive sizes are capped.
- **Pulls enter the ordinary import pipeline.** `POST /api/v1/registries/{id}/import` downloads
  the archive (optional pinned checksum verified), records `REGISTRY` provenance (migration
  V011) and imports DISABLED + UNTRUSTED — members receive a private submission, administrators
  publish to the shared catalog pending enable. Every pull is audited
  (`registry.package.import`). Registry packages grant no trust; the enable/review flow is the
  same as for ZIP uploads.

## ADR-044: Language families and toolchain adapters (V3.0)
**Status:** Accepted — architecture direction; implementation follows in Sprints 69+ (review
document: `specs/V3_DISCOVERY.md`)  
- **Project family is the extension point.** Non-Java generation arrives as new `projectKind`
  families (template/provider packages in the existing schemas) — the engine never learns a
  language; language knowledge lives in packages and the compatibility catalog.
- **Build verification becomes catalog-driven.** Per-family `buildVerification` blocks
  (tool, args, environment requirements) replace the hard-coded `mvn -B verify`; Java families
  emit the identical command from the catalog so the refactor is behavior-neutral. Package-manager
  installs stay outside verification until a sandboxed worker exists (ADR-016 constraints carry
  over per tool).
- **Dependency logic stays per-ecosystem.** The resolver consumes only the generic contract
  (artifact key → pinned version → license); Maven BOM/`versionRef` machinery is an adapter.
  Capabilities keep one id; providers declare the project families they support and the resolver
  blocks mismatches with diagnostics instead of forking capability semantics.
- **Every V3.0 sprint is gated on the invariants** in the review document, foremost: existing
  Java plans stay byte-identical (golden-plan tests), determinism and declarative-package safety
  are unchanged.

## ADR-045: AI-assisted project design (V3.1)
**Status:** Accepted — architecture direction; implementation follows in Sprints 79+ (review
document: `specs/V3_1_AI_DISCOVERY.md`)  
- **AI proposes, the resolver disposes.** The AI adapter returns a suggestion document (family +
  capability/provider picks with reasons); turning it into a plan goes through the ordinary
  `ProjectSpec` → `Resolver` path with policy, matrix, family gating and conflicts unchanged.
  There is no AI-only path into a plan, and the planHash stays resolver-owned.
- **Assistant endpoints are administrator-configured and audited.** `ai.endpoint.<id>` settings
  (OpenAI-compatible base URL, API key stored and never returned, model, prompt version) gate
  the feature; without one the assistant answers `AI_NOT_CONFIGURED`. Audit carries metadata and
  a prompt hash — never the requirements text, which is also never persisted.
- **Strict machine contract over the model.** The adapter (pure JDK HTTP, RegistryClient
  discipline) accepts only a schema-valid JSON suggestion; malformed or prose replies surface as
  `AI_SUGGESTION_MALFORMED`. Suggestions are validated against the live catalog before display
  and land in the wizard as pre-filled, user-editable state — every material selection is
  confirmed by the user before resolve.

## ADR-046: Advanced generation and lifecycle automation (V3.2)
**Status:** Accepted — architecture direction; implementation follows in Sprints 83+ (review
document: `specs/V3_2_DISCOVERY.md`)  
- **Scaffolding becomes language-neutral data.** The resolver keeps validating and freezing the
  domain scaffolding block structurally; the logical-type → language-type mapping moves out of
  resolver code into per-family adapter data consumed by providers. Java output stays
  byte-identical (golden-plan tests). CRUD generators are ordinary providers scoped to their
  project families.
- **The upgrade assistant extends the existing regeneration pipeline to files.** Re-resolve and
  plan diff already exist (`GenerationJobService.regenerate`); the upgrade adds a file-level
  diff against the live project directory using stored generation-report checksums, classifies
  files (unchanged / user-modified / new) and requires explicit per-file decisions — preview
  first, never silently overwrite a user-modified file, previous immutable artifact as backup.
- **Blueprints are project families; bundles and CI output are data.** Event-driven and
  microservice blueprints arrive as new families/templates; observability/deployment bundles are
  curation plus AI suggestions; CI pipeline files are opt-in template output. Drift analysis is
  a read-only checksum comparison — no write path.

## ADR-047: Operations bundles, template migrations and release drills (V3.3)
**Status:** Accepted — architecture direction; implementation follows in Sprints 92+ (review
document: `specs/V3_3_DISCOVERY.md`)  
- **Deployment and observability output are ordinary opt-in providers.** A single additive slot
  kind (`root-files`, project-relative targets validated by the existing path guard) lets providers
  contribute root-level deployment files such as `Dockerfile` and `docker-compose.yml`; products
  and observability surfaces are rendered from the plan's resolved `build` block, are family- and
  template-scoped, and never contact Docker daemons or the network.
- **Bundles are curation, not a runtime concept.** A bundle is a saved golden path/stack over
  ordinary capability/provider selections (plus curated packages and AI suggestions); the resolver
  stays authoritative and no plan or API type becomes a bundle.
- **Template migrations are declarative and advisory.** Template manifests may carry versioned
  migration recipes (rename/remove hints, new parameters, notes); they are never executed, and the
  upgrade assistant surfaces the applicable recipe alongside its real plan/file diff, leaving every
  write to the existing preview → decision → backup flow.
- **Release drills produce real evidence or stay open.** The SQLite migration rollback drill is
  automated as a test; PostgreSQL and Docker clean-install drills remain documented runbooks whose
  checkboxes stay open until executed on a capable host.

## ADR-048: Polyglot depth and browser-side generation (V3.4)
**Status:** Accepted — architecture direction; implementation follows in Sprints 97+ (review
document: `specs/V3_4_DISCOVERY.md`)  
- **Scaffolding reaches the Go family as catalog data.** `go-http-service` declares
  `scaffoldingTypes` (Go/SQL mapping) and an ordinary `crud-go` provider renders struct, store,
  service and test per table from the same plan block; existing plans stay byte-identical.
- **Client SDKs share one derivation across languages.** Python and Go clients join the
  TypeScript client as outputs derived from the plan's normalized scaffolding/OpenAPI model; a
  single `api-sdk` selection produces the contract and language clients, and cross-language
  contract tests keep them aligned.
- **The browser application is a project family.** A static TypeScript SPA (`web-typescript-app`)
  ships as a template family with its own slots and a real npm smoke — no engine changes.
- **Toolchain honesty is a gate.** Output for families whose toolchain cannot compile locally (Go)
  is verified structurally (`gofmt -e`, content assertions) and the family stays `declared`; no
  toolchain pass is claimed without execution.

## ADR-049: Polyglot delivery polish (V3.5)
**Status:** Accepted — architecture direction; implementation follows in Sprints 107+ (review
document: `specs/V3_5_DISCOVERY.md`)  
- **Build system is template-derived draft data.** The wizard draft, runtime step, saved profiles
  and stacks carry the selected template's declared build system and the catalog's tool-version
  pin instead of assuming Maven; the resolver remains authoritative for mismatch diagnostics.
- **Toolchain pins live in catalog data.** The compatibility catalog gains the `platform.dotnet`
  pin and exposes platform pins keyed by build system for wizard hints; no client-side rules.
- **Deployment providers cover long-lived processes only.** `deploy-docker` extends to the .NET
  minimal API and the static TypeScript web app; CLI-style scaffolds stay out rather than
  shipping fake long-running containers, and Docker builds remain host runbook steps.
- **Migration recipes are exposed, not executed.** The template catalog API carries each
  template version's manifest `migrations`, and the history regenerate panel renders the same
  advisory recipe block as the upgrade panel.

## Resolved Sprint 0 open decisions

| Decision | Resolution |
|---|---|
| Spring Boot 3.x baseline | 3.5.16, Java 21 (ADR-011) |
| Maven/Gradle and Java matrix | Maven 3.9.16, Java 21; Gradle 8.14.2 for catalog-verified Gradle families only (ADR-012, ADR-010) |
| Provider manifest schema and signature strategy | Schema v1 frozen in `schemas/manifest/`; no signatures in V1, reserved for v2 (ADR-013) |
| Package trust states and approval | OFFICIAL / USER_APPROVED / UNTRUSTED; import disabled, explicit enable (ADR-014) |
| Git import in V1 | No; ZIP only. V1.1: https:// sources pinned to a full commit SHA, constrained subprocess, file:// local mode only (ADR-015) |
| Build verification isolation | Constrained local subprocess; server mode disabled pending sandbox worker (ADR-016) |
| Authentication in local vs server mode | Local: none (loopback bind); server: mandatory and currently fails closed (ADR-017) |
| Artifact retention defaults | 30 days, metadata retained indefinitely, referenced blobs protected (ADR-018) |
| License policy | Apache-2.0 platform, user-owned generated code, permissive official catalog (ADR-019) |
