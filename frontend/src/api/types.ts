export interface ApiEnvelope<T> {
  code: string
  message: string
  data?: T
  traceId: string
}

export type RuntimeMode = 'local' | 'server'

export interface HealthCheck {
  name: string
  status: 'UP' | 'DOWN' | string
  detail?: string
}

export interface HealthResponse {
  status: 'UP' | 'DEGRADED' | string
  version: string
  runtimeMode: RuntimeMode
  startedAt: string
  uptimeSeconds: number
  checks: HealthCheck[]
}

export interface DatabaseInfo {
  dialect: string
  schemaVersion?: string
  status: 'UP' | 'DOWN' | string
}

export interface StorageSummary {
  kind: string
  writable: boolean
  freeBytes?: number
}

export interface BuildVerificationInfo {
  enabled: boolean
  isolation: string
}

export interface SystemInfo {
  platformVersion: string
  runtimeMode: RuntimeMode
  manifestSchemaVersion: string
  catalogVersion: string
  generatorVersion: string
  database: DatabaseInfo
  storage: StorageSummary
  buildVerification: BuildVerificationInfo
}

export interface StorageArea {
  name: string
  fileCount: number
  sizeBytes: number
}

export interface StorageDiagnostics {
  available: boolean
  writable: boolean
  totalBytes: number
  usableBytes: number
  areas: StorageArea[]
  messages: string[]
}

export interface PlatformSettings {
  runtimeMode: RuntimeMode
  artifactRetentionDays: number
  maxPackageArchiveBytes: number
  maxPackageEntries: number
  buildVerificationEnabled: boolean
  buildVerificationTimeoutSeconds: number
  corsAllowedOrigins: string[]
}
