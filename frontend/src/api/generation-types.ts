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
  /** Account that requested the job (team history); `local-operator` in local mode. */
  requestedBy: string | null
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

export interface PlanTemplateChange {
  kind: 'unchanged' | 'changed'
  leftId: string | null
  rightId: string | null
  leftVersion: string | null
  rightVersion: string | null
}

export interface PlanCapabilityChange {
  kind: 'added' | 'removed' | 'changed'
  capability: string
  selection: string
  leftProvider: string | null
  rightProvider: string | null
}

export interface PlanDependencyChange {
  kind: 'added' | 'removed' | 'changed'
  groupId: string
  artifactId: string
  leftVersion: string | null
  rightVersion: string | null
}

export interface PlanFileChange {
  kind: 'added' | 'removed' | 'changed'
  path: string
  leftStrategy: string | null
  rightStrategy: string | null
}

/** Structural comparison of two immutable generation plans (Sprint 26). */
export interface PlanDiff {
  identical: boolean
  template: PlanTemplateChange
  capabilities: PlanCapabilityChange[]
  dependencies: PlanDependencyChange[]
  files: PlanFileChange[]
}

/** V3.3 declarative template migration recipe (advisory hints surfaced by previews; never executed). */
export interface TemplateMigration {
  fromRange: string
  toRange: string
  notes: string
  renamedFiles: Array<{ from: string; to: string }>
  removedFiles: string[]
  newParameters: Array<{ name: string; description: string }>
}

export interface RegenerateResult {
  mode: 'preview' | 'executed'
  status: 'valid' | 'warning' | 'blocked'
  diff: PlanDiff | null
  migrations: TemplateMigration[]
  job: GenerationJob | null
  diagnostics: GenerationDiagnostic[]
}

/** V1.3 local-directory write preflight: NEW / UNCHANGED / CONFLICT per file. */
export interface WritePreviewEntry {
  path: string
  state: 'NEW' | 'UNCHANGED' | 'CONFLICT'
  existingBytes: number
}

export interface WritePreview {
  directory: string
  files: WritePreviewEntry[]
}

/** V1.3 local-directory write result; overwrites are backed up under .forgex-backup/. */
export interface WriteOutcome {
  directory: string
  written: string[]
  unchanged: string[]
  skipped: string[]
  backedUp: string[]
}

/** V3.2 upgrade assistant: per-file classification against the old report and the directory. */
export type UpgradeState =
  'NEW' | 'UNCHANGED_SINCE_GENERATION' | 'USER_MODIFIED' | 'UP_TO_DATE' | 'REMOVED_FROM_PLAN'

export type UpgradeDecision = 'replace' | 'keep' | 'merge-later'

export interface UpgradeEntry {
  path: string
  state: UpgradeState
  oldSha256: string | null
  newSha256: string | null
  localSha256: string | null
  requiresDecision: boolean
  decision: UpgradeDecision | null
}

export interface UpgradeSummary {
  newFiles: number
  unchangedSinceGeneration: number
  userModified: number
  upToDate: number
  removedFromPlan: number
}

export interface UpgradeDiff {
  entries: UpgradeEntry[]
  summary: UpgradeSummary
}

export interface UpgradeResult {
  mode: 'preview' | 'executed'
  status: string
  oldJobId: string
  directory: string
  diff: UpgradeDiff
  planDiff: PlanDiff | null
  migrations: TemplateMigration[]
  job: GenerationJob | null
  write: WriteOutcome | null
  diagnostics: GenerationDiagnostic[]
}

/** V3.2 read-only drift analysis: directory checksums vs the generation report. */
export type DriftState = 'MODIFIED' | 'DELETED' | 'ADDED'

export interface DriftEntry {
  path: string
  state: DriftState
  expectedSha256: string | null
  localSha256: string | null
}

export interface DriftSummary {
  unchanged: number
  modified: number
  deleted: number
  added: number
}

export interface DriftReport {
  jobId: string
  planHash: string | null
  directory: string
  inSync: boolean
  summary: DriftSummary
  files: DriftEntry[]
}
