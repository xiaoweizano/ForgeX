import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import * as systemApi from '@/api/system'
import { ApiError } from '@/api/http'
import DashboardView from '@/features/dashboard/DashboardView.vue'
import { healthFixture, infoFixture, settingsFixture, storageFixture } from '@/test/fixtures'

vi.mock('@/api/system', () => ({
  getHealth: vi.fn(),
  getSystemInfo: vi.fn(),
  getStorage: vi.fn(),
  getSettings: vi.fn(),
}))

const api = vi.mocked(systemApi)

function successfulApi(): void {
  api.getHealth.mockResolvedValue(healthFixture)
  api.getSystemInfo.mockResolvedValue(infoFixture)
  api.getStorage.mockResolvedValue(storageFixture)
  api.getSettings.mockResolvedValue(settingsFixture)
}

function mountDashboard() {
  return mount(DashboardView, {
    global: {
      plugins: [createPinia(), ElementPlus],
      stubs: {
        RouterLink: {
          props: ['to'],
          template: '<a :href="String(to)"><slot /></a>',
        },
      },
    },
  })
}

describe('DashboardView', () => {
  beforeEach(() => {
    vi.resetAllMocks()
  })

  it('renders real diagnostics from the API', async () => {
    successfulApi()
    const wrapper = mountDashboard()

    await flushPromises()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('The generation foundation is online.')
    expect(text).toContain('Operational')
    expect(text).toContain('SQLITE')
    expect(text).toContain('2026.12.1')
    expect(text).toContain('1h 1m')
    expect(text).toContain('Storage areas')
    expect(text).toContain('artifacts')
    expect(text).toContain('No generation jobs yet')
    expect(text).toContain('Settings and storage')
    expect(wrapper.find('[role="alert"]').exists()).toBe(false)
  })

  it('shows an actionable error state when the API is unreachable', async () => {
    api.getHealth.mockRejectedValue(new ApiError('down', { code: 'NETWORK_ERROR' }))
    api.getSystemInfo.mockRejectedValue(new ApiError('down', { code: 'NETWORK_ERROR' }))
    api.getStorage.mockRejectedValue(new ApiError('down', { code: 'NETWORK_ERROR' }))
    api.getSettings.mockRejectedValue(new ApiError('down', { code: 'NETWORK_ERROR' }))

    const wrapper = mountDashboard()
    await flushPromises()
    await flushPromises()

    expect(wrapper.find('[role="alert"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('The platform API is unreachable')
    expect(wrapper.text()).toContain('Retry')
  })

  it('warns when only some diagnostics fail', async () => {
    successfulApi()
    api.getStorage.mockRejectedValue(new ApiError('storage down', { code: 'STORAGE_UNAVAILABLE' }))

    const wrapper = mountDashboard()
    await flushPromises()
    await flushPromises()

    expect(wrapper.find('[role="status"]').text()).toContain('1 of 4')
    expect(wrapper.text()).toContain('Operational')
  })
})
