import { describe, expect, it } from 'vitest'
import { routes } from '@/router'

describe('router contract', () => {
  it('exposes the Sprint 1 navigation routes inside the application layout', () => {
    const layout = routes[0]
    const children = layout?.children ?? []
    const names = children.map((route) => route.name)

    expect(names).toEqual(
      expect.arrayContaining([
        'overview',
        'create-project',
        'templates',
        'providers',
        'capabilities',
        'generation-history',
        'settings',
        'not-found',
      ]),
    )
    expect(children.find((route) => route.name === 'overview')?.path).toBe('')
    expect(children.find((route) => route.name === 'settings')?.path).toBe('settings')
  })

  it('gives each page a document title', () => {
    const children = routes[0]?.children ?? []
    for (const route of children) {
      expect(typeof route.meta?.title).toBe('string')
    }
  })
})
