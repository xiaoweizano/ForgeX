import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as systemApi from '@/api/system'
import DependencyMirrorPanel from '@/components/DependencyMirrorPanel.vue'

const authState = { isAdmin: true }

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => authState,
}))

vi.mock('@/api/system', () => ({
  getDependencyMirrors: vi.fn(),
  updateDependencyMirrors: vi.fn(),
}))

const api = vi.mocked(systemApi)

function mountPanel(): ReturnType<typeof mount> {
  return mount(DependencyMirrorPanel, {
    global: { plugins: [ElementPlus] },
  })
}

describe('DependencyMirrorPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.isAdmin = true
  })

  it('renders configured mirrors one per line', async () => {
    api.getDependencyMirrors.mockResolvedValue([
      { id: 'acme', url: 'https://repo.acme.example/repository/maven-public' },
    ])

    const wrapper = mountPanel()
    await flushPromises()

    expect(
      (wrapper.find('textarea[aria-label="Dependency mirrors"]').element as HTMLTextAreaElement)
        .value,
    ).toBe('acme https://repo.acme.example/repository/maven-public')
    expect(wrapper.text()).toContain('1 mirror(s)')
  })

  it('saves edited mirrors and shows the updated state', async () => {
    api.getDependencyMirrors.mockResolvedValue([])
    api.updateDependencyMirrors.mockResolvedValue([
      { id: 'acme', url: 'https://repo.acme.example/maven' },
      { id: 'zeta', url: 'https://repo.zeta.example/maven' },
    ])

    const wrapper = mountPanel()
    await flushPromises()
    expect(wrapper.text()).toContain('No mirrors')

    await wrapper
      .find('textarea[aria-label="Dependency mirrors"]')
      .setValue('zeta https://repo.zeta.example/maven\nacme https://repo.acme.example/maven')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save mirrors'))!
      .trigger('click')
    await flushPromises()

    expect(api.updateDependencyMirrors).toHaveBeenCalledWith([
      { id: 'zeta', url: 'https://repo.zeta.example/maven' },
      { id: 'acme', url: 'https://repo.acme.example/maven' },
    ])
    expect(wrapper.text()).toContain('Dependency mirrors updated.')
    expect(wrapper.text()).toContain('2 mirror(s)')
  })

  it('rejects malformed lines before calling the backend', async () => {
    api.getDependencyMirrors.mockResolvedValue([])

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper.find('textarea[aria-label="Dependency mirrors"]').setValue('only-an-id')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save mirrors'))!
      .trigger('click')
    await flushPromises()

    expect(api.updateDependencyMirrors).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('Each line needs')
  })

  it('surfaces backend validation errors', async () => {
    api.getDependencyMirrors.mockResolvedValue([])
    api.updateDependencyMirrors.mockRejectedValue({
      code: 'VALIDATION_FAILED',
      message:
        "Mirror URL for 'acme' must be a plain http(s) URL without credentials, query or fragment.",
    })

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper
      .find('textarea[aria-label="Dependency mirrors"]')
      .setValue('acme https://user:pw@repo.example/maven')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save mirrors'))!
      .trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('plain http(s) URL')
  })

  it('stays hidden for members', async () => {
    authState.isAdmin = false
    api.getDependencyMirrors.mockResolvedValue([])

    const wrapper = mountPanel()
    await flushPromises()

    expect(wrapper.text()).toBe('')
    expect(api.getDependencyMirrors).not.toHaveBeenCalled()
  })
})
