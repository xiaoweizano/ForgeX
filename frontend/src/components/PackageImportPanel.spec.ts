import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as packagesApi from '@/api/packages'
import type { PackageReport } from '@/api/catalog-types'
import PackageImportPanel from '@/components/PackageImportPanel.vue'

vi.mock('@/api/packages', () => ({
  importPackage: vi.fn(),
  enablePackage: vi.fn(),
  validatePackage: vi.fn(),
  disablePackage: vi.fn(),
  rollbackPackage: vi.fn(),
  listPackageVersions: vi.fn(),
  deletePackage: vi.fn(),
}))

const api = vi.mocked(packagesApi)

const validReport: PackageReport = {
  instanceId: '01REPORTREPORTREPORTREPORT',
  packageType: 'provider',
  id: 'org.example.provider',
  version: '1.0.0',
  name: 'Example Provider',
  schemaVersion: '1',
  validationStatus: 'VALID',
  lifecycleStatus: 'DISABLED',
  trustLevel: 'UNTRUSTED',
  archiveSha256: 'a'.repeat(64),
  fileCount: 9,
  entryCount: 12,
  diagnostics: [],
  importedAt: '2026-12-08T09:00:00Z',
  idempotent: false,
}

function selectZip(wrapper: ReturnType<typeof mount>, name = 'provider.zip'): void {
  const input = wrapper.find('input[type="file"]')
  const file = new File(['zip-bytes'], name, { type: 'application/zip' })
  Object.defineProperty(input.element, 'files', { value: [file], configurable: true })
  input.element.dispatchEvent(new Event('change', { bubbles: true }))
}

describe('PackageImportPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('imports a ZIP and shows the validation report before enabling', async () => {
    api.importPackage.mockResolvedValue(validReport)
    const wrapper = mount(PackageImportPanel, {
      props: { type: 'provider', typeLabel: 'provider' },
      global: { plugins: [ElementPlus] },
    })
    selectZip(wrapper)
    await flushPromises()
    expect(api.importPackage).toHaveBeenCalledWith('provider', expect.any(File))
    expect(wrapper.text()).toContain('org.example.provider@1.0.0')
    expect(wrapper.text()).toContain('UNTRUSTED')
    expect(wrapper.text()).toContain('DISABLED')
    const enable = wrapper
      .findAll('button')
      .find((button) => button.text().includes('Enable org.example.provider'))
    expect(enable).toBeDefined()
    wrapper.unmount()
  })

  it('enables an imported package explicitly and reports the enabled state', async () => {
    api.importPackage.mockResolvedValue(validReport)
    api.enablePackage.mockResolvedValue({
      ...validReport,
      lifecycleStatus: 'ENABLED',
      trustLevel: 'USER_APPROVED',
    })
    const wrapper = mount(PackageImportPanel, {
      props: { type: 'provider', typeLabel: 'provider' },
      global: { plugins: [ElementPlus] },
    })
    selectZip(wrapper)
    await flushPromises()
    const enable = wrapper
      .findAll('button')
      .find((button) => button.text().includes('Enable org.example.provider')) as {
      trigger: (event: string) => Promise<void>
    }
    await enable.trigger('click')
    await flushPromises()
    expect(api.enablePackage).toHaveBeenCalledWith('provider', 'org.example.provider', '1.0.0')
    expect(wrapper.text()).toContain('enabled and selectable')
    wrapper.unmount()
  })

  it('shows import failures and diagnostics without an enable action', async () => {
    api.importPackage.mockRejectedValue({
      code: 'PACKAGE_INVALID',
      message: 'The package failed validation.',
    })
    const wrapper = mount(PackageImportPanel, {
      props: { type: 'template', typeLabel: 'template' },
      global: { plugins: [ElementPlus] },
    })
    selectZip(wrapper, 'bad.zip')
    await flushPromises()
    expect(wrapper.text()).toContain('PACKAGE_INVALID')
    expect(wrapper.text()).toContain('The package failed validation.')
    expect(
      wrapper.findAll('button').find((button) => button.text().startsWith('Enable')),
    ).toBeUndefined()
    wrapper.unmount()
  })
})
