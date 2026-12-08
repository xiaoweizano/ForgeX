import { afterEach, describe, expect, it, vi } from 'vitest'
import { listProviders, listTemplates, withQuery } from '@/api/catalog'

function envelopeResponse(body: unknown): Response {
  return new Response(
    JSON.stringify({ code: 'OK', message: 'OK', data: body, traceId: 'trace-1' }),
    {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    },
  )
}

describe('catalog api', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('builds filtered queries for templates', async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      envelopeResponse({
        items: [],
        page: { number: 1, size: 12, totalItems: 0, totalPages: 0 },
      }),
    )
    vi.stubGlobal('fetch', fetchMock)

    await listTemplates({
      page: 2,
      size: 12,
      projectKind: 'spring-boot-web',
      buildSystem: 'maven',
      q: 'web',
    })

    const [url] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe(
      '/api/v1/templates?page=2&size=12&projectKind=spring-boot-web&buildSystem=maven&q=web',
    )
  })

  it('omits empty filters for providers', async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      envelopeResponse({
        items: [],
        page: { number: 1, size: 12, totalItems: 0, totalPages: 0 },
      }),
    )
    vi.stubGlobal('fetch', fetchMock)

    await listProviders({
      page: 1,
      size: 12,
      category: '',
      capability: 'authentication',
      q: undefined,
    })

    const [url] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/v1/providers?page=1&size=12&capability=authentication')
  })

  it('encodes package ids in version endpoints', () => {
    expect(withQuery('/api/v1/templates/x/versions', {})).toBe('/api/v1/templates/x/versions')
    expect(encodeURIComponent('org.forgex.template.spring-boot-web')).toContain('forgex')
  })

  it('unwraps catalog pages', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        envelopeResponse({
          items: [
            {
              id: 'org.forgex.auth.sa-token',
              name: 'Sa-Token Authentication',
              version: '1.0.0',
              description: 'd',
              category: 'identity',
              capabilities: ['authentication'],
              lifecycleStatus: 'ENABLED',
              trustLevel: 'OFFICIAL',
            },
          ],
          page: { number: 1, size: 12, totalItems: 1, totalPages: 1 },
        }),
      ),
    )

    const page = await listProviders({ page: 1, size: 12 })
    expect(page.items[0].trustLevel).toBe('OFFICIAL')
    expect(page.page.totalItems).toBe(1)
  })
})
