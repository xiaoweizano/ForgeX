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
