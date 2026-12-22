import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as assistantApi from '@/api/assistant'
import * as catalogApi from '@/api/catalog'
import AiProposalPanel from '@/components/AiProposalPanel.vue'

vi.mock('@/api/assistant', () => ({
  proposeAiDesign: vi.fn(),
  listAiEndpoints: vi.fn(),
  saveAiEndpoint: vi.fn(),
  deleteAiEndpoint: vi.fn(),
}))

vi.mock('@/api/catalog', () => ({
  listProjectFamilies: vi.fn(),
}))

const assistant = vi.mocked(assistantApi)
const catalog = vi.mocked(catalogApi)

const proposal = {
  suggestion: {
    familyId: 'spring-boot-web',
    capabilities: [
      {
        capabilityId: 'authentication',
        providerId: 'org.forgex.auth.sa-token',
        versionRange: '1.0.0',
        reason: 'fits requirements',
      },
    ],
    notes: 'standard stack',
  },
  verdict: { status: 'warning', diagnosticCodes: ['CAPABILITY_FEATURE_GAP'] },
  metadata: { endpointId: 'llm', model: 'qwen2.5:14b', promptVersion: 'v1', promptHash: 'abc' },
}

async function mountPanel() {
  const wrapper = mount(AiProposalPanel, { global: { plugins: [ElementPlus] } })
  await flushPromises()
  return wrapper
}

describe('AiProposalPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('sends requirements and renders the suggestion with the resolver verdict', async () => {
    assistant.proposeAiDesign.mockResolvedValue(proposal)
    const wrapper = await mountPanel()

    await wrapper.find('textarea[aria-label="Requirements for the AI assistant"]').setValue('需要认证')
    await wrapper.findAll('button').find((b) => b.text().includes('Propose design'))!.trigger('click')
    await flushPromises()

    expect(assistant.proposeAiDesign).toHaveBeenCalledWith('需要认证')
    const text = wrapper.text()
    expect(text).toContain('family: spring-boot-web')
    expect(text).toContain('authentication')
    expect(text).toContain('org.forgex.auth.sa-token')
    expect(text).toContain('Resolver: warning')
    expect(text).toContain('CAPABILITY_FEATURE_GAP')
    expect(text).toContain('non-deterministic advice')
  })

  it('surfaces the not-configured hint from the backend', async () => {
    assistant.proposeAiDesign.mockRejectedValue({
      code: 'AI_NOT_CONFIGURED',
      message: 'No AI endpoint is configured.',
    })
    const wrapper = await mountPanel()

    await wrapper.find('textarea[aria-label="Requirements for the AI assistant"]').setValue('r')
    await wrapper.findAll('button').find((b) => b.text().includes('Propose design'))!.trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('AI_NOT_CONFIGURED')
    expect(wrapper.text()).toContain('Settings → AI endpoints')
  })

  it('adopts the whole suggestion by mapping the family to its template', async () => {
    assistant.proposeAiDesign.mockResolvedValue(proposal)
    catalog.listProjectFamilies.mockResolvedValue([
      {
        id: 'spring-boot-web',
        buildSystem: 'maven',
        status: 'declared',
        templateId: 'org.forgex.template.spring-boot-web',
        templateVersion: '1.0.0',
        buildCommand: ['mvn', '-B', 'verify'],
      },
    ])
    const wrapper = await mountPanel()

    await wrapper.find('textarea[aria-label="Requirements for the AI assistant"]').setValue('r')
    await wrapper.findAll('button').find((b) => b.text().includes('Propose design'))!.trigger('click')
    await flushPromises()
    await wrapper.findAll('button').find((b) => b.text().includes('Apply template'))!.trigger('click')
    await flushPromises()

    expect(wrapper.emitted('adopt')).toEqual([
      [
        {
          templateId: 'org.forgex.template.spring-boot-web',
          templateVersion: '1.0.0',
          picks: proposal.suggestion.capabilities,
          notes: 'standard stack',
        },
      ],
    ])
  })
})
