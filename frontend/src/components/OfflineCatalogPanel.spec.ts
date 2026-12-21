import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as offlineApi from '@/api/offline-catalog'
import OfflineCatalogPanel from '@/components/OfflineCatalogPanel.vue'

const authState = { isAdmin: true }

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => authState,
}))

vi.mock('@/api/offline-catalog', () => ({
  offlineCatalogExportUrl: vi.fn(() => '/api/v1/packages/offline-catalog/export'),
  importOfflineCatalog: vi.fn(),
}))

const api = vi.mocked(offlineApi)

function mountPanel(): ReturnType<typeof mount> {
  return mount(OfflineCatalogPanel, {
    global: { plugins: [ElementPlus] },
  })
}

async function selectFile(wrapper: ReturnType<typeof mount>, file: File): Promise<void> {
  const input = wrapper.find('input[type="file"]').element as HTMLInputElement
  Object.defineProperty(input, 'files', { value: [file], configurable: true })
  input.dispatchEvent(new Event('change'))
  await flushPromises()
}

describe('OfflineCatalogPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.isAdmin = true
    vi.mocked(offlineApi.offlineCatalogExportUrl).mockReturnValue(
      '/api/v1/packages/offline-catalog/export',
    )
  })

  it('shows the export link and import button for administrators', () => {
    const wrapper = mountPanel()

    const link = wrapper.find('a.export-link')
    expect(link.exists()).toBe(true)
    expect(link.attributes('href')).toBe('/api/v1/packages/offline-catalog/export')
    expect(wrapper.text()).toContain('Import bundle')
  })

  it('imports a bundle and reports the per-package outcomes', async () => {
    api.importOfflineCatalog.mockResolvedValue({
      total: 3,
      imported: 1,
      idempotent: 1,
      failed: 1,
      packages: [
        {
          type: 'provider',
          packageId: 'org.forgex.auth.sa-token',
          version: '9.6.1',
          outcome: 'OK',
          idempotent: false,
          signed: false,
        },
        {
          type: 'provider',
          packageId: 'org.forgex.auth.sa-token',
          version: '1.0.0',
          outcome: 'OK',
          idempotent: true,
          signed: false,
        },
        {
          type: 'template',
          packageId: 'org.forgex.template.broken',
          version: '1.0.0',
          outcome: 'FAILED',
          idempotent: false,
          signed: false,
        },
      ],
    })

    const wrapper = mountPanel()
    await selectFile(wrapper, new File(['zip'], 'bundle.zip', { type: 'application/zip' }))

    expect(api.importOfflineCatalog).toHaveBeenCalledTimes(1)
    const text = wrapper.text()
    expect(text).toContain('1 imported · 1 unchanged · 1 failed')
    expect(text).toContain('org.forgex.template.broken@1.0.0')
    expect(wrapper.emitted('imported')).toHaveLength(1)
  })

  it('surfaces backend errors', async () => {
    api.importOfflineCatalog.mockRejectedValue({
      code: 'VALIDATION_FAILED',
      message: 'The offline catalog bundle has no catalog.json manifest.',
    })

    const wrapper = mountPanel()
    await selectFile(wrapper, new File(['zip'], 'bundle.zip', { type: 'application/zip' }))

    expect(wrapper.text()).toContain('no catalog.json manifest')
    expect(wrapper.emitted('imported')).toBeUndefined()
  })

  it('stays hidden for members', () => {
    authState.isAdmin = false

    const wrapper = mountPanel()

    expect(wrapper.text()).toBe('')
  })
})
