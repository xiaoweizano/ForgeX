import { apiRequest } from './http'

/** Server-mode administrator authentication (ADR-017). */

export interface LoginRequest {
  username: string
  password: string
}

export interface LoginResponse {
  username: string
  role?: 'ADMIN' | 'MEMBER'
  csrfToken: string
}

export interface SessionResponse {
  authenticated: boolean
  username: string
  role?: 'ADMIN' | 'MEMBER'
  csrfToken: string
}

export function login(request: LoginRequest): Promise<LoginResponse> {
  return apiRequest<LoginResponse>('/api/v1/auth/login', {
    method: 'POST',
    body: JSON.stringify(request),
  })
}

export function logout(): Promise<void> {
  return apiRequest('/api/v1/auth/logout', { method: 'POST' })
}

export function fetchSession(): Promise<SessionResponse> {
  return apiRequest<SessionResponse>('/api/v1/auth/session')
}
