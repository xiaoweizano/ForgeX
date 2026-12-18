## Scaffolded CRUD

The project specification declared table metadata, and this provider generated a JPA CRUD slice
per table under `crud/`: an `@Entity`, a Spring Data repository, a transactional service and a
REST controller (`/api/<table>s`). The matching `V2__scaffold.sql` migration creates the tables when
the Flyway provider is enabled. Adjust or extend the generated code to your domain rules.
