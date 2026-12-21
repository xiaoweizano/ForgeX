import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as systemApi from '@/api/system'
import PackagePolicyPanel from '@/components/PackagePolicyPanel.vue'

const authState = { isAdmin: true }

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => authState,
}))

vi.mock('@/api/system', () => ({
  getPackagePolicy: vi.fn(),
  updatePackagePolicy: vi.fn(),
  getPolicyReport: vi.fn(),
}))

const api = vi.mocked(systemApi)

const emptyReport = {
  policyEnabled: false,
  catalogVersion: '2026.12.2',
  generatedAt: '2026-12-21T10:00:00Z',
  providers: { total: 1, approved: 1, blocked: 0 },
  templates: { total: 2, approved: 2, blocked: 0 },
  dependencies: { total: 4, approved: 4, blocked: 0 },
  items: [],
  violations: [],
}

const emptyPolicy = {
  enabled: false,
  providers: {},
  templates: {},
  dependencies: {},
  allowedLicenses: [],
}

function mountPanel(): ReturnType<typeof mount> {
  return mount(PackagePolicyPanel, {
    global: { plugins: [ElementPlus] },
  })
}

describe('PackagePolicyPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.isAdmin = true
    api.getPolicyReport.mockResolvedValue(emptyReport)
  })

  it('renders the current allowlists one package per line', async () => {
    api.getPackagePolicy.mockResolvedValue({
      enabled: true,
      providers: { 'org.forgex.auth.sa-token': '^1.0.0' },
      templates: { 'org.forgex.template.spring-boot-web': '*' },
      dependencies: { 'spring-boot-starter-web': '3.5.x' },
      allowedLicenses: ['Apache-2.0', 'MIT'],
    })

    const wrapper = mountPanel()
    await flushPromises()

    const inputs = wrapper.findAll('textarea')
    expect(inputs).toHaveLength(4)
    expect(inputs[0].element.value).toBe('org.forgex.auth.sa-token ^1.0.0')
    expect(inputs[1].element.value).toBe('org.forgex.template.spring-boot-web *')
    expect(inputs[2].element.value).toBe('spring-boot-starter-web 3.5.x')
    expect(inputs[3].element.value).toBe('Apache-2.0\nMIT')
    expect(wrapper.text()).toContain('Policy active')
  })

  it('saves the edited allowlists and surfaces the saved state', async () => {
    api.getPackagePolicy.mockResolvedValue(emptyPolicy)
    api.updatePackagePolicy.mockResolvedValue({
      enabled: true,
      providers: { 'org.forgex.auth.sa-token': '1.x' },
      templates: {},
      dependencies: {},
      allowedLicenses: [],
    })

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper.findAll('textarea')[0].setValue('org.forgex.auth.sa-token 1.x')
    const save = wrapper.findAll('button').find((button) => button.text().includes('Save policy'))
    expect(save).toBeDefined()
    await save!.trigger('click')
    await flushPromises()

    expect(api.updatePackagePolicy).toHaveBeenCalledWith({
      providers: { 'org.forgex.auth.sa-token': '1.x' },
      templates: {},
      dependencies: {},
      allowedLicenses: [],
    })
    expect(wrapper.text()).toContain('Saved.')
  })

  it('treats a bare package id as any version', async () => {
    api.getPackagePolicy.mockResolvedValue(emptyPolicy)
    api.updatePackagePolicy.mockResolvedValue(emptyPolicy)

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper.findAll('textarea')[1].setValue('org.forgex.template.java-basic')
    const save = wrapper.findAll('button').find((button) => button.text().includes('Save policy'))
    await save!.trigger('click')
    await flushPromises()

    expect(api.updatePackagePolicy).toHaveBeenCalledWith({
      providers: {},
      templates: { 'org.forgex.template.java-basic': '*' },
      dependencies: {},
      allowedLicenses: [],
    })
  })

  it('saves dependency allowlists and allowed licenses', async () => {
    api.getPackagePolicy.mockResolvedValue(emptyPolicy)
    api.updatePackagePolicy.mockResolvedValue({
      enabled: true,
      providers: {},
      templates: {},
      dependencies: { 'spring-boot-starter-web': '3.5.x' },
      allowedLicenses: ['Apache-2.0'],
    })

    const wrapper = mountPanel()
    await flushPromises()

    const inputs = wrapper.findAll('textarea')
    await inputs[2].setValue('spring-boot-starter-web 3.5.x')
    await inputs[3].setValue('Apache-2.0\n')
    const save = wrapper.findAll('button').find((button) => button.text().includes('Save policy'))
    await save!.trigger('click')
    await flushPromises()

    expect(api.updatePackagePolicy).toHaveBeenCalledWith({
      providers: {},
      templates: {},
      dependencies: { 'spring-boot-starter-web': '3.5.x' },
      allowedLicenses: ['Apache-2.0'],
    })
  })

  it('surfaces backend validation errors', async () => {
    api.getPackagePolicy.mockResolvedValue(emptyPolicy)
    api.updatePackagePolicy.mockRejectedValue({
      code: 'VALIDATION_FAILED',
      message: "Unknown compatibility-catalog key 'nope' (catalog 2026.12.2).",
    })

    const wrapper = mountPanel()
    await flushPromises()

    await wrapper.findAll('textarea')[2].setValue('nope *')
    const save = wrapper.findAll('button').find((button) => button.text().includes('Save policy'))
    await save!.trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('Unknown compatibility-catalog key')
  })

  it('renders the compliance report with violations and refreshes it after save', async () => {
    api.getPackagePolicy.mockResolvedValue({
      enabled: true,
      providers: { 'org.forgex.auth.sa-token': '*' },
      templates: {},
      dependencies: {},
      allowedLicenses: [],
    })
    api.updatePackagePolicy.mockResolvedValue({
      enabled: true,
      providers: { 'org.forgex.auth.sa-token': '*' },
      templates: {},
      dependencies: {},
      allowedLicenses: [],
    })
    api.getPolicyReport.mockResolvedValue({
      ...emptyReport,
      policyEnabled: true,
      templates: { total: 2, approved: 1, blocked: 1 },
      violations: [
        {
          kind: 'template',
          id: 'org.forgex.template.java-basic',
          version: '1.0.0',
          license: 'Apache-2.0',
          approved: false,
          code: 'TEMPLATE_NOT_APPROVED',
          reason:
            "Template 'org.forgex.template.java-basic' is not approved by the organization package policy.",
        },
      ],
    })

    const wrapper = mountPanel()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('Compliance report')
    expect(text).toContain('1 violations')
    expect(text).toContain('TEMPLATE_NOT_APPROVED')
    expect(text).toContain('org.forgex.template.java-basic@1.0.0')
    expect(text).toContain('Templates 1/2 approved · 1 blocked')
    expect(api.getPolicyReport).toHaveBeenCalledTimes(1)

    const save = wrapper.findAll('button').find((button) => button.text().includes('Save policy'))
    await save!.trigger('click')
    await flushPromises()
    expect(api.getPolicyReport).toHaveBeenCalledTimes(2)
  })

  it('stays hidden for members', async () => {
    authState.isAdmin = false
    api.getPackagePolicy.mockResolvedValue(emptyPolicy)

    const wrapper = mountPanel()
    await flushPromises()

    expect(wrapper.text()).toBe('')
    expect(api.getPackagePolicy).not.toHaveBeenCalled()
  })
})
