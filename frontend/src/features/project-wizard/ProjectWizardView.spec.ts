import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as catalogApi from '@/api/catalog'
import * as generationApi from '@/api/generation'
import * as profilesApi from '@/api/profiles'
import * as stacksApi from '@/api/stacks'
import type { GenerationJob, ResolutionResult } from '@/api/generation-types'
import ProjectWizardView from '@/features/project-wizard/ProjectWizardView.vue'

vi.mock('@/api/catalog', () => ({
  listTemplates: vi.fn(),
  listCapabilities: vi.fn(),
  listProviders: vi.fn(),
  getCompatibility: vi.fn(),
  getProviderConfigurationSchema: vi.fn(),
  getTemplateParametersSchema: vi.fn(),
}))

vi.mock('@/api/generation', () => ({
  resolveGeneration: vi.fn(),
  createGeneration: vi.fn(),
  getGeneration: vi.fn(),
  getGenerationPreview: vi.fn(),
  downloadGeneration: vi.fn((id: string) => `/api/v1/generations/${id}/download`),
}))

vi.mock('@/api/profiles', () => ({
  listProfiles: vi.fn(),
  createProfile: vi.fn(),
  getProfile: vi.fn(),
  updateProfile: vi.fn(),
  deleteProfile: vi.fn(),
  importProfile: vi.fn(),
  profileExportUrl: vi.fn((id: string) => `/api/v1/projects/${id}/export`),
  shareProfile: vi.fn(),
  cloneProfile: vi.fn(),
}))

vi.mock('@/api/stacks', () => ({
  getStack: vi.fn(),
}))

const stackApi = vi.mocked(stacksApi)

const api = vi.mocked(catalogApi)
const genApi = vi.mocked(generationApi)
const profApi = vi.mocked(profilesApi)

const template = {
  id: 'org.forgex.template.spring-boot-web',
  name: 'Spring Boot Web',
  version: '1.0.0',
  description: 'Web service skeleton with slots.',
  projectKind: 'spring-boot-web',
  buildSystems: ['maven'],
  providesCapabilities: ['web', 'validation', 'unified-response', 'exception-handling', 'trace-id'],
  lifecycleStatus: 'ENABLED' as const,
  trustLevel: 'OFFICIAL' as const,
  installedVersions: 1,
  updateAvailable: false,
}

const dotnetTemplate = {
  id: 'org.forgex.template.dotnet-web-api',
  name: '.NET Web API',
  version: '1.0.0',
  description: 'ASP.NET Core minimal API with JSON endpoints.',
  projectKind: 'dotnet-web-api',
  buildSystems: ['dotnet'],
  providesCapabilities: [],
  lifecycleStatus: 'ENABLED' as const,
  trustLevel: 'OFFICIAL' as const,
  installedVersions: 1,
  updateAvailable: false,
}

const capability = (overrides: Record<string, unknown>) => ({
  id: 'authentication',
  name: 'Authentication',
  description: 'Login, logout and token validation.',
  domain: 'identity',
  status: 'active' as const,
  satisfaction: 'provider-only' as const,
  selection: { singlePrimary: true, allowSupporting: false },
  standardFeatures: [],
  baselineFeatures: ['login', 'logout', 'token-validation'],
  release: 'v1',
  ...overrides,
})

const capabilities = [
  capability({}),
  capability({
    id: 'database',
    name: 'Database',
    description: 'Relational database access.',
    domain: 'database',
    satisfaction: 'provider-or-template',
    selection: { singlePrimary: false, allowSupporting: true },
  }),
  capability({
    id: 'cache',
    name: 'Cache',
    description: 'Distributed or in-process caching.',
    domain: 'cache',
  }),
]

const provider = {
  id: 'org.forgex.auth.sa-token',
  name: 'Sa-Token Authentication',
  version: '1.0.0',
  description: 'Session-based authentication.',
  category: 'identity',
  capabilities: ['authentication'],
  lifecycleStatus: 'ENABLED' as const,
  trustLevel: 'OFFICIAL' as const,
  installedVersions: 1,
  updateAvailable: false,
}

const compatibility = {
  catalogVersion: '2026.12.3',
  updatedAt: '2026-12-25',
  platform: {
    forgeXVersion: '0.1.0-SNAPSHOT',
    java: { required: '21', tested: ['21.0.7'] },
    build: {
      maven: { supported: ['3.9.x'], tested: ['3.9.16'] },
      gradle: { supported: ['8.14.x'], tested: ['8.14.2'] },
    },
    kotlin: { supported: ['2.1.x'], tested: ['2.1.21'] },
    dotnet: { supported: ['10.x'], tested: ['10.0.405'] },
    buildSystemPins: {
      maven: { supported: ['3.9.x'], tested: ['3.9.16'] },
      gradle: { supported: ['8.14.x'], tested: ['8.14.2'] },
      dotnet: { supported: ['10.x'], tested: ['10.0.405'] },
    },
  },
  artifacts: [],
}

