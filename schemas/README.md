# ForgeX Schemas

This directory contains the frozen Sprint 0 contracts. They are the source of truth for package
manifests, the capability catalog, the compatibility catalog, project specifications and immutable
generation plans.

## Files

| File | Purpose |
|---|---|
| `manifest/provider-manifest.schema.json` | Provider package manifest, schemaVersion `1` |
| `manifest/template-manifest.schema.json` | Template package manifest, schemaVersion `1` |
| `catalog/capability-catalog.schema.json` | Official capability taxonomy (`catalog/capabilities.yaml`) |
| `catalog/compatibility-catalog.schema.json` | Pinned versions and verified combinations (`catalog/compatibility.yaml`) |
| `generation/project-spec.schema.json` | Normalized generation request |
| `generation/generation-plan.schema.json` | Immutable resolved plan driving preview and rendering |

All schemas use JSON Schema draft 2020-12. YAML documents are parsed into JSON values and validated
against these schemas. Manifests are YAML; catalogs are YAML; plan/spec snapshots are stored as
canonical JSON.

## Validation pipeline

Schema validation is necessary but not sufficient. The platform applies these ordered checks:

1. **Archive safety** (Sprint 2): size, entry count, compression ratio, normalized paths, duplicate
   paths, symlinks and absolute/drive-letter paths are rejected before extraction.
2. **YAML parsing limits**: bounded document size, nesting depth and alias expansion; no custom tags
   or object construction. Anchors/aliases may not be used to build untrusted object graphs.
3. **JSON Schema validation** with `additionalProperties: false`. Unknown fields fail closed.
4. **Semantic validation** (not expressible in JSON Schema):
   - unique capability IDs, slot IDs, output paths, conflict IDs and dependency declarations;
   - every `source`/`configurationSchema`/`parametersSchema`/fixture path exists;
   - contribution `source` paths are under `generation.templateRoot`;
   - contribution target is present exactly for `files` slots and absent for template-targeted slots;
   - contribution strategy equals the slot merge strategy (or `replace` only for a file owned by a
     different package with explicit precedence);
   - no duplicate normalized output paths unless a declared merge strategy handles them;
   - version range expressions parse under the documented grammar;
   - every `versionRef` exists in the active compatibility catalog;
   - `configurationSchema` and `parametersSchema` are themselves valid JSON Schemas.
5. **Compatibility checks**: Java, Spring Boot, build tool, template and provider compatibility must
   satisfy the active catalog. Versions marked `declared` may generate with a warning; `blocked`
   combinations are rejected. Only `verified` combinations are advertised as verified.
6. **Security scan** (Sprint 2): no executable scripts introduced as generation hooks, no package
   code executing during import, no secrets in package metadata, output path limits, size limits.
7. **Conformance fixtures**: template fixture parameters and expected tree; provider expected files.

Import computes and stores per-file SHA-256 and the archive SHA-256. Manifests do not self-certify
integrity or trust.

## Schema versioning

- The schema version is the string `"1"` in every manifest.
- Within v1, new *optional* fields may be added. Manifests using them must set
  `minimumForgeXVersion` high enough that older platforms reject them.
- Removing fields, changing meaning, tightening constraints or accepting previously rejected data
  requires schema version `"2"` and a migration plan.
- Catalogs carry their own `catalogVersion` and are immutable. A new version is published instead of
  mutating an existing one.
- Generation plans embed `generatorVersion`, `catalogVersion` and package SHA-256 digests so that a
  stored plan remains interpretable.

## Policy decisions encoded here

- IDs are lower-case, dot-separated, reverse-DNS style. Capabilities, features and slots are
  lower-kebab-case.
- Versions are SemVer 2.0.0. Ranges use the grammar documented in
  `specs/RESOLVER_RULES.md`.
- Package paths are POSIX-relative, ASCII, without `.`/`..`, duplicate slashes, backslashes, leading
  slashes or drive letters.
- Output paths may contain only `${packagePath}` and `${artifactId}` placeholders; the expanded path
  is validated again by the generator.
- A template provides structural capabilities (`providesCapabilities`) and exposes slots.
  Provider-specific business logic never lives in a template.
- Templates declare all base output files explicitly. Providers declare all contributions explicitly.
- Template base files use `create` only. Merging is a provider contribution to a declared slot.
- Unknown merge strategies or unknown slots fail closed.
- Provider/template package signatures are not part of v1. See ADR-013.

## Managed documentation blocks

The `append-block` strategy writes a uniquely marked block:

```text
<!-- forgex:begin:<package-or-template-id> -->
...
<!-- forgex:end:<package-or-template-id> -->
```

Reapplying the same contribution replaces the block with the same ID. Blocks are ordered
deterministically by package ID. A missing end marker or duplicate block ID fails generation.

## Determinism

Canonical JSON used for hashing follows RFC 8785 (JCS). File inventories, dependency lists,
diagnostics and ZIP entries are sorted deterministically. Plan hashes exclude `planId` and
`createdAt`; every other field is included.

## Contract tests

`backend/forge-test` validates these example packages and fixtures against the schemas and semantic
rules. Two drift guards additionally pin the frozen contracts:

- the JSON Schemas bundled with `forge-core` (`src/main/resources/schemas/manifest/`) must be
  byte-identical to the authoring sources in this directory — the core copies are what the
  platform enforces at import time;
- the builtin package payloads in `forge-app/src/main/resources/builtin-packages/` must be
  byte-identical to the specification examples in `examples/packages/`.