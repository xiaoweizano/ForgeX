import { apiRequest } from './http'

/** Account administration (ADR-026): administrator-only endpoints. */

export interface UserAccount {
  id: string
  username: string
  displayName: string | null
  role: 'ADMIN' | 'MEMBER'
  status: 'ACTIVE' | 'DISABLED'
  createdAt: string
  updatedAt: string
}

export interface CreateUserRequest {
  username: string
  password: string
  displayName?: string
  role: 'ADMIN' | 'MEMBER'
}

export interface UpdateUserRequest {
  displayName?: string
  role?: 'ADMIN' | 'MEMBER'
  status?: 'ACTIVE' | 'DISABLED'
}

export function listUsers(): Promise<UserAccount[]> {
  return apiRequest<UserAccount[]>('/api/v1/users')
}

export function createUser(request: CreateUserRequest): Promise<UserAccount> {
  return apiRequest<UserAccount>('/api/v1/users', {
    method: 'POST',
    body: JSON.stringify(request),
  })
}

export function updateUser(id: string, request: UpdateUserRequest): Promise<UserAccount> {
  return apiRequest<UserAccount>(`/api/v1/users/${encodeURIComponent(id)}`, {
    method: 'PUT',
    body: JSON.stringify(request),
  })
}

export function resetUserPassword(id: string, password: string): Promise<UserAccount> {
  return apiRequest<UserAccount>(`/api/v1/users/${encodeURIComponent(id)}/password`, {
    method: 'POST',
    body: JSON.stringify({ password }),
  })
}
