# OpenAPI Contract and Client SDKs provider

Implements the `api-sdk` capability for the Spring Boot web templates: from the resolved plan's
`scaffolding` block it contributes an OpenAPI 3 contract (`sdk/openapi.yaml`) and self-contained
typed client packages for TypeScript (`sdk/typescript/`: `package.json`, `tsconfig.json`,
`src/client.ts`, `README.md`), Python (`sdk/python/`: `pyproject.toml`, `src/forgex_client.py`,
`tests/test_forgex_client.py`, `README.md`) and Go (`sdk/go/`: `go.mod`, `client.go`,
`client_test.go`, `README.md`), and C# (`sdk/csharp/`: `Client.csproj`, `ForgeXClient.cs`,
`ClientCheck/` self-check console, `README.md`), plus a README section. Column types are derived from the plan's
normalized `sqlType` values, so the contract and SDK always match the scaffolded endpoints
(`/api/<table>s`).

Needs the `sdk` files slot (`targetRoot: sdk`) and the `documentation` slot.
