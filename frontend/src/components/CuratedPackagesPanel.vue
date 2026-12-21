<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import SectionCard from '@/components/SectionCard.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { getCuratedPackages, updateCuratedPackages } from '@/api/packages'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const providers = ref('')
const templates = ref('')
const savedProviders = ref<string[]>([])
const savedTemplates = ref<string[]>([])
const loading = ref(false)
const saving = ref(false)
const error = ref<string | null>(null)
const message = ref<string | null>(null)

const visible = computed(() => auth.isAdmin)
const active = computed(() => savedProviders.value.length + savedTemplates.value.length > 0)

function parseList(text: string): string[] {
  return text
    .split('\n')
    .map((line) => line.trim())
    .filter((line) => line.length > 0)
}

async function load(): Promise<void> {
  if (!visible.value) {
    return
  }
  loading.value = true
  error.value = null
  try {
    const curated = await getCuratedPackages()
    savedProviders.value = curated.providers
    savedTemplates.value = curated.templates
    providers.value = curated.providers.join('\n')
    templates.value = curated.templates.join('\n')
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Could not load the curated packages.'
  } finally {
    loading.value = false
  }
}

async function save(): Promise<void> {
  saving.value = true
  error.value = null
  message.value = null
  try {
    const curated = await updateCuratedPackages({
      providers: parseList(providers.value),
      templates: parseList(templates.value),
    })
    savedProviders.value = curated.providers
    savedTemplates.value = curated.templates
    providers.value = curated.providers.join('\n')
    templates.value = curated.templates.join('\n')
    message.value = 'Curated packages updated.'
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'The curated packages could not be saved.'
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <SectionCard
    v-if="visible"
    title="Curated packages"
    eyebrow="Governance"
    description="Mark installed packages as curated (featured): they receive a Curated badge in the catalog, sort before other packages and can be filtered. One package id per line; an empty list clears curation for that type."
  >
    <template #actions>
      <StatusBadge
        :tone="active ? 'success' : 'neutral'"
        :label="
          active ? `${savedProviders.length + savedTemplates.length} curated` : 'Nothing curated'
        "
      />
    </template>

    <div v-if="loading" class="curated-loading" role="status">Loading the curated packages…</div>

    <template v-else>
      <div v-if="error" class="curated-error" role="alert">{{ error }}</div>
      <p v-if="message" class="curated-message" role="status">{{ message }}</p>

      <div class="curated-columns">
        <label class="curated-field">
          <span class="curated-label">Curated providers</span>
          <textarea
            v-model="providers"
            class="curated-input fx-mono"
            rows="4"
            spellcheck="false"
            placeholder="org.forgex.auth.sa-token"
            aria-label="Curated providers"
          />
        </label>
        <label class="curated-field">
          <span class="curated-label">Curated templates</span>
          <textarea
            v-model="templates"
            class="curated-input fx-mono"
            rows="4"
            spellcheck="false"
            placeholder="org.forgex.template.spring-boot-web"
            aria-label="Curated templates"
          />
        </label>
      </div>

      <footer class="curated-footer">
        <p class="curated-note">
          Each package id must be installed (any non-tombstoned version). Changes are audited.
        </p>
        <el-button type="primary" plain :loading="saving" @click="save"
          >Save curated packages</el-button
        >
      </footer>
    </template>
  </SectionCard>
</template>

<style scoped>
.curated-loading {
  font-size: 13px;
  color: var(--fx-muted);
}

.curated-error {
  margin-bottom: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  border: 1px solid #f2cdc8;
  font-size: 12.5px;
  color: var(--fx-rust);
}

.curated-message {
  margin: 0 0 10px;
  font-size: 12.5px;
  color: var(--fx-moss);
}

.curated-columns {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.curated-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.curated-label {
  font-size: 11px;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--fx-faint);
  font-weight: 600;
}

.curated-input {
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font-size: 12px;
  color: inherit;
  resize: vertical;
}

.curated-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-top: 14px;
  flex-wrap: wrap;
}

.curated-note {
  margin: 0;
  max-width: 78ch;
  font-size: 12px;
  color: var(--fx-muted);
  line-height: 1.5;
}

@media (max-width: 800px) {
  .curated-columns {
    grid-template-columns: 1fr;
  }
}
</style>
