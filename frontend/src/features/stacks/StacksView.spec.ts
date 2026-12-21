import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as stacksApi from '@/api/stacks'
import type { GoldenPath } from '@/api/stacks'
import StacksView from '@/features/stacks/StacksView.vue'

const authState = { isAdmin: true }
const push = vi.fn()

vi.mock('vue-router', () => ({
  useRouter: () => ({ push }),
}))

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => authState,
}))

vi.mock('@/api/stacks', () => ({
  listStacks: vi.fn(),
  getStack: vi.fn(),
  saveStack: vi.fn(),
  deleteStack: vi.fn(),
}))

const api = vi.mocked(stacksApi)

const stack: GoldenPath = {
  id: 'spring-web-sa-token',
  name: 'Spring Boot Web + Sa-Token',
  description: 'Approved baseline',
  template: { id: 'org.forgex.template.spring-boot-web', versionRange: '1.x' },
  build: { system: 'maven' },
  capabilities: [
    {
      capability: 'authentication',
      selection: 'primary',
      provider: { id: 'org.forgex.auth.sa-token', versionRange: '1.x' },
      configuration: { tokenName: 'forge-token' },
    },
  ],
  parameters: { serverPort: 8080 },
  updatedAt: '2026-12-21T10:00:00Z',
  updatedBy: 'admin',
}

function mountView(): ReturnType<typeof mount> {
  return mount(StacksView, {
    global: { plugins: [ElementPlus] },
  })
}

describe('StacksView', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.isAdmin = true
  })

  it('renders approved stacks and opens the wizard from a stack', async () => {
    api.listStacks.mockResolvedValue([stack])

    const wrapper = mountView()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('Spring Boot Web + Sa-Token')
    expect(text).toContain('org.forgex.template.spring-boot-web@1.x')
    expect(text).toContain('authentication')
    expect(text).toContain('org.forgex.auth.sa-token@1.x')

    const use = wrapper.findAll('button').find((button) => button.text().includes('Use in wizard'))
    expect(use).toBeDefined()
    await use!.trigger('click')
    expect(push).toHaveBeenCalledWith({ path: '/create', query: { stack: 'spring-web-sa-token' } })
  })

  it('hides curation controls from members', async () => {
    authState.isAdmin = false
    api.listStacks.mockResolvedValue([stack])

    const wrapper = mountView()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('Spring Boot Web + Sa-Token')
    expect(text).not.toContain('New golden path')
    expect(text).not.toContain('Delete')
  })

  it('lets an administrator create a validated stack', async () => {
    api.listStacks.mockResolvedValue([])
    api.saveStack.mockResolvedValue(stack)

    const wrapper = mountView()
    await flushPromises()

    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('New golden path'))!
      .trigger('click')
    await wrapper.find('input[aria-label="Golden path id"]').setValue('spring-web-sa-token')
    await wrapper
      .find('input[aria-label="Golden path name"]')
      .setValue('Spring Boot Web + Sa-Token')
    await wrapper
      .find('input[aria-label="Template package id"]')
      .setValue('org.forgex.template.spring-boot-web')
    await wrapper
      .find('textarea[aria-label="Capabilities JSON"]')
      .setValue(JSON.stringify(stack.capabilities))
    await wrapper
      .find('textarea[aria-label="Parameters JSON"]')
      .setValue(JSON.stringify(stack.parameters))
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save golden path'))!
      .trigger('click')
    await flushPromises()

    expect(api.saveStack).toHaveBeenCalledWith('spring-web-sa-token', {
      name: 'Spring Boot Web + Sa-Token',
      description: '',
      template: { id: 'org.forgex.template.spring-boot-web', versionRange: '1.x' },
      build: { system: 'maven' },
      capabilities: stack.capabilities,
      parameters: stack.parameters,
    })
    expect(api.listStacks).toHaveBeenCalledTimes(2)
    expect(wrapper.text()).toContain('Golden path "Spring Boot Web + Sa-Token" saved.')
  })

  it('rejects malformed capability JSON before calling the backend', async () => {
    api.listStacks.mockResolvedValue([])

    const wrapper = mountView()
    await flushPromises()

    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('New golden path'))!
      .trigger('click')
    await wrapper.find('input[aria-label="Golden path id"]').setValue('stack')
    await wrapper.find('textarea[aria-label="Capabilities JSON"]').setValue('{not json')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save golden path'))!
      .trigger('click')
    await flushPromises()

    expect(api.saveStack).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('Capabilities is not valid JSON.')
  })

  it('requires confirmation before deleting a stack', async () => {
    api.listStacks.mockResolvedValue([stack])
    api.deleteStack.mockResolvedValue(undefined)

    const wrapper = mountView()
    await flushPromises()

    const del = wrapper.findAll('button').find((button) => button.text().trim() === 'Delete')
    await del!.trigger('click')
    expect(api.deleteStack).not.toHaveBeenCalled()

    const confirm = wrapper
      .findAll('button')
      .find((button) => button.text().includes('Confirm delete'))
    await confirm!.trigger('click')
    await flushPromises()
    expect(api.deleteStack).toHaveBeenCalledWith('spring-web-sa-token')
  })
})
