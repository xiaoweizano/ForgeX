export interface PageMeta {
  number: number
  size: number
  totalItems: number
  totalPages: number
}

export interface Page<T> {
  items: T[]
  page: PageMeta
}

export type LifecycleStatus = 'DISABLED' | 'ENABLED'
export type TrustLevel = 'OFFICIAL' | 'USER_APPROVED' | 'UNTRUSTED'
export type ValidationStatus = 'PENDING' | 'VALID' | 'INVALID'

/** Discovery metadata from the manifest (V2.2): license, publisher, deprecation, tags. */
export interface PackageMetadata {
  license?: string | null
  publisherId?: string | null
  deprecationStatus?: 'deprecated' | 'retired' | null
  deprecationMessage?: string | null
  replacementId?: string | null
  /** Discovery tags declared by the manifest (lowercase kebab tokens). */
  tags?: string[] | null
}

export interface TemplateSummary {
  id: string
  name: string
  version: string
  description: string
  projectKind: string
  buildSystems: string[]
  providesCapabilities: string[]
  lifecycleStatus: LifecycleStatus
  trustLevel: TrustLevel
  /** Non-tombstoned installed versions of this package id. */
  installedVersions: number
  /** A newer valid, not-yet-enabled version is installed. */
  updateAvailable: boolean
  /** Curated (featured) by an administrator (V2.2). */
  curated?: boolean
  /** Community rating aggregate (V2.2): count 0 / null average when unreviewed. */
  reviewCount?: number | null
  averageRating?: number | null
  metadata?: PackageMetadata | null
}

export interface ProviderSummary {
  id: string
  name: string
  version: string
  description: string
  category: string
  capabilities: string[]
  lifecycleStatus: LifecycleStatus
  trustLevel: TrustLevel
  /** Non-tombstoned installed versions of this package id. */
  installedVersions: number
  /** A newer valid, not-yet-enabled version is installed. */
  updateAvailable: boolean
  /** Curated (featured) by an administrator (V2.2). */
  curated?: boolean
  /** Community rating aggregate (V2.2): count 0 / null average when unreviewed. */
  reviewCount?: number | null
  averageRating?: number | null
  metadata?: PackageMetadata | null
}

export type PackageVisibility = 'SHARED' | 'PRIVATE'

/** Declarative, advisory template migration recipe declared on a template manifest (V3.5). */
export interface TemplateMigrationRecipe {
  from: string
  to: string
  notes?: string
  renamedFiles?: Array<{ from: string; to: string }>
  removedFiles?: string[]
  newParameters?: Array<{ name: string; description?: string }>
}

export interface PackageVersion {
  instanceId: string
  version: string
  validationStatus: 'PENDING' | 'VALID' | 'INVALID'
  lifecycleStatus: LifecycleStatus
  trustLevel: TrustLevel
  /** Shared organization catalog vs. private submission (V2.0). */
  visibility?: PackageVisibility
  installedBy?: string | null
  compatibility?: Record<string, unknown>
  /** Manifest migration recipes; advisory data only (empty for provider versions). */
  migrations?: TemplateMigrationRecipe[]
  metadata?: PackageMetadata | null
  createdAt?: string
}

export interface PackageDiagnostic {
  code: string
  severity: 'blocked' | 'warning' | 'info'
  field?: string
  message: string
  remediation?: string
}

export interface CapabilitySelectionRules {
  singlePrimary: boolean
  allowSupporting: boolean
}

export interface CapabilitySummary {
  id: string
  name: string
  description: string
  domain: string
  status: 'active' | 'planned' | 'deprecated'
  satisfaction: 'provider-or-template' | 'provider-only' | 'template-only'
  selection: CapabilitySelectionRules
  standardFeatures: string[]
  baselineFeatures: string[]
  release: string
}

export interface PackageSignature {
  publisherId?: string | null
  keyId?: string | null
  status: 'NONE' | 'VERIFIED'
  keySource?: string | null
}

export interface PackageReport {
  instanceId: string
  packageType: 'provider' | 'template'
  id: string
  version: string
  name: string
  schemaVersion: string
  validationStatus: 'PENDING' | 'VALID' | 'INVALID'
  lifecycleStatus: LifecycleStatus
  trustLevel: TrustLevel
  visibility?: PackageVisibility
  signature?: PackageSignature
  archiveSha256: string
  fileCount: number
  entryCount: number
  diagnostics: PackageDiagnostic[]
  importedAt: string
  idempotent?: boolean
}

export interface PackageSchema {
  packageId: string
  version: string
  manifestField: string
  schema: JsonSchemaLike
}

export interface JsonSchemaLike {
  type?: string
  description?: string
  properties?: Record<string, JsonSchemaProperty>
  required?: string[]
  [key: string]: unknown
}

export interface JsonSchemaProperty {
  type?: string
  description?: string
  default?: string | number | boolean
  pattern?: string
  minimum?: number
  maximum?: number
  enum?: Array<string | number | boolean>
}
