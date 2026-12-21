import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as auditApi from '@/api/audit'
import AuditRetentionPanel from '@/components/AuditRetentionPanel.vue'

const authState = { isAdmin: true }

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => authState,
}))

vi.mock('@/api/audit', () => ({
  getAuditRetention: vi.fn(),
  updateAuditRetention: vi.fn(),
  runAuditRetentionPurge: vi.fn(),
}))

const api = vi.mocked(auditApi)

function mountPanel(): ReturnType<typeof mount> {
  return mount(AuditRetentionPanel, {
    global: { plugins: [ElementPlus] },
  })
}

describe('AuditRetentionPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.isAdmin = true
  })

  it('renders the current retention window', async () => {
    api.getAuditRetention.mockResolvedValue({ retentionDays: 30 })

    const wrapper = mountPanel()
    await flushPromises()

    expect(
      (wrapper.find('input[aria-label="Audit retention days"]').element as HTMLInputElement).value,
    ).toBe('30')
    expect(wrapper.text()).toContain('Keep 30 days')
  })

  it('saves a new window and clears it when blank', async () => {
    api.getAuditRetention.mockResolvedValue({})
    api.updateAuditRetention.mockResolvedValueOnce({ retentionDays: 14 }).mockResolvedValueOnce({})

    const wrapper = mountPanel()
    await flushPromises()
    expect(wrapper.text()).toContain('Keep forever')

    const input = wrapper.find('input[aria-label="Audit retention days"]')
    await input.setValue('14')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save retention'))!
      .trigger('click')
    await flushPromises()
    expect(api.updateAuditRetention).toHaveBeenLastCalledWith(14)
    expect(wrapper.text()).toContain('Audit retention updated.')
    expect(wrapper.text()).toContain('Keep 14 days')

    await input.setValue('')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save retention'))!
      .trigger('click')
    await flushPromises()
    expect(api.updateAuditRetention).toHaveBeenLastCalledWith(null)
  })

  it('rejects out-of-range input before calling the backend', async () => {
    api.getAuditRetention.mockResolvedValue({})

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper.find('input[aria-label="Audit retention days"]').setValue('0')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save retention'))!
      .trigger('click')
    await flushPromises()

    expect(api.updateAuditRetention).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('between 1 and 3650')
  })

  it('runs a purge and reports the deleted count', async () => {
    api.getAuditRetention.mockResolvedValue({ retentionDays: 30 })
    api.runAuditRetentionPurge.mockResolvedValue({
      configured: true,
      retentionDays: 30,
      cutoff: '2026-11-21T10:00:00Z',
      deleted: 2,
    })

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Run purge now'))!
      .trigger('click')
    await flushPromises()

    expect(api.runAuditRetentionPurge).toHaveBeenCalled()
    expect(wrapper.text()).toContain('Purged 2 event(s) older than 2026-11-21T10:00:00Z.')
  })

  it('stays hidden for members', async () => {
    authState.isAdmin = false
    api.getAuditRetention.mockResolvedValue({ retentionDays: 30 })

    const wrapper = mountPanel()
    await flushPromises()

    expect(wrapper.text()).toBe('')
    expect(api.getAuditRetention).not.toHaveBeenCalled()
  })
})
