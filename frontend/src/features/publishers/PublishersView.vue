<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  deletePublisher,
  listPublishers,
  savePublisher,
  type PublisherEntry,
  type PublisherProfileDefinition,
} from '@/api/publishers'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/format'

const auth = useAuthStore()

const publishers = ref<PublisherEntry[] | null>(null)
const loading = ref(false)
const error = ref<{ code: string; message: string } | null>(null)
const message = ref<string | null>(null)
const confirmingId = ref<string | null>(null)

/** null = editor closed, '' = new publisher, otherwise the id being edited. */
const editingId = ref<string | null>(null)
const editorId = ref('')
const saving = ref(false)
const formError = ref<string | null>(null)
const form = reactive<PublisherProfileDefinition>({
  displayName: '',
  description: '',
  homepage: '',
  contactEmail: '',
})

const isAdmin = computed(() => auth.isAdmin)

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    publishers.value = await listPublishers()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'Could not load publishers.',
    }
  } finally {
    loading.value = false
  }
}

function openNew(): void {
  editingId.value = ''
  editorId.value = ''
  formError.value = null
  form.displayName = ''
  form.description = ''
  form.homepage = ''
  form.contactEmail = ''
}

function openEdit(publisher: PublisherEntry): void {
  editingId.value = publisher.publisherId
  editorId.value = publisher.publisherId
  formError.value = null
  form.displayName = publisher.displayName
  form.description = publisher.description
  form.homepage = publisher.homepage
  form.contactEmail = publisher.contactEmail
}

function closeEditor(): void {
  editingId.value = null
  formError.value = null
}

async function save(): Promise<void> {
  const id = editingId.value === '' ? editorId.value.trim() : (editingId.value ?? '')
  if (!id) {
    formError.value = 'A publisher id is required.'
    return
  }
  saving.value = true
  formError.value = null
  message.value = null
  try {
    const saved = await savePublisher(id, {
      displayName: form.displayName.trim(),
      description: form.description.trim(),
      homepage: form.homepage.trim(),
      contactEmail: form.contactEmail.trim(),
    })
    editingId.value = null
    message.value = `Publisher "${saved.displayName}" saved.`
    await load()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    formError.value = apiError.message ?? 'The publisher profile could not be saved.'
  } finally {
    saving.value = false
  }
}

function onDelete(publisher: PublisherEntry): void {
  if (confirmingId.value !== publisher.publisherId) {
    confirmingId.value = publisher.publisherId
    return
  }
  confirmingId.value = null
  void remove(publisher)
}

async function remove(publisher: PublisherEntry): Promise<void> {
  error.value = null
  message.value = null
  try {
    await deletePublisher(publisher.publisherId)
    message.value = `Publisher "${publisher.displayName}" removed.`
    await load()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'The publisher profile could not be removed.',
    }
  }
}

onMounted(load)
</script>

