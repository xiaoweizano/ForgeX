## Scaffolded CRUD

The project specification declared table metadata, and this provider generated a Python CRUD module
per table under `src/crud/` (dataclass model, in-memory repository and validating service, with a
pytest suite under `tests/crud/`), re-exported from `src/crud/__init__.py`:

<#list scaffolding as table>
- `${table.tableName}` — `${table.className}`, `${table.className}Repository`, `${table.className}Service`
</#list>

Run `python -m pytest` to execute the generated CRUD tests. Replace the in-memory repository with
your persistence layer of choice and add domain rules in the service.
