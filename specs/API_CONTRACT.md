# API Contract (Sprint 0 draft, `/api/v1`)

The machine-readable draft is `specs/openapi/forgex-v1.yaml` (OpenAPI 3.1). Canonical request and
plan schemas are the JSON Schemas under `schemas/`; OpenAPI references them directly. This document
records the rules that apply across endpoints.

## 1. Principles

- The backend is authoritative. The UI may hint, but every input is validated server-side.
- Responses use one envelope: `{code, message, data, traceId}` with correct HTTP status codes.
- Structured diagnostics are returned for resolver outcomes; never a bare "bad request" for a
  resolvable conflict.
- No stack traces, SQL, absolute filesystem paths, internal storage keys or secrets are returned.
- All timestamps are RFC 3339 UTC strings. All entity IDs are ULID strings.
- Endpoints are versioned under `/api/v1`; additive changes are allowed within v1, breaking changes
  require `/api/v2`.

## 2. Envelope

```json
{
  "code": "OK",
  "message": "OK",
  "data": {},
  "traceId": "01JG8WX4C8Y4K7M2R5T9V3B6QD"
}
```

- `code`: stable machine-readable string (see section 6).
- `message`: safe human-readable summary. Not a substitute for structured diagnostics.
- `data`: typed payload; `null` when there is no payload. Error details may include
  `violations` or `diagnostics`.
- `traceId`: request correlation ID. Echoed in the `X-Trace-Id` response header and written to logs.

### 2.1 Trace ID rules

- The server accepts an incoming `X-Trace-Id` only when it is 8-64 characters of
  `[A-Za-z0-9._-]`; otherwise it generates a ULID.
- The accepted/generated value is returned in `X-Trace-Id` and the envelope.
- Trace IDs are sanitized before logging to prevent log injection.

### 2.2 Validation errors

HTTP 400, code `VALIDATION_FAILED`:

```json
{
  "code": "VALIDATION_FAILED",
  "message": "Request validation failed.",
  "data": {
    "violations": [
      { "field": "project.packageName", "message": "must be a valid Java package name" }
    ]
  },
  "traceId": "..."
}
```

Validation messages never include raw input values that may contain secrets.

## 3. Pagination

List endpoints use 1-based pagination:

```json
{
  "items": [],
  "page": { "number": 1, "size": 20, "totalItems": 0, "totalPages": 0 }
}
```

- `page` defaults to 1, `size` to 20, maximum `size` 200.
- Invalid values produce `VALIDATION_FAILED`.
- Filters are explicit query parameters; unknown filters are rejected.

## 4. Authentication and authorization

| Runtime | Rule |
|---|---|
| Local | Single user, binds to loopback by default, no platform login. API still validates all input. |
| Server | Authentication required for every endpoint except liveness health. Administrator role required for package administration and settings. |

Server-mode schemes (contract; implemented with server authentication in a later sprint):

- `sessionAuth`: HttpOnly `FORGEX_SESSION` cookie for the UI. State-changing requests also require
  the `X-CSRF-Token` header (double-submit).
- `bearerAuth`: `Authorization: Bearer <api-token>` for API clients/CLI.

Fail-closed rule until server authentication exists: server mode returns HTTP 503 with
`SERVER_MODE_NOT_READY` for every endpoint except `/api/v1/system/health` unless the explicit,
warned-about `forgex.security.allow-unauthenticated-server-mode` flag is set. This prevents an
unauthenticated server deployment.

Health is always public. Generated project downloads require authorization in server mode and use
platform-issued generation IDs; storage keys and filesystem paths are never accepted from clients.

## 5. Endpoint groups

