import { describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import ScaffoldingEditor from '@/features/project-wizard/ScaffoldingEditor.vue'
import type { ScaffoldTableDraft } from '@/features/project-wizard/wizard-spec'

function mountEditor(initial: ScaffoldTableDraft[] = []) {
  return mount(ScaffoldingEditor, {
    props: { modelValue: initial },
    global: { plugins: [ElementPlus] },
  })
}

async function applyLastUpdate(wrapper: VueWrapper): Promise<ScaffoldTableDraft[]> {
  const events = wrapper.emitted('update:modelValue') ?? []
  const value = events[events.length - 1]?.[0] as ScaffoldTableDraft[]
  await wrapper.setProps({ modelValue: value })
  return value
}

describe('ScaffoldingEditor', () => {
  it('adds tables and columns, edits names, lengths and the primary key', async () => {
    const wrapper = mountEditor()
    expect(wrapper.text()).toContain('No tables declared')

    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Add table')!
      .trigger('click')
    let tables = await applyLastUpdate(wrapper)
    expect(tables).toEqual([
      {
        name: 'table_1',
        columns: [{ name: 'id', type: 'long', nullable: false, primaryKey: true, length: null }],
      },
    ])

    await wrapper.find('input[aria-label="Table 1 name"]').setValue('product')
    tables = await applyLastUpdate(wrapper)
    expect(tables[0].name).toBe('product')

    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Add column')!
      .trigger('click')
    tables = await applyLastUpdate(wrapper)
    expect(tables[0].columns[1]).toEqual({
      name: 'column_2',
      type: 'string',
      nullable: false,
      primaryKey: false,
      length: null,
    })

    await wrapper.find('input[aria-label="Table 1 column 2 name"]').setValue('name')
    await applyLastUpdate(wrapper)
    await wrapper.find('input[aria-label="Table 1 column 2 length"]').setValue('120')
    await applyLastUpdate(wrapper)
    await wrapper.find('input[aria-label="Table 1 column 2 nullable"]').setValue(true)
    tables = await applyLastUpdate(wrapper)
    expect(tables[0].columns[1]).toMatchObject({
      name: 'name',
      nullable: true,
      length: 120,
    })

    await wrapper.find('input[aria-label="Table 1 column 2 primary key"]').setValue(true)
    tables = await applyLastUpdate(wrapper)
    expect(tables[0].columns.map((column) => column.primaryKey)).toEqual([false, true])
    expect(wrapper.findAll('.scaffolding-hints li')).toHaveLength(0)

    await wrapper
      .findAll('button')
      .filter((button) => button.text() === 'Remove')
      .at(-1)!
      .trigger('click')
    tables = await applyLastUpdate(wrapper)
    expect(tables[0].columns).toHaveLength(1)

    await wrapper
      .findAll('button')
      .find((button) => button.text() === 'Remove table')!
      .trigger('click')
    tables = await applyLastUpdate(wrapper)
    expect(tables).toEqual([])
  })

  it('clears the length when the column type leaves string and hides the input', async () => {
    const wrapper = mountEditor([
      {
        name: 'product',
        columns: [
          { name: 'id', type: 'long', nullable: false, primaryKey: true, length: null },
          { name: 'name', type: 'string', nullable: false, primaryKey: false, length: 80 },
        ],
      },
    ])
    expect(wrapper.find('input[aria-label="Table 1 column 2 length"]').exists()).toBe(true)

    await wrapper.find('select[aria-label="Table 1 column 2 type"]').setValue('int')
    const tables = await applyLastUpdate(wrapper)
    expect(tables[0].columns[1]).toMatchObject({ type: 'int', length: null })
    expect(wrapper.find('input[aria-label="Table 1 column 2 length"]').exists()).toBe(false)
  })

  it('shows advisory hints until the table metadata is valid', async () => {
    const wrapper = mountEditor([
      {
        name: 'Bad Name',
        columns: [
          { name: 'id', type: 'long', nullable: false, primaryKey: false, length: null },
          { name: 'name', type: 'string', nullable: false, primaryKey: false, length: null },
        ],
      },
    ])
    const hints = wrapper.text()
    expect(hints).toContain('name must be snake_case')
    expect(hints).toContain('exactly one primary key')

    await wrapper.find('input[aria-label="Table 1 name"]').setValue('product')
    await applyLastUpdate(wrapper)
    await wrapper.find('input[aria-label="Table 1 column 1 primary key"]').setValue(true)
    await applyLastUpdate(wrapper)
    expect(wrapper.findAll('.scaffolding-hints li')).toHaveLength(0)
  })
})
