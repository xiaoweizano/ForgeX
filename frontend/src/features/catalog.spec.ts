import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import * as catalogApi from '@/api/catalog'
import type { Page, ProviderSummary, TemplateSummary } from '@/api/catalog-types'
import TemplatesView from '@/features/templates/TemplatesView.vue'
import ProvidersView from '@/features/providers/ProvidersView.vue'
import CapabilitiesView from '@/features/capabilities/CapabilitiesView.vue'

vi.mock('@/api/catalog', () => ({
  listTemplates: vi.fn(),
  listProviders: vi.fn(),
  listTemplateVersions: vi.fn(),
  listProviderVersions: vi.fn(),
  listCapabilities: vi.fn(),
  listProjectFamilies: vi.fn(),
  getCompatibility: vi.fn(),
}))

const api = vi.mocked(catalogApi)

const templatePage: Page<TemplateSummary> = {
  items: [
    {
      id: 'org.forgex.template.spring-boot-web',
      name: 'Spring Boot Web',
      version: '1.0.0',
      description: 'Baseline Spring Boot web application template.',
      projectKind: 'spring-boot-web',
      buildSystems: ['maven'],
      providesCapabilities: ['web'],
      lifecycleStatus: 'ENABLED',
      trustLevel: 'OFFICIAL',
      installedVersions: 1,
      updateAvailable: false,
    },
  ],
  page: { number: 1, size: 12, totalItems: 1, totalPages: 1 },
}

const providerPage: Page<ProviderSummary> = {
  items: [
    {
      id: 'org.forgex.auth.sa-token',
      name: 'Sa-Token Authentication',
      version: '1.0.0',
      description: 'Token validation and session management.',
      category: 'identity',
      capabilities: ['authentication'],
      lifecycleStatus: 'ENABLED',
      trustLevel: 'OFFICIAL',
      installedVersions: 1,
      updateAvailable: false,
    },
  ],
  page: { number: 1, size: 12, totalItems: 1, totalPages: 1 },
}

function mountPage(component: typeof TemplatesView | typeof ProvidersView) {
  return mount(component, {
    global: {
      plugins: [createPinia(), ElementPlus],
    },
  })
}

