# V3.5 Discovery & Architecture Review — Polyglot delivery polish

Status: review document for the V3.5 phase. The roadmap gates every phase behind discovery and
architecture review; this document is that review, and the decision is recorded as ADR-049 in
`specs/DECISIONS.md`.

## 1. Goals and non-goals

Goals for the next phase:

- Make the project wizard faithful to the polyglot platform: the draft, runtime step, saved
  profiles and golden-path stacks must carry the selected template's build system and toolchain
  instead of assuming Maven, so non-Maven families can be generated end to end in the UI.
- Complete the toolchain metadata in the compatibility catalog (`platform.dotnet` and a
  build-system pin lookup) so wizard hints come from catalog data like the rest of the platform.
- Extend the opt-in deployment bundle to the families that actually run long-lived processes
  (`.NET` minimal API, static TypeScript web app via nginx) and document the boundary for the
  CLI-style scaffolds.
- Finish template-migration surfacing: expose manifest migration recipes in the templates catalog
  API and render them in the history regenerate panel (the upgrade panel already shows them).

Non-goals:

- No new project families in this phase, and no new engine plan format or resolver rule: the
  resolver stays authoritative and existing plans remain byte-identical.
- No client-side resolver logic; wizard values are hints and defaults only.
- No host-dependent CI claims: Docker/PostgreSQL release drills stay in `RELEASE_PLAN.md` until
  run on a capable host.
- No marketplace/monetization changes.

## 2. What already exists (inventory)

| Area | State |
|---|---|
| Families and build systems | 15 catalog families, 9 built-in templates, build systems `maven`, `gradle`, `npm`, `pip`, `go`, `dotnet`. The API, CLI, harness and fixtures generate all of them. |
| Wizard build system | **Hard-coded Maven.** `WizardDraft.buildSystem` is typed `'maven'`, `emptyDraft`/`applyProfile`/`applyStackFromQuery` force `maven` + `3.9.x`, the runtime step validates a Maven tool version, and `buildSpec` always sends `build.system = 'maven'`. Templates whose manifest declares `npm`/`pip`/`go`/`dotnet` (or Gradle families) hit the resolver's `BUILD_SYSTEM_MISMATCH` — the UI cannot generate them end to end even though the engine supports them. |
| Catalog toolchain pins | `platform.build.maven`, `platform.node`, `platform.kotlin`, `platform.python`, `platform.go` exist; **no `platform.dotnet` pin** and no build-system-keyed lookup for UI hints. |
| Deployment bundle | `deploy-docker` covers Maven/Gradle Spring Boot and the Go HTTP template. No Dockerfiles/compose for the .NET minimal API or the static TypeScript web app. `node-ts-service`, `node-ts-event-service` and `python-pytest-service` are CLI-style scaffolds that exit after startup, so a container runtime is not meaningful for them yet. |
| Migration surfacing | Template `migrations` recipes are validated at import, returned by regenerate/upgrade previews and shown in the history **upgrade** panel. The templates catalog API does not expose them, and the history **regenerate** panel does not render them. |
| Release drills | SQLite rollback drill is automated; PostgreSQL rollback and Docker clean install remain host runbooks in `roadmap/RELEASE_PLAN.md`. |

## 3. Target architecture

1. **Build system is template-derived draft data.**
   `WizardDraft.buildSystem` becomes the catalog's build-system union (`maven`, `gradle`, `npm`,
   `pip`, `go`, `dotnet`). Choosing a template selects its declared build system (auto when the
   template declares one; a select when it declares several), and the runtime step shows the
   catalog pin for that system (Maven versions, Node, Python, Go, .NET, Kotlin as applicable)
   instead of Maven-only hints. `buildSpec` emits the chosen system and tool version; profiles
   and stacks round-trip `build.system`/`toolVersion` without forcing Maven, and Maven behavior
   for Java templates stays identical. The resolver continues to block mismatches server-side.
2. **Toolchain pins live in catalog data.**
   The compatibility catalog gains a `platform.dotnet` pin (10.x, tested 10.0.405) and the
   compatibility API exposes platform pins keyed by build system so the wizard renders hints
   from data; `CompatibilityMatrix` and controllers already accept the `dotnet` build system.
3. **Deployment providers cover long-lived processes only.**
   `deploy-docker` gains family-scoped recipes for `dotnet-web-api` (multi-stage `dotnet
   publish` → `aspnet` runtime) and `web-typescript-app` (build with the pinned TypeScript
   compiler, serve `dist/` + `index.html` with nginx), still through the `root-files` slot and
   rendered from the plan's build system; CLI-style templates stay out rather than shipping fake
   long-running containers.
4. **Migration recipes are exposed, not executed.**
   The template catalog/version API includes each template version's manifest `migrations`
   array, and the history regenerate panel renders the same advisory recipe block as the upgrade
   panel. Recipes remain data only.
5. **Host drills stay truthful.**
   Docker/PostgreSQL rollback drills remain open checklist items until executed on a host.

## 4. Invariants and gates for every V3.5 sprint

- Existing Java and polyglot plans stay byte-identical; resolver diagnostics unchanged.
- Wizard defaults for Maven templates do not change, and every template/build-system combination
  the UI offers resolves on the backend.
- Catalog changes are additive (`platform.dotnet`, migration metadata); no breaking API change.
- New deployment providers join the compatibility harness with fixtures; Docker builds remain
  runbook steps, never claimed from unit tests.
- No package code execution; template migrations remain non-executable advisory data.

## 5. Risks and mitigations

| Risk | Mitigation |
|---|---|
| Wizard regression for Maven flows | Keep Maven template selection/tool version defaults identical; existing wizard tests plus new non-Maven flows cover both paths. |
| UI drifting from resolver rules | The UI reads `template.buildSystems` and catalog pins only; the resolver remains authoritative with `BUILD_SYSTEM_MISMATCH`. |
| Dockerfile correctness without a Docker daemon | Generated files are linted by content/determinism tests; `docker compose` validation stays a host runbook step. |
| Over-scoping migration surfacing | Additive catalog field and one shared UI component; no execution path. |

## 6. Proposed sprint slices

- **Sprint 106 (this document + ADR-049):** discovery & architecture review accepted.
- **Sprint 107 — wizard build-system fidelity:** template-derived build system + tool versions
  across draft/runtime/profiles/stacks, catalog `platform.dotnet` pin and build-system pin
  lookup, wizard tests for non-Maven families.
- **Sprint 108 — deployment provider breadth:** `deploy-docker` recipes for `dotnet-web-api` and
  `web-typescript-app`, harness fixtures and content/determinism tests (Docker build stays a host
  runbook).
- **Sprint 109 — migration surfacing completion:** template catalog API exposes manifest
  `migrations`; history regenerate panel renders the advisory recipe block; API and frontend
  tests.
- **Sprint 110+ (adoption-driven):** Node/Python HTTP service templates (to bring deployment and
  observability parity to those families); host-only release drills when a Docker/PostgreSQL
  host is available.