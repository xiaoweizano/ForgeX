## API contract and client SDKs

The API contract for the scaffolded CRUD endpoints (`/api/<table>s`) is generated at
`sdk/openapi.yaml`, together with typed clients under `sdk/typescript/` (npm/tsc),
`sdk/python/` (dataclasses + standard-library urllib), `sdk/go/` (net/http) and `sdk/csharp/`
(.NET 10 HttpClient + System.Text.Json). All clients are derived from the project specification's
scaffolding metadata.
