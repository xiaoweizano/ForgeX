import { apiRequest } from './http'

/** Approved technology stack / golden path (V2.1). */
export interface StackProviderRef {
  id: string
  versionRange: string
}

export interface StackCapability {
  capability: string
  selection: 'primary' | 'supporting'
  provider: StackProviderRef
  configuration: Record<string, unknown>
}

export interface GoldenPath {
  id: string
  name: string
  description: string
  template: { id: string; versionRange: string }
  build: { system: string }
  capabilities: StackCapability[]
  parameters: Record<string, unknown>
  updatedAt: string
  updatedBy: string
}

export interface GoldenPathDefinition {
  name: string
  description: string
  template: { id: string; versionRange: string }
  build: { system: string }
  capabilities: StackCapability[]
  parameters: Record<string, unknown>
}

export function listStacks(): Promise<GoldenPath[]> {
  return apiRequest<GoldenPath[]>('/api/v1/stacks')
}

export function getStack(id: string): Promise<GoldenPath> {
  return apiRequest<GoldenPath>(`/api/v1/stacks/${encodeURIComponent(id)}`)
}

/** Creates or replaces an approved stack (administrator only; the backend validates it). */
export function saveStack(id: string, definition: GoldenPathDefinition): Promise<GoldenPath> {
  return apiRequest<GoldenPath>(`/api/v1/stacks/${encodeURIComponent(id)}`, {
    method: 'PUT',
    body: JSON.stringify(definition),
  })
}

export function deleteStack(id: string): Promise<void> {
  return apiRequest<void>(`/api/v1/stacks/${encodeURIComponent(id)}`, {
    method: 'DELETE',
  })
}
