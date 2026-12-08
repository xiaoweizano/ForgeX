<!-- forgex:begin:org.forgex.documentation.springdoc -->
## API Documentation (springdoc-openapi)

Interactive API documentation is served by the running application:

| Endpoint | Content |
|---|---|
| `/swagger-ui.html` | Swagger UI (redirects to the configured UI path) |
| `/v3/api-docs` | OpenAPI 3 JSON specification |

Controller annotations (`@Tag`, `@Operation`, `@ApiResponse`) enrich the specification; the
document metadata comes from `OpenApiDocumentationConfig`. Keep the document honest as the API
evolves.
<!-- forgex:end:org.forgex.documentation.springdoc -->
