# V3.2 Discovery & Architecture Review — Advanced generation and lifecycle automation

Status: review document for the V3.2 phase. The roadmap gates every phase behind discovery and
architecture review; this document is that review, and the decision is recorded as ADR-046 in
`specs/DECISIONS.md`.

## 1. Goals and non-goals

Roadmap V3.2 potential features:

- Schema-driven CRUD and domain scaffolding.
- API/client SDK generation.
- Event-driven and microservice blueprints.
- Observability and deployment bundles.
- Upgrade assistant for generated projects.
- Template migration tools.
- Project architecture drift analysis.
- Optional CI pipeline integration.

Goals: make generated projects productive beyond the first generation — a domain model drives
scaffolding across languages, and existing projects can be safely moved to newer plans without
ever silently overwriting user work.

Non-goals:

- No silent writes into an existing project directory, ever (V1 safety rule stands).
- No schema-driven generation inside the engine — the engine keeps rendering declarative
  package content; domain schemas become normalized plan data consumed by providers/templates.
- No CI vendor lock-in: pipeline generation is opt-in template output, not platform logic.

## 2. What already exists (inventory)

| Capability | State |
|---|---|
| Domain scaffolding data contract | `ProjectSpec.scaffolding` + plan `scaffolding` block (table → columns, logical types). Resolver validates structure (unique tables, one primary key) and **maps logical types to Java/SQL types in Java code** — a Java-specific seam. |
| CRUD generation | `crud-jpa` provider renders entities, repositories and migrations for Java/JPA only. |
| Regeneration / upgrade groundwork | `GenerationJobService.regenerate` (V1.2): re-resolves the job's persisted spec, diffs the new plan against the saved plan snapshot (`PlanDiff`), strict two-phase preview → confirmed, immutable old artifact kept as backup. **Structural plan diff exists; file-level diff against a real project directory does not.** |
| Bundles of behavior | Providers compose freely (sa-token + rbac + flyway + springdoc …); there is no curated "bundle" concept or recommendation metadata beyond golden paths (V2.1) and AI suggestions (V3.1). |
| Secrets/ops output | Deployment files (docker-compose, Dockerfile) exist in the repo; generated projects carry no CI pipeline files. |
| Drift analysis | None. |

## 3. Target architecture

1. **Scaffolding becomes a language-neutral data contract (ADR-046).**
   The engine validates `spec.scaffolding` structurally and freezes it into the plan (already
   true); the mapping *logical type → language type* moves out of Resolver code into per-family
   adapter data (a `scaffoldingTypes` block on the project family or the template manifest) and
   into the providers' render data. Java templates keep their existing output byte-identical.
   Non-Java CRUD providers (e.g. `crud-node`, `crud-python`) then consume the same plan block.
2. **CRUD/domain generators are ordinary providers.**
   Each language's scaffolder is a provider package declaring the capabilities/features it
   satisfies, scoped to its project families (V3.0 family scoping). Selecting it stays a
   capability selection — no new plan paths.
3. **Upgrade assistant = the regeneration pipeline extended to files (ADR-046).**
   `regenerate` already re-resolves and diffs plans; the upgrade assistant adds a second diff
   dimension against the user's actual project directory: for every file the new plan would
   change, classify *unchanged since generation* (the stored file checksums from the
   generation report), *user-modified* (checksum mismatch) or *new*. The safety rule from the
   roadmap holds literally: never silently overwrite user-modified files — the operation is
   preview-first, backup-required, and per-file decisions (replace / keep / merge-later) are
   explicit. Every applied upgrade is a new immutable generation job; the previous artifact stays
   the backup.
4. **SDK generation derives from the resolved model, not from a second source of truth.**
   OpenAPI/SDK output is provider content rendered from the plan's normalized scaffolding and
   capability configuration. The API contract is generated; client SDKs are additional provider
   templates for the same plan.
5. **Blueprints are project families; bundles are curation.**
   Event-driven/microservice blueprints arrive as new project families (multi-module templates
   with their own slots) — the V3.0 extension point, no engine change. Observability/deployment
   "bundles" are curated provider sets surfaced through existing curation (curated packages,
   golden paths) plus AI suggestions; no new bundle runtime concept is introduced in V3.2.
6. **Drift analysis is read-only comparison.**
   Compare a live project directory's file checksums against a generation job's report: report
   modified/added/deleted files per job. No writes, no execution. It is the observational
   companion of the upgrade assistant and independent of it.
7. **CI pipeline templates are opt-in template output.**
   A provider or template file contributes pipeline definitions (e.g. GitHub Actions) as plain
   rendered files, disabled unless selected; the platform never calls CI APIs in V3.2.

## 4. Invariants and gates for every V3.2 sprint

- Existing Java plans (including scaffolding) stay byte-identical through the type-mapping
  refactor (golden-plan tests).
- Upgrade operations are preview-first, explicit per-file, backup-preserving; no path ever
  writes into a directory outside the workspace, and no silent overwrite.
- Generated projects remain declarative render output; nothing executes package-supplied code.
- Determinism and planHash semantics unchanged; every new provider/blueprint passes the
  compatibility harness and a real toolchain smoke before its family/package is marked verified.

## 5. Risks and mitigations

| Risk | Mitigation |
|---|---|
| Scaffolding type-mapping refactor changes Java output | Golden-plan comparison tests before/after; mapping data is inserted with the exact current values. |
| Upgrade overwrites local edits | File-level classification against stored checksums; user-modified files require an explicit per-file decision; backups are immutable artifacts. |
| Language type sprawl | One logical-type vocabulary shared across families; per-family mapping tables live in catalog data and are validated by contract tests. |
| Blueprint scope creep | Each blueprint is a project family with its own template package; no special-case engine code. |
| Drift tool becoming a write path | Read-only by construction (checksum comparison only). |

## 6. Proposed sprint slices

- **Sprint 82 (this document + ADR-046):** discovery & architecture review accepted.
- **Sprint 83 — scaffolding type mapping to family data:** move Java/SQL type mapping out of
  Resolver into family/template adapter data; golden-plan proof of identical Java output.
- **Sprint 84 — upgrade assistant backend:** file-level diff (plan vs directory) using
  generation-report checksums, per-file decisions, preview → confirm, backup via new job.
- **Sprint 85 — drift analysis + upgrade UI:** read-only drift endpoint and wizard/history UI.
- **Sprint 86+ — non-Java CRUD providers, SDK generation templates, event-driven blueprint
  family, opt-in CI pipeline provider** as adoption requires.
