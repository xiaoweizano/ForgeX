import { afterEach, describe, expect, it, vi } from 'vitest'
import { importPackageFromGit } from '@/api/packages'

function envelopeResponse(body: unknown): Response {
  return new Response(
    JSON.stringify({ code: 'OK', message: 'OK', data: body, traceId: 'trace-1' }),
    {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    },
  )
}

describe('packages api', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('posts the pinned git source to the git-import endpoint', async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      envelopeResponse({
        packageType: 'provider',
        id: 'org.forgex.auth.sa-token',
        version: '1.0.0',
        validationStatus: 'VALID',
        lifecycleStatus: 'DISABLED',
        trustLevel: 'UNTRUSTED',
      }),
    )
    vi.stubGlobal('fetch', fetchMock)

    const report = await importPackageFromGit(
      'provider',
      'https://example.com/repo.git',
      '1234567890abcdef1234567890abcdef12345678',
    )

    expect(report.id).toBe('org.forgex.auth.sa-token')
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/v1/packages/git-import')
    expect(init.method).toBe('POST')
    expect(JSON.parse(String(init.body))).toEqual({
      type: 'provider',
      repositoryUrl: 'https://example.com/repo.git',
      commit: '1234567890abcdef1234567890abcdef12345678',
    })
  })
})
