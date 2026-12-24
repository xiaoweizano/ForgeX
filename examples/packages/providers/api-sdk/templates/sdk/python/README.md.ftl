# ${project.artifactId} Python SDK

Typed client for the generated CRUD API (OpenAPI contract: `../../openapi.yaml`).

## Usage

```python
from forgex_client import ForgeXClient

client = ForgeXClient("http://localhost:8080")
<#if scaffolding?has_content>
<#assign first = scaffolding?first>
items = client.list_${first.tableName}()
</#if>
```

Each table in the specification maps to `list_<table>`, `get_<table>`, `create_<table>`,
`update_<table>` and `delete_<table>` methods against `/api/<table>s`. Pass a `transport` callable
to test without network access; the default transport uses the standard library `urllib`.
