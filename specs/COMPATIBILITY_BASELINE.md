# Compatibility Baseline (Sprint 0 freeze)

Frozen on 2026-12-05. Machine-readable pins live in `catalog/compatibility.yaml`. Changing a pin
requires a catalog version bump, a full test-matrix run and a CHANGELOG entry.

## 1. Platform toolchain

| Component | Pin | Notes |
|---|---|---|
| Java | 21 (`21.0.7` tested locally) | Only supported V1 target |
| Spring Boot | 3.5.16 | Latest 3.5.x patch at freeze; Spring Boot 4 is out of V1 scope |
| Spring Framework | 6.2.19 | Managed by the Boot BOM |
| Spring Security | 6.5.11 | Managed by the Boot BOM |
| Maven | 3.9.16 (wrapper) | Supported range 3.9.x; Gradle blocked in V1 |
| Node.js | 22.14.0 | 22 LTS line; frontend build/test runtime |
| SQLite JDBC | 3.54.1.0 | Local mode |
| PostgreSQL JDBC | 42.7.11 | Server mode and generated projects |
| HikariCP | 6.3.3 | Managed by the Boot BOM |
| Jackson | 2.21.4 | Managed by the Boot BOM |
| FreeMarker | 2.3.34 | Managed by the Boot BOM |
| Springdoc OpenAPI | 2.8.17 | Spring Boot 3.x line |
| JSON Schema validator | networknt 1.5.9 | Manifest/catalog validation |
| ULID | ulid-creator 5.2.4 | Entity identifiers |
| JUnit Jupiter | 5.12.2 | Boot BOM |
| Mockito | 5.17.0 | Boot BOM |
| Testcontainers | 1.21.4 | Boot BOM; PostgreSQL tests skipped without Docker |
| ArchUnit | 1.5.1 | Architecture tests |
| JaCoCo | 0.8.16 | Coverage reports |
| Spotless | 3.12.0 | Palantir Java Format 2.103.0 |

## 2. Frontend toolchain

All versions are exact and pinned in `frontend/package-lock.json`.

| Component | Pin |
|---|---|
| Vue | 3.5.47 |
| Vue Router | 4.6.5 |
| Pinia | 3.0.4 |
| Element Plus | 2.14.9 |
| `@element-plus/icons-vue` | 2.3.2 |
| TypeScript | 5.9.3 |
| Vite | 7.3.8 |
| `@vitejs/plugin-vue` | 6.1.1 |
| `vue-tsc` | 3.4.0 |
| Vitest | 3.2.7 |
| `@vitest/coverage-v8` | 3.2.7 |
| `@vue/test-utils` | 2.6.0 |
| jsdom | 26.1.0 |
| ESLint | 9.39.5 |
| `@eslint/js` | 9.39.5 |
| `typescript-eslint` | 8.74.0 |
| `@typescript-eslint/parser` | 8.74.0 |
| `eslint-plugin-vue` | 10.13.0 |
| `vue-eslint-parser` | 10.5.1 |
| `eslint-config-prettier` | 10.1.9 |
| Prettier | 3.10.2 |
| `globals` | 17.15.0 |
| `@types/node` | 22.20.7 |
| Playwright | 1.65.2 (E2E, introduced with the wizard in Sprint 5) |

TypeScript 5.9 is pinned rather than the 7.x native-compiler line; Vue tooling compatibility is
verified as a set.

## 3. Generated project baseline

Generated Maven projects use:

- `spring-boot-starter-parent:3.5.16` as parent.
- Java 21 release and UTF-8 source encoding.
- Maven 3.9.x (wrapper 3.9.16 added with the official templates).
- Explicit dependency versions from the catalog; no floating versions and no network POM resolution
  during planning.

Initial generated dependency pins:

