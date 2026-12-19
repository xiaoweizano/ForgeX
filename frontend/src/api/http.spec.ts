import { afterEach, describe, expect, it, vi } from 'vitest'
import { apiRequest, CSRF_STORAGE_KEY, UNAUTHORIZED_EVENT } from '@/api/http'

function envelopeResponse(
  body: unknown,
  status = 200,
  headers: Record<string, string> = {},
): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', ...headers },
  })
}

describe('apiRequest', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('unwraps a successful envelope and sends a trace id', async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      envelopeResponse(
        {
          code: 'OK',
          message: 'OK',
          data: { status: 'UP' },
          traceId: 'trace-123',
        },
        200,
        { 'X-Trace-Id': 'trace-123' },
      ),
    )
    vi.stubGlobal('fetch', fetchMock)

    const data = await apiRequest<{ status: string }>('/api/v1/system/health')

    expect(data).toEqual({ status: 'UP' })
    expect(fetchMock).toHaveBeenCalledTimes(1)
    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect((init.headers as Headers).get('X-Trace-Id')).toMatch(/^[A-Za-z0-9._-]{8,64}$/)
    expect((init.headers as Headers).get('Accept')).toBe('application/json')
  })

  it('maps error envelopes to ApiError without leaking the response body', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        envelopeResponse(
          {
            code: 'SERVER_MODE_NOT_READY',
            message: 'Server mode requires authentication.',
            traceId: 'trace-503',
          },
          503,
        ),
      ),
    )

    await expect(apiRequest('/api/v1/system/info')).rejects.toMatchObject({
      name: 'ApiError',
      code: 'SERVER_MODE_NOT_READY',
      status: 503,
      traceId: 'trace-503',
      message: 'Server mode requires authentication.',
    })
  })

  it('maps network failures to a stable code', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('failed to fetch')))

    await expect(apiRequest('/api/v1/system/health')).rejects.toMatchObject({
      code: 'NETWORK_ERROR',
    })
  })

  it('rejects unreadable responses', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockImplementation(() => new Response('not json', { status: 200 })),
    )

    await expect(apiRequest('/api/v1/system/health')).rejects.toMatchObject({
      code: 'INVALID_RESPONSE',
    })
  })

  it('rejects non-envelope JSON payloads', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(envelopeResponse({ status: 'UP' }, 200)))

    await expect(apiRequest('/api/v1/system/health')).rejects.toMatchObject({
      code: 'INVALID_RESPONSE',
    })
  })

  it('attaches the stored CSRF token to state-changing requests only', async () => {
    sessionStorage.setItem(CSRF_STORAGE_KEY, 'csrf-token-1')
    const fetchMock = vi.fn().mockImplementation(() =>
      Promise.resolve(
        envelopeResponse({ code: 'OK', message: 'OK', data: null, traceId: 't' }, 200),
      ),
    )
    vi.stubGlobal('fetch', fetchMock)

    await apiRequest('/api/v1/projects', { method: 'POST', body: '{}' })
    await apiRequest('/api/v1/projects')
    sessionStorage.clear()

    const [, postInit] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect((postInit.headers as Headers).get('X-CSRF-Token')).toBe('csrf-token-1')
    const [, getInit] = fetchMock.mock.calls[1] as [string, RequestInit]
    expect((getInit.headers as Headers).get('X-CSRF-Token')).toBeNull()
  })

  it('clears the CSRF token and announces a 401', async () => {
    sessionStorage.setItem(CSRF_STORAGE_KEY, 'csrf-token-2')
    const listener = vi.fn()
    window.addEventListener(UNAUTHORIZED_EVENT, listener)
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        envelopeResponse(
          { code: 'UNAUTHORIZED', message: 'Authentication is required.', data: null, traceId: 't' },
          401,
        ),
      ),
    )

    await expect(apiRequest('/api/v1/settings')).rejects.toMatchObject({
      code: 'UNAUTHORIZED',
      status: 401,
    })
    window.removeEventListener(UNAUTHORIZED_EVENT, listener)

    expect(listener).toHaveBeenCalledTimes(1)
    expect(sessionStorage.getItem(CSRF_STORAGE_KEY)).toBeNull()
  })
})
