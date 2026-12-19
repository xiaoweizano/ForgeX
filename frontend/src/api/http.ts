import type { ApiEnvelope } from './types'

const API_BASE = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/$/, '')
const TRACE_HEADER = 'X-Trace-Id'
const ACCEPTED_CODES = new Set(['OK', 'ACCEPTED'])

/** Session-storage key for the CSRF double-submit token (ADR-017). */
export const CSRF_STORAGE_KEY = 'forgex-csrf'
/** Window event fired when the API rejects a request with 401 (the router redirects to /login). */
export const UNAUTHORIZED_EVENT = 'forgex:unauthorized'

export interface ApiErrorOptions {
  code?: string
  status?: number
  traceId?: string
  details?: unknown
}

export class ApiError extends Error {
  readonly code: string
  readonly status?: number
  readonly traceId?: string
  readonly details?: unknown

  constructor(message: string, options: ApiErrorOptions = {}) {
    super(message)
    this.name = 'ApiError'
    this.code = options.code ?? 'API_ERROR'
    this.status = options.status
    this.traceId = options.traceId
    this.details = options.details
  }
}

function newTraceId(): string {
  if (typeof globalThis.crypto?.randomUUID === 'function') {
    return globalThis.crypto.randomUUID()
  }
  return `web-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`
}

function isEnvelope(value: unknown): value is ApiEnvelope<unknown> {
  if (typeof value !== 'object' || value === null) {
    return false
  }
  const candidate = value as Record<string, unknown>
  return (
    typeof candidate.code === 'string' &&
    typeof candidate.message === 'string' &&
    typeof candidate.traceId === 'string'
  )
}

export async function apiRequest<T>(path: string, init: RequestInit = {}): Promise<T> {
  const clientTraceId = newTraceId()
  const headers = new Headers(init.headers)
  headers.set('Accept', 'application/json')
  headers.set(TRACE_HEADER, clientTraceId)
  if (typeof init.body === 'string' && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }
  // Server-mode sessions require the CSRF double-submit token on state-changing requests
  // (ADR-017); the auth store keeps it in session storage after login.
  const method = (init.method ?? 'GET').toUpperCase()
  if (['POST', 'PUT', 'DELETE', 'PATCH'].includes(method) && !headers.has('X-CSRF-Token')) {
    const csrf = sessionStorage.getItem(CSRF_STORAGE_KEY)
    if (csrf) {
      headers.set('X-CSRF-Token', csrf)
    }
  }

  let response: Response
  try {
    response = await fetch(`${API_BASE}${path}`, {
      ...init,
      headers,
      credentials: 'same-origin',
    })
  } catch {
    throw new ApiError('Cannot reach the ForgeX API. Check that the backend is running.', {
      code: 'NETWORK_ERROR',
      traceId: clientTraceId,
    })
  }

  const responseTraceId = response.headers.get(TRACE_HEADER) ?? clientTraceId
  const text = await response.text()
  let envelope: ApiEnvelope<unknown> | null = null
  if (text) {
    try {
      const parsed: unknown = JSON.parse(text)
      if (isEnvelope(parsed)) {
        envelope = parsed
      }
    } catch {
      envelope = null
    }
  }

  if (!response.ok) {
    if (response.status === 401) {
      sessionStorage.removeItem(CSRF_STORAGE_KEY)
      window.dispatchEvent(new CustomEvent(UNAUTHORIZED_EVENT))
    }
    throw new ApiError(envelope?.message ?? `The API request failed (${response.status}).`, {
      code: envelope?.code ?? 'HTTP_ERROR',
      status: response.status,
      traceId: envelope?.traceId ?? responseTraceId,
      details: envelope?.data,
    })
  }

  if (!envelope) {
    throw new ApiError('The API returned an unreadable response.', {
      code: 'INVALID_RESPONSE',
      status: response.status,
      traceId: responseTraceId,
    })
  }

  if (!ACCEPTED_CODES.has(envelope.code)) {
    throw new ApiError(envelope.message, {
      code: envelope.code,
      status: response.status,
      traceId: envelope.traceId,
      details: envelope.data,
    })
  }

  return envelope.data as T
}
