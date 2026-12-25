<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  deleteStack,
  listStacks,
  saveStack,
  type GoldenPath,
  type GoldenPathDefinition,
  type StackCapability,
} from '@/api/stacks'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/format'

const router = useRouter()
const auth = useAuthStore()

const stacks = ref<GoldenPath[] | null>(null)
const loading = ref(false)
const error = ref<{ code: string; message: string } | null>(null)
const message = ref<string | null>(null)
const confirmingId = ref<string | null>(null)

/** null = editor closed, '' = new stack, otherwise the id being edited. */
const editingId = ref<string | null>(null)
const saving = ref(false)
const formError = ref<string | null>(null)
const editorId = ref('')
const form = reactive({
  name: '',
  description: '',
  templateId: '',
  templateRange: '1.x',
  buildSystem: 'maven',
  capabilitiesJson: '[]',
  parametersJson: '{}',
})

const isAdmin = computed(() => auth.isAdmin)

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    stacks.value = await listStacks()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'Could not load golden paths.',
    }
  } finally {
    loading.value = false
  }
}

function openNew(): void {
  editingId.value = ''
  editorId.value = ''
  formError.value = null
  form.name = ''
  form.description = ''
  form.templateId = ''
  form.templateRange = '1.x'
  form.buildSystem = 'maven'
  form.capabilitiesJson = '[]'
  form.parametersJson = '{}'
}

function openEdit(stack: GoldenPath): void {
  editingId.value = stack.id
  editorId.value = stack.id
  formError.value = null
  form.name = stack.name
  form.description = stack.description
  form.templateId = stack.template.id
  form.templateRange = stack.template.versionRange
  form.buildSystem = stack.build.system
  form.capabilitiesJson = JSON.stringify(stack.capabilities, null, 2)
  form.parametersJson = JSON.stringify(stack.parameters, null, 2)
}

function closeEditor(): void {
  editingId.value = null
  formError.value = null
}

function parseJson<T>(label: string, text: string, fallback: T): T | null {
  if (!text.trim()) {
    return fallback
  }
  try {
    return JSON.parse(text) as T
  } catch {
    formError.value = `${label} is not valid JSON.`
    return null
  }
}

async function save(): Promise<void> {
  const id = editingId.value === '' ? editorId.value.trim() : (editingId.value ?? '')
  if (!id) {
    formError.value = 'A stack id is required.'
    return
  }
  const capabilities = parseJson<StackCapability[]>('Capabilities', form.capabilitiesJson, [])
  if (capabilities === null) {
    return
  }
  const parameters = parseJson<Record<string, unknown>>('Parameters', form.parametersJson, {})
  if (parameters === null) {
    return
  }
  const definition: GoldenPathDefinition = {
    name: form.name,
    description: form.description,
    template: { id: form.templateId.trim(), versionRange: form.templateRange.trim() },
    build: { system: form.buildSystem },
    capabilities,
    parameters,
  }
  saving.value = true
  formError.value = null
  message.value = null
  try {
    const saved = await saveStack(id, definition)
    editingId.value = null
    message.value = `Golden path "${saved.name}" saved.`
    await load()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    formError.value = apiError.message ?? 'The golden path could not be saved.'
  } finally {
    saving.value = false
  }
}

function onDelete(stack: GoldenPath): void {
  if (confirmingId.value !== stack.id) {
    confirmingId.value = stack.id
    return
  }
  confirmingId.value = null
  void remove(stack)
}

async function remove(stack: GoldenPath): Promise<void> {
  error.value = null
  message.value = null
  try {
    await deleteStack(stack.id)
    message.value = `Golden path "${stack.name}" deleted.`
    await load()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'The golden path could not be deleted.',
    }
  }
}

function useInWizard(stack: GoldenPath): void {
  void router.push({ path: '/create', query: { stack: stack.id } })
}

onMounted(load)
</script>

