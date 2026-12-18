# JPA CRUD Scaffolding provider

Implements the `crud-scaffolding` capability: per table in the project spec's `scaffolding.tables`
metadata, generates the entity, repository, service and controller, plus one Flyway migration for
all tables. Supported templates: spring-boot-web-jpa, spring-boot-jpa, spring-boot-enterprise.
Needs the `source`/`resources`/`documentation` slots.
