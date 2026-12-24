# ${project.artifactId} TypeScript SDK

Typed client for the generated CRUD API, derived from the project specification's scaffolding
metadata. The matching OpenAPI contract is `../openapi.yaml`.

## Build

```sh
npm install
npm run build
```

## Usage

```ts
import { ForgeXClient } from './src/client'

const client = new ForgeXClient({ baseUrl: 'http://localhost:8080' })
<#if scaffolding?has_content>
<#assign first = scaffolding?first>
const items = await client.list${first.className}()
</#if>
```

Each table in the specification maps to `list<Entity>`, `get<Entity>`, `create<Entity>`,
`update<Entity>` and `delete<Entity>` methods against `/api/<table>s`.
