import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import StatusBadge from '@/components/StatusBadge.vue'

describe('StatusBadge', () => {
  it('renders a label and a semantic tone class', () => {
    const wrapper = mount(StatusBadge, {
      props: { tone: 'success', label: 'Operational' },
    })

    expect(wrapper.text()).toContain('Operational')
    expect(wrapper.classes()).toContain('tone-success')
    expect(wrapper.find('.dot').exists()).toBe(true)
  })
})
