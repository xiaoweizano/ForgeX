import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as signingApi from '@/api/signing'
import type { RegisteredPublisherKey, SigningPolicy } from '@/api/signing'
import PackageSigningPanel from '@/components/PackageSigningPanel.vue'

const authState = { isAdmin: true }

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => authState,
}))

vi.mock('@/api/signing', () => ({
  getSigningPolicy: vi.fn(),
  updateSigningPolicy: vi.fn(),
  listPublisherKeys: vi.fn(),
  registerPublisherKey: vi.fn(),
  deletePublisherKey: vi.fn(),
}))

const api = vi.mocked(signingApi)

const key: RegisteredPublisherKey = {
  publisherId: 'com.acme.publisher',
  publicKey: 'BASE64KEY',
  registeredAt: '2026-12-21T10:00:00Z',
  registeredBy: 'admin',
}

const emptyPolicy: SigningPolicy = { required: false, allowedPublishers: [] }

function mountPanel(): ReturnType<typeof mount> {
  return mount(PackageSigningPanel, {
    global: { plugins: [ElementPlus] },
  })
}

describe('PackageSigningPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.isAdmin = true
    api.getSigningPolicy.mockResolvedValue(emptyPolicy)
    api.listPublisherKeys.mockResolvedValue([])
  })

  it('renders the current policy and registered publisher keys', async () => {
    api.getSigningPolicy.mockResolvedValue({
      required: true,
      allowedPublishers: ['com.acme.publisher'],
    })
    api.listPublisherKeys.mockResolvedValue([key])

    const wrapper = mountPanel()
    await flushPromises()

    expect(
      (wrapper.find('input[aria-label="Require signed packages"]').element as HTMLInputElement)
        .checked,
    ).toBe(true)
    expect(
      (wrapper.find('textarea[aria-label="Allowed publishers"]').element as HTMLTextAreaElement)
        .value,
    ).toBe('com.acme.publisher')
    expect(wrapper.text()).toContain('Signing policy active')
    expect(wrapper.text()).toContain('com.acme.publisher')
  })

  it('saves the policy with the publisher allowlist', async () => {
    api.updateSigningPolicy.mockResolvedValue({
      required: true,
      allowedPublishers: ['com.acme.publisher'],
    })

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper.find('input[aria-label="Require signed packages"]').setValue(true)
    await wrapper
      .find('textarea[aria-label="Allowed publishers"]')
      .setValue('com.acme.publisher\n\ncom.acme.other')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save signing policy'))!
      .trigger('click')
    await flushPromises()

    expect(api.updateSigningPolicy).toHaveBeenCalledWith({
      required: true,
      allowedPublishers: ['com.acme.publisher', 'com.acme.other'],
    })
    expect(wrapper.text()).toContain('Package signing policy updated.')
  })

  it('registers a publisher key and refreshes the registry', async () => {
    api.registerPublisherKey.mockResolvedValue(key)
    api.listPublisherKeys.mockResolvedValueOnce([]).mockResolvedValueOnce([key])

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper.find('input[aria-label="Publisher id"]').setValue('com.acme.publisher')
    await wrapper.find('textarea[aria-label="Publisher public key"]').setValue('BASE64KEY')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Register key'))!
      .trigger('click')
    await flushPromises()

    expect(api.registerPublisherKey).toHaveBeenCalledWith('com.acme.publisher', 'BASE64KEY')
    expect(wrapper.text()).toContain('Publisher key "com.acme.publisher" registered.')
    expect(wrapper.text()).toContain('registered')
  })

  it('requires a publisher id and public key before registering', async () => {
    const wrapper = mountPanel()
    await flushPromises()

    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Register key'))!
      .trigger('click')
    await flushPromises()

    expect(api.registerPublisherKey).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('A publisher id and a public key are required.')
  })

  it('requires confirmation before removing a publisher key', async () => {
    api.listPublisherKeys.mockResolvedValueOnce([key]).mockResolvedValueOnce([])
    api.deletePublisherKey.mockResolvedValue(undefined)

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper
      .findAll('button')
      .find((button) => button.text().trim() === 'Remove')!
      .trigger('click')
    expect(api.deletePublisherKey).not.toHaveBeenCalled()
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Confirm remove'))!
      .trigger('click')
    await flushPromises()

    expect(api.deletePublisherKey).toHaveBeenCalledWith('com.acme.publisher')
  })

  it('stays hidden for members', async () => {
    authState.isAdmin = false

    const wrapper = mountPanel()
    await flushPromises()

    expect(wrapper.text()).toBe('')
    expect(api.getSigningPolicy).not.toHaveBeenCalled()
  })
})
