import { apiRequest } from './http'
import type {
  Page,
  PackageReport,
  PackageVersion,
  PackageVisibility,
  TrustLevel,
  ValidationStatus,
  LifecycleStatus,
} from './catalog-types'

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

/** A private package version owned by the signed-in member (V2.0 private catalog). */
export interface PackageSubmission {
  packageType: PackageType
  instanceId: string
  id: string
  version: string
  name: string
  validationStatus: ValidationStatus
  lifecycleStatus: LifecycleStatus
  trustLevel: TrustLevel
  visibility: PackageVisibility
  installedBy: string | null
  reviewState: 'PENDING_REVIEW' | 'DISABLED'
  createdAt: string
}

/** Members see their own private submissions; administrators see every private version. */
export function listSubmissions(): Promise<PackageSubmission[]> {
  return apiRequest<PackageSubmission[]>('/api/v1/packages/submissions')
}

/** Withdraws the caller's own private, not yet approved submission (logical tombstone). */
export function withdrawSubmission(type: PackageType, id: string, version: string): Promise<void> {
  return apiRequest<void>('/api/v1/packages/submissions/withdraw', {
    method: 'POST',
    body: JSON.stringify({ type, id, version }),
  })
}

/** One package version waiting for an administrator decision (Sprint 48 review workflow). */
export interface PendingReview {
  type: PackageType
  instanceId: string
  packageId: string
  version: string
  name: string
  trustLevel: TrustLevel
  visibility: PackageVisibility
  installedBy: string | null
  createdAt: string
}

export function listPendingReviews(): Promise<PendingReview[]> {
  return apiRequest<PendingReview[]>('/api/v1/packages/review/pending')
}

export function approveReview(type: PackageType, id: string, version: string): Promise<unknown> {
  return apiRequest('/api/v1/packages/review/approve', {
    method: 'POST',
    body: JSON.stringify({ type, id, version }),
  })
}

export function rejectReview(type: PackageType, id: string, version: string): Promise<void> {
  return apiRequest<void>('/api/v1/packages/review/reject', {
    method: 'POST',
    body: JSON.stringify({ type, id, version }),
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

/** Curated (featured) packages (V2.2): administrator-marked package ids promoted in the catalog. */
export interface CuratedPackages {
  providers: string[]
  templates: string[]
}

export function getCuratedPackages(): Promise<CuratedPackages> {
  return apiRequest<CuratedPackages>('/api/v1/settings/curated-packages')
}

export function updateCuratedPackages(curated: CuratedPackages): Promise<CuratedPackages> {
  return apiRequest<CuratedPackages>('/api/v1/settings/curated-packages', {
    method: 'PUT',
    body: JSON.stringify(curated),
  })
}
