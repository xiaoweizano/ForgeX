# Security Requirements and Threat Model

## 1. Assets and trust boundaries

Assets:
- User project source and configuration.
- Provider/template archives.
- Generated artifacts.
- Platform credentials and settings.
- Build logs and audit records.

Trust boundaries:
- Browser to API.
- Imported package to platform.
- Template rendering engine to filesystem.
- Build process to host.
- Local user to server/team workspace.

## 2. Main threats

- ZIP path traversal and archive bombs.
- Malicious template output paths.
- Template injection or expression abuse.
- Arbitrary script execution from provider packages.
- Dependency confusion and unpinned Git sources.
- Secret leakage in generated config, logs or reports.
- Unauthorized package administration or artifact download.
- Build process escaping workspace or exhausting resources.
- Cross-user artifact access in future team mode.

## 3. Mandatory V1 controls

- Archive size, file count, compression ratio and expanded-size limits.
- Normalize and validate every archive entry before extraction.
- Reject absolute paths, traversal segments, duplicate normalized paths and unsafe links.
- Store packages outside web root with generated storage keys.
- Manifest JSON Schema validation.
- Restricted FreeMarker data model and template execution limits.
- Output path allow-list rooted in generation workspace.
- No arbitrary package scripts or plugin code execution.
- Pin Git sources to immutable commit hashes.
- Validate Maven coordinates and dependency versions against policy.
- Do not embed real secrets in generated projects.
- Use environment variables or external secret configuration examples.
- Redact secrets and authentication headers from logs.
- Apply authentication and authorization to administrative operations.
- CSRF/CORS policy appropriate to deployment mode.
- Rate limits for imports and generation (`RateLimitFilter`, sliding window per client, 429
  `RATE_LIMITED`; configurable under `forgex.rate-limit`).
- Audit package lifecycle and build verification actions.

## 4. Git package import isolation

Git import (ADR-015) fetches untrusted repository content, so it is constrained end to end:

- Sources are `https://` URLs (or `file://` in local runtime mode only) without embedded
  credentials, query strings or fragments; the revision must be a full 40- or 64-hex commit SHA.
- The fetch runs `git` in a constrained subprocess: scrubbed environment (`GIT_TERMINAL_PROMPT=0`,
  `GIT_CONFIG_NOSYSTEM=1`, proxy variables only), strict per-command timeout, capped output
  capture, process-tree termination and unconditional workspace cleanup.
- Nothing from the repository is executed. The checked-out tree is read as data, packed into a
  deterministic ZIP and passed through the same archive inspection, manifest validation and
  signature checks as an uploaded package.
- Working-tree size and file-count limits bound the checkout; the fetched HEAD is verified against
  the requested SHA.
- The repository URL and pinned commit are recorded as provenance (`package_source`) and in audit
  events; package versions remain immutable afterwards.

## 5. Build verification isolation

Build verification is a high-risk operation because Maven/Gradle plugins can execute code. Requirements:
- Explicit user action.
- Dedicated temporary workspace.
- No platform secret environment.
- Time and resource limits.
- Process-tree termination.
- Configurable network access; default conservative.
- Clean up temporary workspaces.
- Sanitized logs.
- In server mode, use a container/sandbox worker rather than the main API process before enabling untrusted build verification at scale.

## 6. Future executable extensions

Not part of V1. If introduced:
- Separate worker process/container.
- Explicit capability permissions.
- Signed packages and publisher identity.
- User/admin approval.
- Network and filesystem allow-lists.
- Resource quotas and audit logs.
- Revocation and rollback.
