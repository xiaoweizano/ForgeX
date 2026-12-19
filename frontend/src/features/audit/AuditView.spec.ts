import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as auditApi from '@/api/audit'
import AuditView from '@/features/audit/AuditView.vue'

const mockAuth = { isAdmin: true }

vi.mock('@/api/audit', () => ({
  listAuditEvents: vi.fn(),
  auditExportUrl: vi.fn(
    (format: 'csv' | 'json', filters: Record<string, unknown> = {}) => {
      const search = new URLSearchParams({ format })
      if (filters.q) search.set('q', String(filters.q))
      if (filters.eventType) search.set('eventType', String(filters.eventType))
      return `/api/v1/audit/export?${search.toString()}`
    },
  ),
}))

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => mockAuth,
}))

const api = vi.mocked(auditApi)

const events: auditApi.AuditEvent[] = [
  {
    id: 'E1',
    eventType: 'user.create',
    actor: 'audit-admin',
    subjectType: 'user',
    subjectId: 'audit-member',
    details: '{"user":"audit-member"}',
    traceId: 'trace-1',
    occurredAt: '2026-12-19T10:00:00Z',
  },
  {
    id: 'E2',
    eventType: 'auth.login.failed',
    actor: 'audit-admin',
    subjectType: 'security',
    subjectId: 'audit-admin',
    details: '{"outcome":"invalid credentials"}',
    traceId: 'trace-2',
    occurredAt: '2026-12-19T09:59:00Z',
  },
]

function mountView() {
  return mount(AuditView, { global: { plugins: [ElementPlus] } })
}

describe('AuditView', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    mockAuth.isAdmin = true
  })

  it('lists audit events with event, actor, subject and trace', async () => {
    api.listAuditEvents.mockResolvedValue({
      items: events,
      page: { number: 1, size: 50, totalItems: 2, totalPages: 1 },
    })
    const wrapper = mountView()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('user.create')
    expect(text).toContain('auth.login.failed')
    expect(text).toContain('audit-admin')
    expect(text).toContain('audit-member')
    expect(text).toContain('trace-1')
    expect(text).toContain('2 events')
  })

  it('searches with the typed query and exact event type filters', async () => {
    api.listAuditEvents.mockResolvedValue({
      items: events,
      page: { number: 1, size: 50, totalItems: 2, totalPages: 1 },
    })
    const wrapper = mountView()
    await flushPromises()

    await wrapper.find('input[aria-label="Search audit events"]').setValue('audit-member')
    await wrapper.find('input[aria-label="Filter by event type"]').setValue('user.create')
    await wrapper.findAll('button').find((button) => button.text() === 'Search')!.trigger('click')
    await flushPromises()

    expect(api.listAuditEvents).toHaveBeenLastCalledWith({
      page: 1,
      size: 50,
      q: 'audit-member',
      eventType: 'user.create',
    })
  })

  it('surfaces load failures and hides the log from members', async () => {
    api.listAuditEvents.mockRejectedValue({ code: 'FORBIDDEN', message: 'Administrator role required.' })
    const wrapper = mountView()
    await flushPromises()
    expect(wrapper.find('[role="alert"]').text()).toContain('Administrator role required.')

    vi.resetAllMocks()
    mockAuth.isAdmin = false
    const memberView = mountView()
    await flushPromises()
    expect(memberView.text()).toContain('administrators only')
    expect(api.listAuditEvents).not.toHaveBeenCalled()
  })

  it('exposes CSV and JSON export links carrying the active filters', async () => {
    api.listAuditEvents.mockResolvedValue({
      items: events,
      page: { number: 1, size: 50, totalItems: 2, totalPages: 1 },
    })
    const wrapper = mountView()
    await flushPromises()

    await wrapper.find('input[aria-label="Search audit events"]').setValue('audit-member')
    await wrapper.find('input[aria-label="Filter by event type"]').setValue('user.create')
    await wrapper.findAll('button').find((button) => button.text() === 'Search')!.trigger('click')
    await flushPromises()

    const links = wrapper.findAll('a.export-link')
    expect(links).toHaveLength(2)
    expect(links[0].attributes('href')).toBe(
      '/api/v1/audit/export?format=csv&q=audit-member&eventType=user.create',
    )
    expect(links[1].attributes('href')).toBe(
      '/api/v1/audit/export?format=json&q=audit-member&eventType=user.create',
    )
  })
})
