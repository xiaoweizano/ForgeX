import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import * as registriesApi from '@/api/registries'
import { useAuthStore } from '@/stores/auth'
import PackageRegistriesPanel from '@/components/PackageRegistriesPanel.vue'

vi.mock('@/api/registries', () => ({
  listRegistries: vi.fn(),
  saveRegistry: vi.fn(),
  deleteRegistry: vi.fn(),
  listRegistryPackages: vi.fn(),
  importFromRegistry: vi.fn(),
}))

const api = vi.mocked(registriesApi)

async function mountPanel(role: 'ADMIN' | 'MEMBER') {
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.state = 'authenticated'
  auth.username = 'admin'
  auth.role = role
  const wrapper = mount(PackageRegistriesPanel, {
    global: { plugins: [pinia, ElementPlus] },
  })
  await flushPromises()
  return wrapper
}

describe('PackageRegistriesPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('renders configured registries without secrets', async () => {
    api.listRegistries.mockResolvedValue([
      { id: 'corp', name: 'Corp Packages', baseUrl: 'https://packages.example.com', username: 'reader' },
    ])
    const wrapper = await mountPanel('ADMIN')

    const text = wrapper.text()
    expect(text).toContain('corp')
    expect(text).toContain('Corp Packages')
    expect(text).toContain('https://packages.example.com')
    expect(text).toContain('reader')
    expect(text).not.toContain('secret')
  })

  it('is hidden for members', async () => {
    const wrapper = await mountPanel('MEMBER')

    expect(wrapper.find('section').exists()).toBe(false)
    expect(api.listRegistries).not.toHaveBeenCalled()
  })

  it('saves a new registry through the form', async () => {
    api.listRegistries.mockResolvedValue([])
    api.saveRegistry.mockResolvedValue({
      id: 'corp',
      name: 'Corp Packages',
      baseUrl: 'https://packages.example.com',
      username: 'reader',
    })
    const wrapper = await mountPanel('ADMIN')

    await wrapper.find('input[aria-label="Registry id"]').setValue('corp')
    await wrapper.find('input[aria-label="Registry name"]').setValue('Corp Packages')
    await wrapper.find('input[aria-label="Registry base URL"]').setValue('https://packages.example.com')
    await wrapper.find('input[aria-label="Registry username"]').setValue('reader')
    await wrapper.find('input[aria-label="Registry password"]').setValue('secret-pw')
    await wrapper.find('form.registry-form').trigger('submit.prevent')
    await flushPromises()

    expect(api.saveRegistry).toHaveBeenCalledWith('corp', {
      name: 'Corp Packages',
      baseUrl: 'https://packages.example.com',
      username: 'reader',
      password: 'secret-pw',
    })
    expect(wrapper.text()).toContain("Registry 'corp' saved")
  })

  it('removes a registry with a confirm step', async () => {
    api.listRegistries.mockResolvedValue([
      { id: 'corp', name: 'Corp Packages', baseUrl: 'https://packages.example.com', username: 'reader' },
    ])
    api.deleteRegistry.mockResolvedValue(undefined)
    const wrapper = await mountPanel('ADMIN')

    const remove = wrapper.findAll('button').find((button) => button.text().includes('Remove'))
    await remove!.trigger('click')
    expect(api.deleteRegistry).not.toHaveBeenCalled()
    await remove!.trigger('click')
    await flushPromises()

    expect(api.deleteRegistry).toHaveBeenCalledWith('corp')
    expect(wrapper.text()).toContain("Registry 'corp' removed")
  })
})
