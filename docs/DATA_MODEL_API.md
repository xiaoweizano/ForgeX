# Data Model and API Outline

This document is a starting contract. Final DTOs, schema migrations and OpenAPI definitions are produced in Sprint 0/1 and versioned thereafter.

## 1. Core entities

- `ProjectProfile`: saved normalized project configuration.
- `TemplatePackage`: template identity, version, status, trust, visibility (shared/private) and storage location.
- `ProviderPackage`: provider identity, version, status, trust, visibility (shared/private) and storage location.
- `CapabilityDefinition`: capability metadata and schema version.
- `GenerationJob`: requested generation, requesting account (team history), status and timestamps.
- `GenerationPlanSnapshot`: immutable resolved plan.
- `GenerationArtifact`: ZIP metadata, checksum and storage key.
- `BuildVerification`: build command profile, status, duration and sanitized logs.
- `CompatibilityCatalog`: versioned compatibility data.
- `PackageSource`: upload or pinned Git source metadata.
- `AuditEvent`: administrative and security-relevant events.

## 2. Suggested relational tables

- `project_profile`
- `template_package`
- `provider_package`
- `capability_definition`
- `package_file`
- `package_source`
- `generation_job`
- `generation_plan_snapshot`
- `generation_artifact`
- `build_verification`
- `compatibility_catalog`
- `audit_event`
- `platform_setting`

Use UUID/ULID identifiers. Include created/updated timestamps and optimistic version where concurrent edits are possible. Keep package version immutable after installation.

## 3. API groups

### Catalog
- `GET /api/v1/templates`
- `GET /api/v1/templates/{id}/versions`
- `GET /api/v1/providers`
- `GET /api/v1/providers/{id}/versions`
- `GET /api/v1/capabilities`
- `GET /api/v1/compatibility`

### Community reviews (V2.2)
- `GET /api/v1/providers/{id}/reviews` and `GET /api/v1/templates/{id}/reviews` (published reviews + aggregate)
- `PUT /api/v1/providers/{id}/reviews` and `PUT /api/v1/templates/{id}/reviews` (create/replace the caller's review, audited)
- `DELETE /api/v1/providers/{id}/reviews` and `DELETE /api/v1/templates/{id}/reviews` (delete the caller's own review)
- `DELETE /api/v1/packages/reviews/{reviewId}` (administrator moderation, audited `package.review.moderate`)

### Private registries (V2.2)
- `GET /api/v1/registry/packages` and `GET /api/v1/registry/{providers|templates}/{id}/versions/{version}/archive` (serving side: this server as a registry, enabled shared versions only)
- `GET /api/v1/settings/registries` (all members; PUT/DELETE are administrator-only, audited `settings.registries`)
- `GET /api/v1/registries/{registryId}/packages` (server-side proxied listing of a configured registry)
- `POST /api/v1/registries/{registryId}/import` (pull one version through the normal import pipeline, optional checksum pin, audited `registry.package.import`)

### Project families (V3.0)
- `GET /api/v1/compatibility/project-families` (authoritative family list from the active catalog: id, build system, status, catalog-driven build command; UI kind lists are non-binding hints)
- `GET /api/v1/compatibility` `platform.buildSystemPins` (V3.5): platform toolchain pins keyed by build system (`maven`, `gradle`, `npm`, `pip`, `go`, `dotnet`) plus `platform.dotnet`, derived server-side from the active catalog for wizard hints
- `GET /api/v1/templates/{templateId}/versions` `migrations` (V3.5): each template version's manifest `migrations` recipes (advisory data, never executed), also rendered in the history regenerate and upgrade panels

### AI assistant (V3.1)
- `GET /api/v1/settings/ai-endpoints` (all members, metadata only; PUT/DELETE administrator-only, audited `settings.ai-endpoints`)
- `POST /api/v1/assistant/propose` (requirements → schema-validated suggestion + dry-run resolver verdict; audited `assistant.proposal` with prompt hash only; `AI_NOT_CONFIGURED` without a configured endpoint)
- `POST /api/v1/assistant/explain` (spec → plain-language plan explanation; spec re-resolved server-side, display-only, audited `assistant.explain` with plan hash only)

### Package administration
- `POST /api/v1/packages/providers/import` (members submit into their private catalog; V2.0)
- `POST /api/v1/packages/templates/import`
- `POST /api/v1/packages/git-import`
- `GET /api/v1/packages/submissions` (the caller's private submissions; administrators see all private versions)
- `POST /api/v1/packages/submissions/withdraw` (owner withdraws a pending private submission)
- `GET /api/v1/packages/review/pending` (administrator review queue)
- `POST /api/v1/packages/review/approve` (enables and publishes the version to the shared catalog)
- `POST /api/v1/packages/review/reject` (logical tombstone)
- `POST /api/v1/packages/{packageId}/validate`
- `POST /api/v1/packages/{packageId}/enable`
- `POST /api/v1/packages/{packageId}/disable`
- `POST /api/v1/packages/{packageId}/rollback`
- `DELETE /api/v1/packages/{packageId}`

### Generation
- `POST /api/v1/generations/resolve`
- `POST /api/v1/generations`
- `GET /api/v1/generations` (paged team history; `status`, `q`, `actor` filters)
- `GET /api/v1/generations/{id}`
- `GET /api/v1/generations/{id}/preview`
- `GET /api/v1/generations/{id}/download`
- `POST /api/v1/generations/{id}/verify-build`
- `GET /api/v1/generations/{id}/report`

### Project profiles
- `GET /api/v1/projects`
- `POST /api/v1/projects`
- `GET /api/v1/projects/{id}`
- `PUT /api/v1/projects/{id}`
- `DELETE /api/v1/projects/{id}`

### Platform
- `GET /api/v1/system/health`
- `GET /api/v1/system/storage`
- `GET /api/v1/settings`
- `PUT /api/v1/settings`
- `GET /api/v1/settings/package-policy` (approved package allowlists; members can read)
- `PUT /api/v1/settings/package-policy` (administrator-only; enforced by the resolver)

## 4. API rules

- Use a consistent response envelope: `code`, `message`, `data`, `traceId`.
- Use proper HTTP status codes.
- Validate all input server-side.
- Return structured resolver diagnostics, not only a generic error.
- Paginate catalog/history endpoints.
- Do not expose internal stack traces, SQL, filesystem paths or secrets.
- Download endpoints must authorize access and use short-lived artifact references where needed.
- Version APIs under `/api/v1`; maintain backward compatibility within a major API version.

## 5. Generation state machine

`CREATED -> VALIDATING -> RESOLVING -> PLANNED -> RENDERING -> PACKAGING -> COMPLETED`

Failure states:
- `BLOCKED` for invalid selections/conflicts.
- `FAILED` for internal generation failure.
- `CANCELLED` for user cancellation.

Build verification is a separate state machine and must not retroactively alter generation artifact contents.
