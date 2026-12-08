import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import * as systemApi from '@/api/system'
import { ApiError } from '@/api/http'
import { useSystemStore } from '@/stores/system'
import { healthFixture, infoFixture, settingsFixture, storageFixture } from '@/test/fixtures'

vi.mock('@/api/system', () => ({
  getHealth: vi.fn(),
  getSystemInfo: vi.fn(),
  getStorage: vi.fn(),
  getSettings: vi.fn(),
}))

const api = vi.mocked(systemApi)

function stubSuccessfulApi(): void {
  api.getHealth.mockResolvedValue(healthFixture)
  api.getSystemInfo.mockResolvedValue(infoFixture)
  api.getStorage.mockResolvedValue(storageFixture)
  api.getSettings.mockResolvedValue(settingsFixture)
}

describe('system store', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.resetAllMocks()
  })

  it('loads all diagnostics and exposes runtime mode', async () => {
    stubSuccessfulApi()
    const store = useSystemStore()

    await store.refresh()

    expect(store.health).toEqual(healthFixture)
    expect(store.info).toEqual(infoFixture)
    expect(store.storage).toEqual(storageFixture)
    expect(store.settings).toEqual(settingsFixture)
    expect(store.runtimeMode).toBe('local')
    expect(store.healthy).toBe(true)
    expect(store.loading).toBe(false)
    expect(store.initialized).toBe(true)
    expect(store.error).toBeNull()
    expect(store.warning).toBeNull()
    expect(store.lastUpdated).toBeTruthy()
  })

  it('keeps available data when one request fails', async () => {
    stubSuccessfulApi()
    api.getStorage.mockRejectedValue(
      new ApiError('Storage diagnostics unavailable.', { code: 'STORAGE_UNAVAILABLE' }),
    )
    const store = useSystemStore()

    await store.refresh()

    expect(store.health).toEqual(healthFixture)
    expect(store.storage).toBeNull()
    expect(store.warning).toContain('1 of 4')
    expect(store.error).toBeNull()
  })

  it('reports a total failure with a safe error', async () => {
    api.getHealth.mockRejectedValue(new ApiError('down', { code: 'NETWORK_ERROR' }))
    api.getSystemInfo.mockRejectedValue(new ApiError('down', { code: 'NETWORK_ERROR' }))
    api.getStorage.mockRejectedValue(new ApiError('down', { code: 'NETWORK_ERROR' }))
    api.getSettings.mockRejectedValue(new ApiError('down', { code: 'NETWORK_ERROR' }))
    const store = useSystemStore()

    await store.refresh()

    expect(store.health).toBeNull()
    expect(store.error).toMatchObject({ code: 'NETWORK_ERROR', message: 'down' })
    expect(store.initialized).toBe(true)
  })

  it('does not duplicate an in-flight load from ensureLoaded', async () => {
    stubSuccessfulApi()
    const store = useSystemStore()

    store.ensureLoaded()
    store.ensureLoaded()
    await vi.waitFor(() => expect(store.initialized).toBe(true))
    store.ensureLoaded()

    expect(api.getHealth).toHaveBeenCalledTimes(1)
  })
})
