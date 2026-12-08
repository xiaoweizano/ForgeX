# Spring Security Authentication

Session-based authentication for JPA/enterprise Spring Boot templates. See
[`provider.yaml`](provider.yaml) for capabilities, requirements and the mutual-exclusion conflict
with the Sa-Token provider: selecting both as primary authentication is blocked by the resolver.
