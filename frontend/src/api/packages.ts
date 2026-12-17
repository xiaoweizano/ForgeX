import { apiRequest } from './http'
import type { Page, PackageReport, PackageVersion } from './catalog-types'

export type PackageType = 'provider' | 'template'

export interface PackageActionRequest {
  version: string
}

/** Imports a package ZIP. Installed versions always start DISABLED and UNTRUSTED. */
export function importPackage(type: PackageType, file: File): Promise<PackageReport> {
  const form = new FormData()
  form.append('file', file)
  return apiRequest<PackageReport>(`/api/v1/packages/${type}s/import`, {
    method: 'POST',
    body: form,
  })
}

/**
 * Imports a package from a Git repository pinned to a full commit SHA. Runs the same validation
 * pipeline as a ZIP upload; provenance records the repository URL and commit.
 */
export function importPackageFromGit(
  type: PackageType,
  repositoryUrl: string,
  commit: string,
): Promise<PackageReport> {
  return apiRequest<PackageReport>('/api/v1/packages/git-import', {
    method: 'POST',
    body: JSON.stringify({ type, repositoryUrl, commit }),
  })
}

export function validatePackage(
  type: PackageType,
  id: string,
  version: string,
): Promise<PackageReport> {
  return requestAction(type, id, 'validate', version)
}

export function enablePackage(
  type: PackageType,
  id: string,
  version: string,
): Promise<PackageReport> {
  return requestAction(type, id, 'enable', version)
}

export function disablePackage(
  type: PackageType,
  id: string,
  version: string,
): Promise<PackageReport> {
  return requestAction(type, id, 'disable', version)
}

export function rollbackPackage(
  type: PackageType,
  id: string,
  version: string,
): Promise<PackageReport> {
  return requestAction(type, id, 'rollback', version)
}

export function listPackageVersions(type: PackageType, id: string): Promise<Page<PackageVersion>> {
  return apiRequest<Page<PackageVersion>>(`/api/v1/${type}s/${encodeURIComponent(id)}/versions`)
}

export function deletePackage(type: PackageType, id: string): Promise<void> {
  return apiRequest<void>(`/api/v1/packages/${type}/${encodeURIComponent(id)}`, {
    method: 'DELETE',
  })
}

function requestAction(
  type: PackageType,
  id: string,
  action: 'validate' | 'enable' | 'disable' | 'rollback',
  version: string,
): Promise<PackageReport> {
  return apiRequest<PackageReport>(`/api/v1/packages/${type}/${encodeURIComponent(id)}/${action}`, {
    method: 'POST',
    body: JSON.stringify({ version } satisfies PackageActionRequest),
  })
}
