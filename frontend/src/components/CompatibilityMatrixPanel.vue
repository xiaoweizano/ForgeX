<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import SectionCard from '@/components/SectionCard.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  getCompatibilityMatrix,
  updateCompatibilityMatrix,
  type CompatibilityMatrix,
} from '@/api/system'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const matrix = ref<CompatibilityMatrix | null>(null)
const javaText = ref('')
const buildSystemsText = ref('')
const rangesText = ref('')
const blockedFamiliesText = ref('')
const loading = ref(false)
const saving = ref(false)
const error = ref<string | null>(null)
const message = ref<string | null>(null)

const visible = computed(() => auth.isAdmin)
const active = computed(() => {
  const value = matrix.value
  if (!value) {
    return false
  }
  return (
    value.allowedJava.length > 0 ||
    value.allowedBuildSystems.length > 0 ||
    Object.keys(value.dependencyRanges).length > 0 ||
    value.blockedFamilies.length > 0
  )
})
const violations = computed(() => (matrix.value?.artifacts ?? []).filter((item) => !item.compliant))

function parseList(text: string): string[] {
  return text
    .split(/[\n,]/)
    .map((item) => item.trim())
    .filter((item) => item.length > 0)
}

function toText(entries: Record<string, string>): string {
  return Object.entries(entries)
    .map(([key, range]) => `${key} ${range}`)
    .join('\n')
}

function parseRanges(text: string): Record<string, string> {
  const entries: Record<string, string> = {}
  for (const line of text.split('\n')) {
    const trimmed = line.trim()
    if (!trimmed) {
      continue
    }
    const parts = trimmed.split(/\s+/)
    const key = parts[0]
    const range = parts.length > 1 ? parts.slice(1).join(' ') : '*'
    if (key) {
      entries[key] = range
    }
  }
  return entries
}

function apply(value: CompatibilityMatrix): void {
  matrix.value = value
  javaText.value = value.allowedJava.join('\n')
  buildSystemsText.value = value.allowedBuildSystems.join('\n')
  rangesText.value = toText(value.dependencyRanges)
  blockedFamiliesText.value = value.blockedFamilies.join('\n')
}

async function load(): Promise<void> {
  if (!visible.value) {
    return
  }
  loading.value = true
  error.value = null
  try {
    apply(await getCompatibilityMatrix())
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Could not load the compatibility matrix.'
  } finally {
    loading.value = false
  }
}

async function save(): Promise<void> {
  saving.value = true
  error.value = null
  message.value = null
  try {
    apply(
      await updateCompatibilityMatrix({
        allowedJava: parseList(javaText.value),
        allowedBuildSystems: parseList(buildSystemsText.value),
        dependencyRanges: parseRanges(rangesText.value),
        blockedFamilies: parseList(blockedFamiliesText.value),
      }),
    )
    message.value = 'Compatibility matrix updated.'
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'The compatibility matrix could not be saved.'
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <SectionCard
    v-if="visible"
    title="Organization compatibility matrix"
    eyebrow="Governance"
    description="Organization bounds layered on the compatibility catalog: allowed Java versions, allowed build systems and accepted version ranges per catalogued dependency. An empty list leaves that dimension unrestricted; the resolver blocks violations with ORG_JAVA_NOT_ALLOWED / ORG_BUILD_SYSTEM_NOT_ALLOWED / ORG_DEPENDENCY_NOT_ALLOWED."
  >
    <template #actions>
      <StatusBadge
        :tone="active ? 'success' : 'neutral'"
        :label="active ? 'Matrix active' : 'Catalog defaults'"
      />
    </template>

    <div v-if="loading" class="matrix-loading" role="status">Loading the compatibility matrix…</div>

    <template v-else>
      <div v-if="error" class="matrix-error" role="alert">{{ error }}</div>
      <p v-if="message" class="matrix-message" role="status">{{ message }}</p>

      <div class="matrix-columns">
        <label class="matrix-field">
          <span class="matrix-label">Allowed Java versions</span>
          <textarea
            v-model="javaText"
            class="matrix-input fx-mono"
            rows="3"
            spellcheck="false"
            placeholder="21"
            aria-label="Allowed Java versions"
          />
        </label>
        <label class="matrix-field">
          <span class="matrix-label">Allowed build systems</span>
          <textarea
            v-model="buildSystemsText"
            class="matrix-input fx-mono"
            rows="3"
            spellcheck="false"
            placeholder="maven"
            aria-label="Allowed build systems"
          />
        </label>
        <label class="matrix-field matrix-wide">
          <span class="matrix-label">Dependency ranges (catalog key + range, one per line)</span>
          <textarea
            v-model="rangesText"
            class="matrix-input fx-mono"
            rows="4"
            spellcheck="false"
            placeholder="spring-boot-starter-web 3.5.x"
            aria-label="Dependency ranges"
          />
        </label>
        <label class="matrix-field matrix-wide">
          <span class="matrix-label">Blocked project families (one family id per line)</span>
          <textarea
            v-model="blockedFamiliesText"
            class="matrix-input fx-mono"
            rows="2"
            spellcheck="false"
            placeholder="kotlin-gradle-service"
            aria-label="Blocked project families"
          />
        </label>
      </div>

      <footer class="matrix-footer">
        <p v-if="matrix" class="matrix-note">
          Catalog <span class="fx-mono">{{ matrix.catalogVersion }}</span> ·
          {{ matrix.artifacts.length }} artifacts · {{ violations.length }} outside the organization
          ranges
          <template v-if="violations.length">
            ({{ violations.map((item) => item.key).join(', ') }})
          </template>
        </p>
        <div class="matrix-actions">
          <el-button type="primary" plain :loading="saving" @click="save"> Save matrix </el-button>
        </div>
      </footer>
    </template>
  </SectionCard>
</template>

<style scoped>
.matrix-loading {
  font-size: 13px;
  color: var(--fx-muted);
}

.matrix-error {
  margin-bottom: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  border: 1px solid #f2cdc8;
  font-size: 12.5px;
  color: var(--fx-rust);
}

.matrix-message {
  margin: 0 0 10px;
  font-size: 12.5px;
  color: var(--fx-moss);
}

.matrix-columns {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.matrix-wide {
  grid-column: 1 / -1;
}

.matrix-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.matrix-label {
  font-size: 11px;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--fx-faint);
  font-weight: 600;
}

.matrix-input {
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font-size: 12px;
  color: inherit;
  resize: vertical;
}

.matrix-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-top: 14px;
  flex-wrap: wrap;
}

.matrix-note {
  margin: 0;
  max-width: 78ch;
  font-size: 12px;
  color: var(--fx-muted);
  line-height: 1.5;
}

.matrix-actions {
  display: inline-flex;
  gap: 8px;
}

@media (max-width: 800px) {
  .matrix-columns {
    grid-template-columns: 1fr;
  }
}
</style>
