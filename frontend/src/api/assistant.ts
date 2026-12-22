import { apiRequest } from './http'

/** A configured AI endpoint (V3.1, ADR-045); the API key is never returned. */
export interface AiEndpointView {
  id: string
  name: string
  baseUrl: string
  model: string
  promptVersion: string
}

export interface AiEndpointDefinition {
  name: string
  baseUrl: string
  apiKey: string
  model: string
  promptVersion: string
}

/** One AI-proposed capability implementation. */
export interface AiSuggestionPick {
  capabilityId: string
  providerId?: string | null
  versionRange?: string | null
  reason?: string | null
}

export interface AiSuggestion {
  familyId: string
  capabilities: AiSuggestionPick[]
  notes?: string | null
}

export interface AiProposalVerdict {
  status: string
  diagnosticCodes: string[]
}

export interface AiProposalMetadata {
  endpointId: string
  model: string
  promptVersion: string
  promptHash: string
}

export interface AiProposal {
  suggestion: AiSuggestion
  verdict: AiProposalVerdict
  metadata: AiProposalMetadata
}

export function listAiEndpoints(): Promise<AiEndpointView[]> {
  return apiRequest<AiEndpointView[]>('/api/v1/settings/ai-endpoints')
}

export function saveAiEndpoint(
  endpointId: string,
  definition: AiEndpointDefinition,
): Promise<AiEndpointView> {
  return apiRequest<AiEndpointView>(
    `/api/v1/settings/ai-endpoints/${encodeURIComponent(endpointId)}`,
    {
      method: 'PUT',
      body: JSON.stringify(definition),
    },
  )
}

export function deleteAiEndpoint(endpointId: string): Promise<void> {
  return apiRequest<void>(`/api/v1/settings/ai-endpoints/${encodeURIComponent(endpointId)}`, {
    method: 'DELETE',
  })
}

/** Requirements in → schema-validated suggestion + dry-run resolver verdict. */
export function proposeAiDesign(requirements: string): Promise<AiProposal> {
  return apiRequest<AiProposal>('/api/v1/assistant/propose', {
    method: 'POST',
    body: JSON.stringify({ requirements }),
  })
}

export interface AiExplanation {
  explanation: string
  metadata: { endpointId: string; model: string; promptVersion: string; planHash: string }
}

/** Resolved-spec in → plain-language explanation out (display-only, never stored). */
export function explainAiDesign(spec: Record<string, unknown>): Promise<AiExplanation> {
  return apiRequest<AiExplanation>('/api/v1/assistant/explain', {
    method: 'POST',
    body: JSON.stringify({ spec }),
  })
}
