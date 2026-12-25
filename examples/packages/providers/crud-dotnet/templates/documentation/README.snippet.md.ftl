## Scaffolded CRUD

The project specification declared table metadata, and this provider generated a C# CRUD module
per table under `Crud/` (model class, in-memory repository and validating service):

<#list scaffolding as table>
- `${table.tableName}` — `${table.className}`, `${table.className}Repository`, `${table.className}Service`
</#list>

Required string columns are validated in the service; the other column types are enforced by the
C# type system. Replace the in-memory repository with your persistence layer of choice.
