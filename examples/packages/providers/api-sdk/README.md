# OpenAPI Contract and TypeScript SDK provider

Implements the `api-sdk` capability for the Spring Boot web templates: from the resolved plan's
`scaffolding` block it contributes an OpenAPI 3 contract (`sdk/openapi.yaml`) and a self-contained
typed TypeScript client package (`sdk/typescript/`: `package.json`, `tsconfig.json`,
`src/client.ts`, `README.md`), plus a README section. Column types are derived from the plan's
normalized `sqlType` values, so the contract and SDK always match the scaffolded endpoints
(`/api/<table>s`).

Needs the `sdk` files slot (`targetRoot: sdk`) and the `documentation` slot.
