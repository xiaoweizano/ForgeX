# ForgeX Domain Model (frozen Sprint 0)

This document defines the core domain concepts, aggregates, states and invariants. It is the basis
for the core modules in `backend/forge-core` and the persistence schema created in Sprint 1.

Dependency direction: `common <- core <- {repository, storage, api} <- app`. Domain types have no
dependency on Spring MVC, HTTP request types or frontend concepts.

## 1. Identifiers and time

- Every platform entity has a ULID `id` (26-character Crockford Base32). Generation plans and
  artifacts use ULIDs too, but IDs are never embedded in generated project content.
- Installed package versions have an additional immutable `instanceId` (ULID). Foreign keys and
  generation snapshots reference `instanceId`, not the mutable `(packageId, version)` text pair.
- Timestamps are UTC. Persistence adapters store ISO-8601 text in SQLite and `TIMESTAMPTZ` in
  PostgreSQL; the API returns RFC 3339 strings.
- `IdGenerator` and `Clock` are ports so tests are deterministic. Production uses the system clock
  and a thread-safe ULID generator.

## 2. Aggregates

### 2.1 ProviderPackageVersion

A single immutable installed version of a provider package.

| Field | Meaning |
|---|---|
| `instanceId` | ULID identity of this installed version |
| `packageId` | manifest `id`, e.g. `org.forgex.auth.sa-token` |
| `version` | SemVer |
| `name`, `description`, `category`, `license`, `maintainers` | snapshot of manifest metadata |
| `manifestJson` | parsed manifest stored as canonical JSON |
| `manifestSha256` | SHA-256 of canonical manifest JSON |
| `archiveStorageKey` | platform-generated storage key |
| `archiveSha256`, `archiveSize`, `archiveEntryCount` | computed at import |
| `validationStatus` | `PENDING`, `VALID`, `INVALID` |
| `validationReport` | structured diagnostics from import validation |
| `lifecycleStatus` | `DISABLED`, `ENABLED` |
| `trustLevel` | `OFFICIAL`, `USER_APPROVED`, `UNTRUSTED` |
| `minimumForgeXVersion`, `schemaVersion` | compatibility metadata |
| timestamps, `installedBy` | audit metadata |

Invariants:
- `(packageId, version)` is unique. Re-importing the same version with different content is
  rejected; a new version must be published instead.
- Manifest content and archive bytes are immutable after installation.
- Only `VALID` packages may be enabled.
- `UNTRUSTED` packages may not be enabled without an explicit operator/admin action; enabling
  changes trust to `USER_APPROVED` (official packages ship `OFFICIAL`).
- Disabling is immediate for new resolutions; existing generation records keep their references.

### 2.2 TemplatePackageVersion

Same lifecycle, trust, integrity and immutability rules. Additional snapshot fields:
`projectKind`, `buildSystems`, `providesCapabilities`, `requiredCapabilities`, `parametersSchema`.

Template versions are independent from provider versions but must satisfy the active compatibility
catalog before they can be offered for a project family marked `verified`.

### 2.3 PackageSource

Describes where the package came from: `UPLOAD`, `GIT` (reserved for V1.1) or `BUILTIN`.
Stores source URI, immutable revision (Git commit) when applicable, upload original filename and
timestamps. Never stores credentials. V1 only produces `UPLOAD` and `BUILTIN`.

### 2.4 PackageFile

Per-file integrity inventory computed by the platform: `instanceId`, normalized relative `path`,
`sha256`, `sizeBytes`. No executable or script files are run. Paths are stored normalized and are
never used as filesystem paths outside the package store.

### 2.5 CapabilityDefinition

Official capability taxonomy entry: `id`, `catalogVersion`, `name`, `description`, `domain`,
`status`, `satisfaction`, `selection` rules, `standardFeatures`, `baselineFeatures`, `release`.
Seeded from `catalog/capabilities.yaml`; immutable per catalog version.

### 2.6 CompatibilityCatalog

An immutable snapshot of `catalog/compatibility.yaml`: `version`, canonical `contentJson`,
`sha256`, `status` (`ACTIVE`, `ARCHIVED`), `importedAt`. Exactly one catalog version is active.
Generation plans pin the catalog version they used.

### 2.7 ProjectProfile

Saved user configuration: `id`, `name`, `description`, normalized `specJson`, `specSha256`,
optimistic `version`, timestamps. Creating a generation from a profile snapshots the spec; later
profile edits never mutate past generation records.

### 2.8 GenerationJob

Tracks a generation attempt. A job references the normalized spec, the selected template, the
frozen plan snapshot and artifacts.

States:

```text
CREATED -> VALIDATING -> RESOLVING -> PLANNED -> RENDERING -> PACKAGING -> COMPLETED
                 |            |            |            |
                 +------------+------------+------------+--> BLOCKED (invalid selection/conflict)
                                                           FAILED (internal error)
                                                           CANCELLED (user cancellation)
```

Rules:
- `BLOCKED` is produced by resolution diagnostics with severity `blocked`. No files are rendered.
- `FAILED` never leaves a partial artifact visible; partial workspaces are cleaned or quarantined.
- `COMPLETED` requires a persisted artifact row with checksum.
- Build verification is separate and never changes artifact bytes or the job's generation state.

### 2.9 GenerationPlanSnapshot

Immutable canonical JSON + `planSha256` + `generatorVersion` + `catalogVersion`. Contains every
exact package version/digest, normalized input, resolved dependency and file plan. Preview, final
rendering and the generation report all read the same snapshot.

