## Scaffolded CRUD

The project specification declared table metadata, and this provider generated a Go CRUD package
under `cmd/service/crud/` (struct, in-memory repository, validating service and `go test` suite per
table):

<#list scaffolding as table>
- `${table.tableName}` — `${table.className}`, `${table.className}Repository`, `${table.className}Service`
</#list>

Required string columns are validated in the service; the other column types are enforced by the
Go type system. Replace the in-memory repository with your persistence layer of choice.
