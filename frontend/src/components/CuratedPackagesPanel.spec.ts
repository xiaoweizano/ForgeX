import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as packagesApi from '@/api/packages'
import CuratedPackagesPanel from '@/components/CuratedPackagesPanel.vue'

const authState = { isAdmin: true }

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => authState,
}))

vi.mock('@/api/packages', () => ({
  getCuratedPackages: vi.fn(),
  updateCuratedPackages: vi.fn(),
}))

const api = vi.mocked(packagesApi)

function mountPanel(): ReturnType<typeof mount> {
  return mount(CuratedPackagesPanel, {
    global: { plugins: [ElementPlus] },
  })
}

describe('CuratedPackagesPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.isAdmin = true
  })

  it('renders the curated package lists one id per line', async () => {
    api.getCuratedPackages.mockResolvedValue({
      providers: ['org.forgex.auth.sa-token'],
      templates: ['org.forgex.template.java-basic', 'org.forgex.template.spring-boot-web'],
    })

    const wrapper = mountPanel()
    await flushPromises()

    expect(
      (wrapper.find('textarea[aria-label="Curated providers"]').element as HTMLTextAreaElement)
        .value,
    ).toBe('org.forgex.auth.sa-token')
    expect(
      (wrapper.find('textarea[aria-label="Curated templates"]').element as HTMLTextAreaElement)
        .value,
    ).toBe('org.forgex.template.java-basic\norg.forgex.template.spring-boot-web')
    expect(wrapper.text()).toContain('3 curated')
  })

  it('saves edited lists and shows the updated state', async () => {
    api.getCuratedPackages.mockResolvedValue({ providers: [], templates: [] })
    api.updateCuratedPackages.mockResolvedValue({
      providers: ['org.forgex.auth.sa-token'],
      templates: [],
    })

    const wrapper = mountPanel()
    await flushPromises()
    expect(wrapper.text()).toContain('Nothing curated')

    await wrapper
      .find('textarea[aria-label="Curated providers"]')
      .setValue('org.forgex.auth.sa-token\n\n')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save curated packages'))!
      .trigger('click')
    await flushPromises()

    expect(api.updateCuratedPackages).toHaveBeenCalledWith({
      providers: ['org.forgex.auth.sa-token'],
      templates: [],
    })
    expect(wrapper.text()).toContain('Curated packages updated.')
    expect(wrapper.text()).toContain('1 curated')
  })

  it('surfaces backend validation errors', async () => {
    api.getCuratedPackages.mockResolvedValue({ providers: [], templates: [] })
    api.updateCuratedPackages.mockRejectedValue({
      code: 'VALIDATION_FAILED',
      message: "Unknown provider package 'org.example.unknown' (no installed versions).",
    })

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper.find('textarea[aria-label="Curated providers"]').setValue('org.example.unknown')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save curated packages'))!
      .trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('Unknown provider package')
  })

  it('stays hidden for members', async () => {
    authState.isAdmin = false
    api.getCuratedPackages.mockResolvedValue({ providers: [], templates: [] })

    const wrapper = mountPanel()
    await flushPromises()

    expect(wrapper.text()).toBe('')
    expect(api.getCuratedPackages).not.toHaveBeenCalled()
  })
})