| Group | Endpoints | Notes |
|---|---|---|
| System | `GET /system/health`, `GET /system/info`, `GET /system/storage` | Health public; info/storage restricted in server mode |
| Settings | `GET /settings`, `PUT /settings` | Safe subset only; secrets are not stored or returned |
| Catalog | `GET /capabilities`, `GET /templates`, `GET /templates/{id}/versions`, `GET /templates/{id}/parameters-schema`, `GET /providers`, `GET /providers/{id}/versions`, `GET /providers/{id}/configuration-schema`, `GET /compatibility` | Enabled/valid packages by default; schema endpoints serve bundled JSON Schemas for wizard forms (404 when absent) |
| Packages | `POST /packages/providers/import`, `POST /packages/templates/import`, `POST /packages/git-import`, `POST /packages/{type}/{id}/validate`, `POST /packages/{type}/{id}/enable`, `POST /packages/{type}/{id}/disable`, `POST /packages/{type}/{id}/rollback`, `DELETE /packages/{type}/{id}` | Import starts DISABLED + UNTRUSTED; git-import takes `{type, repositoryUrl, commit}` and pins a full commit SHA (ADR-015); template/provider summaries reflect the enabled version and carry `installedVersions` + `updateAvailable` |
| Generation | `POST /generations/resolve`, `POST /generations`, `GET /generations/{id}`, `GET /generations/{id}/preview`, `GET /generations/{id}/download`, `POST /generations/{id}/verify-build`, `GET /generations/{id}/report`, `GET /generations/{id}/compare/{otherId}`, `POST /generations/{id}/regenerate`, `POST /generations/{id}/write/preview`, `POST /generations/{id}/write`, `POST /generations/{id}/upgrade`, `POST /generations/{id}/drift` | Resolve is synchronous; generation and verification are asynchronous jobs. Write endpoints require the local runtime mode: preflight reports NEW/UNCHANGED/CONFLICT per file, execution needs explicit per-file overwrite/skip decisions and backs up every overwrite under `.forgex-backup/` (V1.3). The upgrade endpoint (local runtime mode, V3.2) previews a file-level diff of the freshly resolved plan against the directory using the old generation report checksums (`NEW`, `UNCHANGED_SINCE_GENERATION`, `USER_MODIFIED`, `UP_TO_DATE`, `REMOVED_FROM_PLAN`); `confirmed=true` needs an explicit `replace`/`keep`/`merge-later` decision per locally modified file, creates the new generation as an immutable job (the old artifact stays as backup), backs up every overwrite under `.forgex-backup/<newJobId>-<timestamp>/` and never deletes files the plan dropped. The drift endpoint (local runtime mode, V3.2) is read-only: it compares a directory with the job's report checksums and reports `MODIFIED`/`DELETED`/`ADDED` files (identical files are only counted); build, VCS, cache and backup directories and the generation report file itself are ignored. Regenerate and upgrade previews also return applicable declarative template migration recipes (`migrations`, V3.3): advisory hints (renamed/removed files, new parameters, notes) that are never executed |
| Profiles | `GET /projects`, `POST /projects`, `GET /projects/{id}`, `PUT /projects/{id}`, `DELETE /projects/{id}`, `GET /projects/{id}/export`, `POST /projects/import` | Saved `ProjectSpec` drafts for the wizard; the spec is schema-validated on every write, names are unique (`CONFLICT` otherwise); export is a bare versioned JSON document (`format: forgex.profile`, version 1), import validates the spec through the same pipeline and accepts an optional `name` override |

`{type}` is `provider` or `template`.

## 6. API codes

| Code | Typical HTTP status | Meaning |
|---|---|---|
| `OK` | 200/201/202 | Success |
| `ACCEPTED` | 202 | Asynchronous job accepted |
| `VALIDATION_FAILED` | 400 | Request schema/field validation failed |
| `BAD_REQUEST` | 400 | Semantically invalid request |
| `UNAUTHORIZED` | 401 | Missing/invalid credentials |
| `FORBIDDEN` | 403 | Authenticated but not allowed |
| `NOT_FOUND` | 404 | Resource does not exist |
| `CONFLICT` | 409 | Duplicate/impossible state transition |
| `GENERATION_BLOCKED` | 409 | Resolver returned blocked diagnostics |
| `PACKAGE_INVALID` | 409 | Package failed validation |
| `PACKAGE_VERSION_IMMUTABLE` | 409 | Same version with different content |
| `ARTIFACT_EXPIRED` | 410 | Download artifact expired |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | Wrong content type |
| `PAYLOAD_TOO_LARGE` | 413 | Upload/body exceeds limits |
| `RATE_LIMITED` | 429 | Rate limit exceeded |
| `SERVER_MODE_NOT_READY` | 503 | Server authentication not configured |
| `BUILD_VERIFICATION_UNAVAILABLE` | 503 | Verification disabled/unsupported |
| `STORAGE_UNAVAILABLE` | 503 | Storage not writable/available |
| `DATABASE_UNAVAILABLE` | 503 | Database unavailable |
| `INTERNAL_ERROR` | 500 | Unexpected failure; details stay server-side |

