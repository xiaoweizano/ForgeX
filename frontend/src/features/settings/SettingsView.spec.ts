import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import * as systemApi from '@/api/system'
import SettingsView from '@/features/settings/SettingsView.vue'
import { healthFixture, infoFixture, settingsFixture, storageFixture } from '@/test/fixtures'

vi.mock('@/api/system', () => ({
  getHealth: vi.fn(),
  getSystemInfo: vi.fn(),
  getStorage: vi.fn(),
  getSettings: vi.fn(),
}))

const api = vi.mocked(systemApi)

describe('SettingsView', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    api.getHealth.mockResolvedValue(healthFixture)
    api.getSystemInfo.mockResolvedValue(infoFixture)
    api.getStorage.mockResolvedValue(storageFixture)
    api.getSettings.mockResolvedValue(settingsFixture)
  })

  it('renders safe settings and storage diagnostics without absolute paths', async () => {
    const wrapper = mount(SettingsView, {
      global: {
        plugins: [createPinia(), ElementPlus],
      },
    })

    await flushPromises()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('Runtime')
    expect(text).toContain('Limits and verification')
    expect(text).toContain('30 days')
    expect(text).toContain('Same-origin only')
    expect(text).toContain('Storage diagnostics')
    expect(text).toContain('Writable')
    expect(text).toContain('Settings are read-only in Sprint 1.')
    expect(text).not.toMatch(/[A-Z]:\\/)
  })
})
