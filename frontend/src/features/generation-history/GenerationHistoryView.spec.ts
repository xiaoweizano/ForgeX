import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia } from 'pinia'
import * as generationApi from '@/api/generation'
import * as agentApi from '@/api/agent'
import type {
  GenerationJob,
  GenerationPreview,
  RegenerateResult,
  UpgradeResult,
} from '@/api/generation-types'
import GenerationHistoryView from '@/features/generation-history/GenerationHistoryView.vue'

vi.mock('@/api/agent', () => ({
  fetchAgentInfo: vi.fn(),
  agentWritePreview: vi.fn(),
  agentWrite: vi.fn(),
  agentOpen: vi.fn(),
  fetchArtifactBase64: vi.fn(),
  toBase64: vi.fn(),
}))

vi.mock('@/api/generation', () => ({
  listGenerations: vi.fn(),
  getGeneration: vi.fn(),
  getGenerationPreview: vi.fn(),
  getGenerationReport: vi.fn(),
  createGeneration: vi.fn(),
  verifyBuild: vi.fn(),
  getBuildVerification: vi.fn(),
  downloadGeneration: vi.fn((id: string) => `/api/v1/generations/${id}/download`),
  previewDirectoryWrite: vi.fn(),
  writeGenerationToDirectory: vi.fn(),
  regenerateGeneration: vi.fn(),
  upgradeGeneration: vi.fn(),
  analyzeDrift: vi.fn(),
}))

