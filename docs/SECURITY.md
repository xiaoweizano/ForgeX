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

## 4. Build verification isolation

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

## 5. Future executable extensions

Not part of V1. If introduced:
- Separate worker process/container.
- Explicit capability permissions.
- Signed packages and publisher identity.
- User/admin approval.
- Network and filesystem allow-lists.
- Resource quotas and audit logs.
- Revocation and rollback.
