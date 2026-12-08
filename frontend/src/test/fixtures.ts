import type { HealthResponse, PlatformSettings, StorageDiagnostics, SystemInfo } from '@/api/types'

export const healthFixture: HealthResponse = {
  status: 'UP',
  version: '0.1.0-SNAPSHOT',
  runtimeMode: 'local',
  startedAt: '2026-12-05T07:00:00Z',
  uptimeSeconds: 3661,
  checks: [
    { name: 'database', status: 'UP', detail: 'schema 001' },
    { name: 'storage', status: 'UP', detail: 'writable' },
  ],
}

export const infoFixture: SystemInfo = {
  platformVersion: '0.1.0-SNAPSHOT',
  runtimeMode: 'local',
  manifestSchemaVersion: '1',
  catalogVersion: '2026.12.1',
  generatorVersion: '0.1.0-SNAPSHOT',
  database: { dialect: 'sqlite', schemaVersion: '001', status: 'UP' },
  storage: { kind: 'filesystem', writable: true, freeBytes: 40_960 },
  buildVerification: { enabled: false, isolation: 'disabled' },
}

export const storageFixture: StorageDiagnostics = {
  available: true,
  writable: true,
  totalBytes: 100_000,
  usableBytes: 40_960,
  areas: [
    { name: 'packages', fileCount: 4, sizeBytes: 2_048 },
    { name: 'workspaces', fileCount: 0, sizeBytes: 0 },
    { name: 'artifacts', fileCount: 2, sizeBytes: 8_192 },
    { name: 'backups', fileCount: 0, sizeBytes: 0 },
    { name: 'logs', fileCount: 2, sizeBytes: 512 },
  ],
  messages: [],
}

export const settingsFixture: PlatformSettings = {
  runtimeMode: 'local',
  artifactRetentionDays: 30,
  maxPackageArchiveBytes: 20_971_520,
  maxPackageEntries: 5_000,
  buildVerificationEnabled: false,
  buildVerificationTimeoutSeconds: 600,
  corsAllowedOrigins: [],
}
