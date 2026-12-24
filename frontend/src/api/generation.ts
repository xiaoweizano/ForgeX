import { apiRequest } from './http'
import type { Page } from '@/api/catalog-types'
import type {
  BuildVerification,
  DriftReport,
  GenerationJob,
  GenerationPreview,
  GenerationJobStatus,
  RegenerateResult,
  ResolutionResult,
  UpgradeDecision,
  UpgradeResult,
  WriteOutcome,
  WritePreview,
} from './generation-types'

const API_BASE = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/$/, '')

export interface ResolveGenerationRequest {
  spec: Record<string, unknown>
  acknowledgedWarnings?: string[]
}

export function resolveGeneration(request: ResolveGenerationRequest): Promise<ResolutionResult> {
  return apiRequest<ResolutionResult>('/api/v1/generations/resolve', {
    method: 'POST',
    body: JSON.stringify(request),
  })
}

export interface CreateGenerationRequest {
  spec: Record<string, unknown>
  acknowledgedWarnings?: string[]
  clientRequestId?: string
}

export function createGeneration(request: CreateGenerationRequest): Promise<GenerationJob> {
  return apiRequest<GenerationJob>('/api/v1/generations', {
    method: 'POST',
    body: JSON.stringify(request),
  })
}

export function getGeneration(id: string): Promise<GenerationJob> {
  return apiRequest<GenerationJob>(`/api/v1/generations/${encodeURIComponent(id)}`)
}

export interface GenerationFilters {
  page?: number
  size?: number
  status?: GenerationJobStatus | ''
  /** Free-text search over artifactId, groupId, template id and client request id. */
  q?: string
  /** Exact account filter for team history (e.g. the signed-in member). */
  actor?: string
}

export function listGenerations(filters: GenerationFilters = {}): Promise<Page<GenerationJob>> {
  const search = new URLSearchParams()
  if (filters.page) {
    search.set('page', String(filters.page))
  }
  if (filters.size) {
    search.set('size', String(filters.size))
  }
  if (filters.status) {
    search.set('status', filters.status)
  }
  if (filters.q) {
    search.set('q', filters.q)
  }
  if (filters.actor) {
    search.set('actor', filters.actor)
  }
  const query = search.toString()
  return apiRequest<Page<GenerationJob>>(`/api/v1/generations${query ? `?${query}` : ''}`)
}

export function getGenerationPreview(id: string): Promise<GenerationPreview> {
  return apiRequest<GenerationPreview>(`/api/v1/generations/${encodeURIComponent(id)}/preview`)
}

export function getGenerationReport(id: string): Promise<Record<string, unknown>> {
  return apiRequest<Record<string, unknown>>(`/api/v1/generations/${encodeURIComponent(id)}/report`)
}

export function verifyBuild(id: string): Promise<BuildVerification> {
  return apiRequest<BuildVerification>(
    `/api/v1/generations/${encodeURIComponent(id)}/verify-build`,
    {
      method: 'POST',
    },
  )
}

export function getBuildVerification(id: string): Promise<BuildVerification> {
  return apiRequest<BuildVerification>(
    `/api/v1/generations/${encodeURIComponent(id)}/build-verification`,
  )
}

export function downloadGeneration(id: string): string {
  return `${API_BASE}/api/v1/generations/${encodeURIComponent(id)}/download`
}

/**
 * Regenerates a job's project from its persisted spec: the default call is a preview that never
 * mutates anything; confirmed=true executes and creates a new job (V1.2).
 */
export function regenerateGeneration(
  id: string,
  confirmed: boolean,
  clientRequestId?: string,
): Promise<RegenerateResult> {
  return apiRequest<RegenerateResult>(`/api/v1/generations/${encodeURIComponent(id)}/regenerate`, {
    method: 'POST',
    body: JSON.stringify({ confirmed, clientRequestId }),
  })
}

/** Preflight a local-directory write (local runtime mode): reports conflicts, writes nothing. */
export function previewDirectoryWrite(id: string, directory: string): Promise<WritePreview> {
  return apiRequest<WritePreview>(`/api/v1/generations/${encodeURIComponent(id)}/write/preview`, {
    method: 'POST',
    body: JSON.stringify({ directory }),
  })
}

/**
 * Executes the local-directory write. Every CONFLICT file needs an `overwrite` or `skip` decision;
 * overwrites are backed up first (V1.3).
 */
export function writeGenerationToDirectory(
  id: string,
  directory: string,
  decisions: Record<string, string>,
): Promise<WriteOutcome> {
  return apiRequest<WriteOutcome>(`/api/v1/generations/${encodeURIComponent(id)}/write`, {
    method: 'POST',
    body: JSON.stringify({ directory, decisions }),
  })
}

export interface UpgradeGenerationRequest {
  directory: string
  confirmed?: boolean
  decisions?: Record<string, UpgradeDecision>
  clientRequestId?: string
}

/**
 * Upgrade assistant (V3.2): preview by default, classifying every changed file against the old
 * generation report checksums; confirmed=true creates a new immutable job and writes with
 * explicit per-file decisions.
 */
export function upgradeGeneration(
  id: string,
  request: UpgradeGenerationRequest,
): Promise<UpgradeResult> {
  return apiRequest<UpgradeResult>(`/api/v1/generations/${encodeURIComponent(id)}/upgrade`, {
    method: 'POST',
    body: JSON.stringify(request),
  })
}

/** Read-only drift analysis (V3.2): directory checksums against the generation report. */
export function analyzeDrift(id: string, directory: string): Promise<DriftReport> {
  return apiRequest<DriftReport>(`/api/v1/generations/${encodeURIComponent(id)}/drift`, {
    method: 'POST',
    body: JSON.stringify({ directory }),
  })
}
