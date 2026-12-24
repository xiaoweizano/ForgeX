# ${project.artifactId} Go SDK

Typed client for the generated CRUD API (OpenAPI contract: `../openapi.yaml`), using only the Go
standard library.

## Usage

```go
package main

import (
	"context"
	"fmt"

	sdk "example.com/${project.artifactId}-sdk"
)

func main() {
	client := sdk.NewClient("http://localhost:8080")
<#if scaffolding?has_content>
<#assign first = scaffolding?first>
	items, err := client.List${first.className}(context.Background())
	if err != nil {
		panic(err)
	}
	fmt.Println(len(items))
</#if>
}
```

Each table in the specification maps to `List<Entity>`, `Get<Entity>`, `Create<Entity>`,
`Update<Entity>` and `Delete<Entity>` methods against `/api/<table>s`.
