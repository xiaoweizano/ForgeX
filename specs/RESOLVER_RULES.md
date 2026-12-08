# Resolver Rules and Diagnostics (frozen Sprint 0)

The resolver turns a normalized `ProjectSpec` into either structured diagnostics or an immutable
`GenerationPlan`. It performs no file rendering, no network access and no package code execution.
This document defines the frozen V1 rules and the diagnostic codes that tests will encode.

## 1. Inputs

- Normalized `ProjectSpec` (`schemas/generation/project-spec.schema.json`).
- Enabled, valid template and provider package versions with immutable digests.
- Active capability catalog (`catalog/capabilities.yaml`).
- Active compatibility catalog (`catalog/compatibility.yaml`).
- Deployment policy: whether uncataloged versions and unverified combinations are permitted.

Inputs are copied into the resolution context; the resolver never mutates package or catalog state.

## 2. Deterministic ordering

- Candidate versions are ordered by SemVer precedence; prereleases are excluded unless the requested
  range explicitly mentions a prerelease.
- Ties are broken by package ID (lexicographic), then version.
- Providers are processed in package-ID order; implied providers are inserted and the requirement
  fixed point is recomputed until stable.
- Dependency lists are sorted by `groupId:artifactId:classifier:type`.
- File plans are sorted by normalized path.
- Diagnostics are sorted by severity (`blocked`, `warning`, `info`), then code, then message.

## 3. Template resolution

1. Validate the template ID and version range grammar.
2. Select enabled + valid template versions that satisfy the range, the requested project kind and
   the requested build system.
3. If none: `TEMPLATE_NOT_FOUND` or `TEMPLATE_VERSION_UNAVAILABLE` (blocked).
4. If several: choose the highest SemVer and emit `TEMPLATE_VERSION_SELECTED` (info) naming the
   candidates considered.
5. If the selected template is not compatible with Java/Spring Boot/build tool:
   `TEMPLATE_COMPATIBILITY_MISMATCH` (blocked).
6. If the template belongs to a compatibility family that is `blocked`, block with
   `TEMPLATE_FAMILY_BLOCKED`. If the family is merely `declared`, emit
   `COMPATIBILITY_UNVERIFIED` (warning).

Gradle: `GRADLE_UNSUPPORTED` (blocked) in V1 even if a package schema allows it.

## 4. Capability resolution

Definitions come from the active capability catalog. Unknown capability IDs produce
`CAPABILITY_UNKNOWN` (blocked).

### 4.1 Template-provided capabilities

Template `providesCapabilities` satisfy those capabilities for the project. A template may satisfy a
capability only when the capability definition's `satisfaction` is `provider-or-template` or
`template-only`.

### 4.2 Explicit selections

For each selected capability:

- Resolve the provider by ID and version range among enabled + valid providers implementing the
  capability. Selection mode comes from the request (`primary` default).
- If the provider does not implement the capability: `CAPABILITY_NOT_IMPLEMENTED` (blocked).
- If `singlePrimary` and two primary implementations exist (including template-provided and implied):
  `CAPABILITY_MULTIPLE_PRIMARY` (blocked). This covers Sa-Token + Spring Security both selected as
  primary authentication.
- If `allowSupporting` is false and a supporting selection is requested:
  `CAPABILITY_SUPPORTING_NOT_ALLOWED` (blocked).
- If a capability requires a primary (default) and only supporting implementations are supplied:
  `CAPABILITY_PRIMARY_REQUIRED` (blocked).
- Two selections of the same provider for the same capability:
  `CAPABILITY_DUPLICATE_IMPLEMENTATION` (blocked).

### 4.3 Feature coverage

- Missing `baselineFeatures`: `CAPABILITY_FEATURE_GAP` (warning, shown in preview and acknowledged by
  the user before generation).
- Missing features that the template hard-requires in `requiredCapabilities[].features`:
  `CAPABILITY_FEATURE_REQUIRED` (blocked).
- Unknown features are reported as `CAPABILITY_FEATURE_UNKNOWN` (warning) but do not block unless the
  template requires them.

### 4.4 Requirements expansion

Provider `requires` entries are hard requirements unless `optional: true`.

- Satisfied by a template-provided capability or by a selected implementation:
  - If `providers` is present and the satisfying provider is not in the list:
    `PROVIDER_REQUIREMENT_UNSATISFIED` (blocked), naming the requiring provider, the capability, the
    allowed providers and the actual implementation.
- Not satisfied:
  - If `providers` lists exactly one enabled + compatible provider, or exactly one enabled +
    compatible provider implements the capability overall, imply it (`PROVIDER_IMPLIED`, info) and
    re-run capability checks.
  - If several candidates exist: `PROVIDER_REQUIREMENT_AMBIGUOUS` (blocked) with the candidate list.
  - If none exist: `PROVIDER_REQUIREMENT_UNSATISFIED` (blocked).
