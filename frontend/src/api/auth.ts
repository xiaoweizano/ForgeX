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

/** OIDC single sign-on (V2.1): whether the deployment offers identity-provider sign-in. */
export interface OidcStatus {
  enabled: boolean
  clientSecretConfigured: boolean
}

export function fetchOidcStatus(): Promise<OidcStatus> {
  return apiRequest<OidcStatus>('/api/v1/auth/oidc/status')
}

/** Browser navigation URL that starts the OIDC login (the provider redirects back to the callback). */
export function oidcStartUrl(redirect: string): string {
  const query = new URLSearchParams()
  if (redirect) {
    query.set('redirect', redirect)
  }
  const suffix = query.toString()
  return `/api/v1/auth/oidc/start${suffix ? `?${suffix}` : ''}`
}

/** Reads the error parameter the OIDC callback appends when sign-in fails. */
export function oidcErrorFromQuery(search: string): string | null {
  return new URLSearchParams(search).get('oidcError')
}

/** Organization OIDC configuration (administrators). */
export interface OidcConfig {
  enabled: boolean
  issuer: string
  clientId: string
  authorizationEndpoint: string
  tokenEndpoint: string
  jwksUri: string
  usernameClaim: string
  defaultRole: 'ADMIN' | 'MEMBER'
  autoProvision: boolean
  redirectUri: string
  clientSecretConfigured?: boolean
}

export function getOidcConfig(): Promise<OidcConfig> {
  return apiRequest<OidcConfig>('/api/v1/settings/sso-oidc')
}

export function updateOidcConfig(config: OidcConfig): Promise<OidcConfig> {
  return apiRequest<OidcConfig>('/api/v1/settings/sso-oidc', {
    method: 'PUT',
    body: JSON.stringify(config),
  })
}