const warningResolution: ResolutionResult = {
  status: 'warning',
  template: {
    id: 'org.forgex.template.spring-boot-web',
    version: '1.0.0',
    packageSha256: 'x',
    trustLevel: 'OFFICIAL',
  },
  projectKind: 'spring-boot-web',
  buildSystem: 'maven',
  capabilities: [{ capability: 'authentication', selection: 'primary', providedBy: 'provider' }],
  dependencies: [
    {
      groupId: 'org.springframework.boot',
      artifactId: 'spring-boot-starter-web',
      version: '3.5.16',
      scope: 'compile',
      catalogKey: 'spring-boot-starter-web',
    },
  ],
  fileCount: 9,
  diagnostics: [
    {
      code: 'CAPABILITY_FEATURE_GAP',
      severity: 'warning',
      message: 'Provider lacks baseline features',
      impact: 'Generated project validates existing tokens only.',
      remediation: 'Acknowledge or pick another provider.',
      relatedSelections: [
        { capability: 'authentication', providerId: 'org.forgex.auth.sa-token', templateId: null },
      ],
    },
  ],
  acknowledgedWarnings: [],
  planHash: 'a'.repeat(64),
}

const completedJob: GenerationJob = {
  id: '01JOBJOOBJOOBJOOBJOOBJOOBJO',
  status: 'COMPLETED',
  template: { id: 'org.forgex.template.spring-boot-web', version: '1.0.0' },
  project: { groupId: 'com.acme', artifactId: 'demo-service', name: 'Demo Service' },
  planHash: 'b'.repeat(64),
  errorCode: null,
  errorMessage: null,
  diagnostics: [],
  artifact: {
    fileName: 'demo-service.zip',
    sha256: 'c'.repeat(64),
    sizeBytes: 4096,
    createdAt: '2026-12-08T09:00:00Z',
    expiresAt: '2027-01-07T09:00:00Z',
  },
  previewAvailable: true,
  reportAvailable: true,
  requestedBy: 'team-member',
  createdAt: '2026-12-08T09:00:00Z',
  updatedAt: '2026-12-08T09:00:01Z',
}

const preview = {
  planHash: 'b'.repeat(64),
  tree: [{ path: 'pom.xml', sizeBytes: 512, content: '<project/>', truncated: false }],
  files: [{ path: 'pom.xml' }],
  dependencies: [],
  capabilities: [],
  diagnostics: [],
  configurationChecklist: [],
  environmentRequirements: [],
  buildCommand: ['mvn', '-B', 'verify'],
}

async function mountWizard() {
  const wrapper = mount(ProjectWizardView, {
    global: { plugins: [ElementPlus] },
    attachTo: document.body,
  })
  await flushPromises()
  return wrapper
}

async function continueStep(wrapper: ReturnType<typeof mount>, times = 1) {
  for (let index = 0; index < times; index++) {
    const buttons = wrapper.findAll('button').filter((button) => button.text().includes('Continue'))
    expect(buttons.length, 'a Continue button should exist').toBeGreaterThan(0)
    const button = buttons[buttons.length - 1]
    if ((button.element as HTMLButtonElement).disabled) {
      throw new Error(`Continue is disabled on step ${index}`)
    }
    await button.trigger('click')
    await flushPromises()
  }
}

