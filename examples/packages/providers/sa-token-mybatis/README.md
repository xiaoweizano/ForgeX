# Example: Complete Sa-Token authentication provider

This is a **reference provider package** demonstrating a complete, runnable authentication
capability in declaration-only form:

- login with BCrypt password verification and a real Sa-Token session,
- logout with token revocation,
- registration and password change enforcing a configurable policy,
- failed-login lockout,
- initial administrator bootstrap from `FORGEX_ADMIN_PASSWORD` or a one-time random password.

## What it demonstrates

- A provider with full baseline feature coverage (`login`, `logout`, `token-validation`,
  `session-management`, `login-lockout`, `password-policy`).
- Hard requirements on other capabilities (`web`, `orm`) that the resolver must satisfy or imply.
- Catalog-referenced dependencies only (`sa-token`, `spring-security-crypto`).
- Contributions to the `source`, `application-config` and `documentation` slots, all rendered with
  the restricted template model.

## Limitations (honest scope)

- Credentials live in a JPA `auth_account` table. Projects with an existing user model must replace
  `SaTokenAccountRepository`; the provider does not guess a user schema for you.
- This package targets the JPA-based templates. A MyBatis-Plus variant is a separate provider so
  that ORM-specific SQL is never claimed behind an ORM-neutral contract (ADR-009).
- RBAC roles/permissions and row-level data scope are **separate capabilities and providers**;
  authentication alone never claims them.
- The reference package is exercised by the generator/resolver conformance tests; it is not yet
  published as an official catalog package.