| Catalog key | Coordinates | Version |
|---|---|---|
| spring-boot-starter-web | org.springframework.boot:spring-boot-starter-web | 3.5.16 |
| spring-boot-starter-validation | org.springframework.boot:spring-boot-starter-validation | 3.5.16 |
| spring-boot-starter-actuator | org.springframework.boot:spring-boot-starter-actuator | 3.5.16 |
| spring-boot-starter-test | org.springframework.boot:spring-boot-starter-test | 3.5.16 |
| spring-boot-starter-security | org.springframework.boot:spring-boot-starter-security | 3.5.16 |
| spring-security-crypto | org.springframework.security:spring-security-crypto | 6.5.11 |
| spring-boot-starter-data-jpa | org.springframework.boot:spring-boot-starter-data-jpa | 3.5.16 |
| spring-boot-starter-data-redis | org.springframework.boot:spring-boot-starter-data-redis | 3.5.16 |
| spring-boot-starter-cache | org.springframework.boot:spring-boot-starter-cache | 3.5.16 |
| sa-token | cn.dev33:sa-token-spring-boot3-starter | 1.46.0 |
| mybatis-plus | com.baomidou:mybatis-plus-spring-boot3-starter | 3.5.19 |
| mybatis | org.mybatis.spring.boot:mybatis-spring-boot-starter | 3.0.5 |
| mysql-connector-j | com.mysql:mysql-connector-j | 9.7.0 |
| postgresql | org.postgresql:postgresql | 42.7.11 |
| caffeine | com.github.ben-manes.caffeine:caffeine | 3.2.4 |
| lettuce-core | io.lettuce:lettuce-core | 6.6.0.RELEASE |
| springdoc-openapi-starter-webmvc-ui | org.springdoc:springdoc-openapi-starter-webmvc-ui | 2.8.17 |
| lombok (optional) | org.projectlombok:lombok | 1.18.46 |
| mapstruct | org.mapstruct:mapstruct | 1.6.3 |

Notes:
- MyBatis Spring Boot Starter 3.0.5 belongs to the Spring Boot 3 line; the 4.x line targets Spring
  Boot 4 and is deliberately not used.
- MySQL Connector/J is declared as a dependency only. It is not bundled or redistributed by ForgeX.
- Lombok is never mandatory. Templates must not force it into a project that did not select it.
- Transitive dependency versions are resolved by Maven from these direct pins and the Boot parent;
  ForgeX does not perform Maven network resolution during planning.

## 4. Verification status

The catalog labels combinations `declared`, not `verified`, until evidence exists. Verification
recorded during Sprint 1 on 2026-12-05:

| Check | Evidence | Result |
|---|---|---|
| Java 21 + Spring Boot 3.5.16 backend compiles and tests | `backend: ./mvnw clean verify` | PASS — 61 tests, 0 failures, 1 skipped |
| Spotless, Enforcer, JaCoCo, ArchUnit, SQLite migration tests | Backend `verify` reactor | PASS |
| Frontend typecheck, lint, Vitest, production build, Prettier | `frontend` npm scripts | PASS — 20 tests |
| Manifest/catalog/example contract tests | `backend/forge-test` | PASS — 7 tests |
| Live API + UI smoke | Packaged backend + Vite proxy, Edge at 1440 px and 390 px | PASS |
| PostgreSQL migrations | Testcontainers `PostgresMigrationTest` | SKIPPED locally (Docker unavailable); enabled in CI |
| Generated Java Basic / Spring Boot builds | Sprint 4/5 acceptance | Not yet executed |

The matrix is only promoted to `verified` after the corresponding generated-project build evidence
is recorded. A skipped PostgreSQL test is not counted as a pass.

## 5. Version range grammar

- Exact: `3.5.16`
- Wildcard: `3.5.x`, `*`
- Caret: `^1.2.3` (>=1.2.3 <2.0.0)
- Tilde: `~1.2.3` (>=1.2.3 <1.3.0)
- Comparator set: `>=3.5.0 <3.6.0` (all comparators must hold)

Prerelease identifiers are compared with SemVer precedence. Ranges that cannot be parsed block
resolution. The resolver never falls back to an arbitrary version.

## 6. License policy (summary)

- ForgeX and official packages: Apache-2.0.
- Generated code: owned by the user; no forced header.
- Official catalog dependencies: permissive licenses, with the MySQL driver exception documented per
  artifact. No restricted drivers in V1.
- License metadata is part of the catalog and exposed in compatibility APIs.
- A policy/license enforcement engine is V2.1 scope.