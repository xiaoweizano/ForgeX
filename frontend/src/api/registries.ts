import { apiRequest } from './http'
import type { PackageType } from './packages'

/** A configured private package registry (V2.2, ADR-043); the password is never returned. */
export interface PrivateRegistryView {
  id: string
  name: string
  baseUrl: string
  username: string
}

/** One package a registry offers (an enabled shared version on the remote server). */
export interface RegistryPackage {
  type: PackageType
  packageId: string
  version: string
  name: string
  license?: string | null
  archiveSha256?: string | null
  archiveSizeBytes: number
}

export interface RegistryDefinition {
  name: string
  baseUrl: string
  username: string
  password: string
}

export function listRegistries(): Promise<PrivateRegistryView[]> {
  return apiRequest<PrivateRegistryView[]>('/api/v1/settings/registries')
}

export function saveRegistry(registryId: string, definition: RegistryDefinition): Promise<PrivateRegistryView> {
  return apiRequest<PrivateRegistryView>(
    `/api/v1/settings/registries/${encodeURIComponent(registryId)}`,
    {
      method: 'PUT',
      body: JSON.stringify(definition),
    },
  )
}

export function deleteRegistry(registryId: string): Promise<void> {
  return apiRequest<void>(`/api/v1/settings/registries/${encodeURIComponent(registryId)}`, {
    method: 'DELETE',
  })
}

export function listRegistryPackages(registryId: string): Promise<RegistryPackage[]> {
  return apiRequest<RegistryPackage[]>(`/api/v1/registries/${encodeURIComponent(registryId)}/packages`)
}

/** Pulls one package version; the optional checksum pins exactly what is downloaded. */
export function importFromRegistry(
  registryId: string,
  body: { type: PackageType; packageId: string; version: string; archiveSha256?: string },
): Promise<unknown> {
  return apiRequest<unknown>(`/api/v1/registries/${encodeURIComponent(registryId)}/import`, {
    method: 'POST',
    body: JSON.stringify(body),
  })
}
