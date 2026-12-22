# V3.1 Discovery & Architecture Review — AI-assisted project design

Status: review document for the V3.1 phase. The roadmap gates every phase behind discovery and
architecture review; this document is that review, and the decision is recorded as ADR-045 in
`specs/DECISIONS.md`.

## 1. Goals and non-goals

Goals (from `roadmap/ROADMAP.md` V3.1):

- Natural-language requirements intake.
- Recommended project type and capabilities.
- Provider comparison and explanation.
- Compatibility-aware plan proposals.
- Explain generated architecture and key files.

The platform stays the source of truth: AI accelerates the wizard, it never replaces the
resolver, the plan, or the user.

Non-goals:

- No AI-generated code, files, plans or configuration ever enter the platform unvalidated.
- No model hosting inside ForgeX; the platform talks to an externally configured endpoint.
- No autonomous agent loops; one propose → validate → human-confirm cycle per wizard step.
- No training, fine-tuning or telemetry loops on user requirements.

## 2. The five roadmap guardrails, made architectural

| Guardrail (roadmap) | Architectural enforcement |
|---|---|
| **AI proposes; Resolver validates** | The AI adapter returns a *suggestion* document (`AiSuggestion`), never a plan. Turning a suggestion into a plan goes through the existing `ProjectSpec` → `Resolver` path; every suggestion field is re-validated (family exists in the catalog, capability/provider ids exist and resolve, version ranges match the catalog). A suggestion that fails validation is displayed with the resolver diagnostics attached, not silently repaired. |
| **AI cannot bypass conflicts or security policy** | The resolver call is the same call the wizard already makes — package policy, compatibility matrix, family gating, conflict resolution and deprecation warnings all apply unchanged. There is no second, AI-only code path into `ResolutionOutcome`. |
| **User confirms all material selections** | Suggestions land in the wizard as pre-filled, reviewable state (project kind, capability selections with reasons). Every material field remains user-editable before resolve; generation only starts from a user-initiated resolve. |
| **No hidden network upload of proprietary requirements** | AI calls happen only when an administrator explicitly configures an AI endpoint (settings-gated, audited) and the user clicks the assistant. The requirements text and the catalog summary sent to the model are shown in the wizard before the call; nothing is sent automatically, and requirement text is never persisted in the database or audit log (only a SHA-256 of the prompt plus model metadata is audited). |
| **Record the final deterministic plan independently of model output** | Plans stay exactly as in V1: resolver output, planHash over canonical JSON. The AI suggestion is recorded (if at all) as wizard session state with its own metadata (`model`, `promptVersion`, `endpointId`), never as plan content. |

## 3. Contract inventory — what exists and what is missing

Already in place (V3.0 made this easy):

- Catalog-derived authoritative data the AI can be grounded in: project families with build
  commands, capability definitions, provider summaries with family scoping and licenses
  (`GET /api/v1/compatibility/project-families`, catalog API, catalog filters).
- A strict, deterministic validation pipeline (`Resolver` + policy + matrix + org settings).
- A configuration-with-secrets pattern (`PrivateRegistryService`) and an audited settings flow.
- An audited, settings-gated HTTP client pattern (`RegistryClient`: bounded responses, no
  redirects, https-or-loopback).

Missing for V3.1:

- An AI endpoint configuration store (endpoint URL, API key, model name, prompt version).
- A core port (`AiAssistantPort`) with an HTTP adapter to an OpenAI-compatible chat completions
  API (the de-facto self-hosted standard: vLLM, Ollama, LM Studio, plus cloud providers).
- A suggestion document schema + validation bridge (`AiSuggestion` → `ProjectSpec`).
- Wizard UI: an assistant panel showing requirements intake, the outgoing context, the
  suggestion and per-item adopt/dismiss actions.
- An explain capability: architecture/summary text for an already-resolved plan (read-only,
  generated from plan content, never executed or persisted into the project).

## 4. Target architecture

1. **Configuration (administrator, audited).** `ai.endpoint.<id>` settings (same shape as
   private registries): display name, base URL (https, loopback http allowed), API key (stored,
   never returned), model name, prompt version. No endpoint configured → assistant endpoints
   answer `AI_NOT_CONFIGURED` (503) and the UI hides the panel. Local mode may configure
   endpoints like any other administrator setting.
2. **Core port + adapter.** `AiAssistantPort.propose(context) → AiSuggestion` implemented by an
   OpenAI-compatible HTTP adapter (pure JDK HttpClient, RegistryClient discipline: timeouts,
   bounded response size, never follow redirects, https-or-loopback, API key as bearer header).
   The prompt embeds a compact catalog summary (families, capabilities with selection rules,
   provider ids + family scoping + licenses) and the user's requirements text. The adapter parses
   the model's JSON reply against the suggestion schema; malformed replies surface as a
   `AI_SUGGESTION_MALFORMED` error, never as a best-effort guess.
3. **Suggestion document.** `{ familyId, capabilities: [{capabilityId, providerId, versionRange,
   reason}], notes }` — every field maps to existing `ProjectSpec` concepts. The bridge builds a
   `ProjectSpec` from the suggestion, runs the resolver **in dry-run** (no plan persisted) and
   returns `{suggestion, resolverOutcome}` so the UI shows both what the AI proposed and what the
   resolver says about it (valid / warnings / blocked with diagnostics).
4. **API surface.** `POST /api/v1/assistant/propose` (members; audited metadata-only:
   endpoint id, model, prompt version, prompt hash, outcome). `POST
   /api/v1/assistant/explain` (later slice) — plan-in, explanation-out, nothing written.
   Suggestion → plan remains the existing resolve endpoint with a user-submitted spec.
5. **Trust boundaries.** The AI never receives: source code, generated projects, package
   archives or credentials. Only: the requirements text the user typed, the compact catalog
   summary, and prior assistant turns within the wizard session.

## 5. Risks and mitigations

| Risk | Mitigation |
|---|---|
| Model hallucinates package ids or families | Suggestions are validated against the live catalog before display; unknown ids are surfaced as errors, not silently dropped. |
| Model output drifts from the schema | Strict JSON parsing against the suggestion schema; malformed output is a visible error with retry, not a fallback. |
| Prompt injection via requirements text | Requirements text is delimited and instruction-neutral in the prompt; the adapter only accepts the JSON document — prose payloads from the model are rejected. Resolver remains authoritative regardless. |
| Secrets leakage | API keys stored like registry credentials, never returned by the API, never logged; audit carries prompt hash only. |
| Vendor lock-in / endpoint churn | OpenAI-compatible surface + `promptVersion` metadata; endpoints are swappable settings, and the platform works fully without any endpoint. |
| Determinism confusion | The plan hash stays resolver-owned; UI labels AI suggestions explicitly as non-deterministic advice. |

## 6. Proposed sprint slices

- **Sprint 78 (this document + ADR-045):** discovery & architecture review accepted.
- **Sprint 79 — assistant backend:** endpoint settings + audited CRUD, `AiAssistantPort` +
  OpenAI-compatible adapter, suggestion schema/bridge, `POST /api/v1/assistant/propose` with
  dry-run resolver validation; adapter tests against a stub server, integration test with the
  feature disabled and configured.
- **Sprint 80 — wizard assistant UI:** requirements intake, pre-call context disclosure,
  suggestion panel with adopt/dismiss and resolver diagnostics, audit-visible metadata.
- **Sprint 81 — plan explanation:** `POST /api/v1/assistant/explain` over a resolved plan
  (read-only), generation-history link.
