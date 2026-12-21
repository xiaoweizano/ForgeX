import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import * as authApi from '@/api/auth'
import LoginView from '@/features/login/LoginView.vue'

const mockAuth = {
  login: vi.fn(),
  state: 'unauthenticated',
}

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => mockAuth,
}))

vi.mock('@/api/auth', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api/auth')>()
  return { ...actual, fetchOidcStatus: vi.fn() }
})

const oidcApi = vi.mocked(authApi)

async function mountLogin() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: { template: '<div>home</div>' } },
      { path: '/login', component: LoginView },
    ],
  })
  await router.push('/login?redirect=/history')
  await router.isReady()
  const wrapper = mount(LoginView, {
    global: { plugins: [createPinia(), ElementPlus, router] },
  })
  return { wrapper, router }
}

describe('LoginView', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    oidcApi.fetchOidcStatus.mockResolvedValue({ enabled: false, clientSecretConfigured: false })
    window.history.replaceState({}, '', '/login')
  })

  it('signs in and follows the redirect target', async () => {
    mockAuth.login.mockResolvedValue(undefined)
    const { wrapper, router } = await mountLogin()

    await wrapper.find('input[aria-label="Administrator username"]').setValue('ops-admin')
    await wrapper.find('input[aria-label="Administrator password"]').setValue('secret')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(mockAuth.login).toHaveBeenCalledWith('ops-admin', 'secret')
    expect(router.currentRoute.value.fullPath).toBe('/history')
  })

  it('shows credential failures without navigating', async () => {
    mockAuth.login.mockRejectedValue({
      code: 'UNAUTHORIZED',
      message: 'Invalid username or password.',
    })
    const { wrapper, router } = await mountLogin()

    await wrapper.find('input[aria-label="Administrator username"]').setValue('ops-admin')
    await wrapper.find('input[aria-label="Administrator password"]').setValue('wrong')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(wrapper.find('[role="alert"]').text()).toContain('Invalid username or password.')
    expect(router.currentRoute.value.path).toBe('/login')
  })

  it('explains an unconfigured server instead of a generic failure', async () => {
    mockAuth.login.mockRejectedValue({ code: 'SERVER_MODE_NOT_READY', message: 'not ready' })
    const { wrapper } = await mountLogin()

    await wrapper.find('input[aria-label="Administrator username"]').setValue('ops-admin')
    await wrapper.find('input[aria-label="Administrator password"]').setValue('secret')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(wrapper.find('[role="alert"]').text()).toContain(
      'no administrator credentials configured',
    )
  })
})
describe('LoginView OIDC', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    window.history.replaceState({}, '', '/login')
  })

  it('shows the single sign-on link only when OIDC is enabled', async () => {
    oidcApi.fetchOidcStatus.mockResolvedValue({ enabled: true, clientSecretConfigured: true })
    const { wrapper } = await mountLogin()
    await flushPromises()

    const link = wrapper.find('a.oidc-link')
    expect(link.exists()).toBe(true)
    expect(link.attributes('href')).toBe('/api/v1/auth/oidc/start?redirect=%2Fhistory')
    expect(link.text()).toContain('single sign-on')
  })

  it('hides the single sign-on link when OIDC is disabled', async () => {
    oidcApi.fetchOidcStatus.mockResolvedValue({ enabled: false, clientSecretConfigured: false })
    const { wrapper } = await mountLogin()
    await flushPromises()

    expect(wrapper.find('a.oidc-link').exists()).toBe(false)
  })

  it('surfaces the callback error from the query string', async () => {
    oidcApi.fetchOidcStatus.mockResolvedValue({ enabled: true, clientSecretConfigured: true })
    window.history.replaceState({}, '', '/login?oidcError=The%20ID%20token%20has%20expired.')
    const { wrapper } = await mountLogin()
    await flushPromises()

    expect(wrapper.find('[role="alert"]').text()).toContain('The ID token has expired.')
  })
})
