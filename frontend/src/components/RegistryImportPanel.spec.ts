import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as registriesApi from '@/api/registries'
import type { RegistryPackage } from '@/api/registries'
import RegistryImportPanel from '@/components/RegistryImportPanel.vue'

vi.mock('@/api/registries', () => ({
  listRegistries: vi.fn(),
  saveRegistry: vi.fn(),
  deleteRegistry: vi.fn(),
  listRegistryPackages: vi.fn(),
  importFromRegistry: vi.fn(),
}))

const api = vi.mocked(registriesApi)

function pkg(overrides: Partial<RegistryPackage>): RegistryPackage {
  return {
    type: 'provider',
    packageId: 'org.example.auth',
    version: '1.0.0',
    name: 'Example Auth',
    license: 'Apache-2.0',
    archiveSha256: 'abc123',
    archiveSizeBytes: 2048,
    ...overrides,
  }
}

async function mountPanel(type: 'provider' | 'template' = 'provider') {
  const wrapper = mount(RegistryImportPanel, {
    props: { type, typeLabel: type },
    global: { plugins: [ElementPlus] },
  })
  await flushPromises()
  return wrapper
}

describe('RegistryImportPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('lists only the packages matching the page type', async () => {
    api.listRegistries.mockResolvedValue([
      { id: 'corp', name: 'Corp Packages', baseUrl: 'https://packages.example.com', username: 'reader' },
    ])
    api.listRegistryPackages.mockResolvedValue([
      pkg({ type: 'provider' }),
      pkg({ type: 'template', packageId: 'org.example.tpl' }),
    ])
    const wrapper = await mountPanel('provider')

    expect(api.listRegistryPackages).toHaveBeenCalledWith('corp')
    expect(wrapper.text()).toContain('org.example.auth@1.0.0')
    expect(wrapper.text()).not.toContain('org.example.tpl')
  })

  it('pulls a package with the pinned checksum after confirmation', async () => {
    api.listRegistries.mockResolvedValue([
      { id: 'corp', name: 'Corp Packages', baseUrl: 'https://packages.example.com', username: 'reader' },
    ])
    api.listRegistryPackages.mockResolvedValue([pkg({})])
    api.importFromRegistry.mockResolvedValue({})
    const wrapper = await mountPanel('provider')

    const pull = wrapper.findAll('button').find((button) => button.text().includes('Pull'))
    await pull!.trigger('click')
    // First click arms the confirmation.
    expect(api.importFromRegistry).not.toHaveBeenCalled()
    await pull!.trigger('click')
    await flushPromises()

    expect(api.importFromRegistry).toHaveBeenCalledWith('corp', {
      type: 'provider',
      packageId: 'org.example.auth',
      version: '1.0.0',
      archiveSha256: 'abc123',
    })
    expect(wrapper.emitted('imported')).toEqual([['org.example.auth']])
  })

  it('shows a hint when no registry is configured', async () => {
    api.listRegistries.mockResolvedValue([])
    const wrapper = await mountPanel('provider')

    expect(wrapper.text()).toContain('Ask an administrator to configure a registry in Settings first.')
    expect(api.listRegistryPackages).not.toHaveBeenCalled()
  })
})
