import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import * as authApi from '@/api/auth'
import * as systemApi from '@/api/system'
import { ApiError, CSRF_STORAGE_KEY } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

vi.mock('@/api/auth', () => ({
  login: vi.fn(),
  logout: vi.fn(),
  fetchSession: vi.fn(),
}))

vi.mock('@/api/system', () => ({
  getHealth: vi.fn(),
}))

const auth = vi.mocked(authApi)
const system = vi.mocked(systemApi)

function health(runtimeMode: string) {
  return { status: 'UP', runtimeMode } as never
}

describe('auth store', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    sessionStorage.clear()
    setActivePinia(createPinia())
  })

  afterEach(() => {
    sessionStorage.clear()
  })

  it('treats local mode as authenticated without a login', async () => {
    system.getHealth.mockResolvedValue(health('local'))

    const store = useAuthStore()
    const state = await store.ensureChecked()

    expect(state).toBe('local')
    expect(auth.fetchSession).not.toHaveBeenCalled()
  })

  it('accepts an existing server session and persists the CSRF token', async () => {
    system.getHealth.mockResolvedValue(health('server'))
    auth.fetchSession.mockResolvedValue({
      authenticated: true,
      username: 'ops-admin',
      role: 'MEMBER',
      csrfToken: 'csrf-1',
    })

    const store = useAuthStore()
    expect(await store.ensureChecked()).toBe('authenticated')
    expect(store.username).toBe('ops-admin')
    expect(store.role).toBe('MEMBER')
    expect(store.isAdmin).toBe(false)
    expect(sessionStorage.getItem(CSRF_STORAGE_KEY)).toBe('csrf-1')
  })

  it('requires login when the server session is missing', async () => {
    system.getHealth.mockResolvedValue(health('server'))
    auth.fetchSession.mockRejectedValue(
      new ApiError('Authentication is required.', { status: 401 }),
    )

    const store = useAuthStore()
    expect(await store.ensureChecked()).toBe('unauthenticated')
    expect(store.requiresLogin).toBe(true)
  })

  it('marks an unconfigured server as not ready instead of asking for a login', async () => {
    system.getHealth.mockResolvedValue(health('server'))
    auth.fetchSession.mockRejectedValue(
      new ApiError('Server auth not configured.', { code: 'SERVER_MODE_NOT_READY', status: 503 }),
    )

    const store = useAuthStore()
    expect(await store.ensureChecked()).toBe('server-not-ready')
    expect(store.requiresLogin).toBe(false)
  })

  it('logs in, stores the CSRF token and logs out cleanly', async () => {
    system.getHealth.mockResolvedValue(health('server'))
    auth.fetchSession.mockRejectedValue(
      new ApiError('Authentication is required.', { status: 401 }),
    )
    auth.login.mockResolvedValue({ username: 'ops-admin', csrfToken: 'csrf-2' })
    auth.logout.mockResolvedValue(undefined)

    const store = useAuthStore()
    await store.ensureChecked()
    await store.login('ops-admin', 'secret')
    expect(store.state).toBe('authenticated')
    expect(sessionStorage.getItem(CSRF_STORAGE_KEY)).toBe('csrf-2')

    await store.logout()
    expect(store.state).toBe('unauthenticated')
    expect(sessionStorage.getItem(CSRF_STORAGE_KEY)).toBeNull()
  })

  it('applies the role returned by a member login', async () => {
    system.getHealth.mockResolvedValue(health('server'))
    auth.fetchSession.mockRejectedValue(
      new ApiError('Authentication is required.', { status: 401 }),
    )
    auth.login.mockResolvedValue({ username: 'team-member', role: 'MEMBER', csrfToken: 'csrf-3' })

    const store = useAuthStore()
    await store.ensureChecked()
    await store.login('team-member', 'secret')

    expect(store.role).toBe('MEMBER')
    expect(store.isAdmin).toBe(false)
  })

  it('checks the session only once per page load', async () => {
    system.getHealth.mockResolvedValue(health('local'))
    const store = useAuthStore()
    await store.ensureChecked()
    await store.ensureChecked()
    expect(system.getHealth).toHaveBeenCalledTimes(1)
  })
})
