/**
 * Typed client for the local ForgeX agent (V1.3): the browser talks to a loopback-only process
 * with a bearer token. The agent returns bare JSON (no platform envelope), so these helpers do not
 * use `apiRequest`. All safety decisions stay server-side in the agent.
 */

export interface AgentInfo {
  agent: string
  version: string
  workspaces: string[]
}

export interface AgentWritePreviewEntry {
  path: string
  state: 'NEW' | 'UNCHANGED' | 'CONFLICT'
  existingBytes: number
}

export interface AgentWritePreview {
  directory: string
  files: AgentWritePreviewEntry[]
}

export interface AgentWriteOutcome {
  directory: string
  written: string[]
  unchanged: string[]
  skipped: string[]
  backedUp: string[]
}

async function agentRequest<T>(
  baseUrl: string,
  path: string,
  token: string,
  body?: Record<string, unknown>,
): Promise<T> {
  const response = await fetch(`${baseUrl.replace(/\/$/, '')}${path}`, {
    method: body === undefined ? 'GET' : 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${token}`,
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const payload = (await response.json().catch(() => ({}))) as {
    code?: string
    message?: string
  }
  if (!response.ok) {
    throw {
      code: payload.code ?? 'AGENT_ERROR',
      message: payload.message ?? `The agent responded with HTTP ${response.status}.`,
    }
  }
  return payload as T
}

export function fetchAgentInfo(baseUrl: string, token: string): Promise<AgentInfo> {
  return agentRequest<AgentInfo>(baseUrl, '/v1/info', token)
}

export function agentWritePreview(
  baseUrl: string,
  token: string,
  directory: string,
  zip: string,
): Promise<AgentWritePreview> {
  return agentRequest<AgentWritePreview>(baseUrl, '/v1/write/preview', token, {
    directory,
    zip,
  })
}

export function agentWrite(
  baseUrl: string,
  token: string,
  directory: string,
  zip: string,
  decisions: Record<string, string>,
): Promise<AgentWriteOutcome> {
  return agentRequest<AgentWriteOutcome>(baseUrl, '/v1/write', token, {
    directory,
    zip,
    decisions,
  })
}

export function agentOpen(
  baseUrl: string,
  token: string,
  path: string,
): Promise<{ opened: string; command: string }> {
  return agentRequest<{ opened: string; command: string }>(baseUrl, '/v1/open', token, { path })
}

/** Chunked Base64 conversion (spreading a large buffer would overflow the argument limit). */
export function toBase64(buffer: ArrayBuffer): string {
  const bytes = new Uint8Array(buffer)
  let binary = ''
  const chunk = 0x8000
  for (let index = 0; index < bytes.length; index += chunk) {
    binary += String.fromCharCode(...bytes.subarray(index, index + chunk))
  }
  return btoa(binary)
}

/** Downloads a generated artifact through the platform API and returns it Base64-encoded. */
export async function fetchArtifactBase64(downloadUrl: string): Promise<string> {
  const response = await fetch(downloadUrl)
  if (!response.ok) {
    throw {
      code: 'ARTIFACT_UNAVAILABLE',
      message: `The generated artifact could not be downloaded (HTTP ${response.status}).`,
    }
  }
  return toBase64(await response.arrayBuffer())
}