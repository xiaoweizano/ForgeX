import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as systemApi from '@/api/system'
import OrganizationTemplatePanel from '@/components/OrganizationTemplatePanel.vue'

const authState = { isAdmin: true }

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => authState,
}))

vi.mock('@/api/system', () => ({
  getOrganizationTemplate: vi.fn(),
  updateOrganizationTemplate: vi.fn(),
}))

const api = vi.mocked(systemApi)

function mountPanel(): ReturnType<typeof mount> {
  return mount(OrganizationTemplatePanel, {
    global: { plugins: [ElementPlus] },
  })
}

describe('OrganizationTemplatePanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.isAdmin = true
  })

  it('renders configured organization files in an editable list', async () => {
    api.getOrganizationTemplate.mockResolvedValue([
      { path: 'docs/CODEOWNERS', content: '* @acme/team\n' },
    ])

    const wrapper = mountPanel()
    await flushPromises()

    expect(
      (wrapper.find('input[aria-label="Organization file 1 path"]').element as HTMLInputElement)
        .value,
    ).toBe('docs/CODEOWNERS')
    expect(
      (
        wrapper.find('textarea[aria-label="Organization file 1 content"]')
          .element as HTMLTextAreaElement
      ).value,
    ).toBe('* @acme/team\n')
    expect(wrapper.text()).toContain('1 file(s)')
  })

  it('adds, saves and reloads files', async () => {
    api.getOrganizationTemplate.mockResolvedValue([])
    api.updateOrganizationTemplate.mockResolvedValue([
      { path: 'docs/CODEOWNERS', content: '* @acme/team\n' },
    ])

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Add file'))!
      .trigger('click')
    await wrapper.find('input[aria-label="Organization file 1 path"]').setValue('docs/CODEOWNERS')
    await wrapper
      .find('textarea[aria-label="Organization file 1 content"]')
      .setValue('* @acme/team\n')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save organization template'))!
      .trigger('click')
    await flushPromises()

    expect(api.updateOrganizationTemplate).toHaveBeenCalledWith([
      { path: 'docs/CODEOWNERS', content: '* @acme/team\n' },
    ])
    expect(wrapper.text()).toContain('Organization template updated.')
    expect(wrapper.text()).toContain('1 file(s)')
  })

  it('removes files before saving', async () => {
    api.getOrganizationTemplate.mockResolvedValue([{ path: 'a.txt', content: 'x' }])

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Remove'))!
      .trigger('click')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save organization template'))!
      .trigger('click')
    await flushPromises()

    expect(api.updateOrganizationTemplate).toHaveBeenCalledWith([])
  })

  it('surfaces backend validation errors', async () => {
    api.getOrganizationTemplate.mockResolvedValue([])
    api.updateOrganizationTemplate.mockRejectedValue({
      code: 'VALIDATION_FAILED',
      message: "Invalid organization template path '../escape.txt'.",
    })

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Add file'))!
      .trigger('click')
    await wrapper.find('input[aria-label="Organization file 1 path"]').setValue('../escape.txt')
    await wrapper.find('textarea[aria-label="Organization file 1 content"]').setValue('x')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save organization template'))!
      .trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('Invalid organization template path')
  })

  it('stays hidden for members', async () => {
    authState.isAdmin = false
    api.getOrganizationTemplate.mockResolvedValue([])

    const wrapper = mountPanel()
    await flushPromises()

    expect(wrapper.text()).toBe('')
    expect(api.getOrganizationTemplate).not.toHaveBeenCalled()
  })
})