- Requirement cycles are detected and reported as `PROVIDER_REQUIREMENT_CYCLE` (blocked).

Example: the MyBatis-Plus data-scope provider requires `orm` satisfied by
`org.forgex.orm.mybatis-plus`. Selecting JPA blocks with `PROVIDER_REQUIREMENT_UNSATISFIED`.

## 5. Declared conflicts

Each provider `conflicts` rule is evaluated against the final selection set:

- `providerId`: conflict when that provider is selected.
- `capabilityId` + `selection`: conflict when the capability is satisfied in that mode.
- `versionRange`: conflict when the named provider/template version satisfies it.
- `file`: conflict when another package declares the same output file.

Matching rules produce `PROVIDER_CONFLICT` with the declared severity, message and remediation.
Package-declared conflicts cannot downgrade a platform invariant.

## 6. Dependency resolution

### 6.1 Collection

Collect dependencies from the template first, then enabled providers in package-ID order. Preserve
each declaration's `requestedBy` provenance.

### 6.2 Version resolution

- `versionRef`: look up the active catalog; unknown keys produce `DEPENDENCY_NOT_IN_CATALOG`
  (blocked).
- Direct `version`: blocked by default (`UNCATALOGED_VERSION`). If the operator explicitly enables
  uncataloged versions, emit `UNCATALOGED_VERSION_ALLOWED` (warning) and use the exact version.
- `scope: import` / `type: pom`: allowed only when the catalog entry is `kind: bom` and carries
  explicit managed-version data. ForgeX never fetches POMs from the network.
- Same `groupId:artifactId` with different versions across packages:
  `DEPENDENCY_VERSION_CONFLICT` (blocked), listing every requesting package and its version.
- Identical coordinates and version: deduplicate and emit `DEPENDENCY_DEDUPLICATED` (info).
- Exclusions are merged per coordinate; conflicting exclusion sets are unioned deterministically.

### 6.3 Compatibility

Each resolved artifact must exist in the catalog and satisfy the catalog's compatibility metadata
(Java 21, Spring Boot 3.5.x, Maven 3.9.x). Catalog artifacts are exact pins; ranges are not resolved
for generated dependencies.

## 7. Slot and output plan

- Every provider `requiresSlots` entry and every contribution slot must exist in the selected
  template: otherwise `TEMPLATE_SLOT_MISSING` (blocked).
- Contribution strategy must match the slot's declared merge strategy; `replace` is only valid when
  replacing a base template file and only for one provider:
  `CONTRIBUTION_STRATEGY_MISMATCH` or `OUTPUT_REPLACE_CONFLICT` (blocked).
- Expand `${packagePath}` and `${artifactId}` using validated values only, then validate the final
  path with the same rules as package-relative paths:
  `OUTPUT_PATH_INVALID` (blocked).
- Base template files use `create`. A second `create` for the same normalized path:
  `OUTPUT_COLLISION` (blocked), naming all owners.
- A provider may contribute to a declared slot target (`structured-merge`, `append-block`) alongside
  the base file; this is the intended merge, not a collision.
- Duplicate contribution sources targeting the same path with the same strategy:
  `OUTPUT_DUPLICATE_CONTRIBUTION` (warning if byte-identical, otherwise blocked).

## 8. Plan construction

When no `blocked` diagnostics exist, the resolver builds:

- exact template/provider versions, trust levels and package SHA-256 digests;
- normalized project and build metadata;
- the capability satisfaction table (including implied providers);
- the resolved dependency list with provenance;
- slot definitions, contribution counts and the sorted file plan;
- diagnostics (warnings/info), including acknowledged warning codes supplied by the request;
- build metadata (Java 21, Maven 3.9.16, Spring Boot version) and command;
- environment/configuration requirements declared by packages.

The plan hash is SHA-256 over RFC 8785 canonical JSON excluding `planId` and `createdAt`. All other
fields, including diagnostics and acknowledgements, participate in the hash. Preview and generation
must use the same snapshot; a hash mismatch is `PLAN_HASH_MISMATCH` (blocked).

Warnings with material impact require explicit acknowledgement before generation. Acknowledgement
is recorded in the plan and generation report; it never converts a blocked diagnostic into a pass.

## 9. Diagnostic codes

