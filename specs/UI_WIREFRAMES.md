# UI Wireframes and Flow Baseline (frozen Sprint 0)

This document freezes the information architecture and layout baseline for the V1 Web UI. Visual
polish may evolve within the design principles; navigation, step semantics, resolver severity
semantics and preview structure must not change without updating this document.

Sprint 1 implements the application shell, dashboard and settings/storage diagnostics. Sprint 2
implements the Templates and Providers catalog pages (search, filters, trust/lifecycle badges,
pagination) and the import/lifecycle APIs behind them. Sprint 3 adds the live Capabilities catalog
page and the backend resolver/plan APIs. The import wizard and the project wizard UX remain
wireframes until Sprint 6/8. Later views must remain honest placeholders until their backend
contracts work end to end.

## 1. Design principles

- A precise developer tool, not a generic admin dashboard.
- Information-dense but calm: warm neutral canvas, dark navigation rail, one ember accent.
- Backend is authoritative. The UI never computes compatibility, dependency versions or conflicts.
- Capability first, provider second. Authentication and data scope are visibly separate.
- Resolver diagnostics are first-class content, never toast-only.
- No fake jobs, catalogs or metrics; empty states explain what will exist and when.
- Keyboard accessible, visible focus, semantic headings, labelled controls, responsive to 390 px.

## 2. Application shell

```text
┌─────────────────┬──────────────────────────────────────────────────────────────┐
│ ForgeX          │ ForgeX platform · <Page title>          [LOCAL]  [Refresh]    │
│ Compose caps    │ <Page description>                                           │
├─────────────────┼──────────────────────────────────────────────────────────────┤
│ WORKSPACE       │                                                              │
│ ▸ Overview      │                                                              │
│   Create Project│                     Page content                             │
│   Templates     │                                                              │
│   Providers     │                                                              │
│   Capabilities  │                                                              │
│   History       │                                                              │
│ PLATFORM        │                                                              │
│   Settings      │                                                              │
│                 │                                                              │
│ Runtime card    │                                                              │
│ status/version  │                                                              │
└─────────────────┴──────────────────────────────────────────────────────────────┘
```

- Sidebar: brand, workspace navigation, platform navigation, runtime status card, declarative
  package safety note.
- Top bar: page title/description, runtime mode chip, refresh action.
- ≤900 px: sidebar becomes an off-canvas drawer with scrim and close control; a menu button appears
  in the top bar.
- ≤560 px: description and mode/refresh labels collapse; controls remain labelled for assistive
  technology.

## 3. Project wizard

Ten semantic steps, grouped into four visible phases. Users can save a draft after step 2.

```text
① Project type        [Java Basic] [Spring Boot Web] [MyBatis] [JPA] [Enterprise]
② Metadata            groupId · artifactId · package · name · version · description
③ Runtime/build       Java 21 · Maven 3.9.16 · Spring Boot 3.5.16 (verified combos only)
④ Infrastructure      database · cache · deployment
⑤ Capabilities        [Authentication] [RBAC] [Data scope] [API docs] [Docker] …
⑥ Provider            one primary per capability + optional supporting implementations
⑦ Configuration       provider JSON-Schema-driven forms; secrets are environment references
⑧ Review              resolver diagnostics, dependency diff, required configuration
⑨ Preview             same immutable plan used for generation
⑩ Generate            async job → ZIP download + report; optional explicit build verification
```

Rules:
- Step 5 shows capabilities, not vendor names.
- Step 6 shows feature coverage, required dependencies, limitations, compatibility and trust.
- Selecting authentication does not select data scope. The UI states this explicitly.
- Blocked diagnostics disable the Continue/Generate action and show remediation next to the
  offending selection.
- Warnings with material impact require an explicit acknowledgement checkbox; info diagnostics do
  not.

## 4. Resolver review

```text
┌ Resolver report ──────────────────────────────── plan not frozen yet ─┐
│ BLOCKED  CAPABILITY_MULTIPLE_PRIMARY                                  │
│          Authentication allows one primary provider.                  │
│          Selected: Sa-Token, Spring Security                          │
│          Fix: keep one primary or switch one to supporting.           │
│                                                                       │
│ WARNING  CAPABILITY_FEATURE_GAP                                       │
│          Provider lacks: login, logout                                │
│          Impact: generated project validates existing tokens only.    │
│          [ ] I understand and want to continue                        │
│                                                                       │
│ INFO     PROVIDER_IMPLIED                                             │
│          MyBatis-Plus ORM implied by MyBatis-Plus Data Scope          │
└───────────────────────────────────────────────────────────────────────┘
```

- Severity is text + icon + colour; not colour alone.
- Every diagnostic names the selection that caused it, the impact and a remediation.
- Warning acknowledgement is recorded in the generation plan/report.

## 5. Preview

Tabs/panels: `File tree`, `Important files`, `Dependencies`, `Capabilities`, `Configuration`,
`Generation report`.

```text
┌ Preview · plan 01JG… · hash 9f2c… ───────────────────────────────────┐
│ [File tree] [Files] [Dependencies] [Capabilities] [Config] [Report]  │
│                                                                      │
│ pom.xml            spring-boot-starter-web 3.5.16                    │
│ src/main/java/…    sa-token-spring-boot3-starter 1.46.0              │
│ src/main/resources… application.yml (sa-token block)                 │
│                                                                      │
│ Build: ./mvnw -B verify   Java 21   Maven 3.9.16                     │
└──────────────────────────────────────────────────────────────────────┘
```

- Exact template/provider versions and plan hash are always visible.
- Preview content is derived from the persisted generation plan; there is no approximate preview
  implementation.
- Sensitive environment variables show name/description only, never values.

## 6. Package import and lifecycle

```text
[Choose ZIP] → detected id/version → validation report → trust & permissions →
[DISABLED · UNTRUSTED] → explicit Enable → [ENABLED · USER_APPROVED]
```

- Show validation diagnostics with severity and remediation.
- State clearly that V1 packages are declarative and scripts are never executed.
- Re-importing the same version with different content is an error.
- Enable/disable/rollback require authorization appropriate to the runtime mode.

## 7. Generation history

List columns: project, template/version, status, created, artifact, verification. Detail view:
immutable plan summary, diagnostics, dependency list, file checksums, artifact expiry and build
verification result. Do not expose storage keys or filesystem paths.

## 8. Settings

- Read-only in Sprint 1: mode, versions, catalog/schema versions, retention, package limits,
  build-verification availability, CORS origins.
- Storage diagnostics show areas, counts, bytes, writability and bounded-scan messages; never
  absolute paths.
- Future mutable settings require authenticated admin APIs and audit events.

## 9. Empty, loading and error states

- Loading: visible progress rail/skeletons; no layout shift.
- Empty: explain what will appear and which sprint delivers it; link to the scope page.
- Error: inline alert with stable error code, trace ID, actionable message and retry.
- Partial failure: render available data and state how many requests failed.
- Never hide resolver errors in transient notifications.

## 10. Accessibility checklist

- Skip link to main content.
- Semantic landmarks (`aside`, `nav`, `header`, `main`), one `h1` per page.
- `aria-current="page"` on the active navigation item.
- Focus-visible outline on every interactive element.
- Status labels carry text; colour is supplementary.
- Responsive layouts avoid horizontal scrolling at 390 px.
- `prefers-reduced-motion` disables non-essential animation.