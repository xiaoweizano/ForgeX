# V3.3 Discovery & Architecture Review — Operations bundles, template migrations and release drills

Status: review document for the V3.3 phase. The roadmap gates every phase behind discovery and
architecture review; this document is that review, and the decision is recorded as ADR-047 in
`specs/DECISIONS.md`.

## 1. Goals and non-goals

V3.2 deferred items carried into V3.3:

- Observability and deployment bundles.
- Template migration tools.

Plus the two open release-management drills in `roadmap/RELEASE_PLAN.md`:

- Database migration rollback drill.
- Docker clean-install validation.

Goals: make generated projects deployable and observable through the same opt-in, family-scoped
provider model that already delivers CI and SDK output; make template/provider evolution a
previewable, data-driven path that reuses the upgrade assistant; turn the remaining release checks
into automated evidence — or honest runbooks where a host (Docker, PostgreSQL) is required.

Non-goals:

- No "bundle" runtime concept. A bundle is curation — a saved golden path / stack, curated
  packages and AI suggestions over ordinary provider selections.
- No execution of package-supplied code, and no platform calls to Docker daemons, registries or
  CI APIs during generation; deployment and observability files are plain rendered output.
- No silent project mutation. The V1 write rule and the V3.2 upgrade safety rules stand unchanged.
- No new language family in this phase; further families, CRUD providers and SDK clients remain
  adoption-driven.

## 2. What already exists (inventory)

| Capability | State |
|---|---|
| Deployment output | The `docker` capability is `active` (`provider-or-template`, baseline `dockerfile` + `healthcheck`) but **no provider implements it**; only two example Java templates (`spring-boot-enterprise`, `spring-boot-web-plus`) ship a `Dockerfile`. ForgeX's own compose/nginx files live in the repository (`docker-compose.yml`, `deploy/`), not in generated projects. |
| Observability | `logging`, `audit` and `trace-id` are active; `metrics` (`health-metrics`, `custom-metrics`) and `distributed-tracing` are `planned`. The Spring Boot enterprise template brings Actuator health probes; non-Java families expose no health or metrics surface. |
| Opt-in output slots | V3.2 `ci` and `sdk` file slots across all templates prove providers can contribute opt-in files; there is **no slot for project-root files** (`Dockerfile`, `docker-compose.yml`, `.dockerignore`) because a `files` slot requires a directory `targetRoot`. |
| Template evolution | Package deprecation metadata (`status`, `message`, `replacementId`) resolves to a `PACKAGE_DEPRECATED` warning. Regeneration and the V3.2 upgrade assistant preview plan and file changes with backups, but template/provider upgrades carry **no migration recipes** (renamed files, new parameters, notes). |
| Release drills | `roadmap/RELEASE_PLAN.md`: forward migrations are covered by tests and generated Flyway smoke runs; no rollback drill exists, and Docker clean install requires a Docker host. |

## 3. Target architecture

1. **Project-root file slots are the one additive engine change.**
   A new template slot kind `root-files` (no `targetRoot`): provider contributions name a
   project-relative `target` (`Dockerfile`, `docker-compose.yml`, `.dockerignore`) validated by the
   existing path guard (`requireSafePath`; no absolute paths, traversal, backslashes or empty
   segments). It is additive to the template manifest schema (schema v1 stays valid) and changes no
   existing plan or output; golden-plan tests keep proving Java plans byte-identical.
2. **Deployment and observability outputs are opt-in, family-scoped providers.**
   `deploy-docker` implements the `docker` capability (features `dockerfile`, `healthcheck`, plus
   compose) and renders `Dockerfile` / `.dockerignore` (and an opt-in compose file) from the plan's
   resolved `build` block and project metadata — compatible with Java, Node, Python, Go and the
   event blueprint templates that expose the slot. A health/metrics provider contributes a
   health/metrics surface for non-Java families through the existing `source` slots; the `metrics`
   capability moves from `planned` to `active`. Nothing contacts a Docker daemon or the network.
3. **Bundles are curation, not a runtime object.**
   A bundle is a saved golden path (`/api/v1/stacks`) that names a template plus capability/provider
   selections (e.g. web + crud + docker + ci). The resolver stays authoritative; curated packages
   and AI suggestions surface the same stacks. No plan field or table named "bundle" is introduced.
4. **Template migrations are declarative data on the template package.**
   Manifests may declare versioned migration recipes (from-range → to-range, renamed/removed file
   hints, required new parameters, markdown notes). Recipes are **never executed**: the
   upgrade/regenerate preview surfaces the applicable recipe when the job's template version crosses
   an edge, and the user applies it through the existing preview → per-file decision → backup flow.
   The exact recipe shape is finalized in its implementation sprint; the invariant is declarative,
   schema-validated and advisory.
5. **Release drills become automated evidence where possible.**
   - The SQLite rollback drill becomes an automated test: back up the database file before an
     upgrade, run the migrator forward, restore the backup and verify the recorded schema version
     and re-application behave as documented.
   - PostgreSQL and Docker drills remain runbooks with copy-paste commands; their release checkboxes
     stay open until executed on a capable host. No script may report success without that host.

## 4. Invariants and gates for every V3.3 sprint

- Existing Java plans stay byte-identical (golden-plan tests); `planHash` semantics unchanged.
- New outputs stay deterministic; byte-identical ZIP tests for every new provider.
- No package-supplied code executes; deployment, CI and observability files are plain render output.
- Upgrade and drift safety rules unchanged: preview first, explicit per-file decisions, backups,
  never silently overwrite user-modified files.
- Every new provider is family-scoped and template-scoped in its compatibility block, and joins the
  compatibility harness with its own fixture.

## 5. Risks and mitigations

| Risk | Mitigation |
|---|---|
| `root-files` opens path escapes or file collisions | Reuse the existing output path guard; add traversal/absolute/backslash tests; standard duplicate-target collision diagnostics already apply. |
| Migration recipes drift from actual file changes | Recipes are hints and notes; the preview still renders the real plan/file diff, and the manifest schema validation keeps them structured. |
| Docker outputs cannot be built in tests | Generation tests assert rendered content; build smoke is a documented runbook step on a Docker host, never claimed from CI-lite runs. |
| "Bundle" grows into a new runtime concept | Bundles are stored as ordinary stacks; no engine, plan or API DTO carries a bundle type. |

## 6. Proposed sprint slices

- **Sprint 91 (this document + ADR-047):** discovery & architecture review accepted.
- **Sprint 92 — root-files slot and Docker deployment provider:** add the `root-files` slot kind
  (schema + generator), the opt-in `deploy-docker` provider for Java, Node, Python, Go and the
  event blueprint, harness fixtures and tests.
- **Sprint 93 — observability provider and metrics capability:** health/metrics surface for
  non-Java families (opt-in), `metrics` capability activated; Java Actuator documented as the
  template-provided path.
- **Sprint 94 — template migration recipes:** manifest schema extension, upgrade preview
  surfacing, catalog exposure and tests.
- **Sprint 95 — release drills:** automated SQLite migration rollback drill test, PostgreSQL and
  Docker runbook scripts, `RELEASE_PLAN.md` status update.
