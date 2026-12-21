<script setup lang="ts">
import { computed, ref } from 'vue'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  importOfflineCatalog,
  offlineCatalogExportUrl,
  type OfflineImportResult,
} from '@/api/offline-catalog'
import { useAuthStore } from '@/stores/auth'

const emit = defineEmits<{ imported: [] }>()

const auth = useAuthStore()

const fileInput = ref<HTMLInputElement | null>(null)
const importing = ref(false)
const error = ref<string | null>(null)
const result = ref<OfflineImportResult | null>(null)

const visible = computed(() => auth.isAdmin)

function pick(): void {
  fileInput.value?.click()
}

async function onFileChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0] ?? null
  input.value = ''
  if (!file) {
    return
  }
  importing.value = true
  error.value = null
  result.value = null
  try {
    result.value = await importOfflineCatalog(file)
    emit('imported')
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'The offline catalog bundle could not be imported.'
  } finally {
    importing.value = false
  }
}
</script>

<template>
  <section v-if="visible" class="offline-panel" aria-label="Offline package catalog">
    <div class="panel-head">
      <div class="panel-copy">
        <p class="fx-eyebrow">Offline catalog (air-gapped)</p>
        <p class="panel-note">
          Export every enabled package version as one deterministic bundle, carry it across the air
          gap and import it here. Each archive runs the regular import pipeline and arrives
          <strong>disabled and untrusted</strong> until explicitly enabled.
        </p>
      </div>
      <div class="panel-actions">
        <a class="export-link" :href="offlineCatalogExportUrl()" download>Export bundle</a>
        <input
          ref="fileInput"
          type="file"
          accept=".zip,application/zip"
          class="fx-visually-hidden"
          aria-label="Choose an offline catalog bundle"
          @change="onFileChange"
        />
        <el-button plain :loading="importing" @click="pick">Import bundle…</el-button>
      </div>
    </div>

    <p v-if="error" class="panel-error" role="alert">{{ error }}</p>

    <div v-if="result" class="result" role="status">
      <div class="result-summary">
        <StatusBadge
          :tone="result.failed ? 'warning' : 'success'"
          :label="`${result.imported} imported · ${result.idempotent} unchanged · ${result.failed} failed`"
        />
        <span class="fx-mono result-total">{{ result.total }} packages in bundle</span>
      </div>
      <ul v-if="result.failed" class="failed-list">
        <li
          v-for="item in result.packages.filter((entry) => entry.outcome === 'FAILED')"
          :key="item.type + ':' + item.packageId + ':' + item.version"
          class="fx-mono"
        >
          {{ item.type }} · {{ item.packageId }}@{{ item.version }}
        </li>
      </ul>
    </div>
  </section>
</template>

<style scoped>
.offline-panel {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 16px 18px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
}

.panel-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
  flex-wrap: wrap;
}

.panel-copy {
  max-width: 74ch;
}

.panel-note {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--fx-muted);
  line-height: 1.5;
}

.panel-actions {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.export-link {
  font-size: 13px;
  font-weight: 560;
  color: var(--fx-ember);
  text-decoration: none;
}

.export-link:hover {
  text-decoration: underline;
}

.panel-error {
  margin: 0;
  font-size: 12.5px;
  color: var(--fx-rust);
}

.result-summary {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.result-total {
  font-size: 11px;
  color: var(--fx-muted);
}

.failed-list {
  margin: 8px 0 0;
  padding-left: 18px;
  font-size: 11px;
  color: var(--fx-rust);
}
</style>