<template>
  <div class="stacks-page" :aria-busy="loading">
    <header class="page-head">
      <div>
        <p class="fx-eyebrow">V2.1</p>
        <h1>Golden paths</h1>
        <p class="page-copy">
          Approved technology stacks curated by administrators: a template, build system, capability
          providers and default parameters. Applying a path pre-fills the project wizard — the
          resolver still validates every choice.
        </p>
      </div>
      <el-button v-if="isAdmin" type="primary" plain @click="openNew">New golden path</el-button>
    </header>

    <div v-if="error" class="notice" role="alert">
      <div>
        <p class="notice-title">Golden paths are unavailable</p>
        <p class="notice-copy">{{ error.message }}</p>
        <p class="notice-trace fx-mono">{{ error.code }}</p>
      </div>
      <el-button plain @click="load">Retry</el-button>
    </div>

    <p v-if="message" class="page-message" role="status">{{ message }}</p>

    <section v-if="isAdmin && editingId !== null" class="editor" aria-label="Golden path editor">
      <div class="editor-grid">
        <label class="field">
          <span class="field-label">Id</span>
          <input
            v-model="editorId"
            class="field-input fx-mono"
            :disabled="editingId !== ''"
            placeholder="spring-web-sa-token"
            aria-label="Golden path id"
          />
        </label>
        <label class="field">
          <span class="field-label">Name</span>
          <input v-model="form.name" class="field-input" aria-label="Golden path name" />
        </label>
        <label class="field field-wide">
          <span class="field-label">Description</span>
          <input
            v-model="form.description"
            class="field-input"
            aria-label="Golden path description"
          />
        </label>
        <label class="field">
          <span class="field-label">Template id</span>
          <input
            v-model="form.templateId"
            class="field-input fx-mono"
            placeholder="org.forgex.template.spring-boot-web"
            aria-label="Template package id"
          />
        </label>
        <label class="field">
          <span class="field-label">Template range</span>
          <input
            v-model="form.templateRange"
            class="field-input fx-mono"
            aria-label="Template version range"
          />
        </label>
        <label class="field">
          <span class="field-label">Build system</span>
          <select v-model="form.buildSystem" class="field-input" aria-label="Build system">
            <option value="maven">maven</option>
            <option value="gradle">gradle</option>
            <option value="npm">npm</option>
            <option value="pip">pip</option>
            <option value="go">go</option>
            <option value="dotnet">dotnet</option>
          </select>
        </label>
        <label class="field field-wide">
          <span class="field-label">Capabilities (JSON array)</span>
          <textarea
            v-model="form.capabilitiesJson"
            class="field-input fx-mono"
            rows="5"
            spellcheck="false"
            aria-label="Capabilities JSON"
          />
        </label>
        <label class="field field-wide">
          <span class="field-label">Parameters (JSON object)</span>
          <textarea
            v-model="form.parametersJson"
            class="field-input fx-mono"
            rows="3"
            spellcheck="false"
            aria-label="Parameters JSON"
          />
        </label>
      </div>

      <p v-if="formError" class="form-error" role="alert">{{ formError }}</p>

      <div class="editor-actions">
        <el-button plain @click="closeEditor">Cancel</el-button>
        <el-button type="primary" plain :loading="saving" @click="save">Save golden path</el-button>
      </div>
    </section>

    <div v-if="loading && !stacks" class="page-loading" role="status">Loading golden paths…</div>

    <div v-else-if="stacks && stacks.length" class="stack-grid">
      <article v-for="stack in stacks" :key="stack.id" class="stack-card">
        <header class="stack-head">
          <div>
            <h2>{{ stack.name }}</h2>
            <p class="stack-id fx-mono">{{ stack.id }}</p>
          </div>
          <StatusBadge tone="info" :label="stack.build.system" />
        </header>
        <p v-if="stack.description" class="stack-description">{{ stack.description }}</p>

        <dl class="stack-meta">
          <div>
            <dt>Template</dt>
            <dd class="fx-mono">{{ stack.template.id }}@{{ stack.template.versionRange }}</dd>
          </div>
          <div v-for="capability in stack.capabilities" :key="capability.capability">
            <dt>{{ capability.capability }}</dt>
            <dd class="fx-mono">
              {{ capability.provider.id }}@{{ capability.provider.versionRange }}
              <span class="selection">{{ capability.selection }}</span>
            </dd>
          </div>
        </dl>

        <footer class="stack-footer">
          <span class="stack-updated">
            updated {{ formatDateTime(stack.updatedAt) }} by {{ stack.updatedBy }}
          </span>
          <span class="stack-actions">
            <el-button type="primary" size="small" @click="useInWizard(stack)">
              Use in wizard
            </el-button>
            <template v-if="isAdmin">
              <el-button plain size="small" @click="openEdit(stack)">Edit</el-button>
              <el-button
                v-if="confirmingId === stack.id"
                type="warning"
                size="small"
                @click="onDelete(stack)"
              >
                Confirm delete
              </el-button>
              <el-button v-else plain size="small" @click="onDelete(stack)">Delete</el-button>
            </template>
          </span>
        </footer>
      </article>
    </div>

    <div v-else-if="!loading" class="empty-state">
      <h3>No golden paths yet</h3>
      <p v-if="isAdmin">Curate an approved stack with the “New golden path” button.</p>
      <p v-else>An administrator has not published an approved stack yet.</p>
    </div>
  </div>
