import { afterEach, describe, expect, it, vi } from 'vitest'
import { apiRequest } from '@/api/http'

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
})
