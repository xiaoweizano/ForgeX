# Capability Catalog and Release Placement

Capabilities are stable product-level concepts. Provider implementations can evolve independently.

## 1. Identity and authentication

| Capability | V1 baseline | Later |
|---|---|---|
| Username/password login | Yes | MFA and passkeys |
| Token/session lifecycle | Yes | Distributed session strategies |
| Logout and token revocation | Yes | Device/session policy center |
| Login failure limits/lockout | Yes | Risk-based authentication |
| Password policy | Yes | Enterprise identity policies |
| CAPTCHA | Optional | Adaptive CAPTCHA |
| SMS/email verification | Extension point | Built-in provider catalog |
| OAuth2/OIDC login | Later | Enterprise SSO |
| LDAP/AD integration | Later | Directory synchronization |

Initial providers: Sa-Token and Spring Security. Generated code must have a real login flow, password hashing, validation, logout and token validation. Secrets must be externalized.

## 2. Authorization and organization

- Users, roles, departments, positions.
- User-role and role-menu relationships.
- Menu/route/button permissions.
- API/endpoint permission checks.
- Permission cache invalidation.
- Role and organization administration APIs.

V1 should include a practical RBAC baseline when the enterprise capability set is selected. Do not force RBAC into basic Java projects.

## 3. Data scope

Five initial strategies:
1. All data.
2. Current department.
3. Current department and descendants.
4. Explicit department set.
5. Own records.

Also define rule precedence, combinations, endpoint exclusions, audit trail and safe handling of custom queries. Initial implementation: MyBatis-Plus-specific provider. Do not claim ORM-neutral SQL interception. JPA support requires its own provider and tests.

## 4. Data access

- MyBatis-Plus
- MyBatis
- Spring Data JPA
- MySQL and PostgreSQL
- Redis and Caffeine
- Database migration tooling
- Audit fields and automatic fill
- Pagination and optimistic locking

## 5. System foundation

- Unified API response.
- Global exception handling.
- Validation.
- Error code catalog.
- Trace/correlation ID.
- Configuration and dictionary.
- File upload/download.
- Scheduled tasks.
- Idempotency and rate limiting.
- Import/export (CSV/Excel).
- Internationalization.
- Creator/updater metadata.

## 6. Observability and audit

- Structured application logging.
- Login audit.
- Operation audit.
- API access logs.
- Exception logs.
- Data-change audit.
- Sensitive-field masking.
- Metrics and health checks.
- OpenTelemetry tracing (later).

Never log plaintext passwords, tokens, secrets or sensitive authentication headers.

## 7. Integration and communication

Later providers:
- Email
- SMS
- Webhook
- REST client
- Message queues (RabbitMQ, Kafka, etc.)
- Object storage
- External identity provider
- Payment integrations only where appropriate and with explicit security/legal review.

## 8. Developer productivity

- JUnit 5 and Mockito.
- Testcontainers.
- OpenAPI/Springdoc.
- MapStruct.
- Lombok (optional, never mandatory).
- Docker files.
- CI workflows.
- Code quality configuration.
- Git ignore and editor configs.

## 9. Deployment and operations

- Dockerfile and Compose.
- Environment profiles.
- Health/readiness probes.
- Logging configuration.
- Reverse-proxy examples.
- Kubernetes manifests/Helm (later).
- Cloud deployment blueprints (later).

## 10. Provider implementation matrix

Initial recommended matrix:
- Authentication: Sa-Token, Spring Security.
- ORM: MyBatis-Plus, MyBatis, JPA.
- Database: MySQL, PostgreSQL.
- Cache: Redis, Caffeine.
- API documentation: Springdoc OpenAPI.
- Logging: Logback.
- Validation: Jakarta Validation.
- JSON: Jackson.
- Tests: JUnit 5, Mockito.
- Deployment: Docker.

Oracle, Dameng and other databases may be added as separately validated providers. Driver licensing and distribution requirements must be checked; do not bundle restricted drivers indiscriminately.
