import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as systemApi from '@/api/system'
import type { CompatibilityMatrix } from '@/api/system'
import CompatibilityMatrixPanel from '@/components/CompatibilityMatrixPanel.vue'

const authState = { isAdmin: true }

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => authState,
}))

vi.mock('@/api/system', () => ({
  getCompatibilityMatrix: vi.fn(),
  updateCompatibilityMatrix: vi.fn(),
}))

const api = vi.mocked(systemApi)

const matrix: CompatibilityMatrix = {
  catalogVersion: '2026.12.2',
  allowedJava: ['21'],
  allowedBuildSystems: ['maven'],
  dependencyRanges: { 'spring-boot-starter-web': '3.5.x' },
  blockedFamilies: ['kotlin-gradle-service'],
  artifacts: [
    {
      key: 'spring-boot-starter-web',
      version: '3.5.16',
      license: 'Apache-2.0',
      orgRange: '3.5.x',
      compliant: true,
    },
    {
      key: 'caffeine',
      version: '3.2.4',
      license: 'Apache-2.0',
      orgRange: '4.x',
      compliant: false,
    },
  ],
}

function mountPanel(): ReturnType<typeof mount> {
  return mount(CompatibilityMatrixPanel, {
    global: { plugins: [ElementPlus] },
  })
}

describe('CompatibilityMatrixPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.isAdmin = true
  })

  it('renders the matrix and highlights artifacts outside the organization ranges', async () => {
    api.getCompatibilityMatrix.mockResolvedValue(matrix)

    const wrapper = mountPanel()
    await flushPromises()

    const inputs = wrapper.findAll('textarea')
    expect(inputs[0].element.value).toBe('21')
    expect(inputs[1].element.value).toBe('maven')
    expect(inputs[2].element.value).toBe('spring-boot-starter-web 3.5.x')
    expect(inputs[3].element.value).toBe('kotlin-gradle-service')
    const text = wrapper.text()
    expect(text).toContain('Matrix active')
    expect(text).toContain('1 outside the organization ranges')
    expect(text).toContain('caffeine')
  })

  it('saves the edited bounds', async () => {
    api.getCompatibilityMatrix.mockResolvedValue({ ...matrix, artifacts: [] })
    api.updateCompatibilityMatrix.mockResolvedValue(matrix)

    const wrapper = mountPanel()
    await flushPromises()

    const inputs = wrapper.findAll('textarea')
    await inputs[0].setValue('17\n21')
    await inputs[1].setValue('maven\ngradle')
    await inputs[2].setValue('spring-boot-starter-web 3.5.x\ncaffeine')
    await inputs[3].setValue('kotlin-gradle-service')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save matrix'))!
      .trigger('click')
    await flushPromises()

    expect(api.updateCompatibilityMatrix).toHaveBeenCalledWith({
      allowedJava: ['17', '21'],
      allowedBuildSystems: ['maven', 'gradle'],
      dependencyRanges: { 'spring-boot-starter-web': '3.5.x', caffeine: '*' },
      blockedFamilies: ['kotlin-gradle-service'],
    })
    expect(wrapper.text()).toContain('Compatibility matrix updated.')
  })

  it('surfaces backend validation errors', async () => {
    api.getCompatibilityMatrix.mockResolvedValue({ ...matrix, artifacts: [] })
    api.updateCompatibilityMatrix.mockRejectedValue({
      code: 'VALIDATION_FAILED',
      message: "Unknown compatibility-catalog key 'nope' (catalog 2026.12.2).",
    })

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper.findAll('textarea')[2].setValue('nope *')
    await wrapper
      .findAll('button')
      .find((button) => button.text().includes('Save matrix'))!
      .trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('Unknown compatibility-catalog key')
  })

  it('stays hidden for members', async () => {
    authState.isAdmin = false
    api.getCompatibilityMatrix.mockResolvedValue(matrix)

    const wrapper = mountPanel()
    await flushPromises()

    expect(wrapper.text()).toBe('')
    expect(api.getCompatibilityMatrix).not.toHaveBeenCalled()
  })
})
