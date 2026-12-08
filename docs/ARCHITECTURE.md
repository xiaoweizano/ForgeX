# ForgeX Architecture

## 1. Architectural style

V1 uses a modular monolith with clean boundaries and package-driven extensions. Do not introduce microservices until scale, team ownership or isolation requirements justify them.

## 2. Logical layers

1. Web client: wizard, catalog administration, previews and history.
2. API/application: authentication, request validation, use-case orchestration.
3. Domain/core: project model, capabilities, providers, templates, resolver, generation plan.
4. Ports/adapters: repositories, package storage, ZIP, build process, database.
5. Extension content: provider and template packages.

## 3. Generation boundary

The Web UI never renders project files. It submits a project specification to the backend. The backend:
- Loads selected template/provider versions.
- Validates input.
- Resolves capabilities and dependencies.
- Creates an immutable generation plan.
- Renders into an isolated workspace.
- Validates output paths and files.
- Packages output.
- Records a generation report.

The same core use case must be callable later from CLI, local agent and API.

## 4. Suggested backend modules

- `forge-app`: bootstrapping, configuration, wiring.
- `forge-api`: REST controllers and DTOs.
- `forge-common`: errors, IDs, utilities, shared primitives.
- `forge-core`: domain and use cases.
- `forge-storage`: package and generated-artifact storage.
- `forge-repository`: SQLite/PostgreSQL persistence adapters.
- `forge-test`: shared test fixtures and integration support.

Core packages:
- `project`: project profile and validation.
- `template`: template metadata, registry and inheritance.
- `provider`: provider metadata, registry and lifecycle.
- `capability`: capability definitions and selections.
- `resolver`: dependency graph, compatibility and conflict engine.
- `generator`: immutable plan, renderer, file composer, ZIP.
- `validator`: manifest, output and generated project validation.
- `security`: trust policy, path validation and resource limits.

## 5. Suggested frontend modules

Feature-oriented Vue structure:
- Dashboard
- Project wizard
- Template catalog
- Provider catalog
- Capability catalog
- Generation history
- Settings and storage diagnostics
- Package authoring/validation tools (later)

## 6. Ports and adapters

Define interfaces for:
- Project repository
- Template repository
- Provider repository
- Package blob store
- Generation history repository
- Artifact store
- Build verifier
- Clock/ID provider where deterministic tests require it

SQLite and PostgreSQL implement the same repository contracts. Do not leak vendor-specific SQL into domain services.

## 7. Data flow

`Wizard Input -> ProjectSpec -> Package Resolution -> Compatibility Resolution -> GenerationPlan -> Rendering -> Output Validation -> ZIP -> Build Verification -> Report`

A GenerationPlan must record exact package IDs and versions, selected provider IDs, resolved dependency versions, template version, generator version and normalized user inputs.

## 8. Persistence

Store metadata in relational tables. Store uploaded package archives and generated ZIPs as filesystem objects in local mode, with a storage abstraction that can later support S3-compatible object storage.

Avoid storing large ZIP blobs directly in relational tables.

## 9. Determinism

Same normalized inputs + same generator version + same package versions + same compatibility catalog must produce equivalent output. Where timestamps or random identifiers are necessary, make them explicit inputs or omit them from generated content. Include a generation manifest in output.

## 10. Future extension points

- CLI invokes core use cases.
- Local Agent receives a validated generation plan and writes to a user-selected directory.
- IDE integrations call the same API/core.
- Team catalogs and policy sets are layered above package registry.
- AI may recommend a plan but must not bypass resolver, security or user confirmation.
