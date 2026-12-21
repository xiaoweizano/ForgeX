import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as authApi from '@/api/auth'
import type { OidcConfig } from '@/api/auth'
import OidcSettingsPanel from '@/components/OidcSettingsPanel.vue'

const authState = { isAdmin: true }

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => authState,
}))

vi.mock('@/api/auth', () => ({
  getOidcConfig: vi.fn(),
  updateOidcConfig: vi.fn(),
}))

const api = vi.mocked(authApi)

const config: OidcConfig = {
  enabled: true,
  issuer: 'https://idp.example.com',
  clientId: 'forgex-ui',
  authorizationEndpoint: 'https://idp.example.com/authorize',
  tokenEndpoint: 'https://idp.example.com/token',
  jwksUri: 'https://idp.example.com/jwks',
  usernameClaim: 'preferred_username',
  defaultRole: 'MEMBER',
  autoProvision: true,
  redirectUri: '',
  clientSecretConfigured: true,
}

function mountPanel(): ReturnType<typeof mount> {
  return mount(OidcSettingsPanel, {
    global: { plugins: [ElementPlus] },
  })
}

describe('OidcSettingsPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.isAdmin = true
  })

  it('renders the current OIDC configuration', async () => {
    api.getOidcConfig.mockResolvedValue(config)

    const wrapper = mountPanel()
    await flushPromises()

    expect(
      (wrapper.find('input[aria-label="OIDC issuer"]').element as HTMLInputElement).value,
    ).toBe('https://idp.example.com')
    expect(
      (wrapper.find('input[aria-label="OIDC client id"]').element as HTMLInputElement).value,
    ).toBe('forgex-ui')
    expect(wrapper.text()).toContain('OIDC enabled')
    expect(wrapper.text()).toContain('configured')
  })

  it('saves the edited configuration', async () => {
    api.getOidcConfig.mockResolvedValue({
      ...config,
      enabled: false,
      clientSecretConfigured: false,
    })
    api.updateOidcConfig.mockResolvedValue(config)

    const wrapper = mountPanel()
    await flushPromises()
    expect(wrapper.text()).toContain('OIDC disabled')

    await wrapper.find('input[aria-label="Enable OIDC"]').setValue(true)
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save OIDC settings'))!
      .trigger('click')
    await flushPromises()

    expect(api.updateOidcConfig).toHaveBeenCalledWith(
      expect.objectContaining({
        enabled: true,
        issuer: 'https://idp.example.com',
        clientId: 'forgex-ui',
        defaultRole: 'MEMBER',
      }),
    )
    expect(wrapper.text()).toContain('OIDC single sign-on updated.')
  })

  it('surfaces backend validation errors', async () => {
    api.getOidcConfig.mockResolvedValue({ ...config, enabled: false })
    api.updateOidcConfig.mockRejectedValue({
      code: 'VALIDATION_FAILED',
      message: 'issuer must be an http(s) URL without credentials, query or fragment.',
    })

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper.find('input[aria-label="Enable OIDC"]').setValue(true)
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save OIDC settings'))!
      .trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('issuer must be an http(s) URL')
  })

  it('stays hidden for members', async () => {
    authState.isAdmin = false
    api.getOidcConfig.mockResolvedValue(config)

    const wrapper = mountPanel()
    await flushPromises()

    expect(wrapper.text()).toBe('')
    expect(api.getOidcConfig).not.toHaveBeenCalled()
  })
})
