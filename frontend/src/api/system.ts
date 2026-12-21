import { apiRequest } from './http'
import type { HealthResponse, PlatformSettings, StorageDiagnostics, SystemInfo } from './types'

export function getHealth(): Promise<HealthResponse> {
  return apiRequest<HealthResponse>('/api/v1/system/health')
}

export function getSystemInfo(): Promise<SystemInfo> {
  return apiRequest<SystemInfo>('/api/v1/system/info')
}

export function getStorage(): Promise<StorageDiagnostics> {
  return apiRequest<StorageDiagnostics>('/api/v1/system/storage')
}

export function getSettings(): Promise<PlatformSettings> {
  return apiRequest<PlatformSettings>('/api/v1/settings')
}

/** Organization package policy (V2.0/V2.1): allowlisted packages, dependencies and licenses. */
export interface PackagePolicy {
  enabled: boolean
  providers: Record<string, string>
  templates: Record<string, string>
  dependencies: Record<string, string>
  allowedLicenses: string[]
}

export interface PackagePolicyUpdate {
  providers: Record<string, string>
  templates: Record<string, string>
  dependencies: Record<string, string>
  allowedLicenses: string[]
}

export function getPackagePolicy(): Promise<PackagePolicy> {
  return apiRequest<PackagePolicy>('/api/v1/settings/package-policy')
}

export function updatePackagePolicy(policy: PackagePolicyUpdate): Promise<PackagePolicy> {
  return apiRequest<PackagePolicy>('/api/v1/settings/package-policy', {
    method: 'PUT',
    body: JSON.stringify(policy),
  })
}
