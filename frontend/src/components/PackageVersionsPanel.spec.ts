import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as packagesApi from '@/api/packages'
import type { PackageVersion } from '@/api/catalog-types'
import PackageVersionsPanel from '@/components/PackageVersionsPanel.vue'

vi.mock('@/api/packages', () => ({
  importPackage: vi.fn(),
  importPackageFromGit: vi.fn(),
  enablePackage: vi.fn(),
  validatePackage: vi.fn(),
  disablePackage: vi.fn(),
  rollbackPackage: vi.fn(),
  listPackageVersions: vi.fn(),
  deletePackage: vi.fn(),
}))

const api = vi.mocked(packagesApi)

function version(overrides: Partial<PackageVersion> & Pick<PackageVersion, 'version'>): PackageVersion {
  return {
    instanceId: `01INSTANCE${overrides.version}`,
    validationStatus: 'VALID',
    lifecycleStatus: 'DISABLED',
    trustLevel: 'UNTRUSTED',
    createdAt: '2026-12-17T09:00:00Z',
    ...overrides,
  } as PackageVersion
}

function mountPanel(): ReturnType<typeof mount> {
  return mount(PackageVersionsPanel, {
    props: {
      type: 'provider',
      typeLabel: 'provider',
      packageId: 'org.example.provider',
      title: 'Example Provider',
    },
    global: { plugins: [ElementPlus] },
  })
}

describe('PackageVersionsPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('loads and renders the installed versions with the active one marked', async () => {
    api.listPackageVersions.mockResolvedValue({
      items: [
        version({ version: '1.0.0', lifecycleStatus: 'ENABLED', trustLevel: 'OFFICIAL' }),
        version({ version: '1.1.0' }),
      ],
      page: { number: 1, size: 20, totalItems: 2, totalPages: 1 },
    })
    const wrapper = mountPanel()
    await flushPromises()

    expect(api.listPackageVersions).toHaveBeenCalledWith('provider', 'org.example.provider')
    expect(wrapper.text()).toContain('1.0.0')
    expect(wrapper.text()).toContain('1.1.0')
    expect(wrapper.text()).toContain('Current version')
    // The enabled version offers no action; the disabled one offers rollback.
    const buttons = wrapper.findAll('button').map((button) => button.text())
    expect(buttons.join(' ')).toContain('Roll back here')
    expect(buttons.join(' ')).not.toContain('Enable')
    wrapper.unmount()
  })

  it('rolls back to a previous version after the inline confirmation', async () => {
    api.listPackageVersions.mockResolvedValue({
      items: [
        version({ version: '1.0.0', lifecycleStatus: 'ENABLED', trustLevel: 'OFFICIAL' }),
        version({ version: '2.0.0' }),
      ],
      page: { number: 1, size: 20, totalItems: 2, totalPages: 1 },
    })
    api.rollbackPackage.mockResolvedValue({
      instanceId: '01INSTANCE2.0.0',
      packageType: 'provider',
      id: 'org.example.provider',
      version: '2.0.0',
      name: 'Example Provider',
      schemaVersion: '1',
      validationStatus: 'VALID',
      lifecycleStatus: 'ENABLED',
      trustLevel: 'USER_APPROVED',
      archiveSha256: 'a'.repeat(64),
      fileCount: 9,
      entryCount: 12,
      diagnostics: [],
      importedAt: '2026-12-17T09:00:00Z',
      idempotent: false,
    })
    const wrapper = mountPanel()
    await flushPromises()

    const rollback = wrapper
      .findAll('button')
      .find((button) => button.text().includes('Roll back here')) as {
      trigger: (event: string) => Promise<void>
    }
    await rollback.trigger('click')

    // First click confirms, second click performs.
    expect(wrapper.text()).toContain('Confirm Roll back here')
    const confirm = wrapper
      .findAll('button')
      .find((button) => button.text().includes('Confirm Roll back here')) as {
      trigger: (event: string) => Promise<void>
    }
    await confirm.trigger('click')
    await flushPromises()

    expect(api.rollbackPackage).toHaveBeenCalledWith('provider', 'org.example.provider', '2.0.0')
    expect(api.enablePackage).not.toHaveBeenCalled()
    expect(wrapper.emitted('changed')).toEqual([['org.example.provider']])
    wrapper.unmount()
  })

  it('enables the only valid version when nothing is enabled', async () => {
    api.listPackageVersions.mockResolvedValue({
      items: [version({ version: '1.1.0' })],
      page: { number: 1, size: 20, totalItems: 1, totalPages: 1 },
    })
    const wrapper = mountPanel()
    await flushPromises()

    expect(wrapper.text()).toContain('Enable')
    expect(wrapper.text()).not.toContain('Roll back here')
    const enable = wrapper.findAll('button').find((button) => button.text() === 'Enable') as {
      trigger: (event: string) => Promise<void>
    }
    await enable.trigger('click')
    const confirm = wrapper
      .findAll('button')
      .find((button) => button.text().includes('Confirm Enable')) as {
      trigger: (event: string) => Promise<void>
    }
    await confirm.trigger('click')
    await flushPromises()

    expect(api.enablePackage).toHaveBeenCalledWith('provider', 'org.example.provider', '1.1.0')
    expect(api.rollbackPackage).not.toHaveBeenCalled()
    wrapper.unmount()
  })

  it('offers no action for invalid versions and reports failures', async () => {
    api.listPackageVersions.mockResolvedValue({
      items: [
        version({ version: '1.0.0', lifecycleStatus: 'ENABLED', trustLevel: 'OFFICIAL' }),
        version({ version: '0.9.0', validationStatus: 'INVALID' }),
      ],
      page: { number: 1, size: 20, totalItems: 2, totalPages: 1 },
    })
    const wrapper = mountPanel()
    await flushPromises()

    const buttons = wrapper.findAll('button').map((button) => button.text())
    expect(buttons.join(' ')).not.toContain('Roll back here')
    expect(wrapper.text()).toContain('INVALID')
    wrapper.unmount()
  })

  it('surfaces action failures with the API error code', async () => {
    api.listPackageVersions.mockResolvedValue({
      items: [version({ version: '1.1.0' })],
      page: { number: 1, size: 20, totalItems: 1, totalPages: 1 },
    })
    api.enablePackage.mockRejectedValue({ code: 'CONFLICT', message: 'Version is already enabled.' })
    const wrapper = mountPanel()
    await flushPromises()

    const enable = wrapper.findAll('button').find((button) => button.text() === 'Enable') as {
      trigger: (event: string) => Promise<void>
    }
    await enable.trigger('click')
    const confirm = wrapper
      .findAll('button')
      .find((button) => button.text().includes('Confirm Enable')) as {
      trigger: (event: string) => Promise<void>
    }
    await confirm.trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('CONFLICT')
    expect(wrapper.text()).toContain('Version is already enabled.')
    wrapper.unmount()
  })
})
