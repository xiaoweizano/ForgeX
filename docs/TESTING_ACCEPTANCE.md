# Testing Strategy and Acceptance Criteria

## 1. Test layers

- Unit: domain models, capability selection, dependency constraints, path normalization.
- Contract: provider/template manifest schemas and API DTOs.
- Integration: package registry, repositories, ZIP handling, resolver and renderer.
- Generated-project tests: Maven/Gradle build and selected feature behavior.
- Security: malicious archives, path traversal, output escape, template abuse, secret leakage.
- Frontend: component/store/router tests.
- E2E: complete browser wizard through artifact download.

## 2. Required V1 scenarios

1. Generate Java Basic with no Spring dependencies; build succeeds.
2. Generate Spring Boot Web; build succeeds and application starts.
3. Generate Spring Boot + MyBatis-Plus + MySQL; build succeeds.
4. Generate JPA variant; build succeeds.
5. Generate enterprise project with Sa-Token, RBAC, MyBatis-Plus Data Scope and MySQL; build succeeds.
6. Verify login, logout, token validation and protected endpoint behavior in enterprise sample.
7. Verify five data-scope strategies against seeded test data.
8. Import a valid custom Provider ZIP and use it in generation.
9. Reject malformed manifest and unsupported schema version.
10. Detect Sa-Token/Spring Security primary-auth conflict.
11. Detect Data Scope selected without required ORM provider.
12. Reject ZIP traversal, absolute paths, oversized archive and duplicate normalized paths.
13. Ensure template cannot write outside generation workspace.
14. Verify same plan and package versions produce deterministic output.
15. Verify SQLite local mode and PostgreSQL server mode.
16. Verify build timeout kills child processes and cleans workspace.
17. Verify no plaintext password/token appears in generated files or logs.

## 3. Feature-specific acceptance

### Resolver
- Every dependency has a source and selected version.
- Incompatible constraints block generation.
- Diagnostics identify the relevant selections.
- No silent arbitrary version selection.

### Provider registry
- Immutable package versions.
- Import/validate/enable/disable/rollback lifecycle.
- Existing generation records remain reproducible after provider update/removal.

### Generator
- Output path inventory validated.
- No undeclared collision.
- Preview and actual generation use same plan.
- ZIP checksum recorded.

### UI
- User can complete supported project generation without editing raw config files.
- Errors are actionable.
- Wizard can save/resume profile.

## 4. Release gate

Do not label V1 complete unless:
- All P0 acceptance scenarios pass.
- Representative generated projects compile.
- Security tests pass.
- Clean install and Docker deployment succeed.
- Documentation and changelog are current.