| Code | Severity | Meaning |
|---|---|---|
| `TEMPLATE_NOT_FOUND` | blocked | No enabled template with that ID |
| `TEMPLATE_VERSION_UNAVAILABLE` | blocked | No version satisfies the range |
| `TEMPLATE_VERSION_SELECTED` | info | Range resolved to a concrete version |
| `TEMPLATE_NOT_ENABLED` | blocked | Template version is disabled or invalid |
| `TEMPLATE_COMPATIBILITY_MISMATCH` | blocked | Template incompatible with Java/Boot/build tool |
| `TEMPLATE_FAMILY_BLOCKED` | blocked | Project family is blocked in the catalog |
| `TEMPLATE_SLOT_MISSING` | blocked | Provider requires a slot the template does not expose |
| `GRADLE_UNSUPPORTED` | blocked | Gradle is not supported in V1 |
| `BUILD_SYSTEM_UNSUPPORTED` | blocked | Unknown build system |
| `CAPABILITY_UNKNOWN` | blocked | Capability not in the active catalog |
| `CAPABILITY_NOT_IMPLEMENTED` | blocked | Provider does not declare the capability |
| `CAPABILITY_UNSATISFIED` | blocked | A required capability has no implementation |
| `CAPABILITY_MULTIPLE_PRIMARY` | blocked | More than one primary implementation |
| `CAPABILITY_PRIMARY_REQUIRED` | blocked | Capability needs a primary implementation |
| `CAPABILITY_SUPPORTING_NOT_ALLOWED` | blocked | Supporting selection not permitted |
| `CAPABILITY_DUPLICATE_IMPLEMENTATION` | blocked | Same provider selected twice for a capability |
| `CAPABILITY_FEATURE_GAP` | warning | Provider lacks baseline features |
| `CAPABILITY_FEATURE_REQUIRED` | blocked | Provider lacks a template-required feature |
| `CAPABILITY_FEATURE_UNKNOWN` | warning | Feature not in the capability vocabulary |
| `PROVIDER_NOT_FOUND` | blocked | No enabled provider with that ID |
| `PROVIDER_VERSION_UNAVAILABLE` | blocked | No provider version satisfies the range |
| `PROVIDER_NOT_ENABLED` | blocked | Provider version is disabled or invalid |
| `PROVIDER_COMPATIBILITY_MISMATCH` | blocked | Provider incompatible with the project |
| `PROVIDER_REQUIREMENT_UNSATISFIED` | blocked | Hard capability requirement not met |
| `PROVIDER_REQUIREMENT_AMBIGUOUS` | blocked | Requirement has several possible providers |
| `PROVIDER_REQUIREMENT_CYCLE` | blocked | Requirement cycle detected |
| `PROVIDER_IMPLIED` | info | A requirement implied exactly one provider |
| `PROVIDER_CONFLICT` | package-defined | Declared conflict rule matched |
| `COMPATIBILITY_UNVERIFIED` | warning | Combination is declared but not build-verified |
| `UNCATALOGED_VERSION` | blocked | Direct Maven version without an explicit opt-in |
| `UNCATALOGED_VERSION_ALLOWED` | warning | Operator enabled uncataloged versions |
| `DEPENDENCY_NOT_IN_CATALOG` | blocked | `versionRef` missing from the active catalog |
| `DEPENDENCY_VERSION_CONFLICT` | blocked | Same coordinates, different versions |
| `DEPENDENCY_DEDUPLICATED` | info | Identical dependency declarations merged |
| `CONTRIBUTION_STRATEGY_MISMATCH` | blocked | Contribution strategy does not match the slot |
| `OUTPUT_REPLACE_CONFLICT` | blocked | More than one replace, or replace without a base file |
| `OUTPUT_PATH_INVALID` | blocked | Expanded path failed validation |
| `OUTPUT_COLLISION` | blocked | Multiple `create` owners for one path |
| `OUTPUT_DUPLICATE_CONTRIBUTION` | warning/blocked | Duplicate contribution semantics |
| `PACKAGE_UNTRUSTED` | blocked | Selected package is not trusted/enabled |
| `PLAN_HASH_MISMATCH` | blocked | Preview/plan snapshot digest mismatch |

## 10. Conformance fixtures

- `examples/conflicts/dual-primary-authentication.yaml` -> `CAPABILITY_MULTIPLE_PRIMARY`.
- `examples/conflicts/data-scope-without-mybatis-plus.yaml` ->
  `PROVIDER_REQUIREMENT_UNSATISFIED`.
- `examples/projects/spring-boot-web-sa-token.yaml` -> valid plan with a
  `CAPABILITY_FEATURE_GAP` warning because the example provider omits login/logout.
- The resolver implementation (Sprint 3) encodes these codes and severity rules and is covered by
  `ResolverScenarioTest` (core), `ResolverIntegrationTest` (HTTP) and the generation-plan schema
  conformance test. File-collision and dependency-version-conflict scenarios are covered by unit
  tests over in-memory package records.

## 11. Non-goals for V1 resolution

- No Maven/Gradle transitive graph resolution; direct pins plus the Boot parent are authoritative.
- No network access, POM fetching or remote catalog refresh.
- No arbitrary expression languages in manifests or compatibility rules.
- No automatic selection among several providers for a *user-facing* capability; ambiguity blocks.
  Implication only applies to non-optional provider requirements with exactly one candidate.