import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { ApiError } from '@/api/http'
import { getHealth, getSettings, getStorage, getSystemInfo } from '@/api/system'
import type { HealthResponse, PlatformSettings, StorageDiagnostics, SystemInfo } from '@/api/types'

export interface UiError {
  code: string
  message: string
  traceId?: string
}

function toUiError(error: unknown): UiError {
  if (error instanceof ApiError) {
    return { code: error.code, message: error.message, traceId: error.traceId }
  }
  return {
    code: 'UNKNOWN_ERROR',
    message: 'An unexpected error occurred while loading platform diagnostics.',
  }
}

export const useSystemStore = defineStore('system', () => {
  const health = ref<HealthResponse | null>(null)
  const info = ref<SystemInfo | null>(null)
  const storage = ref<StorageDiagnostics | null>(null)
  const settings = ref<PlatformSettings | null>(null)

  const loading = ref(false)
  const initialized = ref(false)
  const error = ref<UiError | null>(null)
  const warning = ref<string | null>(null)
  const lastUpdated = ref<string | null>(null)

  let inFlight: Promise<void> | null = null

  const runtimeMode = computed(() => info.value?.runtimeMode ?? health.value?.runtimeMode ?? null)
  const healthy = computed(() => health.value?.status === 'UP')

  async function load(): Promise<void> {
    if (inFlight) {
      return inFlight
    }
    loading.value = true
    error.value = null
    warning.value = null

    inFlight = (async () => {
      const results = await Promise.allSettled([
        getHealth(),
        getSystemInfo(),
        getStorage(),
        getSettings(),
      ])

      const failures: unknown[] = []
      const [healthResult, infoResult, storageResult, settingsResult] = results

      if (healthResult.status === 'fulfilled') {
        health.value = healthResult.value
      } else {
        failures.push(healthResult.reason)
      }
      if (infoResult.status === 'fulfilled') {
        info.value = infoResult.value
      } else {
        failures.push(infoResult.reason)
      }
      if (storageResult.status === 'fulfilled') {
        storage.value = storageResult.value
      } else {
        failures.push(storageResult.reason)
      }
      if (settingsResult.status === 'fulfilled') {
        settings.value = settingsResult.value
      } else {
        failures.push(settingsResult.reason)
      }

      if (failures.length === results.length) {
        error.value = toUiError(failures[0])
      } else if (failures.length > 0) {
        warning.value = `${failures.length} of ${results.length} diagnostic requests failed. Showing the data that is available.`
      }

      initialized.value = true
      lastUpdated.value = new Date().toISOString()
    })()

    try {
      await inFlight
    } finally {
      inFlight = null
      loading.value = false
    }
  }

  function ensureLoaded(): void {
    if (!initialized.value && !loading.value) {
      void load()
    }
  }

  function refresh(): Promise<void> {
    return load()
  }

  return {
    health,
    info,
    storage,
    settings,
    loading,
    initialized,
    error,
    warning,
    lastUpdated,
    runtimeMode,
    healthy,
    ensureLoaded,
    refresh,
  }
})