### 2.10 GenerationArtifact

`id`, `jobId`, generated file name, storage key, `sha256`, `sizeBytes`, `createdAt`, `expiresAt`,
`pinned`. Downloads are authorized server-side. The platform never overwrites an existing output
directory (ZIP delivery only in V1) and never stores artifacts inside the web root.

### 2.11 BuildVerification

Separate state machine: `REQUESTED -> RUNNING -> PASSED | FAILED | TIMED_OUT | CANCELLED`, with
`REJECTED` when policy forbids verification (for example server mode without a sandbox worker).
Stores command profile, exit code, duration, sanitized log storage key, timestamps. Logs redact
environment values and secrets. It does not modify the generation artifact.

### 2.12 AuditEvent

Append-only security/administration record: `id`, `eventType`, `actor`, `subjectType`, `subjectId`,
structured `detailsJson`, `traceId`, `occurredAt`. Package lifecycle, build verification, settings
changes and safety-relevant failures are audited. Secrets and authentication headers are never
recorded.

### 2.13 PlatformSetting

Key/value settings with `updatedAt`. Settings exposed to the UI are a safe subset; secrets live in
external configuration, not in this table or API responses.

## 3. Capability selection model

- A capability definition states whether one primary implementation is allowed
  (`selection.singlePrimary`) and whether supporting implementations may coexist.
- Each selected capability may be `primary` or `supporting`.
- A template's `providesCapabilities` satisfies structural capabilities without a provider (for
  example `web` for the Spring Boot Web template).
- A provider's `requires` entries must be satisfied by the template or by selected/implied providers.
  If a requirement names allowed providers and exactly one enabled compatible provider exists, the
  resolver may imply it with an `info` diagnostic; otherwise generation is blocked with remediation.
- Capability does not imply another capability. Authentication does not provide data scope; data
  scope does not provide authentication or ORM.
- Provider feature coverage is checked against `baselineFeatures` (warning) and template
  `requiredCapabilities.features` (blocked when missing).

## 4. Trust and lifecycle

| State | Allowed transitions |
|---|---|
| `validationStatus: PENDING` | `VALID`, `INVALID` |
| `validationStatus: VALID` | `INVALID` only via re-validation of a new uploaded version |
| `lifecycleStatus: DISABLED` | `ENABLED` after validation and explicit approval |
| `lifecycleStatus: ENABLED` | `DISABLED` immediately |
| `trustLevel: UNTRUSTED` | `USER_APPROVED` on explicit enable |
| `trustLevel: OFFICIAL` | unchanged by enable/disable |
| `trustLevel: USER_APPROVED` | unchanged by disable/enable |

Package versions are never hard-deleted while referenced by a generation record. "Delete" is a
logical tombstone (`DISABLED`, hidden from default catalog queries) preserving the archive blob.

Approval rules:
- Local mode: the local operator may enable imported packages.
- Server mode: only an authenticated administrator may enable imported packages. Server mode is not
  production-ready until server authentication lands; until then it fails closed (ADR-017).

## 5. Repositories and ports

Core defines ports; adapters live in `forge-repository`, `forge-storage` and future modules:

- `ProjectProfileRepository`
- `ProviderPackageRepository`, `TemplatePackageRepository`
- `CapabilityDefinitionRepository`
- `CompatibilityCatalogRepository`
- `PackageFileRepository`, `PackageSourceRepository`
- `GenerationJobRepository`, `GenerationPlanSnapshotRepository`
- `GenerationArtifactRepository`, `BuildVerificationRepository`
- `AuditEventRepository`, `PlatformSettingRepository`
- `PackageBlobStore`, `ArtifactStore`
- `BuildVerifier`
- `StorageDiagnosticsPort`, `DatabaseDiagnosticsPort`
- `IdGenerator`, `Clock`

Repository contracts are vendor-neutral and pagination is explicit. No vendor SQL leaks into domain
services.

## 6. Cross-aggregate invariants

1. A generation plan only references `VALID` + `ENABLED` package versions.
2. Every dependency in a plan has an exact version and a source; uncataloged versions are blocked by
   default.
3. A plan is immutable, and its `planHash` is stable across preview and generation.
4. Output paths are normalized project-relative paths inside the generation workspace; no path
   escapes, absolute paths or drive letters.
5. No package-supplied script executes during import, generation or verification setup.
6. Secrets are supplied at runtime; generated projects contain placeholders or environment
   references, never real secret values.
7. Existing generation records remain interpretable after package updates or tombstones because they
   reference immutable instance IDs, digests and the catalog version.
8. Local mode never requires a login but binds to loopback by default; server mode fails closed until
   authentication is configured.

## 7. Persistence outline (Sprint 1)

Tables: `schema_migration`, `platform_setting`, `capability_definition`, `template_package`,
`provider_package`, `package_file`, `package_source`, `project_profile`, `generation_job`,
`generation_plan_snapshot`, `generation_artifact`, `build_verification`, `compatibility_catalog`,
`audit_event`.

Dialect-specific DDL lives under `db/migration/sqlite/` and `db/migration/postgresql/`. SQLite uses
TEXT timestamps, INTEGER booleans and JSON text; PostgreSQL uses TIMESTAMPTZ, BOOLEAN and JSONB.
Identifiers are TEXT in both dialects. Both adapters implement the same repository contracts and are
verified independently.