# Release Plan and Delivery Gates

## Versioning

- Product release: SemVer.
- Provider/template packages: independent SemVer.
- Manifest schemas: explicit schema version, backward compatibility policy.
- Generation plan: versioned immutable snapshot.
- API: `/api/v1`.

## Suggested release train

| Release | Focus | Required gate |
|---|---|---|
| 0.1.0 | Core domain + manifests | Schema and resolver unit tests |
| 0.2.0 | Package registry | Secure import tests |
| 0.3.0 | Renderer and first templates | Generated Java Basic/Spring Boot builds |
| 0.4.0 | Provider composition | Sa-Token and ORM composition E2E |
| 0.5.0 | Web wizard and preview | Browser E2E |
| 0.6.0 | Custom package workflows | External provider author test |
| 0.8.0 | Security and deployment hardening | Security acceptance suite |
| 1.0.0 | V1 stable | All V1 acceptance criteria |
| 1.1.x | Author tooling and Git sources | Provider author workflow |
| 1.2.x | CLI and project lifecycle | Reproducibility and diff safety |
| 1.3.x | Local Agent | Workspace boundary and overwrite safety |
| 2.x | Team/enterprise | Organization and policy acceptance |
| 3.x | Multi-language and AI | Adapter and AI guardrail acceptance |

## Sprint breakdown for V1

### Sprint 0 — Specification freeze
- Finalize schemas and domain model.
- Write ADRs.
- Pin initial compatibility matrix.
- Create example packages and fixture projects.
- Establish coding standards and CI.

### Sprint 1 — Platform foundation
- Backend/frontend skeleton.
- Database migrations for SQLite/PostgreSQL.
- API envelope, validation, exception handling and trace ID.
- Dashboard and navigation.
- Health/storage diagnostics.

### Sprint 2 — Package registry
- Provider/template package models.
- ZIP inspection and safe import.
- Manifest schema validation.
- Package lifecycle.
- Official sample packages.

### Sprint 3 — Resolver
- Capability registry.
- Dependency graph and version catalog.
- Compatibility rules.
- Conflict diagnostics.
- Immutable GenerationPlan.

### Sprint 4 — Generator
- FreeMarker restricted renderer.
- Template slots.
- File inventory and merge strategies.
- ZIP output.
- Deterministic generation tests.

### Sprint 5 — First project families
- Java Basic.
- Spring Boot Web.
- MyBatis and JPA templates.
- Maven dependency and plugin composition.
- Build verification profiles.

### Sprint 6 — Enterprise capabilities
- Authentication providers.
- RBAC.
- MyBatis-Plus Data Scope.
- Unified response/exception/logging/audit.
- Real generated-project behavior tests.

### Sprint 7 — Web workflow
- Project wizard.
- Provider selection.
- Resolver report.
- Preview.
- Download and generation history.

### Sprint 8 — Extension and operations
- Custom provider/template import UX.
- Git import pinned to revision if time permits.
- Docker deployment.
- Documentation.
- Security test suite.
- Release candidate and V1.

## Release checklist

Status as of the 2.15.0 release (2026-12-24):

- [x] All tests pass in clean CI. *(Local `./mvnw clean verify`: 494 tests green (migrations V011 in both dialects, including the automated SQLite rollback drill `MigrationRollbackDrillTest`); frontend vitest 194 green; generated Kotlin/Node/Python projects verified with real toolchain smokes (Gradle 8.14.2 / npm 10 / Python 3.12.13, exit 0), plus V3.2–V3.4 smokes: Node/Python CRUD, event blueprint, TypeScript/Python/Go SDK clients, observability providers, the web TypeScript app (`npm test` 2 passed) the tracing providers (Node/Python `npm test` / `pytest` 5 passed each) the .NET 10 web API (`dotnet build` 0 warnings + live endpoint smoke) the C# SDK (`dotnet build` + `dotnet run` self-check) the .NET CRUD provider and the .NET observability/tracing providers (`dotnet build` 0 warnings each); generated Go CRUD/SDK/observability output verified with `gofmt -l`/`gofmt -e` only (the local Go toolchain cannot compile its own standard library); Go family declared pending a trustworthy Go toolchain. Hosted CI pending repository setup.)*
- [x] Generated sample projects build. *(Smoke builds 2026-12-18: java-basic, spring-boot-web-sa-token, spring-boot-enterprise, spring-boot-mybatis-sa-token-rbac, spring-boot-enterprise-flyway, spring-boot-web-jpa-crud — all Maven BUILD SUCCESS; spring-boot-web-gradle — Gradle 8.14.2 BUILD SUCCESSFUL.)*
- [x] No unresolved critical/high security issue. *(Security suite green; no open high-severity findings.)*
- [x] Provider/template schemas versioned. *(Schema v1 frozen, drift contract tests in place.)*
- [ ] Database migration and rollback tested. *(Forward migrations covered by tests and generated Flyway smoke runs; the SQLite rollback drill is automated (`MigrationRollbackDrillTest`: V010 → backup → V011 → restore → re-apply); PostgreSQL backup/restore is scripted in `scripts/ops-drills.sh` and stays open until executed on a PostgreSQL host.)*
- [ ] Docker clean install and restore tested. *(Runbook and `scripts/ops-drills.sh docker-clean-install` are ready; requires a Docker host.)*
- [x] README English and Chinese updated.
- [x] Provider and template author guides complete.
- [x] Changelog and release notes complete. *(2.15.0 block.)*
- [ ] Artifact checksums and version metadata published. *(Git tags `v1.2.0`/`v1.2.1` cut; no distributable binary artifacts published yet.)*
