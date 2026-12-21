import { apiRequest } from './http'
import type { Page } from './catalog-types'

/** Audit log read API (V2.0): administrator-only. */

export interface AuditEvent {
  id: string
  eventType: string
  actor: string | null
  subjectType: string | null
  subjectId: string | null
  details: string
  traceId: string | null
  occurredAt: string
}

export interface AuditFilters {
  page?: number
  size?: number
  q?: string
  eventType?: string
  actor?: string
}

export function listAuditEvents(filters: AuditFilters = {}): Promise<Page<AuditEvent>> {
  const search = new URLSearchParams()
  if (filters.page) search.set('page', String(filters.page))
  if (filters.size) search.set('size', String(filters.size))
  if (filters.q) search.set('q', filters.q)
  if (filters.eventType) search.set('eventType', filters.eventType)
  if (filters.actor) search.set('actor', filters.actor)
  const query = search.toString()
  return apiRequest<Page<AuditEvent>>(`/api/v1/audit${query ? `?${query}` : ''}`)
}

/** Download URL for the filtered audit export (CSV or JSON) — a plain browser download. */
export function auditExportUrl(format: 'csv' | 'json', filters: AuditFilters = {}): string {
  const search = new URLSearchParams()
  search.set('format', format)
  if (filters.q) search.set('q', filters.q)
  if (filters.eventType) search.set('eventType', filters.eventType)
  if (filters.actor) search.set('actor', filters.actor)
  return `/api/v1/audit/export?${search.toString()}`
}

/** Audit retention policy (V2.1): retentionDays null means events are kept forever. */
export interface AuditRetentionPolicy {
  retentionDays?: number | null
}

export interface AuditPurgeResult {
  configured: boolean
  retentionDays?: number | null
  cutoff?: string | null
  deleted: number
}

export function getAuditRetention(): Promise<AuditRetentionPolicy> {
  return apiRequest<AuditRetentionPolicy>('/api/v1/settings/audit-retention')
}

export function updateAuditRetention(retentionDays: number | null): Promise<AuditRetentionPolicy> {
  return apiRequest<AuditRetentionPolicy>('/api/v1/settings/audit-retention', {
    method: 'PUT',
    body: JSON.stringify({ retentionDays }),
  })
}

export function runAuditRetentionPurge(): Promise<AuditPurgeResult> {
  return apiRequest<AuditPurgeResult>('/api/v1/settings/audit-retention/run', {
    method: 'POST',
  })
}
