## Scaffolded CRUD

The project specification declared table metadata, and this provider generated a TypeScript CRUD
module per table under `src/crud/` (model type, in-memory store, validating service and a
`node:test` suite), re-exported from `src/crud/index.ts`:

<#list scaffolding as table>
- `${table.tableName}` — `${table.className}`, `${table.className}Store`, `${table.className}Service`
</#list>

Run `npm test` to compile and execute the generated CRUD tests. Replace the in-memory store with
your persistence layer of choice and add domain rules in the service.
