import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import * as reviewsApi from '@/api/reviews'
import type { CommunityReview } from '@/api/reviews'
import { useAuthStore } from '@/stores/auth'
import PackageReviewsPanel from '@/components/PackageReviewsPanel.vue'

vi.mock('@/api/reviews', () => ({
  listReviews: vi.fn(),
  saveReview: vi.fn(),
  deleteOwnReview: vi.fn(),
  moderateReview: vi.fn(),
}))

const api = vi.mocked(reviewsApi)

function review(overrides: Partial<CommunityReview> & Pick<CommunityReview, 'author' | 'rating'>): CommunityReview {
  return {
    id: `rev-${overrides.author}`,
    packageType: 'provider',
    packageId: 'org.example.provider',
    comment: '',
    createdAt: '2026-12-20T09:00:00Z',
    updatedAt: '2026-12-20T09:00:00Z',
    ...overrides,
  }
}

async function mountPanel(role: 'ADMIN' | 'MEMBER', username = 'reviewer-1') {
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.state = 'authenticated'
  auth.username = username
  auth.role = role
  const wrapper = mount(PackageReviewsPanel, {
    props: {
      type: 'provider' as const,
      typeLabel: 'provider',
      packageId: 'org.example.provider',
      title: 'Example Provider',
    },
    global: { plugins: [pinia, ElementPlus] },
  })
  await flushPromises()
  return wrapper
}

describe('PackageReviewsPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('renders reviews with the aggregate summary', async () => {
    api.listReviews.mockResolvedValue({
      items: [
        review({ author: 'reviewer-1', rating: 4, comment: 'Solid overall.' }),
        review({ author: 'reviewer-2', rating: 5, comment: 'Great docs.' }),
      ],
      summary: { count: 2, averageRating: 4.5 },
    })
    const wrapper = await mountPanel('MEMBER')

    const text = wrapper.text()
    expect(text).toContain('★ 4.5 · 2 reviews')
    expect(text).toContain('reviewer-1')
    expect(text).toContain('Solid overall.')
    expect(text).toContain('★★★★☆')
    expect(text).toContain('your review')
    // Members see no moderation controls.
    expect(wrapper.text()).not.toContain('Remove')
  })

  it('shows the empty state when the package has no reviews', async () => {
    api.listReviews.mockResolvedValue({ items: [], summary: { count: 0, averageRating: null } })
    const wrapper = await mountPanel('MEMBER')

    expect(wrapper.text()).toContain('No reviews yet.')
    expect(wrapper.find('form.review-form').exists()).toBe(true)
  })

  it('submits a new review and reloads', async () => {
    api.listReviews.mockResolvedValue({ items: [], summary: { count: 0, averageRating: null } })
    api.saveReview.mockResolvedValue(review({ author: 'reviewer-1', rating: 4, comment: 'Nice.' }))
    const wrapper = await mountPanel('MEMBER')

    await wrapper.find('select#review-rating').setValue('4')
    await wrapper.find('textarea[aria-label="Review comment"]').setValue('Nice.')
    await wrapper.find('form.review-form').trigger('submit.prevent')
    await flushPromises()

    expect(api.saveReview).toHaveBeenCalledWith('provider', 'org.example.provider', 4, 'Nice.')
    expect(wrapper.emitted('changed')).toEqual([['org.example.provider']])
    expect(api.listReviews).toHaveBeenCalledTimes(2)
  })

  it('lets members delete only their own review', async () => {
    api.listReviews.mockResolvedValue({
      items: [review({ author: 'reviewer-1', rating: 3 })],
      summary: { count: 1, averageRating: 3 },
    })
    api.deleteOwnReview.mockResolvedValue(undefined)
    const wrapper = await mountPanel('MEMBER')

    const deleteOwn = wrapper
      .findAll('button')
      .find((button) => button.text() === 'Delete my review')
    await deleteOwn!.trigger('click')
    await flushPromises()

    expect(api.deleteOwnReview).toHaveBeenCalledWith('provider', 'org.example.provider')
    expect(wrapper.emitted('changed')).toEqual([['org.example.provider']])
  })

  it('offers moderation removal to administrators only', async () => {
    api.listReviews.mockResolvedValue({
      items: [review({ author: 'someone-else', rating: 1, comment: 'Spam.' })],
      summary: { count: 1, averageRating: 1 },
    })
    api.moderateReview.mockResolvedValue(undefined)
    const wrapper = await mountPanel('ADMIN', 'admin')

    const remove = wrapper.findAll('button').find((b) => b.text().includes('Remove'))
    expect(remove).toBeDefined()
    // First click arms the confirmation.
    await remove!.trigger('click')
    expect(api.moderateReview).not.toHaveBeenCalled()
    await remove!.trigger('click')
    await flushPromises()

    expect(api.moderateReview).toHaveBeenCalledWith('rev-someone-else')
    expect(wrapper.emitted('changed')).toEqual([['org.example.provider']])
  })
})