describe('catalog views', () => {
  beforeEach(() => {
    vi.resetAllMocks()
  })

  it('renders enabled templates from the catalog', async () => {
    api.listTemplates.mockResolvedValue(templatePage)
    const wrapper = mountPage(TemplatesView)
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('Spring Boot Web')
    expect(text).toContain('org.forgex.template.spring-boot-web@1.0.0')
    expect(text).toContain('Official')
    expect(text).toContain('spring-boot-web · maven')
  })

  it('renders an empty state when no templates match', async () => {
    api.listTemplates.mockResolvedValue({
      items: [],
      page: { number: 1, size: 12, totalItems: 0, totalPages: 0 },
    })
    const wrapper = mountPage(TemplatesView)
    await flushPromises()

    expect(wrapper.text()).toContain('No templates match')
  })

  it('renders providers with trust and capability chips', async () => {
    api.listProviders.mockResolvedValue(providerPage)
    const wrapper = mountPage(ProvidersView)
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('Sa-Token Authentication')
    expect(text).toContain('authentication')
    expect(text).toContain('identity')
  })

  it('renders the capability taxonomy with selection rules', async () => {
    api.listCapabilities.mockResolvedValue({
      items: [
        {
          id: 'authentication',
          name: 'Authentication',
          description: 'Verifies user identity and manages token or session lifecycle.',
          domain: 'identity',
          status: 'active',
          satisfaction: 'provider-only',
          selection: { singlePrimary: true, allowSupporting: true },
          standardFeatures: ['login', 'logout'],
          baselineFeatures: ['login', 'logout', 'token-validation', 'session-management'],
          release: 'V1',
        },
      ],
      page: { number: 1, size: 24, totalItems: 1, totalPages: 1 },
    })
    const wrapper = mount(CapabilitiesView, {
      global: { plugins: [createPinia(), ElementPlus] },
    })
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('Authentication')
    expect(text).toContain('provider-only')
    expect(text).toContain('one primary')
    expect(text).toContain('supporting allowed')
    expect(text).toContain('token-validation')
  })

  it('renders an empty capability state', async () => {
    api.listCapabilities.mockResolvedValue({
      items: [],
      page: { number: 1, size: 24, totalItems: 0, totalPages: 0 },
    })
    const wrapper = mount(CapabilitiesView, {
      global: { plugins: [createPinia(), ElementPlus] },
    })
    await flushPromises()
    expect(wrapper.text()).toContain('No capabilities match')
  })

  it('shows an actionable error state when the catalog fails', async () => {
    api.listProviders.mockRejectedValue({
      code: 'NETWORK_ERROR',
      message: 'Cannot reach the ForgeX API.',
    })
    const wrapper = mountPage(ProvidersView)
    await flushPromises()

    expect(wrapper.find('[role="alert"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('The catalog is unavailable')
    expect(wrapper.text()).toContain('Retry')
  })
})

describe('catalog discovery filters', () => {
  beforeEach(() => {
    vi.resetAllMocks()
  })

  it('sends publisher and license filters and shows metadata on cards', async () => {
    api.listTemplates.mockResolvedValue({
      ...templatePage,
      items: [
        {
          ...templatePage.items[0],
          metadata: {
            license: 'Apache-2.0',
            publisherId: 'com.acme.publishing',
            deprecationStatus: 'deprecated',
            deprecationMessage: 'Use the newer template.',
            replacementId: 'org.forgex.template.spring-boot-web-v2',
          },
        },
      ],
    })
    const wrapper = mountPage(TemplatesView)
    await flushPromises()

    expect(wrapper.text()).toContain('com.acme.publishing · Apache-2.0')
    expect(wrapper.text()).toContain('DEPRECATED → org.forgex.template.spring-boot-web-v2')

    await wrapper.find('input[aria-label="Filter by publisher"]').setValue('com.acme.publishing')
    await wrapper.find('input[aria-label="Filter by license"]').setValue('Apache-2.0')
    await flushPromises()

    expect(api.listTemplates).toHaveBeenLastCalledWith(
      expect.objectContaining({ publisher: 'com.acme.publishing', license: 'Apache-2.0' }),
    )
  })

  it('sends the tag filter and renders discovery tags on cards', async () => {
    api.listTemplates.mockResolvedValue({
      ...templatePage,
      items: [
        {
          ...templatePage.items[0],
          metadata: { license: 'Apache-2.0', tags: ['api', 'spring-boot'] },
        },
      ],
    })
    const wrapper = mountPage(TemplatesView)
    await flushPromises()

    expect(wrapper.text()).toContain('#api')
    expect(wrapper.text()).toContain('#spring-boot')

    await wrapper.find('input[aria-label="Filter by tag"]').setValue('  api  ')
    await flushPromises()

    expect(api.listTemplates).toHaveBeenLastCalledWith(expect.objectContaining({ tag: 'api' }))
  })

  it('sends the tag filter on the providers page', async () => {
    api.listProviders.mockResolvedValue(providerPage)
    const wrapper = mountPage(ProvidersView)
    await flushPromises()

    await wrapper.find('input[aria-label="Filter by tag"]').setValue('auth')
    await flushPromises()

    expect(api.listProviders).toHaveBeenLastCalledWith(expect.objectContaining({ tag: 'auth' }))
  })

  it('loads project kinds from the compatibility catalog and keeps the hint list on failure', async () => {
    api.listTemplates.mockResolvedValue(templatePage)
    api.listProjectFamilies.mockResolvedValue([
      {
        id: 'java-basic',
        buildSystem: 'maven',
        status: 'declared',
        templateId: 'org.forgex.template.java-basic',
        templateVersion: '1.0.0',
        buildCommand: ['mvn', '-B', 'verify'],
      },
      {
        id: 'kotlin-gradle-service',
        buildSystem: 'gradle',
        status: 'verified',
        templateId: 'org.forgex.template.kotlin-gradle-service',
        templateVersion: '1.0.0',
        buildCommand: ['gradle', 'build'],
      },
    ])
    const wrapper = mountPage(TemplatesView)
    await flushPromises()

    const kinds = wrapper
      .findAll('select[aria-label="Project kind"] option')
      .map((option) => option.text())
    expect(kinds).toContain('java-basic')
    expect(kinds).toContain('kotlin-gradle-service')

    api.listProjectFamilies.mockRejectedValue({ code: 'NETWORK_ERROR', message: 'down' })
    const fallback = mountPage(TemplatesView)
    await flushPromises()

    expect(
      fallback
        .findAll('select[aria-label="Project kind"] option')
        .map((option) => option.text()),
    ).toContain('spring-boot-web')
  })
})
