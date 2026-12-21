import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as packagesApi from '@/api/packages'
import type { PendingReview } from '@/api/packages'
import PackageReviewPanel from '@/components/PackageReviewPanel.vue'

const authState = { state: 'authenticated', isAdmin: true }

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => authState,
}))

vi.mock('@/api/packages', () => ({
  listPendingReviews: vi.fn(),
  approveReview: vi.fn(),
  rejectReview: vi.fn(),
}))

const api = vi.mocked(packagesApi)

const pending: PendingReview = {
  type: 'provider',
  instanceId: '01PENDING0000000000000001',
  packageId: 'org.example.provider',
  version: '2.0.0',
  name: 'Example Provider',
  trustLevel: 'UNTRUSTED',
  visibility: 'PRIVATE',
  installedBy: 'team-member',
  createdAt: '2026-12-21T09:00:00Z',
}

function mountPanel(): ReturnType<typeof mount> {
  return mount(PackageReviewPanel, {
    props: { type: 'provider', typeLabel: 'provider' },
    global: { plugins: [ElementPlus] },
  })
}

describe('PackageReviewPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.state = 'authenticated'
    authState.isAdmin = true
  })

  it('lists pending versions with their submitter for administrators', async () => {
    api.listPendingReviews.mockResolvedValue([
      pending,
      { ...pending, instanceId: 'TEMPLATE', type: 'template', packageId: 'org.example.template' },
    ])

    const wrapper = mountPanel()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('org.example.provider@2.0.0')
    expect(text).toContain('team-member')
    expect(text).toContain('PRIVATE')
    expect(text).not.toContain('org.example.template')
  })

  it('approves a pending version and reloads the queue', async () => {
    api.listPendingReviews.mockResolvedValue([pending])
    api.approveReview.mockResolvedValue({})

    const wrapper = mountPanel()
    await flushPromises()

    const approve = wrapper.findAll('button').find((item) => item.text().includes('Approve'))
    expect(approve).toBeDefined()
    await approve!.trigger('click')
    await flushPromises()

    expect(api.approveReview).toHaveBeenCalledWith('provider', 'org.example.provider', '2.0.0')
    expect(api.listPendingReviews).toHaveBeenCalledTimes(2)
  })

  it('stays hidden for members', async () => {
    authState.isAdmin = false
    api.listPendingReviews.mockResolvedValue([pending])

    const wrapper = mountPanel()
    await flushPromises()

    expect(wrapper.text()).toBe('')
    expect(api.listPendingReviews).not.toHaveBeenCalled()
  })
})
