export type GenerationJobStatus =
  | 'CREATED'
  | 'RESOLVING'
  | 'PLANNED'
  | 'RENDERING'
  | 'PACKAGING'
  | 'COMPLETED'
  | 'BLOCKED'
  | 'FAILED'
  | 'CANCELLED'

export interface GenerationTemplateRef {
  id: string
  version: string | null
}

export interface GenerationProjectRef {
  groupId: string
  artifactId: string
  name: string | null
}

export interface GenerationArtifact {
  fileName: string
  sha256: string
  sizeBytes: number
  createdAt: string
  expiresAt: string
}

export interface GenerationDiagnostic {
  code: string
  severity: string
  message: string
  impact?: string
  remediation?: string
}

export interface RelatedSelection {
  capability: string | null
  providerId: string | null
  templateId: string | null
}

export interface ResolutionDiagnostic extends GenerationDiagnostic {
  relatedSelections?: RelatedSelection[]
}

export interface ResolutionCapability {
  capability: string
  selection: string
  providedBy: string
}

export interface ResolutionDependency {
  groupId: string
  artifactId: string
  version: string
  scope: string
  catalogKey: string | null
}

export interface ResolutionTemplate {
  id: string
  version: string | null
  packageSha256: string | null
  trustLevel: string | null
}

export interface ResolutionResult {
  status: 'valid' | 'warning' | 'blocked'
  template: ResolutionTemplate | null
  projectKind: string | null
  buildSystem: string | null
  capabilities: ResolutionCapability[]
  dependencies: ResolutionDependency[]
  fileCount: number
  diagnostics: ResolutionDiagnostic[]
  acknowledgedWarnings: string[]
  planHash: string | null
}

export interface GenerationJob {
  id: string
  status: GenerationJobStatus
  template: GenerationTemplateRef | null
  project: GenerationProjectRef | null
  planHash: string | null
  errorCode: string | null
  errorMessage: string | null
  diagnostics: GenerationDiagnostic[]
  artifact: GenerationArtifact | null
  previewAvailable: boolean
  reportAvailable: boolean
  createdAt: string
  updatedAt: string
}

export interface GenerationPreview {
  planHash: string
  tree: Array<{ path: string; sizeBytes: number; content?: string; truncated?: boolean }>
  files: Array<{ path: string }>
  dependencies: Array<Record<string, unknown>>
  capabilities: Array<Record<string, unknown>>
  diagnostics: GenerationDiagnostic[]
  configurationChecklist: Array<{ key: string; description: string; sensitive?: boolean }>
  environmentRequirements: Array<{
    name: string
    description: string
    required?: boolean
    sensitive?: boolean
  }>
  buildCommand: string[]
}

export interface BuildVerification {
  id: string
  status: 'REQUESTED' | 'RUNNING' | 'PASSED' | 'FAILED' | 'TIMED_OUT' | 'CANCELLED' | 'REJECTED'
  commandProfile: string
  exitCode: number | null
  durationMs: number | null
  startedAt: string | null
  finishedAt: string | null
  logExcerpt: string
}
