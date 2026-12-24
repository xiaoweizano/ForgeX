<script setup lang="ts">
import { computed } from 'vue'
import {
  SCAFFOLD_COLUMN_TYPES,
  scaffoldingHints,
  type ScaffoldColumnDraft,
  type ScaffoldColumnType,
  type ScaffoldTableDraft,
} from './wizard-spec'

const props = defineProps<{ modelValue: ScaffoldTableDraft[] }>()
const emit = defineEmits<{ 'update:modelValue': [value: ScaffoldTableDraft[]] }>()

const hints = computed(() => scaffoldingHints(props.modelValue))

function update(tables: ScaffoldTableDraft[]): void {
  emit('update:modelValue', tables)
}

function addTable(): void {
  const index = props.modelValue.length + 1
  update([
    ...props.modelValue,
    {
      name: `table_${index}`,
      columns: [{ name: 'id', type: 'long', nullable: false, primaryKey: true, length: null }],
    },
  ])
}

function removeTable(tableIndex: number): void {
  update(props.modelValue.filter((_, index) => index !== tableIndex))
}

function addColumn(tableIndex: number): void {
  update(
    props.modelValue.map((table, index) =>
      index === tableIndex
        ? {
            ...table,
            columns: [
              ...table.columns,
              {
                name: `column_${table.columns.length + 1}`,
                type: 'string' as ScaffoldColumnType,
                nullable: false,
                primaryKey: table.columns.length === 0,
                length: null,
              },
            ],
          }
        : table,
    ),
  )
}

function removeColumn(tableIndex: number, columnIndex: number): void {
  update(
    props.modelValue.map((table, index) =>
      index === tableIndex
        ? { ...table, columns: table.columns.filter((_, i) => i !== columnIndex) }
        : table,
    ),
  )
}

function updateTableName(tableIndex: number, name: string): void {
  update(
    props.modelValue.map((table, index) => (index === tableIndex ? { ...table, name } : table)),
  )
}

function updateColumn(
  tableIndex: number,
  columnIndex: number,
  patch: Partial<ScaffoldColumnDraft>,
): void {
  update(
    props.modelValue.map((table, index) =>
      index === tableIndex
        ? {
            ...table,
            columns: table.columns.map((column, ci) =>
              ci === columnIndex ? { ...column, ...patch } : column,
            ),
          }
        : table,
    ),
  )
}

function setPrimaryKey(tableIndex: number, columnIndex: number): void {
  update(
    props.modelValue.map((table, index) =>
      index === tableIndex
        ? {
            ...table,
            columns: table.columns.map((column, ci) => ({
              ...column,
              primaryKey: ci === columnIndex,
            })),
          }
        : table,
    ),
  )
}

function setType(tableIndex: number, columnIndex: number, raw: string): void {
  const type = raw as ScaffoldColumnType
  if (!SCAFFOLD_COLUMN_TYPES.includes(type)) {
    return
  }
  updateColumn(tableIndex, columnIndex, {
    type,
    length: type === 'string' ? props.modelValue[tableIndex].columns[columnIndex].length : null,
  })
}

function setLength(tableIndex: number, columnIndex: number, raw: string): void {
  const trimmed = raw.trim()
  if (trimmed === '') {
    updateColumn(tableIndex, columnIndex, { length: null })
    return
  }
  const parsed = Number(trimmed)
  updateColumn(tableIndex, columnIndex, { length: Number.isFinite(parsed) ? parsed : null })
}
</script>

