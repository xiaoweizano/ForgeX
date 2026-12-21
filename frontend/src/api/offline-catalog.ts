import { apiRequest } from './http'

/** One package archive inside an offline catalog bundle (V2.1). */
export interface OfflineImportedPackage {
  type: string
  packageId: string
  version: string
  outcome: 'OK' | 'FAILED'
  idempotent: boolean
  signed: boolean
  publisherId?: string | null
}

export interface OfflineImportResult {
  total: number
  imported: number
  idempotent: number
  failed: number
  packages: OfflineImportedPackage[]
}

/** Administrator-only download URL for the enabled package catalog bundle. */
export function offlineCatalogExportUrl(): string {
  return '/api/v1/packages/offline-catalog/export'
}

/** Imports an offline catalog bundle through the regular package pipeline. */
export function importOfflineCatalog(file: File): Promise<OfflineImportResult> {
  const form = new FormData()
  form.append('file', file)
  return apiRequest<OfflineImportResult>('/api/v1/packages/offline-catalog/import', {
    method: 'POST',
    body: form,
  })
}
