import { apiRequest } from './http'
import type { Page } from './catalog-types'

export interface ProfileSummary {
  id: string
  name: string
  templateId: string | null
  artifactId: string | null
  createdAt: string
  updatedAt: string
  /** V2.0: a shared profile is visible and cloneable by every user. */
  shared?: boolean
}

export interface ProjectProfile {
  id: string
  name: string
  spec: Record<string, unknown>
  createdAt: string
  updatedAt: string
  shared?: boolean
}

export interface SaveProfileRequest {
  name: string
  spec: Record<string, unknown>
}

export function listProfiles(): Promise<Page<ProfileSummary>> {
  return apiRequest<Page<ProfileSummary>>('/api/v1/projects?size=200')
}

export function createProfile(request: SaveProfileRequest): Promise<ProjectProfile> {
  return apiRequest('/api/v1/projects', {
    method: 'POST',
    body: JSON.stringify(request),
  })
}

export function getProfile(id: string): Promise<ProjectProfile> {
  return apiRequest(`/api/v1/projects/${encodeURIComponent(id)}`)
}

export function updateProfile(id: string, request: SaveProfileRequest): Promise<ProjectProfile> {
  return apiRequest(`/api/v1/projects/${encodeURIComponent(id)}`, {
    method: 'PUT',
    body: JSON.stringify(request),
  })
}

export function deleteProfile(id: string): Promise<void> {
  return apiRequest(`/api/v1/projects/${encodeURIComponent(id)}`, { method: 'DELETE' })
}

/** Marks a profile as shared with the team, or private again (owner or administrator). */
export function shareProfile(id: string, shared: boolean): Promise<ProjectProfile> {
  return apiRequest(`/api/v1/projects/${encodeURIComponent(id)}/share`, {
    method: 'POST',
    body: JSON.stringify({ shared }),
  })
}

/** Clones a visible (own or shared) profile into a new draft owned by the caller. */
export function cloneProfile(id: string, name?: string): Promise<ProjectProfile> {
  return apiRequest(`/api/v1/projects/${encodeURIComponent(id)}/clone`, {
    method: 'POST',
    body: JSON.stringify(name ? { name } : {}),
  })
}

/** Browser download URL for a profile export document (Content-Disposition sets the filename). */
export function profileExportUrl(id: string): string {
  return `/api/v1/projects/${encodeURIComponent(id)}/export`
}

/**
 * Imports a profile from an exported `forgex.profile` JSON document. The name inside the
 * document is used unless overridden; conflicting names are rejected with CONFLICT.
 */
export function importProfile(file: File, name?: string): Promise<ProjectProfile> {
  const form = new FormData()
  form.append('file', file)
  if (name) {
    form.append('name', name)
  }
  return apiRequest('/api/v1/projects/import', { method: 'POST', body: form })
}
