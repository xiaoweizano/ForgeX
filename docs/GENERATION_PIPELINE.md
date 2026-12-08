# Generation Pipeline and Resolver

## 1. Pipeline stages

1. Parse wizard input into a typed ProjectSpec.
2. Validate project metadata and template parameters.
3. Resolve selected template and exact version.
4. Resolve selected capabilities to providers.
5. Expand provider requirements.
6. Resolve dependency graph and version constraints.
7. Detect mutual exclusions and file collisions.
8. Produce a human-readable resolution report.
9. Require user confirmation for warnings with material impact.
10. Freeze an immutable GenerationPlan.
11. Render template base files.
12. Render provider contributions into declared slots.
13. Apply deterministic structured merges.
14. Validate output file inventory and paths.
15. Generate metadata/report.
16. Create ZIP.
17. Optionally run build verification.
18. Persist history and verification outcome.

## 2. ProjectSpec

Contains:
- project type/template ID and version constraint
- group ID, artifact ID, package name, display name
- Java version
- build system and build tool version
- framework version
- selected capabilities and provider IDs
- provider configuration values
- database/cache/deployment choices
- template parameters
- output preferences

Validate identifiers and normalize values before resolution.

## 3. Resolver outputs

Each resolution result includes:
- status: valid, warning, blocked
- selected and implied providers
- dependency coordinates and selected versions
- version constraints and source of each constraint
- conflicts and severity
- required configuration
- generated file plan
- explanation and remediation

## 4. Dependency algorithm

Represent dependency requirements as a graph. Resolve version constraints against a centrally maintained catalog. Detect:
- incompatible exact versions
- unsatisfied ranges
- duplicate artifacts with conflicting versions
- incompatible BOMs
- unsupported Java/framework combinations
- provider-level exclusions

If no safe version exists, block generation. Never silently pick an arbitrary version.

## 5. Conflict examples

- Sa-Token and Spring Security both selected as primary authentication providers.
- MyBatis-Plus Data Scope selected without MyBatis-Plus ORM.
- Springdoc version incompatible with selected Spring Boot line.
- JPA provider selected with a template that does not expose required persistence slots.
- Two providers attempt to create the same file without a declared merge strategy.

## 6. Preview

Show:
- project tree
- important generated files
- dependency list
- capability/provider summary
- warnings and blocked issues
- external configuration required
- expected build command

Preview must be derived from the same GenerationPlan used for final generation. Do not maintain a separate approximate preview implementation.

## 7. Build verification

User explicitly starts verification. Execute Maven/Gradle in a constrained workspace with:
- timeout
- memory/CPU limits where available
- no access to platform secrets
- controlled environment variables
- restricted filesystem scope
- network policy configurable (offline mode preferred where dependencies are cached)
- process-tree termination on timeout

Do not execute imported package scripts during import. Build verification runs the generated project and must be clearly identified as executing build tooling.