const api = vi.mocked(generationApi)
const agent = vi.mocked(agentApi)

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
  requestedBy: 'team-member',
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
    expect(text).toContain('team-member')
    expect(text).toContain('2 jobs')
    const links = wrapper.findAll('a.download-link')
    expect(links).toHaveLength(1)
    expect(links[0].attributes('href')).toBe(
      '/api/v1/generations/01JOBJOBJOBJOBJOBJOBJOBJOB1/download',
    )
  })

  it('filters the team history by requesting member', async () => {
    api.listGenerations.mockResolvedValue({
      items: [completedJob],
      page: { number: 1, size: 20, totalItems: 1, totalPages: 1 },
    })

    const wrapper = mountHistory()
    await flushPromises()

    await wrapper.findAll('.filter-input')[1].setValue('team-member')
    const searchButton = wrapper
      .findAll('button')
      .find((button) => button.text().includes('Search'))
    expect(searchButton).toBeDefined()
    await searchButton!.trigger('click')
    await flushPromises()

    expect(api.listGenerations).toHaveBeenLastCalledWith(
      expect.objectContaining({ actor: 'team-member', page: 1 }),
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

    const button = wrapper
      .findAll('button')
      .find((candidate) => candidate.text() === 'Verify build')
    expect(button).toBeDefined()
    await button!.trigger('click')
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

  it('preflights a directory write, requires conflict decisions and executes it', async () => {
    api.listGenerations.mockResolvedValue({
      items: [completedJob],
      page: { number: 1, size: 20, totalItems: 1, totalPages: 1 },
    })
    api.getGenerationPreview.mockResolvedValue(preview)
    api.previewDirectoryWrite.mockResolvedValue({
      directory: 'D:/projects/demo',
      files: [
        { path: 'pom.xml', state: 'NEW', existingBytes: 0 },
        {
          path: 'src/main/java/com/acme/demo/Application.java',
          state: 'CONFLICT',
          existingBytes: 120,
        },
      ],
    })
    api.writeGenerationToDirectory.mockResolvedValue({
      directory: 'D:/projects/demo',
      written: ['pom.xml', 'src/main/java/com/acme/demo/Application.java'],
      unchanged: [],
      skipped: [],
      backedUp: ['src/main/java/com/acme/demo/Application.java'],
    })

    const wrapper = mountHistory()
    await flushPromises()
    await wrapper.find('tbody tr').trigger('click')
    await flushPromises()

    await wrapper
      .find('input[aria-label="Target directory for the generated project"]')
      .setValue('D:/projects/demo')
    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Preflight')!
      .trigger('click')
    await flushPromises()

    expect(api.previewDirectoryWrite).toHaveBeenCalledWith(completedJob.id, 'D:/projects/demo')
    expect(wrapper.text()).toContain('2 files')
    expect(wrapper.text()).toContain('1 conflict(s)')

    // The write button stays disabled until every conflict is decided.
    const writeButton = wrapper
      .findAll('button')
      .find((button) => button.text() === 'Write project')!
    expect(writeButton.attributes('disabled')).toBeDefined()

    const decision = wrapper.find(
      'select[aria-label="Decision for src/main/java/com/acme/demo/Application.java"]',
    )
    await decision.setValue('overwrite')
    expect(writeButton.attributes('disabled')).toBeUndefined()

    await writeButton.trigger('click')
    await flushPromises()

    expect(api.writeGenerationToDirectory).toHaveBeenCalledWith(
      completedJob.id,
      'D:/projects/demo',
      {
        'src/main/java/com/acme/demo/Application.java': 'overwrite',
      },
    )
    expect(wrapper.text()).toContain('Written 2')
    expect(wrapper.text()).toContain('backed up 1')
  })

  it('drives the agent write flow and opens the folder in the IDE', async () => {
    const downloadUrl = `/api/v1/generations/${completedJob.id}/download`
    api.listGenerations.mockResolvedValue({
      items: [completedJob],
      page: { number: 1, size: 20, totalItems: 1, totalPages: 1 },
    })
    api.getGenerationPreview.mockResolvedValue(preview)
    agent.fetchAgentInfo.mockResolvedValue({
      agent: 'forge-agent',
      version: '0.1.0-SNAPSHOT',
      workspaces: ['D:/workspace'],
    })
    agent.fetchArtifactBase64.mockResolvedValue('ZIPBASE64')
    agent.agentWritePreview.mockResolvedValue({
      directory: 'D:/workspace/project',
      files: [{ path: 'pom.xml', state: 'NEW', existingBytes: 0 }],
    })
    agent.agentWrite.mockResolvedValue({
      directory: 'D:/workspace/project',
      written: ['pom.xml'],
      unchanged: [],
      skipped: [],
      backedUp: [],
    })
    agent.agentOpen.mockResolvedValue({ opened: 'D:/workspace/project', command: 'code' })

    const wrapper = mountHistory()
    await flushPromises()
    await wrapper.find('tbody tr').trigger('click')
    await flushPromises()

    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Local Agent')!
      .trigger('click')
    await wrapper.find('input[aria-label="Agent bearer token"]').setValue('smoke-token')
    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Connect')!
      .trigger('click')
    await flushPromises()
    expect(agent.fetchAgentInfo).toHaveBeenCalledWith('http://127.0.0.1:47654', 'smoke-token')
    expect(wrapper.text()).toContain('D:/workspace')

    await wrapper
      .find('input[aria-label="Target directory for the generated project"]')
      .setValue('D:/workspace/project')
    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Preflight')!
      .trigger('click')
    await flushPromises()
    expect(agent.fetchArtifactBase64).toHaveBeenCalledWith(downloadUrl)
    expect(agent.agentWritePreview).toHaveBeenCalledWith(
      'http://127.0.0.1:47654',
      'smoke-token',
      'D:/workspace/project',
      'ZIPBASE64',
    )

    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Write project')!
      .trigger('click')
    await flushPromises()
    expect(agent.agentWrite).toHaveBeenCalledWith(
      'http://127.0.0.1:47654',
      'smoke-token',
      'D:/workspace/project',
      'ZIPBASE64',
      {},
    )
    expect(wrapper.text()).toContain('Written 1')

    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Open in IDE')!
      .trigger('click')
    await flushPromises()
    expect(agent.agentOpen).toHaveBeenCalledWith(
      'http://127.0.0.1:47654',
      'smoke-token',
      'D:/workspace/project',
    )
    expect(wrapper.text()).toContain('Opened D:/workspace/project (code)')
  })

  it('renders advisory migration recipes in the regenerate preview', async () => {
    api.listGenerations.mockResolvedValue({
      items: [completedJob],
      page: { number: 1, size: 20, totalItems: 1, totalPages: 1 },
    })
    api.getGenerationPreview.mockResolvedValue(preview)
    const regeneratePreview: RegenerateResult = {
      mode: 'preview',
      status: 'warning',
      diff: {
        identical: false,
        template: {
          kind: 'changed',
          leftId: 'org.forgex.template.spring-boot-web',
          leftVersion: '1.0.0',
          rightId: 'org.forgex.template.spring-boot-web',
          rightVersion: '2.0.0',
        },
        capabilities: [],
        dependencies: [],
        files: [],
      },
      migrations: [
        {
          fromRange: '>=1.0.0 <2.0.0',
          toRange: '>=2.0.0 <3.0.0',
          notes: 'Configuration moved into config/.',
          renamedFiles: [
            { from: 'src/main/resources/application.yml', to: 'config/application.yml' },
          ],
          removedFiles: ['config/legacy.properties'],
          newParameters: [{ name: 'serverPort', description: 'HTTP port.' }],
        },
      ],
      job: null,
      diagnostics: [],
    }
    api.regenerateGeneration.mockResolvedValue(regeneratePreview)

    const wrapper = mountHistory()
    await flushPromises()
    await wrapper.find('tbody tr').trigger('click')
    await flushPromises()

    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Preview regeneration')!
      .trigger('click')
    await flushPromises()

    expect(api.regenerateGeneration).toHaveBeenCalledWith(completedJob.id, false)
    const text = wrapper.text()
    expect(text).toContain('Template migration notes')
    expect(text).toContain('Configuration moved into config/.')
    expect(text).toContain('config/application.yml')
    expect(text).toContain('removed: config/legacy.properties')
    expect(text).toContain('new parameters: serverPort')
  })

  it('previews an upgrade, requires decisions for modified files and executes it', async () => {
    api.listGenerations.mockResolvedValue({
      items: [completedJob],
      page: { number: 1, size: 20, totalItems: 1, totalPages: 1 },
    })
    api.getGenerationPreview.mockResolvedValue(preview)
    const upgradePreview: UpgradeResult = {
      mode: 'preview',
      status: 'valid',
      oldJobId: completedJob.id,
      directory: 'D:/projects/demo',
      diff: {
        entries: [
          {
            path: 'src/main/resources/application.yml',
            state: 'UNCHANGED_SINCE_GENERATION',
            oldSha256: 'a',
            newSha256: 'b',
            localSha256: 'a',
            requiresDecision: false,
            decision: null,
          },
          {
            path: 'README.md',
            state: 'USER_MODIFIED',
            oldSha256: 'a',
            newSha256: 'b',
            localSha256: 'c',
            requiresDecision: true,
            decision: null,
          },
        ],
        summary: {
          newFiles: 0,
          unchangedSinceGeneration: 1,
          userModified: 1,
          upToDate: 0,
          removedFromPlan: 0,
        },
      },
      planDiff: null,
      migrations: [
        {
          fromRange: '>=1.0.0 <2.0.0',
          toRange: '>=2.0.0 <3.0.0',
          notes: 'Configuration moved into config/.',
          renamedFiles: [
            { from: 'src/main/resources/application.yml', to: 'config/application.yml' },
          ],
          removedFiles: ['config/legacy.properties'],
          newParameters: [{ name: 'serverPort', description: 'HTTP port.' }],
        },
      ],
      job: null,
      write: null,
      diagnostics: [],
    }
    api.upgradeGeneration.mockResolvedValueOnce(upgradePreview).mockResolvedValueOnce({
      ...upgradePreview,
      mode: 'executed',
      job: { ...completedJob, id: '01JOBJOBJOBJOBJOBJOBJOBJOB3' },
      write: {
        directory: 'D:/projects/demo',
        written: ['src/main/resources/application.yml'],
        unchanged: [],
        skipped: ['README.md'],
        backedUp: ['src/main/resources/application.yml'],
      },
    })

    const wrapper = mountHistory()
    await flushPromises()
    await wrapper.find('tbody tr').trigger('click')
    await flushPromises()

    await wrapper
      .find('input[aria-label="Target directory for the upgrade"]')
      .setValue('D:/projects/demo')
    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Preview upgrade')!
      .trigger('click')
    await flushPromises()

    expect(api.upgradeGeneration).toHaveBeenCalledWith(completedJob.id, {
      directory: 'D:/projects/demo',
    })
    expect(wrapper.text()).toContain('1 locally modified')
    expect(wrapper.text()).toContain('unchanged since generation')
    expect(wrapper.text()).toContain('Template migration notes')
    expect(wrapper.text()).toContain('Configuration moved into config/.')
    expect(wrapper.text()).toContain('config/application.yml')

    const confirmButton = wrapper
      .findAll('button')
      .find((button) => button.text() === 'Confirm upgrade')!
    expect(confirmButton.attributes('disabled')).toBeDefined()

    await wrapper.find('select[aria-label="Upgrade decision for README.md"]').setValue('keep')
    expect(confirmButton.attributes('disabled')).toBeUndefined()
    await confirmButton.trigger('click')
    await flushPromises()

    expect(api.upgradeGeneration).toHaveBeenLastCalledWith(completedJob.id, {
      directory: 'D:/projects/demo',
      confirmed: true,
      decisions: { 'README.md': 'keep' },
      clientRequestId: expect.any(String),
    })
    expect(wrapper.text()).toContain('Upgraded to job 01JOBJOBJOBJOBJOBJOBJOBJOB3')
    expect(wrapper.text()).toContain('skipped 1')
  })

  it('runs a read-only drift analysis and lists the differing files', async () => {
    api.listGenerations.mockResolvedValue({
      items: [completedJob],
      page: { number: 1, size: 20, totalItems: 1, totalPages: 1 },
    })
    api.getGenerationPreview.mockResolvedValue(preview)
    api.analyzeDrift.mockResolvedValue({
      jobId: completedJob.id,
      planHash: completedJob.planHash,
      directory: 'D:/projects/demo',
      inSync: false,
      summary: { unchanged: 10, modified: 1, deleted: 1, added: 1 },
      files: [
        { path: 'README.md', state: 'DELETED', expectedSha256: 'a', localSha256: null },
        { path: 'notes.txt', state: 'ADDED', expectedSha256: null, localSha256: 'b' },
        {
          path: 'src/main/resources/application.yml',
          state: 'MODIFIED',
          expectedSha256: 'a',
          localSha256: 'c',
        },
      ],
    })

    const wrapper = mountHistory()
    await flushPromises()
    await wrapper.find('tbody tr').trigger('click')
    await flushPromises()

    await wrapper
      .find('input[aria-label="Target directory for drift analysis"]')
      .setValue('D:/projects/demo')
    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Analyze drift')!
      .trigger('click')
    await flushPromises()

    expect(api.analyzeDrift).toHaveBeenCalledWith(completedJob.id, 'D:/projects/demo')
    expect(wrapper.text()).toContain('1 modified')
    expect(wrapper.text()).toContain('1 deleted')
    expect(wrapper.text()).toContain('1 added')
    expect(wrapper.text()).toContain('notes.txt')
    expect(wrapper.text()).toContain('DELETED')
  })
})