describe('ProjectWizardView', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    api.listTemplates.mockResolvedValue({
      items: [template, dotnetTemplate],
      page: { number: 1, size: 50, totalItems: 2, totalPages: 1 },
    })
    api.listCapabilities.mockResolvedValue({
      items: capabilities as never[],
      page: { number: 1, size: 200, totalItems: 3, totalPages: 1 },
    })
    api.getCompatibility.mockResolvedValue(compatibility as never)
    api.listProviders.mockResolvedValue({
      items: [provider],
      page: { number: 1, size: 50, totalItems: 1, totalPages: 1 },
    })
    api.getProviderConfigurationSchema.mockRejectedValue({ code: 'NOT_FOUND', message: 'none' })
    api.getTemplateParametersSchema.mockRejectedValue({ code: 'NOT_FOUND', message: 'none' })
    profApi.listProfiles.mockResolvedValue({
      items: [],
      page: { number: 1, size: 200, totalItems: 0, totalPages: 0 },
    })
    profApi.createProfile.mockResolvedValue({
      id: '01PROFILEPROFILEPROFILEPROF',
      name: 'draft',
      spec: {},
      createdAt: '2026-12-08T09:00:00Z',
      updatedAt: '2026-12-08T09:00:00Z',
    })
    genApi.getGenerationPreview.mockResolvedValue(preview as never)
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('applies a golden path passed as the stack query parameter', async () => {
    window.history.replaceState({}, '', '/create?stack=spring-web-sa-token')
    stackApi.getStack.mockResolvedValue({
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
          configuration: {},
        },
      ],
      parameters: {},
      updatedAt: '2026-12-21T10:00:00Z',
      updatedBy: 'admin',
    })
    try {
      const wrapper = await mountWizard()
      expect(stackApi.getStack).toHaveBeenCalledWith('spring-web-sa-token')
      expect(wrapper.text()).toContain('Golden path "Spring Boot Web + Sa-Token" applied.')
      // The template step is pre-filled, so Continue advances to metadata.
      await continueStep(wrapper)
      expect(wrapper.text()).toContain('Metadata')
      wrapper.unmount()
    } finally {
      window.history.replaceState({}, '', '/')
    }
  })

  it('renders templates and runtime pins from the catalogs', async () => {
    const wrapper = await mountWizard()
    expect(wrapper.text()).toContain('Spring Boot Web')
    await wrapper.find('.template-card').trigger('click')
    await continueStep(wrapper, 2) // metadata → runtime
    expect(wrapper.text()).toContain('3.9.16')
    expect(wrapper.text()).toContain('21')
    wrapper.unmount()
  })

  it('derives the build system and tool version from a non-Maven template', async () => {
    genApi.resolveGeneration.mockResolvedValue({ ...warningResolution, buildSystem: 'dotnet' })
    const wrapper = await mountWizard()
    const dotnetCard = wrapper
      .findAll('.template-card')
      .find((card) => card.text().includes('.NET Web API'))
    expect(dotnetCard).toBeDefined()
    await dotnetCard!.trigger('click')
    await continueStep(wrapper, 2) // metadata → runtime

    expect(wrapper.text()).toContain('dotnet')
    expect(wrapper.text()).toContain('10.x')
    expect(wrapper.text()).toContain('10.0.405')
    const toolVersion = wrapper.find('input[aria-label=".NET tool version"]')
    expect((toolVersion.element as HTMLInputElement).value).toBe('10.x')

    await continueStep(wrapper, 5) // runtime → review
    expect(genApi.resolveGeneration).toHaveBeenCalledTimes(1)
    const call = genApi.resolveGeneration.mock.calls[0][0]
    expect(call.spec.build).toEqual({ system: 'dotnet', toolVersion: '10.x' })
    wrapper.unmount()
  })

  it('carries a non-Maven golden path build system into the draft', async () => {
    window.history.replaceState({}, '', '/create?stack=dotnet-web')
    stackApi.getStack.mockResolvedValue({
      id: 'dotnet-web',
      name: '.NET Web API baseline',
      description: 'Approved .NET baseline',
      template: { id: dotnetTemplate.id, versionRange: '1.0.0' },
      build: { system: 'dotnet' },
      capabilities: [],
      parameters: {},
      updatedAt: '2026-12-25T10:00:00Z',
      updatedBy: 'admin',
    })
    try {
      const wrapper = await mountWizard()
      await continueStep(wrapper) // template → metadata
      await wrapper.find('input[placeholder="demo-service"]').setValue('dotnet-service')
      await wrapper.find('input[placeholder="Demo Service"]').setValue('Dotnet Service')
      await continueStep(wrapper) // metadata → runtime
      const toolVersion = wrapper.find('input[aria-label=".NET tool version"]')
      expect((toolVersion.element as HTMLInputElement).value).toBe('10.x')
      expect(wrapper.text()).toContain('dotnet')
      wrapper.unmount()
    } finally {
      window.history.replaceState({}, '', '/')
    }
  })

  it('walks to the resolver review and shows warning acknowledgement', async () => {
    genApi.resolveGeneration.mockResolvedValue(warningResolution)
    const wrapper = await mountWizard()
    // choose template
    await wrapper.find('.template-card').trigger('click')
    await continueStep(wrapper, 7) // → review
    expect(genApi.resolveGeneration).toHaveBeenCalledTimes(1)
    const call = genApi.resolveGeneration.mock.calls[0][0]
    expect(call.spec.template).toEqual({ id: template.id, versionRange: '1.0.0' })
    expect(wrapper.text()).toContain('CAPABILITY_FEATURE_GAP')
    const ack = wrapper.find('input[type="checkbox"]')
    expect(ack.exists()).toBe(true)
    await ack.setValue(true)
    expect(genApi.resolveGeneration).toHaveBeenCalledTimes(1) // acks are submitted at generate time
    wrapper.unmount()
  })

  it('collects scaffolding tables in the configuration step and sends them on resolve', async () => {
    genApi.resolveGeneration.mockResolvedValue(warningResolution)
    const wrapper = await mountWizard()
    await wrapper.find('.template-card').trigger('click')
    await continueStep(wrapper, 6) // → configuration

    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Add table')!
      .trigger('click')
    await wrapper.find('input[aria-label="Table 1 name"]').setValue('product')
    await continueStep(wrapper) // → review

    expect(genApi.resolveGeneration).toHaveBeenCalledTimes(1)
    const call = genApi.resolveGeneration.mock.calls[0][0]
    expect(call.spec.scaffolding).toEqual({
      tables: [
        {
          name: 'product',
          columns: [{ name: 'id', type: 'long', nullable: false, primaryKey: true }],
        },
      ],
    })
    wrapper.unmount()
  })

  it('blocks generation while resolver diagnostics are blocked', async () => {
    genApi.resolveGeneration.mockResolvedValue({
      ...warningResolution,
      status: 'blocked',
      planHash: null,
      diagnostics: [
        {
          code: 'CAPABILITY_MULTIPLE_PRIMARY',
          severity: 'blocked',
          message: 'Authentication allows one primary provider.',
          remediation: 'Keep one primary.',
        },
      ],
    })
    const wrapper = await mountWizard()
    await wrapper.find('.template-card').trigger('click')
    await continueStep(wrapper, 9) // → generate step
    const generate = wrapper
      .findAll('button')
      .find((button) => button.text().includes('Generate project'))
    expect(generate).toBeDefined()
    expect((generate as unknown as { element: HTMLButtonElement }).element.disabled).toBe(true)
    wrapper.unmount()
  })

  it('generates a project and shows the artifact with preview', async () => {
    genApi.resolveGeneration.mockResolvedValue(warningResolution)
    genApi.createGeneration.mockResolvedValue(completedJob)
    const wrapper = await mountWizard()
    await wrapper.find('.template-card').trigger('click')
    await continueStep(wrapper, 9) // → generate step
    const generate = wrapper
      .findAll('button')
      .find((button) => button.text().includes('Generate project'))
    await (generate as unknown as { trigger: (event: string) => Promise<void> }).trigger('click')
    await flushPromises()
    expect(genApi.createGeneration).toHaveBeenCalledTimes(1)
    expect(genApi.createGeneration.mock.calls[0][0].acknowledgedWarnings).toEqual([])
    expect(genApi.getGenerationPreview).toHaveBeenCalledWith(completedJob.id)
    expect(wrapper.text()).toContain('demo-service.zip')
    expect(wrapper.text()).toContain('mvn -B verify')
    wrapper.unmount()
  })

  it('saves a draft profile from the current selection', async () => {
    const wrapper = await mountWizard()
    await wrapper.find('.template-card').trigger('click')
    const nameInput = wrapper.find('input[aria-label="Draft name"]')
    await nameInput.setValue('my-draft')
    const save = wrapper.findAll('button').find((button) => button.text().includes('Save draft'))
    await (save as unknown as { trigger: (event: string) => Promise<void> }).trigger('click')
    await flushPromises()
    expect(profApi.createProfile).toHaveBeenCalledTimes(1)
    const call = profApi.createProfile.mock.calls[0][0]
    expect(call.name).toBe('my-draft')
    expect((call.spec as Record<string, unknown>)['template']).toEqual({
      id: template.id,
      versionRange: '1.0.0',
    })
    wrapper.unmount()
  })

  it('imports a draft from an export document and refreshes the list', async () => {
    profApi.importProfile.mockResolvedValue({
      id: '01IMPORTEDPROFILEPROFILE',
      name: 'imported-draft',
      spec: {},
      createdAt: '2026-12-17T09:00:00Z',
      updatedAt: '2026-12-17T09:00:00Z',
    })
    const wrapper = await mountWizard()
    const input = wrapper.find('input[aria-label="Import a draft export file"]')
    expect(input.exists()).toBe(true)
    const file = new File(['{}'], 'forgex-profile.json', { type: 'application/json' })
    Object.defineProperty(input.element, 'files', { value: [file], configurable: true })
    await input.trigger('change')
    await flushPromises()

    expect(profApi.importProfile).toHaveBeenCalledTimes(1)
    expect(profApi.importProfile.mock.calls[0][0]).toBe(file)
    expect(wrapper.text()).toContain('Draft "imported-draft" imported.')
    wrapper.unmount()
  })
})