</template>

<style scoped>
.stacks-page {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 18px;
  flex-wrap: wrap;
}

.page-head h1 {
  margin: 2px 0 0;
  font-size: 20px;
  font-weight: 640;
}

.page-copy {
  margin-top: 6px;
  max-width: 78ch;
  font-size: 13px;
  color: var(--fx-muted);
  line-height: 1.5;
}

.page-message {
  margin: 0;
  font-size: 13px;
  color: var(--fx-moss);
}

.notice {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  padding: 14px 18px;
  border-radius: var(--fx-radius);
  border: 1px solid #f0cdc8;
  background: var(--fx-rust-soft);
}

.notice-title {
  font-weight: 620;
  font-size: 14px;
}

.notice-copy {
  margin-top: 2px;
  color: var(--fx-ink-soft);
  font-size: 13px;
}

.notice-trace {
  margin-top: 4px;
  font-size: 10px;
  color: var(--fx-muted);
}

.editor {
  padding: 16px 18px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.editor-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.field-wide {
  grid-column: 1 / -1;
}

.field-label {
  font-size: 11px;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--fx-faint);
  font-weight: 600;
}

.field-input {
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  font-size: 13px;
  color: inherit;
}

textarea.field-input {
  font-size: 12px;
}

.form-error {
  margin: 0;
  font-size: 12.5px;
  color: var(--fx-rust);
}

.editor-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.page-loading,
.empty-state p {
  font-size: 13px;
  color: var(--fx-muted);
}

.stack-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.stack-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px 18px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
}

.stack-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.stack-head h2 {
  margin: 0;
  font-size: 15px;
  font-weight: 620;
}

.stack-id {
  margin-top: 3px;
  font-size: 11px;
  color: var(--fx-muted);
}

.stack-description {
  margin: 0;
  font-size: 13px;
  color: var(--fx-ink-soft);
}

.stack-meta {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 12px;
}

.stack-meta div {
  display: flex;
  gap: 10px;
  align-items: baseline;
}

.stack-meta dt {
  min-width: 110px;
  color: var(--fx-muted);
}

.stack-meta dd {
  margin: 0;
  font-size: 11px;
  color: var(--fx-ink-soft);
}

.selection {
  margin-left: 6px;
  color: var(--fx-muted);
}

.stack-footer {
  margin-top: auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  border-top: 1px solid var(--fx-line);
  padding-top: 10px;
}

.stack-updated {
  font-size: 11px;
  color: var(--fx-muted);
}

.stack-actions {
  display: inline-flex;
  gap: 8px;
  align-items: center;
}

@media (max-width: 900px) {
  .stack-grid,
  .editor-grid {
    grid-template-columns: 1fr;
  }
}
</style>
