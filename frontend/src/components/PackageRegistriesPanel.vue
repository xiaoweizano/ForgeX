<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import SectionCard from '@/components/SectionCard.vue'
import { deleteRegistry, listRegistries, saveRegistry, type PrivateRegistryView } from '@/api/registries'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const registries = ref<PrivateRegistryView[]>([])
const loading = ref(false)
const saving = ref(false)
const error = ref<string | null>(null)
const message = ref<string | null>(null)
const formError = ref<string | null>(null)
const confirmingId = ref<string | null>(null)

const newId = ref('')
const newName = ref('')
const newBaseUrl = ref('')
const newUsername = ref('')
const newPassword = ref('')

const visible = computed(() => auth.isAdmin)

async function load(): Promise<void> {
  if (!visible.value) {
    return
  }
  loading.value = true
  error.value = null
  try {
    registries.value = await listRegistries()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Could not load the registries.'
  } finally {
    loading.value = false
  }
}

async function add(): Promise<void> {
  saving.value = true
  formError.value = null
  message.value = null
  try {
    const saved = await saveRegistry(newId.value.trim(), {
      name: newName.value.trim(),
      baseUrl: newBaseUrl.value.trim(),
      username: newUsername.value.trim(),
      password: newPassword.value,
    })
    registries.value = [...registries.value.filter((item) => item.id !== saved.id), saved].sort((a, b) =>
      a.id.localeCompare(b.id),
    )
    message.value = `Registry '${saved.id}' saved. Members can now browse and pull from it.`
    newId.value = ''
    newName.value = ''
    newBaseUrl.value = ''
    newUsername.value = ''
    newPassword.value = ''
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    formError.value = apiError.message ?? 'Saving the registry failed.'
  } finally {
    saving.value = false
  }
}

async function remove(registry: PrivateRegistryView): Promise<void> {
  if (confirmingId.value !== registry.id) {
    confirmingId.value = registry.id
    return
  }
  confirmingId.value = null
  error.value = null
  try {
    await deleteRegistry(registry.id)
    registries.value = registries.value.filter((item) => item.id !== registry.id)
    message.value = `Registry '${registry.id}' removed.`
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Removing the registry failed.'
  }
}

onMounted(load)
</script>

<template>
  <SectionCard v-if="visible" title="Private package registries" subtitle="Remote ForgeX servers members can pull packages from">
    <p class="panel-copy">
      A registry is another ForgeX server. ForgeX logs in there with the account configured below
      and offers its enabled, shared catalog to members for browsing and pulling. Pulled versions go
      through the normal import validation and arrive disabled and untrusted. The base URL must be
      https (http only for localhost); the password is stored server-side and never shown again.
    </p>

    <div v-if="error" class="panel-error" role="alert">{{ error }}</div>
    <p v-if="message" class="panel-message" role="status">{{ message }}</p>
    <div v-if="loading" class="panel-loading" role="status">Loading registries…</div>

    <ul v-else-if="registries.length" class="registry-list">
      <li v-for="registry in registries" :key="registry.id" class="registry-row">
        <span class="registry-id fx-mono">{{ registry.id }}</span>
        <span class="registry-name">{{ registry.name }}</span>
        <span class="registry-url fx-mono">{{ registry.baseUrl }}</span>
        <span class="registry-user fx-mono">{{ registry.username }}</span>
        <el-button
          :type="confirmingId === registry.id ? 'danger' : 'warning'"
          size="small"
          @click="remove(registry)"
        >
          {{ confirmingId === registry.id ? 'Confirm remove' : 'Remove' }}
        </el-button>
      </li>
    </ul>
    <p v-else-if="!loading" class="panel-empty">No registries configured.</p>

    <form class="registry-form" @submit.prevent="add">
      <p class="form-title">Add or replace a registry</p>
      <div v-if="formError" class="panel-error" role="alert">{{ formError }}</div>
      <div class="form-grid">
        <label>
          Registry id
          <input v-model="newId" class="form-input" placeholder="corp-registry" aria-label="Registry id" />
        </label>
        <label>
          Display name
          <input v-model="newName" class="form-input" placeholder="Corp packages" aria-label="Registry name" />
        </label>
        <label>
          Base URL
          <input
            v-model="newBaseUrl"
            class="form-input"
            placeholder="https://packages.example.com"
            aria-label="Registry base URL"
          />
        </label>
        <label>
          Account on the remote server
          <input v-model="newUsername" class="form-input" placeholder="registry-reader" aria-label="Registry username" />
        </label>
        <label>
          Password
          <input
            v-model="newPassword"
            class="form-input"
            type="password"
            placeholder="••••••••"
            aria-label="Registry password"
          />
        </label>
      </div>
      <el-button type="primary" native-type="submit" :loading="saving">Save registry</el-button>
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

.registry-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 10px 0;
  padding: 0;
  list-style: none;
}

.registry-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  padding: 8px 10px;
  border: 1px solid var(--fx-line);
  border-radius: 8px;
  background: var(--fx-surface-muted);
}

.registry-id {
  font-size: 12px;
  font-weight: 620;
}

.registry-name {
  font-size: 12px;
  color: var(--fx-ink-soft);
}

.registry-url,
.registry-user {
  font-size: 11px;
  color: var(--fx-muted);
  overflow-wrap: anywhere;
}

.registry-form {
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