<template>
  <section class="scaffolding-editor">
    <div class="scaffolding-head">
      <div>
        <h3 class="scaffolding-title">Database scaffolding (optional)</h3>
        <p class="scaffolding-note">
          Declare tables for CRUD scaffolding providers (Java JPA, Node, Python, Go). The resolver
          validates the structure; the backend remains authoritative.
        </p>
      </div>
      <el-button plain size="small" @click="addTable">Add table</el-button>
    </div>

    <p v-if="modelValue.length === 0" class="scaffolding-empty">
      No tables declared. Projects without scaffolding providers stay unaffected.
    </p>

    <article v-for="(table, tableIndex) in modelValue" :key="tableIndex" class="scaffold-table">
      <div class="scaffold-table-head">
        <label class="scaffold-name-field">
          <span class="fx-mono scaffold-key">Table name</span>
          <input
            type="text"
            :value="table.name"
            placeholder="product"
            :aria-label="`Table ${tableIndex + 1} name`"
            @input="updateTableName(tableIndex, ($event.target as HTMLInputElement).value)"
          />
        </label>
        <el-button plain size="small" @click="addColumn(tableIndex)">Add column</el-button>
        <el-button plain size="small" @click="removeTable(tableIndex)">Remove table</el-button>
      </div>

      <table class="scaffold-columns">
        <thead>
          <tr>
            <th scope="col">Column</th>
            <th scope="col">Type</th>
            <th scope="col">Nullable</th>
            <th scope="col">Primary key</th>
            <th scope="col">Length</th>
            <th scope="col"><span class="fx-visually-hidden">Actions</span></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(column, columnIndex) in table.columns" :key="columnIndex">
            <td>
              <input
                type="text"
                :value="column.name"
                :aria-label="`Table ${tableIndex + 1} column ${columnIndex + 1} name`"
                @input="
                  updateColumn(tableIndex, columnIndex, {
                    name: ($event.target as HTMLInputElement).value,
                  })
                "
              />
            </td>
            <td>
              <select
                :value="column.type"
                :aria-label="`Table ${tableIndex + 1} column ${columnIndex + 1} type`"
                @change="
                  setType(tableIndex, columnIndex, ($event.target as HTMLSelectElement).value)
                "
              >
                <option v-for="type in SCAFFOLD_COLUMN_TYPES" :key="type" :value="type">
                  {{ type }}
                </option>
              </select>
            </td>
            <td>
              <input
                type="checkbox"
                :checked="column.nullable"
                :aria-label="`Table ${tableIndex + 1} column ${columnIndex + 1} nullable`"
                @change="
                  updateColumn(tableIndex, columnIndex, {
                    nullable: ($event.target as HTMLInputElement).checked,
                  })
                "
              />
            </td>
            <td>
              <input
                type="radio"
                :name="`scaffold-primary-key-${tableIndex}`"
                :checked="column.primaryKey"
                :aria-label="`Table ${tableIndex + 1} column ${columnIndex + 1} primary key`"
                @change="setPrimaryKey(tableIndex, columnIndex)"
              />
            </td>
            <td>
              <input
                v-if="column.type === 'string'"
                type="number"
                min="1"
                max="4000"
                :value="column.length ?? ''"
                :aria-label="`Table ${tableIndex + 1} column ${columnIndex + 1} length`"
                @input="
                  setLength(tableIndex, columnIndex, ($event.target as HTMLInputElement).value)
                "
              />
              <span v-else class="scaffold-dash">—</span>
            </td>
            <td>
              <el-button plain size="small" @click="removeColumn(tableIndex, columnIndex)">
                Remove
              </el-button>
            </td>
          </tr>
        </tbody>
      </table>
    </article>

    <ul v-if="hints.length" class="scaffolding-hints" role="alert">
      <li v-for="hint in hints" :key="hint">{{ hint }}</li>
    </ul>
  </section>
</template>

<style scoped>
.scaffolding-editor {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px dashed var(--fx-line);
}

.scaffolding-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
}

.scaffolding-title {
  font-size: 13px;
  margin: 0 0 4px;
}

.scaffolding-note,
.scaffolding-empty {
  font-size: 11.5px;
  color: var(--fx-muted);
  line-height: 1.5;
  margin: 0;
}

.scaffold-table {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
  border: 1px solid var(--fx-line);
  border-radius: var(--fx-radius);
}

.scaffold-table-head {
  display: flex;
  align-items: flex-end;
  gap: 8px;
}

.scaffold-name-field {
  display: flex;
  flex-direction: column;
  gap: 3px;
  flex: 1;
}

.scaffold-key {
  font-size: 11px;
  color: var(--fx-muted);
}

.scaffold-name-field input,
.scaffold-columns input[type='text'],
.scaffold-columns select,
.scaffold-columns input[type='number'] {
  border: 1px solid var(--fx-line);
  border-radius: 4px;
  padding: 4px 6px;
  font: inherit;
  font-size: 12px;
  background: var(--fx-paper);
  color: inherit;
}

.scaffold-columns {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}

.scaffold-columns th {
  text-align: left;
  font-weight: 600;
  font-size: 11px;
  color: var(--fx-muted);
  padding: 4px 6px;
}

.scaffold-columns td {
  padding: 3px 6px;
  vertical-align: middle;
}

.scaffold-columns td input[type='text'] {
  width: 100%;
  box-sizing: border-box;
}

.scaffold-columns td input[type='number'] {
  width: 86px;
}

.scaffold-dash {
  color: var(--fx-muted);
}

.scaffolding-hints {
  margin: 0;
  padding-left: 18px;
  font-size: 11.5px;
  color: var(--fx-rust);
}
</style>
