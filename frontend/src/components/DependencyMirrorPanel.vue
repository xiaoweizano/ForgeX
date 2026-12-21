<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import SectionCard from '@/components/SectionCard.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { getDependencyMirrors, updateDependencyMirrors, type DependencyMirror } from '@/api/system'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const mirrors = ref<DependencyMirror[]>([])
const entriesText = ref('')
const loading = ref(false)
const saving = ref(false)
const error = ref<string | null>(null)
const message = ref<string | null>(null)

const visible = computed(() => auth.isAdmin)
const active = computed(() => mirrors.value.length > 0)

function toText(entries: DependencyMirror[]): string {
  return entries.map((mirror) => `${mirror.id} ${mirror.url}`).join('\n')
}

function parseEntries(text: string): DependencyMirror[] {
  const entries: DependencyMirror[] = []
  for (const line of text.split('\n')) {
    const trimmed = line.trim()
    if (!trimmed) {
      continue
    }
    const parts = trimmed.split(/\s+/)
    if (parts.length < 2) {
      throw new Error(`Each line needs "<id> <url>": ${trimmed}`)
    }
    entries.push({ id: parts[0], url: parts.slice(1).join(' ') })
  }
  return entries
}

async function load(): Promise<void> {
  if (!visible.value) {
    return
  }
  loading.value = true
  error.value = null
  try {
    mirrors.value = await getDependencyMirrors()
    entriesText.value = toText(mirrors.value)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Could not load the dependency mirrors.'
  } finally {
    loading.value = false
  }
}

async function save(): Promise<void> {
  let entries: DependencyMirror[]
  try {
    entries = parseEntries(entriesText.value)
  } catch (cause) {
    error.value = (cause as Error).message
    return
  }
  saving.value = true
  error.value = null
  message.value = null
  try {
    mirrors.value = await updateDependencyMirrors(entries)
    entriesText.value = toText(mirrors.value)
    message.value = 'Dependency mirrors updated.'
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'The dependency mirrors could not be saved.'
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <SectionCard
    v-if="visible"
    title="Dependency mirrors (private repositories)"
    eyebrow="Governance"
    description="Private Maven/Gradle repository mirrors for generated projects. Mirrors are frozen into new generation plans and written into generated build files (Maven repositories/pluginRepositories, Gradle repositories). Existing plans stay immutable."
  >
    <template #actions>
      <StatusBadge
        :tone="active ? 'success' : 'neutral'"
        :label="active ? `${mirrors.length} mirror(s)` : 'No mirrors'"
      />
    </template>

    <div v-if="loading" class="mirror-loading" role="status">Loading dependency mirrors…</div>

    <template v-else>
      <div v-if="error" class="mirror-error" role="alert">{{ error }}</div>
      <p v-if="message" class="mirror-message" role="status">{{ message }}</p>

      <label class="mirror-field">
        <span class="mirror-label">Mirrors — one per line: &lt;id&gt; &lt;url&gt;</span>
        <textarea
          v-model="entriesText"
          class="mirror-input fx-mono"
          rows="4"
          spellcheck="false"
          placeholder="acme https://repo.acme.example/repository/maven-public"
          aria-label="Dependency mirrors"
        />
      </label>

      <footer class="mirror-footer">
        <p class="mirror-note">
          Ids match <code class="fx-mono">[a-z0-9][a-z0-9-]{0,31}</code>; URLs must be plain
          <code class="fx-mono">http(s)</code> URLs without credentials, query strings or fragments.
          An empty list clears all mirrors.
        </p>
        <el-button type="primary" plain :loading="saving" @click="save">Save mirrors</el-button>
      </footer>
    </template>
  </SectionCard>
</template>

<style scoped>
.mirror-loading {
  font-size: 13px;
  color: var(--fx-muted);
}

.mirror-error {
  margin-bottom: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  border: 1px solid #f2cdc8;
  font-size: 12.5px;
  color: var(--fx-rust);
}

.mirror-message {
  margin: 0 0 10px;
  font-size: 12.5px;
  color: var(--fx-moss);
}

.mirror-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.mirror-label {
  font-size: 11px;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--fx-faint);
  font-weight: 600;
}

.mirror-input {
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font-size: 12px;
  color: inherit;
  resize: vertical;
}

.mirror-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-top: 12px;
  flex-wrap: wrap;
}

.mirror-note {
  margin: 0;
  max-width: 78ch;
  font-size: 12px;
  color: var(--fx-muted);
  line-height: 1.5;
}
</style>
