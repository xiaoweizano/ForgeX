import { apiRequest } from './http'
import type {
  CapabilitySummary,
  PackageSchema,
  Page,
  PackageVersion,
  ProviderSummary,
  TemplateSummary,
} from './catalog-types'

export interface TemplateFilters {
  page?: number
  size?: number
  projectKind?: string
  buildSystem?: string
  q?: string
  /** Discovery filters (V2.2): manifest publisher id and license identifier. */
  publisher?: string
  license?: string
  /** Discovery tag filter (V2.2): exact manifest tag, matched case-insensitively. */
  tag?: string
  /** Curated filter (V2.2): true = featured only, false = non-featured only. */
  curated?: boolean
}

export interface ProviderFilters {
  page?: number
  size?: number
  category?: string
  capability?: string
  q?: string
  /** Discovery filters (V2.2): manifest publisher id and license identifier. */
  publisher?: string
  license?: string
  /** Discovery tag filter (V2.2): exact manifest tag, matched case-insensitively. */
  tag?: string
  /** Curated filter (V2.2): true = featured only, false = non-featured only. */
  curated?: boolean
}

export interface CapabilityFilters {
  page?: number
  size?: number
  domain?: string
  status?: string
}

export function listCapabilities(
  filters: CapabilityFilters = {},
): Promise<Page<CapabilitySummary>> {
  return apiRequest<Page<CapabilitySummary>>(withQuery('/api/v1/capabilities', { ...filters }))
}

export function listTemplates(filters: TemplateFilters = {}): Promise<Page<TemplateSummary>> {
  return apiRequest<Page<TemplateSummary>>(filterQuery('/api/v1/templates', filters))
}

export function listProviders(filters: ProviderFilters = {}): Promise<Page<ProviderSummary>> {
  return apiRequest<Page<ProviderSummary>>(filterQuery('/api/v1/providers', filters))
}

export function listTemplateVersions(templateId: string): Promise<Page<PackageVersion>> {
  return apiRequest<Page<PackageVersion>>(
    `/api/v1/templates/${encodeURIComponent(templateId)}/versions`,
  )
}

export function listProviderVersions(providerId: string): Promise<Page<PackageVersion>> {
  return apiRequest<Page<PackageVersion>>(
    `/api/v1/providers/${encodeURIComponent(providerId)}/versions`,
  )
}

export function getProviderConfigurationSchema(providerId: string): Promise<PackageSchema> {
  return apiRequest<PackageSchema>(
    `/api/v1/providers/${encodeURIComponent(providerId)}/configuration-schema`,
  )
}

export function getTemplateParametersSchema(templateId: string): Promise<PackageSchema> {
  return apiRequest<PackageSchema>(
    `/api/v1/templates/${encodeURIComponent(templateId)}/parameters-schema`,
  )
}

export interface ToolchainPin {
  supported?: string[]
  tested?: string[]
}

export interface CompatibilityCatalog {
  catalogVersion: string
  updatedAt: string
  platform: {
    forgeXVersion?: string
    java?: { required?: string; tested?: string[] }
    build?: { maven?: ToolchainPin; gradle?: ToolchainPin }
    node?: ToolchainPin
    python?: ToolchainPin
    go?: ToolchainPin
    kotlin?: ToolchainPin
    dotnet?: ToolchainPin
    /** Server-derived lookup keyed by build system (V3.5, ADR-049). */
    buildSystemPins?: Record<string, ToolchainPin>
  }
  artifacts: Array<{
    key: string
    groupId: string
    artifactId: string
    version: string
    kind: string
    license: string
  }>
}

export function getCompatibility(): Promise<CompatibilityCatalog> {
  return apiRequest<CompatibilityCatalog>('/api/v1/compatibility')
}

/** One project family of the active compatibility catalog (V3.0, ADR-044). */
export interface ProjectFamilySummary {
  id: string
  buildSystem: string
  status: string
  templateId: string
  templateVersion: string
  /** Catalog-driven build verification command (e.g. ["mvn", "-B", "verify"]). */
  buildCommand: string[]
}

export function listProjectFamilies(): Promise<ProjectFamilySummary[]> {
  return apiRequest<ProjectFamilySummary[]>('/api/v1/compatibility/project-families')
}

export function withQuery(
  path: string,
  params: Record<string, string | number | boolean | undefined>,
): string {
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value === undefined || value === '') {
      continue
    }
    search.set(key, String(value))
  }
  const query = search.toString()
  return query ? `${path}?${query}` : path
}

function filterQuery(path: string, filters: TemplateFilters | ProviderFilters): string {
  return withQuery(path, { ...filters })
}
