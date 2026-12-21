import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as publishersApi from '@/api/publishers'
import type { PublisherEntry } from '@/api/publishers'
import PublishersView from '@/features/publishers/PublishersView.vue'

const authState = { isAdmin: true }

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => authState,
}))

vi.mock('@/api/publishers', () => ({
  listPublishers: vi.fn(),
  savePublisher: vi.fn(),
  deletePublisher: vi.fn(),
}))

const api = vi.mocked(publishersApi)

const publisher: PublisherEntry = {
  publisherId: 'com.acme.publishing',
  displayName: 'Acme Publishing',
  description: 'Core packages',
  homepage: 'https://acme.example',
  contactEmail: 'team@acme.example',
  keyRegistered: true,
  providerPackages: 2,
  templatePackages: 1,
  updatedAt: '2026-12-21T10:00:00Z',
  updatedBy: 'admin',
}

function mountView(): ReturnType<typeof mount> {
  return mount(PublishersView, {
    global: { plugins: [ElementPlus] },
  })
}

describe('PublishersView', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.isAdmin = true
  })

  it('renders the publisher directory with key status and package counts', async () => {
    api.listPublishers.mockResolvedValue([publisher])

    const wrapper = mountView()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('Acme Publishing')
    expect(text).toContain('com.acme.publishing')
    expect(text).toContain('Key registered')
    expect(text).toContain('2 provider(s) · 1 template(s)')
    expect(text).toContain('team@acme.example')
  })

  it('lets an administrator create a publisher profile', async () => {
    api.listPublishers.mockResolvedValue([])
    api.savePublisher.mockResolvedValue(publisher)

    const wrapper = mountView()
    await flushPromises()

    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('New publisher'))!
      .trigger('click')
    await wrapper.find('input[aria-label="Publisher id"]').setValue('com.acme.publishing')
    await wrapper.find('input[aria-label="Publisher display name"]').setValue('Acme Publishing')
    await wrapper.find('input[aria-label="Publisher homepage"]').setValue('https://acme.example')
    await wrapper.find('input[aria-label="Publisher contact email"]').setValue('team@acme.example')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save publisher'))!
      .trigger('click')
    await flushPromises()

    expect(api.savePublisher).toHaveBeenCalledWith('com.acme.publishing', {
      displayName: 'Acme Publishing',
      description: '',
      homepage: 'https://acme.example',
      contactEmail: 'team@acme.example',
    })
    expect(wrapper.text()).toContain('Publisher "Acme Publishing" saved.')
  })

  it('surfaces backend validation errors', async () => {
    api.listPublishers.mockResolvedValue([])
    api.savePublisher.mockRejectedValue({
      code: 'VALIDATION_FAILED',
      message: 'homepage must be an https URL (http is accepted for localhost only).',
    })

    const wrapper = mountView()
    await flushPromises()

    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('New publisher'))!
      .trigger('click')
    await wrapper.find('input[aria-label="Publisher id"]').setValue('com.acme.publishing')
    await wrapper.find('input[aria-label="Publisher display name"]').setValue('Acme')
    await wrapper.find('input[aria-label="Publisher homepage"]').setValue('http://acme.example')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save publisher'))!
      .trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('homepage must be an https URL')
  })

  it('requires confirmation before deleting a profile', async () => {
    api.listPublishers.mockResolvedValue([publisher])
    api.deletePublisher.mockResolvedValue(undefined)

    const wrapper = mountView()
    await flushPromises()

    await wrapper
      .findAll('button')
      .find((button) => button.text().trim() === 'Delete')!
      .trigger('click')
    expect(api.deletePublisher).not.toHaveBeenCalled()
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Confirm delete'))!
      .trigger('click')
    await flushPromises()

    expect(api.deletePublisher).toHaveBeenCalledWith('com.acme.publishing')
  })

  it('hides curation controls from members', async () => {
    authState.isAdmin = false
    api.listPublishers.mockResolvedValue([publisher])

    const wrapper = mountView()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('Acme Publishing')
    expect(text).not.toContain('New publisher')
    expect(text).not.toContain('Delete')
  })
})
