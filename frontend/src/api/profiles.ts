import { apiRequest } from './http'
import type { Page } from './catalog-types'

export interface ProfileSummary {
  id: string
  name: string
  templateId: string | null
  artifactId: string | null
  createdAt: string
  updatedAt: string
}

export interface ProjectProfile {
  id: string
  name: string
  spec: Record<string, unknown>
  createdAt: string
  updatedAt: string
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
