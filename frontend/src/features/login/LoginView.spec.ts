import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import LoginView from '@/features/login/LoginView.vue'

const mockAuth = {
  login: vi.fn(),
  state: 'unauthenticated',
}

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => mockAuth,
}))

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
    mockAuth.login.mockRejectedValue({ code: 'UNAUTHORIZED', message: 'Invalid username or password.' })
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

    expect(wrapper.find('[role="alert"]').text()).toContain('no administrator credentials configured')
  })
})