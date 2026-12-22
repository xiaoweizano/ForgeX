import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import * as assistantApi from '@/api/assistant'
import { useAuthStore } from '@/stores/auth'
import AiEndpointsPanel from '@/components/AiEndpointsPanel.vue'

vi.mock('@/api/assistant', () => ({
  proposeAiDesign: vi.fn(),
  listAiEndpoints: vi.fn(),
  saveAiEndpoint: vi.fn(),
  deleteAiEndpoint: vi.fn(),
}))

const api = vi.mocked(assistantApi)

async function mountPanel(role: 'ADMIN' | 'MEMBER') {
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.state = 'authenticated'
  auth.username = 'admin'
  auth.role = role
  const wrapper = mount(AiEndpointsPanel, { global: { plugins: [pinia, ElementPlus] } })
  await flushPromises()
  return wrapper
}

describe('AiEndpointsPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('renders configured endpoints without the API key', async () => {
    api.listAiEndpoints.mockResolvedValue([
      {
        id: 'internal-llm',
        name: 'Internal LLM',
        baseUrl: 'http://127.0.0.1:11434/v1',
        model: 'qwen2.5:14b',
        promptVersion: 'v1',
      },
    ])
    const wrapper = await mountPanel('ADMIN')

    const text = wrapper.text()
    expect(text).toContain('internal-llm')
    expect(text).toContain('qwen2.5:14b')
    expect(text).not.toContain('sk-')
  })

  it('is hidden for members', async () => {
    const wrapper = await mountPanel('MEMBER')

    expect(wrapper.find('section').exists()).toBe(false)
    expect(api.listAiEndpoints).not.toHaveBeenCalled()
  })

  it('saves a new endpoint through the form', async () => {
    api.listAiEndpoints.mockResolvedValue([])
    api.saveAiEndpoint.mockResolvedValue({
      id: 'internal-llm',
      name: 'Internal LLM',
      baseUrl: 'http://127.0.0.1:11434/v1',
      model: 'qwen2.5:14b',
      promptVersion: 'v1',
    })
    const wrapper = await mountPanel('ADMIN')

    await wrapper.find('input[aria-label="AI endpoint id"]').setValue('internal-llm')
    await wrapper.find('input[aria-label="AI endpoint name"]').setValue('Internal LLM')
    await wrapper.find('input[aria-label="AI endpoint base URL"]').setValue('http://127.0.0.1:11434/v1')
    await wrapper.find('input[aria-label="AI endpoint API key"]').setValue('sk-secret')
    await wrapper.find('input[aria-label="AI model"]').setValue('qwen2.5:14b')
    await wrapper.find('form.endpoint-form').trigger('submit.prevent')
    await flushPromises()

    expect(api.saveAiEndpoint).toHaveBeenCalledWith('internal-llm', {
      name: 'Internal LLM',
      baseUrl: 'http://127.0.0.1:11434/v1',
      apiKey: 'sk-secret',
      model: 'qwen2.5:14b',
      promptVersion: 'v1',
    })
    expect(wrapper.text()).toContain("AI endpoint 'internal-llm' saved")
  })

  it('removes an endpoint with a confirm step', async () => {
    api.listAiEndpoints.mockResolvedValue([
      {
        id: 'internal-llm',
        name: 'Internal LLM',
        baseUrl: 'http://127.0.0.1:11434/v1',
        model: 'qwen2.5:14b',
        promptVersion: 'v1',
      },
    ])
    api.deleteAiEndpoint.mockResolvedValue(undefined)
    const wrapper = await mountPanel('ADMIN')

    const remove = wrapper.findAll('button').find((button) => button.text().includes('Remove'))
    await remove!.trigger('click')
    expect(api.deleteAiEndpoint).not.toHaveBeenCalled()
    await remove!.trigger('click')
    await flushPromises()

    expect(api.deleteAiEndpoint).toHaveBeenCalledWith('internal-llm')
    expect(wrapper.text()).toContain("AI endpoint 'internal-llm' removed")
  })
})
