# ForgeX Product Specification

## 1. Vision

Make production-oriented project creation configurable, composable and extensible. Developers should select a project shape, capabilities and concrete implementations, then receive a reproducible project with understandable decisions and build verification.

## 2. Problem

Common starter generators are good at initial framework setup but often stop before real application foundations. Teams then repeatedly implement login, authorization, data scope, exception handling, auditing, configuration, deployment and tests. Fixed enterprise scaffolds solve some of this but constrain technology choices and are difficult to extend safely.

ForgeX addresses this through a package-based composition model.

## 3. Target users

- Individual Java developers creating new services and applications.
- Small teams standardizing project foundations.
- Platform/architecture teams maintaining approved technology combinations.
- Provider/template authors extending the generator.
- Organizations hosting an internal catalog of approved project blueprints.

## 4. Product principles

- Explicit choices over hidden magic.
- Complete working output over impressive but empty code.
- Capability first, implementation second.
- Compatibility feedback before generation.
- Reproducibility and traceability.
- Extensibility without arbitrary code execution.
- Progressive complexity: basic projects remain simple; enterprise features are opt-in.

## 5. Main user journey

1. Create project.
2. Choose project type and build system.
3. Enter group/artifact/package metadata and Java version.
4. Choose framework and infrastructure components.
5. Select capabilities such as authentication, RBAC, data scope, audit and file service.
6. Select a provider for each capability.
7. Review compatibility, dependency changes, conflicts and required configuration.
8. Preview modules, directories, key files and dependencies.
9. Generate.
10. Download ZIP.
11. Optionally run build verification.
12. Review generation report and reproduce later from saved configuration.

## 6. Project types

V1:
- Java Basic
- Java Multi-Module
- Spring Boot Web
- Spring Boot + MyBatis
- Spring Boot + JPA
- Spring Boot Enterprise

Later:
- Spring Boot modular monolith variants
- Spring Cloud/microservice suite
- Quarkus and Micronaut templates
- Kotlin/JVM services
- Non-JVM project families only after the core abstractions prove stable

## 7. Capability domains

- Identity and authentication
- Authorization and organization
- Data access and persistence
- System foundation
- Observability and audit
- Integration and messaging
- Developer productivity
- Deployment and operations

See `CAPABILITY_CATALOG.md` for the initial catalog and release placement.

## 8. V1 scope

Must have:
- Web project wizard.
- Java Basic and Spring Boot templates.
- Maven support; Gradle support only when the selected template/provider combination is verified.
- Official templates and providers.
- Custom template and provider ZIP import.
- Capability/provider selection.
- Dependency/version compatibility resolution.
- Conflict and missing-requirement reporting.
- Project structure and key-file preview.
- ZIP output.
- Build verification for supported Maven projects.
- Generation history and reproducible configuration.
- SQLite local mode and PostgreSQL server mode.
- Safe declarative package model.

Should have:
- Git repository import for package sources, with pinned revision and trust warning.
- Template/provider update notifications.
- Custom branding and catalog configuration.

Not in V1:
- Arbitrary executable plugins.
- Marketplace transactions and payments.
- Online IDE or source editor.
- AI-driven autonomous application development.
- Multi-tenant SaaS billing.
- Full visual workflow designer.
- Automatic deployment to arbitrary production infrastructure.

## 9. Product success measures

Track:
- Successful generation rate.
- Generated-project build pass rate.
- Time from wizard start to ZIP.
- Provider/template import success rate.
- Resolver error rate and most common conflicts.
- Percentage of generated projects requiring manual repair for generator defects.
- Repeat use and saved-configuration reuse.
- Time to author and validate a new provider.

Do not optimize for number of generated files alone.

## 10. Editions and deployment

- Local: single-user, SQLite, local filesystem, ZIP download.
- Self-hosted: PostgreSQL, shared package catalog, authentication and team roles in later phase.
- Managed hosted edition: future option, not a V1 dependency.

The local and server modes should share the same application and domain logic. Only configuration and adapters differ.
