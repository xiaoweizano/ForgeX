# UX Structure and Product Flows

## 1. Design direction

A modern developer tool: precise, clean, information-dense but not visually noisy. Emphasize architecture choices, compatibility feedback and project preview. Avoid a generic admin dashboard look.

## 2. Main navigation

- Overview
- Create Project
- Templates
- Providers
- Capabilities
- Generation History
- Settings

In local single-user mode, hide team administration. Add it only when team mode exists.

## 3. Project wizard

Recommended steps:
1. Project type
2. Project metadata
3. Java/build/framework
4. Infrastructure components
5. Capabilities
6. Provider implementation
7. Configuration
8. Resolve and review
9. Preview
10. Generate and download

Allow saving a draft and returning later. Do not make the user configure enterprise features for a basic project.

## 4. Capability selection UX

Show capability as the user-facing concept. Once selected, show available providers with:
- supported framework/version range
- feature coverage
- required dependencies
- known limitations
- compatibility status
- package trust/source

For example:
Authentication -> Sa-Token / Spring Security.
Data Scope -> MyBatis-Plus Data Scope.
Explain that selecting authentication does not automatically enable row-level data scope.

## 5. Resolver UX

Use three severities:
- Blocked: cannot generate until resolved.
- Warning: generation allowed after acknowledgement.
- Info: automatic choice or implied dependency.

Every diagnostic should say:
- what happened
- which selection caused it
- impact
- suggested resolution

## 6. Preview UX

Provide tabs or panels for:
- File tree
- Important files
- Dependencies
- Capabilities
- Configuration checklist
- Generation report

Show exact provider/template versions. Make it possible to inspect important generated files before download.

## 7. Package management UX

Import wizard:
- Select ZIP or Git source.
- Show detected package identity/version.
- Display validation report.
- Show permissions/trust model.
- Require explicit enable action.

V1 packages are declarative. State clearly that package scripts are not executed.

## 8. Accessibility and quality

- Keyboard-accessible wizard.
- Clear focus states.
- Responsive layout for laptop/tablet.
- Useful empty/error/loading states.
- No destructive action without confirmation.
- Avoid hiding resolver errors in toast-only notifications.
