import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as packagesApi from '@/api/packages'
import type { PackageSubmission } from '@/api/packages'
import PackageSubmissionsPanel from '@/components/PackageSubmissionsPanel.vue'

const authState = { state: 'authenticated', isAdmin: false }

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => authState,
}))

vi.mock('@/api/packages', () => ({
  listSubmissions: vi.fn(),
  withdrawSubmission: vi.fn(),
}))

const api = vi.mocked(packagesApi)

const pending: PackageSubmission = {
  packageType: 'provider',
  instanceId: '01SUBMISSION00000000000001',
  id: 'org.example.provider',
  version: '2.0.0',
  name: 'Example Provider',
  validationStatus: 'VALID',
  lifecycleStatus: 'DISABLED',
  trustLevel: 'UNTRUSTED',
  visibility: 'PRIVATE',
  installedBy: 'team-member',
  reviewState: 'PENDING_REVIEW',
  createdAt: '2026-12-21T09:00:00Z',
}

function mountPanel(): ReturnType<typeof mount> {
  return mount(PackageSubmissionsPanel, {
    props: { type: 'provider', typeLabel: 'provider' },
    global: { plugins: [ElementPlus] },
  })
}

describe('PackageSubmissionsPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.state = 'authenticated'
    authState.isAdmin = false
  })

  it('renders the caller private submissions of the matching type', async () => {
    api.listSubmissions.mockResolvedValue([
      pending,
      { ...pending, instanceId: 'TEMPLATE', packageType: 'template', id: 'org.example.template' },
    ])

    const wrapper = mountPanel()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('Example Provider')
    expect(text).toContain('org.example.provider@2.0.0')
    expect(text).toContain('AWAITING REVIEW')
    expect(text).toContain('PRIVATE')
    expect(text).not.toContain('org.example.template')
  })

  it('requires confirmation before withdrawing a submission', async () => {
    api.listSubmissions.mockResolvedValue([pending])
    api.withdrawSubmission.mockResolvedValue(undefined)

    const wrapper = mountPanel()
    await flushPromises()

    const button = wrapper.findAll('button').find((item) => item.text().includes('Withdraw'))
    expect(button).toBeDefined()
    await button!.trigger('click')
    expect(api.withdrawSubmission).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('Confirm withdraw')

    const confirm = wrapper
      .findAll('button')
      .find((item) => item.text().includes('Confirm withdraw'))
    await confirm!.trigger('click')
    await flushPromises()

    expect(api.withdrawSubmission).toHaveBeenCalledWith('provider', 'org.example.provider', '2.0.0')
  })

  it('stays hidden outside an authenticated server session', async () => {
    authState.state = 'local'
    api.listSubmissions.mockResolvedValue([pending])

    const wrapper = mountPanel()
    await flushPromises()

    expect(wrapper.text()).toBe('')
    expect(api.listSubmissions).not.toHaveBeenCalled()
  })
})
