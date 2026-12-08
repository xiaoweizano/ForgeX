# Example: Sa-Token provider package

This directory is a **specification example**, not the released
`org.forgex.auth.sa-token` provider. It demonstrates that a Sa-Token authentication provider can
be represented declaratively, as required by the Sprint 0 exit criteria.

## What it demonstrates

- Capability implementation separated from the capability itself: `authentication` with declared
  features.
- A hard requirement on the `web` capability.
- Catalog-referenced Maven dependencies (`versionRef: sa-token`) instead of floating versions.
- Compatibility with Java 21, Spring Boot 3.5.x, Maven 3.9.x and the Spring Boot Web template.
- A provider-owned configuration JSON Schema.
- Contributions to template slots: structured YAML merge, a Java source file, and a managed
  documentation block.
- Declared slots the target template must expose.

## Deliberate limitations

This example declares only `token-validation` and `session-management`. The capability catalog's
baseline also expects `login`, `logout`, `password-policy`, etc.; selecting this provider for a
template that requires full authentication produces a **warning** (or a **blocked** diagnostic if
the template hard-requires those features). The production provider with the complete login,
logout, password hashing and session lifecycle is implemented in Sprint 6.

The generated source file is real code written against the Sa-Token 1.46.0 API; it contains no TODOs
or fake endpoints. It has not yet been compiled end to end because the generator and provider
conformance harness land in Sprints 4–6; that build evidence will be recorded before this provider
is offered as an official package. Token issuance is explicitly the application's responsibility
under the declared feature set.

## File layout note

Final schema v1 declares contributions under `generation.contributions`; the conceptual
`capabilities/authentication.yaml` file shown in `docs/PROVIDER_SPEC.md` is replaced by the inline
`capabilities` list on the manifest. Package integrity is computed by the platform at import time
and is not stored in the manifest (ADR-013).