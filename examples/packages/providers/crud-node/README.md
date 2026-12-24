# Node TypeScript CRUD Scaffolding provider

Implements the `crud-scaffolding` capability for the Node/TypeScript project family
(`node-ts-service` template): per table in the project spec's `scaffolding.tables` metadata, it
generates a model type, an in-memory store, a validating service and a `node:test` suite under
`src/crud/`, plus a barrel module `src/crud/index.ts`. Column types come from the Node family's
`scaffoldingTypes` mapping in the compatibility catalog.

Needs the `source` and `documentation` slots of the `node-ts-service` template.
