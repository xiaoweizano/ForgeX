import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia } from 'pinia'
import * as generationApi from '@/api/generation'
import type { GenerationJob, GenerationPreview } from '@/api/generation-types'
import GenerationHistoryView from '@/features/generation-history/GenerationHistoryView.vue'

vi.mock('@/api/generation', () => ({
  listGenerations: vi.fn(),
  getGeneration: vi.fn(),
  getGenerationPreview: vi.fn(),
  getGenerationReport: vi.fn(),
  createGeneration: vi.fn(),
  verifyBuild: vi.fn(),
  getBuildVerification: vi.fn(),
  downloadGeneration: vi.fn((id: string) => `/api/v1/generations/${id}/download`),
}))

const api = vi.mocked(generationApi)

const completedJob: GenerationJob = {
  id: '01JOBJOBJOBJOBJOBJOBJOBJOB1',
  status: 'COMPLETED',
  template: { id: 'org.forgex.template.spring-boot-web', version: '1.0.0' },
  project: { groupId: 'com.acme', artifactId: 'demo-service', name: null },
  planHash: 'a'.repeat(64),
  errorCode: null,
  errorMessage: null,
  diagnostics: [
    {
      code: 'CAPABILITY_FEATURE_GAP',
      severity: 'warning',
      message: 'Provider lacks baseline features',
      remediation: 'Acknowledge or choose another provider.',
    },
  ],
  artifact: {
    fileName: 'demo-service-0.1.0-SNAPSHOT.zip',
    sha256: 'b'.repeat(64),
    sizeBytes: 2048,
    createdAt: '2026-12-07T10:00:00Z',
    expiresAt: '2027-01-06T10:00:00Z',
  },
  previewAvailable: true,
  reportAvailable: true,
  createdAt: '2026-12-07T10:00:00Z',
  updatedAt: '2026-12-07T10:00:01Z',
}

const blockedJob: GenerationJob = {
  ...completedJob,
  id: '01JOBJOBJOBJOBJOBJOBJOBJOB2',
  status: 'BLOCKED',
  errorCode: 'TEMPLATE_NOT_FOUND',
  artifact: null,
  planHash: null,
  previewAvailable: false,
}

const preview: GenerationPreview = {
  planHash: 'a'.repeat(64),
  tree: [
    {
      path: 'pom.xml',
      sizeBytes: 512,
      content: '<project></project>',
      truncated: false,
    },
    { path: 'src/main/java/com/acme/demo/Application.java', sizeBytes: 120 },
  ],
  files: [{ path: 'pom.xml' }, { path: 'src/main/java/com/acme/demo/Application.java' }],
  dependencies: [],
  capabilities: [],
  diagnostics: [],
  configurationChecklist: [],
  environmentRequirements: [],
  buildCommand: ['mvn', '-B', 'verify'],
}

function mountHistory() {
  return mount(GenerationHistoryView, {
    global: { plugins: [createPinia(), ElementPlus] },
  })
}

describe('GenerationHistoryView', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    api.getBuildVerification.mockRejectedValue({ code: 'NOT_FOUND', message: 'none' })
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('renders jobs with status, plan hash and a ZIP link', async () => {
    api.listGenerations.mockResolvedValue({
      items: [completedJob, blockedJob],
      page: { number: 1, size: 20, totalItems: 2, totalPages: 1 },
    })

    const wrapper = mountHistory()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('demo-service')
    expect(text).toContain('COMPLETED')
    expect(text).toContain('BLOCKED')
    expect(text).toContain('2 jobs')
    const links = wrapper.findAll('a.download-link')
    expect(links).toHaveLength(1)
    expect(links[0].attributes('href')).toBe(
      '/api/v1/generations/01JOBJOBJOBJOBJOBJOBJOBJOB1/download',
    )
  })

  it('loads and displays the plan preview for the selected job', async () => {
    api.listGenerations.mockResolvedValue({
      items: [completedJob],
      page: { number: 1, size: 20, totalItems: 1, totalPages: 1 },
    })
    api.getGenerationPreview.mockResolvedValue(preview)

    const wrapper = mountHistory()
    await flushPromises()

    await wrapper.find('tbody tr').trigger('click')
    await flushPromises()

    expect(api.getGenerationPreview).toHaveBeenCalledWith(completedJob.id)
    const text = wrapper.text()
    expect(text).toContain('Preview · 2 files')
    expect(text).toContain('src/main/java/com/acme/demo/Application.java')
    expect(text).toContain('CAPABILITY_FEATURE_GAP')
    expect(text).toContain('$ mvn -B verify')
  })

  it('does not request a preview for a blocked job', async () => {
    api.listGenerations.mockResolvedValue({
      items: [blockedJob],
      page: { number: 1, size: 20, totalItems: 1, totalPages: 1 },
    })

    const wrapper = mountHistory()
    await flushPromises()

    await wrapper.find('tbody tr').trigger('click')
    await flushPromises()

    expect(api.getGenerationPreview).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('TEMPLATE_NOT_FOUND')
  })

  it('runs build verification and shows the result', async () => {
    api.listGenerations.mockResolvedValue({
      items: [completedJob],
      page: { number: 1, size: 20, totalItems: 1, totalPages: 1 },
    })
    api.getGenerationPreview.mockResolvedValue(preview)
    api.verifyBuild.mockResolvedValue({
      id: 'VERIF',
      status: 'PASSED',
      commandProfile: 'mvn -B -ntp -DskipTests package',
      exitCode: 0,
      durationMs: 4200,
      startedAt: null,
      finishedAt: null,
      logExcerpt: '[INFO] BUILD SUCCESS',
    })

    const wrapper = mountHistory()
    await flushPromises()
    await wrapper.find('tbody tr').trigger('click')
    await flushPromises()

    const button = wrapper.find('.verification button')
    expect(button.exists()).toBe(true)
    await button.trigger('click')
    await flushPromises()

    expect(api.verifyBuild).toHaveBeenCalledWith(completedJob.id)
    expect(wrapper.text()).toContain('PASSED')
    expect(wrapper.text()).toContain('4.2 s')
    expect(wrapper.text()).toContain('BUILD SUCCESS')
  })

  it('renders an empty state when there is no history', async () => {
    api.listGenerations.mockResolvedValue({
      items: [],
      page: { number: 1, size: 20, totalItems: 0, totalPages: 0 },
    })

    const wrapper = mountHistory()
    await flushPromises()

    expect(wrapper.text()).toContain('No generation jobs yet')
  })

  it('shows an actionable error when loading fails', async () => {
    api.listGenerations.mockRejectedValue({
      code: 'NETWORK_ERROR',
      message: 'Cannot reach the ForgeX API.',
    })

    const wrapper = mountHistory()
    await flushPromises()

    expect(wrapper.find('[role="alert"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('Generation history is unavailable')
  })
})
