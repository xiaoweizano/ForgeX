# ${project.artifactId} .NET SDK

Typed C# client for the generated CRUD API (OpenAPI contract: `../openapi.yaml`), using
`System.Net.Http` and `System.Text.Json` with no external packages.

## Build and self-check

```sh
dotnet build Client.csproj
dotnet run --project ClientCheck/ClientCheck.csproj
```

## Usage

```csharp
using ForgeX.Sdk;

var client = new ForgeXClient("http://localhost:8080");
<#if scaffolding?has_content>
<#assign first = scaffolding?first>
var items = await client.List${first.className}Async();
</#if>
```

Each table in the specification maps to `List<Entity>Async`, `Get<Entity>Async`,
`Create<Entity>Async`, `Update<Entity>Async` and `Delete<Entity>Async` methods against
`/api/<table>s`.
