import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { fetchSession, login as loginRequest, logout as logoutRequest } from '@/api/auth'
import { getHealth } from '@/api/system'
import { ApiError, CSRF_STORAGE_KEY } from '@/api/http'

export type AuthState =
  'unknown' | 'local' | 'authenticated' | 'unauthenticated' | 'server-not-ready'

/**
 * Server-mode authentication state (ADR-017). Local mode needs no login; a server with configured
 * credentials requires a session, and a server that has not configured credentials stays
 * fail-closed (`server-not-ready`) — logging in cannot succeed there either.
 */
export const useAuthStore = defineStore('auth', () => {
  const state = ref<AuthState>('unknown')
  const username = ref<string | null>(null)
  const role = ref<'ADMIN' | 'MEMBER' | null>(null)
  const csrfToken = ref<string | null>(sessionStorage.getItem(CSRF_STORAGE_KEY))
  let checked = false

  const requiresLogin = computed(() => state.value === 'unauthenticated')
  /** True for administrators (server mode); local mode is unauthenticated-but-privileged. */
  const isAdmin = computed(() => state.value === 'local' || role.value === 'ADMIN')

  async function ensureChecked(): Promise<AuthState> {
    if (checked) {
      return state.value
    }
    try {
      const health = await getHealth()
      if (health.runtimeMode !== 'server') {
        state.value = 'local'
      } else {
        await probeSession()
      }
    } catch {
      // The backend is unreachable; leave the state unknown so pages surface their own errors.
      state.value = 'unknown'
    }
    checked = true
    return state.value
  }

  async function probeSession(): Promise<void> {
    try {
      const session = await fetchSession()
      applySession(
        session.username,
        session.csrfToken,
        session.role === 'MEMBER' ? 'MEMBER' : 'ADMIN',
      )
    } catch (cause) {
      if (cause instanceof ApiError && cause.code === 'SERVER_MODE_NOT_READY') {
        state.value = 'server-not-ready'
      } else {
        state.value = 'unauthenticated'
        clearSession()
      }
    }
  }

  async function login(name: string, password: string): Promise<void> {
    const response = await loginRequest({ username: name, password })
    applySession(
      response.username,
      response.csrfToken,
      response.role === 'MEMBER' ? 'MEMBER' : 'ADMIN',
    )
  }

  async function logout(): Promise<void> {
    try {
      await logoutRequest()
    } finally {
      clearSession()
      state.value = 'unauthenticated'
    }
  }

  function markUnauthenticated(): void {
    state.value = 'unauthenticated'
    clearSession()
  }

  function applySession(name: string, csrf: string, userRole: 'ADMIN' | 'MEMBER' = 'ADMIN'): void {
    state.value = 'authenticated'
    username.value = name
    role.value = userRole
    csrfToken.value = csrf
    sessionStorage.setItem(CSRF_STORAGE_KEY, csrf)
  }

  function clearSession(): void {
    username.value = null
    role.value = null
    csrfToken.value = null
    sessionStorage.removeItem(CSRF_STORAGE_KEY)
  }

  return {
    state,
    username,
    role,
    csrfToken,
    requiresLogin,
    isAdmin,
    ensureChecked,
    login,
    logout,
    markUnauthenticated,
  }
})