<template>
  <div class="publishers-page" :aria-busy="loading">
    <header class="page-head">
      <div>
        <p class="fx-eyebrow">V2.2</p>
        <h1>Publishers</h1>
        <p class="page-copy">
          The publisher directory: curated profiles combined with signing key registration and the
          packages whose manifests declare each publisher.
        </p>
      </div>
      <el-button v-if="isAdmin" type="primary" plain @click="openNew">New publisher</el-button>
    </header>

    <div v-if="error" class="notice" role="alert">
      <div>
        <p class="notice-title">Publishers are unavailable</p>
        <p class="notice-copy">{{ error.message }}</p>
        <p class="notice-trace fx-mono">{{ error.code }}</p>
      </div>
      <el-button plain @click="load">Retry</el-button>
    </div>

    <p v-if="message" class="page-message" role="status">{{ message }}</p>

    <section
      v-if="isAdmin && editingId !== null"
      class="editor"
      aria-label="Publisher profile editor"
    >
      <div class="editor-grid">
        <label class="field">
          <span class="field-label">Publisher id</span>
          <input
            v-model="editorId"
            class="field-input fx-mono"
            :disabled="editingId !== ''"
            placeholder="com.acme.publishing"
            aria-label="Publisher id"
          />
        </label>
        <label class="field">
          <span class="field-label">Display name</span>
          <input
            v-model="form.displayName"
            class="field-input"
            aria-label="Publisher display name"
          />
        </label>
        <label class="field field-wide">
          <span class="field-label">Description</span>
          <input
            v-model="form.description"
            class="field-input"
            aria-label="Publisher description"
          />
        </label>
        <label class="field">
          <span class="field-label">Homepage</span>
          <input
            v-model="form.homepage"
            class="field-input fx-mono"
            placeholder="https://acme.example"
            aria-label="Publisher homepage"
          />
        </label>
        <label class="field">
          <span class="field-label">Contact email</span>
          <input
            v-model="form.contactEmail"
            class="field-input fx-mono"
            placeholder="team@acme.example"
            aria-label="Publisher contact email"
          />
        </label>
      </div>
      <p v-if="formError" class="form-error" role="alert">{{ formError }}</p>
      <div class="editor-actions">
        <el-button plain @click="closeEditor">Cancel</el-button>
        <el-button type="primary" plain :loading="saving" @click="save">Save publisher</el-button>
      </div>
    </section>

    <div v-if="loading && !publishers" class="page-loading" role="status">Loading publishers…</div>

    <div v-else-if="publishers && publishers.length" class="publisher-grid">
      <article v-for="publisher in publishers" :key="publisher.publisherId" class="publisher-card">
        <header class="publisher-head">
          <div>
            <h2>{{ publisher.displayName }}</h2>
            <p class="publisher-id fx-mono">{{ publisher.publisherId }}</p>
          </div>
          <StatusBadge
            :tone="publisher.keyRegistered ? 'success' : 'neutral'"
            :label="publisher.keyRegistered ? 'Key registered' : 'No signing key'"
          />
        </header>
        <p v-if="publisher.description" class="publisher-description">
          {{ publisher.description }}
        </p>

        <dl class="publisher-meta">
          <div v-if="publisher.homepage">
            <dt>Homepage</dt>
            <dd class="fx-mono">{{ publisher.homepage }}</dd>
          </div>
          <div v-if="publisher.contactEmail">
            <dt>Contact</dt>
            <dd class="fx-mono">{{ publisher.contactEmail }}</dd>
          </div>
          <div>
            <dt>Packages</dt>
            <dd class="fx-mono">
              {{ publisher.providerPackages }} provider(s) ·
              {{ publisher.templatePackages }} template(s)
            </dd>
          </div>
        </dl>

        <footer class="publisher-footer">
          <span class="publisher-updated">
            <template v-if="publisher.updatedAt">
              updated {{ formatDateTime(publisher.updatedAt) }} by {{ publisher.updatedBy }}
            </template>
            <template v-else>no profile yet</template>
          </span>
          <span v-if="isAdmin" class="publisher-actions">
            <el-button plain size="small" @click="openEdit(publisher)">
              {{ publisher.updatedAt ? 'Edit' : 'Add profile' }}
            </el-button>
            <template v-if="publisher.updatedAt">
              <el-button
                v-if="confirmingId === publisher.publisherId"
                type="warning"
                size="small"
                @click="onDelete(publisher)"
              >
                Confirm delete
              </el-button>
              <el-button v-else plain size="small" @click="onDelete(publisher)">Delete</el-button>
            </template>
          </span>
        </footer>
      </article>
    </div>

    <div v-else-if="!loading" class="empty-state">
      <h3>No publishers yet</h3>
      <p v-if="isAdmin">
        Add a publisher profile, register a signing key, or import a signed package.
      </p>
      <p v-else>No publishers have been registered yet.</p>
    </div>
  </div>
</template>

<style scoped>
.publishers-page {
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

.publisher-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.publisher-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px 18px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
}

.publisher-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.publisher-head h2 {
  margin: 0;
  font-size: 15px;
  font-weight: 620;
}

.publisher-id {
  margin-top: 3px;
  font-size: 11px;
  color: var(--fx-muted);
}

.publisher-description {
  margin: 0;
  font-size: 13px;
  color: var(--fx-ink-soft);
}

.publisher-meta {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 12px;
}

.publisher-meta div {
  display: flex;
  gap: 10px;
  align-items: baseline;
}

.publisher-meta dt {
  min-width: 90px;
  color: var(--fx-muted);
}

.publisher-meta dd {
  margin: 0;
  font-size: 11px;
  color: var(--fx-ink-soft);
}

.publisher-footer {
  margin-top: auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  border-top: 1px solid var(--fx-line);
  padding-top: 10px;
}

.publisher-updated {
  font-size: 11px;
  color: var(--fx-muted);
}

.publisher-actions {
  display: inline-flex;
  gap: 8px;
  align-items: center;
}

@media (max-width: 900px) {
  .publisher-grid,
  .editor-grid {
    grid-template-columns: 1fr;
  }
}
</style>
