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

/** One evaluated package version or catalog dependency in the policy compliance report. */
export interface PolicyReportItem {
  kind: 'provider' | 'template' | 'dependency'
  id: string
  version: string
  license: string | null
  approved: boolean
  code: string | null
  reason: string | null
}

export interface PolicyReportSummary {
  total: number
  approved: number
  blocked: number
}

export interface PolicyReport {
  policyEnabled: boolean
  catalogVersion: string
  generatedAt: string
  providers: PolicyReportSummary
  templates: PolicyReportSummary
  dependencies: PolicyReportSummary
  items: PolicyReportItem[]
  violations: PolicyReportItem[]
}

export function getPolicyReport(): Promise<PolicyReport> {
  return apiRequest<PolicyReport>('/api/v1/settings/package-policy/report')
}

/** Organization-level compatibility matrix (V2.1). */
export interface CompatibilityMatrixArtifact {
  key: string
  version: string
  license?: string | null
  orgRange?: string | null
  compliant: boolean
}

export interface CompatibilityMatrix {
  catalogVersion: string
  allowedJava: string[]
  allowedBuildSystems: string[]
  dependencyRanges: Record<string, string>
  /** Project families the resolver may not generate (V3.0, ADR-044). */
  blockedFamilies: string[]
  artifacts: CompatibilityMatrixArtifact[]
}

export interface CompatibilityMatrixUpdate {
  allowedJava: string[]
  allowedBuildSystems: string[]
  dependencyRanges: Record<string, string>
  blockedFamilies: string[]
}

export function getCompatibilityMatrix(): Promise<CompatibilityMatrix> {
  return apiRequest<CompatibilityMatrix>('/api/v1/settings/compatibility-matrix')
}

export function updateCompatibilityMatrix(
  update: CompatibilityMatrixUpdate,
): Promise<CompatibilityMatrix> {
  return apiRequest<CompatibilityMatrix>('/api/v1/settings/compatibility-matrix', {
    method: 'PUT',
    body: JSON.stringify(update),
  })
}

/** Organization dependency mirrors (V2.1): private Maven/Gradle repositories. */
export interface DependencyMirror {
  id: string
  url: string
}

export function getDependencyMirrors(): Promise<DependencyMirror[]> {
  return apiRequest<DependencyMirror[]>('/api/v1/settings/dependency-mirrors')
}

export function updateDependencyMirrors(mirrors: DependencyMirror[]): Promise<DependencyMirror[]> {
  return apiRequest<DependencyMirror[]>('/api/v1/settings/dependency-mirrors', {
    method: 'PUT',
    body: JSON.stringify({ mirrors }),
  })
}

/** Custom organization template files (V2.1) added to every generated project. */
export interface OrganizationTemplateFile {
  path: string
  content: string
}

export function getOrganizationTemplate(): Promise<OrganizationTemplateFile[]> {
  return apiRequest<{ files: OrganizationTemplateFile[] }>(
    '/api/v1/settings/organization-template',
  ).then((template) => template.files)
}

export function updateOrganizationTemplate(
  files: OrganizationTemplateFile[],
): Promise<OrganizationTemplateFile[]> {
  return apiRequest<{ files: OrganizationTemplateFile[] }>(
    '/api/v1/settings/organization-template',
    {
      method: 'PUT',
      body: JSON.stringify({ files }),
    },
  ).then((template) => template.files)
}
