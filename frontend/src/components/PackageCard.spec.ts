import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import PackageCard from '@/components/PackageCard.vue'

const base = {
  title: 'Sa-Token Authentication',
  packageId: 'org.forgex.auth.sa-token',
  version: '1.0.0',
  description: 'Session-based authentication provider.',
  trustLevel: 'OFFICIAL' as const,
  chips: ['authentication'],
}

describe('PackageCard', () => {
  it('renders identity, trust badge and chips', () => {
    const wrapper = mount(PackageCard, { props: { ...base } })

    expect(wrapper.text()).toContain('Sa-Token Authentication')
    expect(wrapper.text()).toContain('org.forgex.auth.sa-token@1.0.0')
    expect(wrapper.text()).toContain('Official')
    expect(wrapper.text()).toContain('authentication')
    expect(wrapper.find('.versions-link').exists()).toBe(false)
  })

  it('shows the update-available badge and the versions count button', async () => {
    const wrapper = mount(PackageCard, {
      props: { ...base, installedVersions: 3, updateAvailable: true },
    })

    expect(wrapper.text()).toContain('Update available')
    const link = wrapper.find('.versions-link')
    expect(link.text()).toContain('Versions (3)')
    await link.trigger('click')
    expect(wrapper.emitted('show-versions')).toHaveLength(1)
  })

  it('hides the versions button when no count is provided', () => {
    const wrapper = mount(PackageCard, {
      props: { ...base, updateAvailable: false },
    })

    expect(wrapper.find('.versions-link').exists()).toBe(false)
    expect(wrapper.text()).not.toContain('Update available')
  })
})

describe('PackageCard reviews', () => {
  it('shows the rating line when reviews exist and emits show-reviews', async () => {
    const wrapper = mount(PackageCard, {
      props: { ...base, installedVersions: 1, reviewCount: 2, averageRating: 3.5 },
    })

    expect(wrapper.text()).toContain('★ 3.5 (2)')
    expect(wrapper.find('.reviews-link').text()).toContain('Reviews (2)')
    await wrapper.find('.reviews-link').trigger('click')
    expect(wrapper.emitted('show-reviews')).toHaveLength(1)
  })

  it('still links to the review form when the package is unreviewed', () => {
    const wrapper = mount(PackageCard, {
      props: { ...base, installedVersions: 1, reviewCount: 0 },
    })

    expect(wrapper.find('.rating-line').exists()).toBe(false)
    expect(wrapper.find('.reviews-link').text()).toContain('Reviews (0)')
  })
})

describe('PackageCard metadata', () => {
  it('renders publisher and license metadata when present', () => {
    const wrapper = mount(PackageCard, {
      props: {
        ...base,
        metadata: { publisherId: 'com.acme.publishing', license: 'Apache-2.0' },
      },
    })

    expect(wrapper.text()).toContain('com.acme.publishing · Apache-2.0')
    expect(wrapper.find('.deprecation-note').exists()).toBe(false)
  })

  it('renders discovery tags when present and hides the row otherwise', () => {
    const tagged = mount(PackageCard, {
      props: { ...base, metadata: { tags: ['auth', 'token'] } },
    })
    const untagged = mount(PackageCard, { props: { ...base, metadata: { tags: [] } } })

    expect(tagged.text()).toContain('#auth')
    expect(tagged.text()).toContain('#token')
    expect(tagged.findAll('.tag-chip')).toHaveLength(2)
    expect(untagged.find('.tag-chips').exists()).toBe(false)
  })

  it('shows the deprecation badge, replacement and message', () => {
    const wrapper = mount(PackageCard, {
      props: {
        ...base,
        metadata: {
          license: 'Apache-2.0',
          deprecationStatus: 'deprecated',
          deprecationMessage: 'Use the v2 provider.',
          replacementId: 'org.forgex.auth.sa-token-v2',
        },
      },
    })

    const text = wrapper.text()
    expect(text).toContain('DEPRECATED → org.forgex.auth.sa-token-v2')
    expect(text).toContain('Use the v2 provider.')
  })
})

describe('PackageCard curation', () => {
  it('shows the Curated badge only for curated packages', () => {
    const curated = mount(PackageCard, { props: { ...base, curated: true } })
    const plain = mount(PackageCard, { props: { ...base, curated: false } })

    expect(curated.text()).toContain('Curated')
    expect(plain.text()).not.toContain('Curated')
  })
})
