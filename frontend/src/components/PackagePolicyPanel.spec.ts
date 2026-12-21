import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as systemApi from '@/api/system'
import PackagePolicyPanel from '@/components/PackagePolicyPanel.vue'

const authState = { isAdmin: true }

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => authState,
}))

vi.mock('@/api/system', () => ({
  getPackagePolicy: vi.fn(),
  updatePackagePolicy: vi.fn(),
}))

const api = vi.mocked(systemApi)

function mountPanel(): ReturnType<typeof mount> {
  return mount(PackagePolicyPanel, {
    global: { plugins: [ElementPlus] },
  })
}

describe('PackagePolicyPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.isAdmin = true
  })

  it('renders the current allowlists one package per line', async () => {
    api.getPackagePolicy.mockResolvedValue({
      enabled: true,
      providers: { 'org.forgex.auth.sa-token': '^1.0.0' },
      templates: { 'org.forgex.template.spring-boot-web': '*' },
    })

    const wrapper = mountPanel()
    await flushPromises()

    const inputs = wrapper.findAll('textarea')
    expect(inputs[0].element.value).toBe('org.forgex.auth.sa-token ^1.0.0')
    expect(inputs[1].element.value).toBe('org.forgex.template.spring-boot-web *')
    expect(wrapper.text()).toContain('Policy active')
  })

  it('saves the edited allowlists and surfaces the saved state', async () => {
    api.getPackagePolicy.mockResolvedValue({ enabled: false, providers: {}, templates: {} })
    api.updatePackagePolicy.mockResolvedValue({
      enabled: true,
      providers: { 'org.forgex.auth.sa-token': '1.x' },
      templates: {},
    })

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper.findAll('textarea')[0].setValue('org.forgex.auth.sa-token 1.x')
    const save = wrapper.findAll('button').find((button) => button.text().includes('Save policy'))
    expect(save).toBeDefined()
    await save!.trigger('click')
    await flushPromises()

    expect(api.updatePackagePolicy).toHaveBeenCalledWith({
      providers: { 'org.forgex.auth.sa-token': '1.x' },
      templates: {},
    })
    expect(wrapper.text()).toContain('Saved.')
  })

  it('treats a bare package id as any version', async () => {
    api.getPackagePolicy.mockResolvedValue({ enabled: false, providers: {}, templates: {} })
    api.updatePackagePolicy.mockResolvedValue({ enabled: true, providers: {}, templates: {} })

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper.findAll('textarea')[1].setValue('org.forgex.template.java-basic')
    const save = wrapper.findAll('button').find((button) => button.text().includes('Save policy'))
    await save!.trigger('click')
    await flushPromises()

    expect(api.updatePackagePolicy).toHaveBeenCalledWith({
      providers: {},
      templates: { 'org.forgex.template.java-basic': '*' },
    })
  })

  it('stays hidden for members', async () => {
    authState.isAdmin = false
    api.getPackagePolicy.mockResolvedValue({ enabled: false, providers: {}, templates: {} })

    const wrapper = mountPanel()
    await flushPromises()

    expect(wrapper.text()).toBe('')
    expect(api.getPackagePolicy).not.toHaveBeenCalled()
  })
})