`POST /generations/resolve` returns HTTP 200 for `valid`, `warning` and `blocked` outcomes; the
outcome is in `data.status` with structured diagnostics. When the template itself cannot be resolved
(`TEMPLATE_NOT_FOUND` / `TEMPLATE_VERSION_UNAVAILABLE`), `data.template`, `data.projectKind` and
`data.buildSystem` are `null`; every other blocked outcome still reports the resolved template so the
UI can name the offending package. Creating a generation with blocked
diagnostics returns HTTP 409 `GENERATION_BLOCKED` with the same diagnostics.

## 7. Generation lifecycle in the API

1. `POST /generations/resolve` — synchronous resolution; no persistence. Returns selected versions,
   diagnostics, dependency/file counts.
2. `POST /generations` — body contains `spec`, `acknowledgedWarnings` and optional
   `clientRequestId`. Idempotent per caller for the same `clientRequestId` while the job is active.
   Returns `202 Accepted`, a `Location` header and the job.
3. `GET /generations/{id}` — state, plan hash, artifact summary, verification summary.
4. `GET /generations/{id}/preview` — available from `PLANNED` onward; derived from the immutable
   plan, same data used for rendering.
5. `GET /generations/{id}/download` — only `COMPLETED`; ZIP with `Content-Disposition`, SHA-256 in
   `X-Artifact-SHA256`; expired artifacts return 410.
6. `POST /generations/{id}/verify-build` — explicit action; `202` with a verification record. In
   server mode without a sandbox worker returns 503 `BUILD_VERIFICATION_UNAVAILABLE`.
7. `GET /generations/{id}/report` — generation report after completion, including plan hash,
   packages, dependencies, file checksums and verification result.

Previews and reports never contain secrets. Environment requirements are listed by name with
`sensitive: true`; values are not accepted by the API and are not stored.

## 8. Package import and lifecycle

- Upload is `multipart/form-data` with a single ZIP. Content type and archive limits are enforced
  before extraction.
- Import performs the validation pipeline in `schemas/README.md`, stores per-file checksums, and
  returns a validation report. The installed version is always `DISABLED` and `UNTRUSTED` unless it
  is a built-in official package.
- `enable` requires `VALID` validation and explicit authorization. `disable` is immediate.
- Re-importing an existing `(id, version)` with different content returns
  `PACKAGE_VERSION_IMMUTABLE`; versions are immutable.
- `rollback` switches the active enabled version for a package ID to a prior valid version and
  records an audit event.
- `DELETE` is a logical tombstone. Versions referenced by generation history remain resolvable for
  those records.

## 9. Compatibility endpoint

`GET /compatibility` returns the active catalog version, platform pins, artifact coordinates,
versions and licenses, and project-family verification status. It never returns filesystem paths or
credentials. Verification status distinguishes `declared` from `verified`. Since V3.5 (ADR-049)
`platform` also carries the `dotnet` pin and the server-derived `platform.buildSystemPins` lookup
keyed by build system (`maven`, `gradle`, `npm`, `pip`, `go`, `dotnet`) for wizard hints.

## 10. Change policy

- Additive fields and endpoints are allowed within v1.
- Removing/renaming fields, changing validation to accept previously rejected input in a
  security-relevant way, or changing response semantics requires a new major API version.
- Contract tests validate example packages and fixtures against the JSON Schemas; API tests validate
  the envelope, status codes and trace propagation.
- This document and `specs/openapi/forgex-v1.yaml` must change together.