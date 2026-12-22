<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import SectionCard from '@/components/SectionCard.vue'
import {
  deleteAiEndpoint,
  listAiEndpoints,
  saveAiEndpoint,
  type AiEndpointView,
} from '@/api/assistant'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const endpoints = ref<AiEndpointView[]>([])
const loading = ref(false)
const saving = ref(false)
const error = ref<string | null>(null)
const message = ref<string | null>(null)
const formError = ref<string | null>(null)
const confirmingId = ref<string | null>(null)

const newId = ref('')
const newName = ref('')
const newBaseUrl = ref('')
const newApiKey = ref('')
const newModel = ref('')
const newPromptVersion = ref('v1')

const visible = computed(() => auth.isAdmin)

async function load(): Promise<void> {
  if (!visible.value) {
    return
  }
  loading.value = true
  error.value = null
  try {
    endpoints.value = await listAiEndpoints()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Could not load the AI endpoints.'
  } finally {
    loading.value = false
  }
}

async function add(): Promise<void> {
  saving.value = true
  formError.value = null
  message.value = null
  try {
    const saved = await saveAiEndpoint(newId.value.trim(), {
      name: newName.value.trim(),
      baseUrl: newBaseUrl.value.trim(),
      apiKey: newApiKey.value,
      model: newModel.value.trim(),
      promptVersion: newPromptVersion.value.trim(),
    })
    endpoints.value = [...endpoints.value.filter((item) => item.id !== saved.id), saved].sort((a, b) =>
      a.id.localeCompare(b.id),
    )
    message.value = `AI endpoint '${saved.id}' saved. The assistant is now available to members.`
    newId.value = ''
    newName.value = ''
    newBaseUrl.value = ''
    newApiKey.value = ''
    newModel.value = ''
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    formError.value = apiError.message ?? 'Saving the AI endpoint failed.'
  } finally {
    saving.value = false
  }
}

async function remove(endpoint: AiEndpointView): Promise<void> {
  if (confirmingId.value !== endpoint.id) {
    confirmingId.value = endpoint.id
    return
  }
  confirmingId.value = null
  error.value = null
  try {
    await deleteAiEndpoint(endpoint.id)
    endpoints.value = endpoints.value.filter((item) => item.id !== endpoint.id)
    message.value = `AI endpoint '${endpoint.id}' removed. The assistant is now off.`
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Removing the AI endpoint failed.'
  }
}

onMounted(load)
</script>

<template>
  <SectionCard
    v-if="visible"
    title="AI design assistant"
    subtitle="OpenAI-compatible endpoint used by the project-design assistant"
  >
    <p class="panel-copy">
      ForgeX sends the user's requirements text and a catalog summary to this endpoint and shows
      the returned suggestion in the project wizard — always re-validated by the resolver. The API
      key is stored server-side and never shown again; the requirements text is never stored by
      ForgeX (the audit log records a prompt hash only).
    </p>

    <div v-if="error" class="panel-error" role="alert">{{ error }}</div>
    <p v-if="message" class="panel-message" role="status">{{ message }}</p>
    <div v-if="loading" class="panel-loading" role="status">Loading AI endpoints…</div>

    <ul v-else-if="endpoints.length" class="endpoint-list">
      <li v-for="endpoint in endpoints" :key="endpoint.id" class="endpoint-row">
        <span class="endpoint-id fx-mono">{{ endpoint.id }}</span>
        <span class="endpoint-name">{{ endpoint.name }}</span>
        <span class="endpoint-meta fx-mono">{{ endpoint.baseUrl }}</span>
        <span class="endpoint-meta fx-mono">{{ endpoint.model }} · prompt v{{ endpoint.promptVersion }}</span>
        <el-button
          :type="confirmingId === endpoint.id ? 'danger' : 'warning'"
          size="small"
          @click="remove(endpoint)"
        >
          {{ confirmingId === endpoint.id ? 'Confirm remove' : 'Remove' }}
        </el-button>
      </li>
    </ul>
    <p v-else-if="!loading" class="panel-empty">
      No AI endpoint configured — the assistant is off and the wizard shows no AI panel actions.
    </p>

    <form class="endpoint-form" @submit.prevent="add">
      <p class="form-title">Add or replace an AI endpoint</p>
      <div v-if="formError" class="panel-error" role="alert">{{ formError }}</div>
      <div class="form-grid">
        <label>
          Endpoint id
          <input v-model="newId" class="form-input" placeholder="internal-llm" aria-label="AI endpoint id" />
        </label>
        <label>
          Display name
          <input v-model="newName" class="form-input" placeholder="Internal LLM" aria-label="AI endpoint name" />
        </label>
        <label>
          Base URL
          <input
            v-model="newBaseUrl"
            class="form-input"
            placeholder="http://127.0.0.1:11434/v1"
            aria-label="AI endpoint base URL"
          />
        </label>
        <label>
          API key
          <input
            v-model="newApiKey"
            class="form-input"
            type="password"
            placeholder="••••••••"
            aria-label="AI endpoint API key"
          />
        </label>
        <label>
          Model
          <input v-model="newModel" class="form-input" placeholder="qwen2.5:14b" aria-label="AI model" />
        </label>
        <label>
          Prompt version
          <input v-model="newPromptVersion" class="form-input" placeholder="v1" aria-label="Prompt version" />
        </label>
      </div>
      <el-button type="primary" native-type="submit" :loading="saving">Save AI endpoint</el-button>
    </form>
  </SectionCard>
</template>

<style scoped>
.panel-copy {
  font-size: 12.5px;
  color: var(--fx-muted);
  line-height: 1.55;
  max-width: 78ch;
}

.panel-error {
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  border: 1px solid #f2cdc8;
  font-size: 12px;
  color: var(--fx-rust);
}

.panel-message {
  font-size: 12px;
  color: var(--fx-moss);
}

.panel-loading,
.panel-empty {
  font-size: 12.5px;
  color: var(--fx-muted);
}

.endpoint-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 10px 0;
  padding: 0;
  list-style: none;
}

.endpoint-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  padding: 8px 10px;
  border: 1px solid var(--fx-line);
  border-radius: 8px;
  background: var(--fx-surface-muted);
}

.endpoint-id {
  font-size: 12px;
  font-weight: 620;
}

.endpoint-name {
  font-size: 12px;
  color: var(--fx-ink-soft);
}

.endpoint-meta {
  font-size: 11px;
  color: var(--fx-muted);
  overflow-wrap: anywhere;
}

.endpoint-form {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed var(--fx-line);
  display: flex;
  flex-direction: column;
  gap: 10px;
  align-items: flex-start;
}

.form-title {
  font-size: 12px;
  font-weight: 620;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 10px;
  width: 100%;
}

.form-grid label {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 11px;
  color: var(--fx-muted);
}

.form-input {
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  color: inherit;
}

.form-input:focus-visible {
  outline: 2px solid var(--fx-ember);
  outline-offset: 1px;
}
</style>
