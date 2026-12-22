<script setup lang="ts">
import { computed, ref } from 'vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { proposeAiDesign, type AiProposal, type AiSuggestionPick } from '@/api/assistant'
import { listProjectFamilies, type ProjectFamilySummary } from '@/api/catalog'

const emit = defineEmits<{
  adopt: [
    payload: { templateId: string; templateVersion: string; picks: AiSuggestionPick[]; notes: string },
  ]
}>()

const requirements = ref('')
const loading = ref(false)
const proposal = ref<AiProposal | null>(null)
const families = ref<ProjectFamilySummary[]>([])
const error = ref<string | null>(null)

const notConfigured = computed(() => error.value?.includes('AI_NOT_CONFIGURED') === true)

async function send(): Promise<void> {
  loading.value = true
  error.value = null
  proposal.value = null
  try {
    proposal.value = await proposeAiDesign(requirements.value.trim())
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = [apiError.code, apiError.message].filter(Boolean).join(': ')
  } finally {
    loading.value = false
  }
}

async function adopt(pick: AiSuggestionPick | null): Promise<void> {
  if (!proposal.value) {
    return
  }
  try {
    families.value = await listProjectFamilies()
  } catch {
    families.value = []
  }
  const familyId = proposal.value.suggestion.familyId
  const family = families.value.find((item) => item.id === familyId)
  if (!family) {
    error.value = `The suggested family '${familyId}' is not in the active catalog.`
    return
  }
  const picks = pick ? [pick] : proposal.value.suggestion.capabilities
  emit('adopt', {
    templateId: family.templateId,
    templateVersion: family.templateVersion,
    picks,
    notes: proposal.value.suggestion.notes ?? '',
  })
}

const verdictTone = computed(() =>
  proposal.value?.verdict.status === 'blocked'
    ? 'danger'
    : proposal.value?.verdict.status === 'valid'
      ? 'success'
      : 'warning',
)
</script>

<template>
  <section class="ai-panel" aria-label="AI design assistant">
    <header class="ai-head">
      <p class="fx-eyebrow">AI design assistant</p>
      <p class="ai-note">
        Describe what you need in plain language. Your text is sent to the configured AI endpoint
        together with a catalog summary; ForgeX stores only metadata (model, prompt hash) — the
        requirements text itself is never saved. Everything the AI proposes is re-validated by the
        resolver and stays fully editable below.
      </p>
    </header>

    <div class="ai-row">
      <textarea
        v-model="requirements"
        class="ai-input"
        rows="3"
        maxlength="4000"
        placeholder="e.g. A web service with token-based authentication and audit logging"
        aria-label="Requirements for the AI assistant"
      ></textarea>
      <el-button type="primary" :loading="loading" @click="send">Propose design</el-button>
    </div>

    <div v-if="error" class="ai-error" role="alert">
      {{ error }}
      <span v-if="notConfigured">— an administrator can add one under Settings → AI endpoints.</span>
    </div>

    <template v-if="proposal">
      <div class="ai-verdict">
        <StatusBadge :tone="verdictTone" :label="`Resolver: ${proposal.verdict.status}`" />
        <span v-if="proposal.verdict.diagnosticCodes.length" class="ai-codes fx-mono">
          {{ proposal.verdict.diagnosticCodes.join(', ') }}
        </span>
        <span class="ai-meta fx-mono">
          {{ proposal.metadata.model }} · prompt v{{ proposal.metadata.promptVersion }}
        </span>
      </div>

      <ul class="ai-picks">
        <li class="ai-pick">
          <span class="ai-pick-id fx-mono">family: {{ proposal.suggestion.familyId }}</span>
          <el-button plain size="small" @click="adopt(null)">Apply template</el-button>
        </li>
        <li v-for="pick in proposal.suggestion.capabilities" :key="pick.capabilityId" class="ai-pick">
          <span class="ai-pick-id fx-mono">
            {{ pick.capabilityId }}<template v-if="pick.providerId"> ← {{ pick.providerId }}</template>
            <template v-if="pick.versionRange"> @ {{ pick.versionRange }}</template>
          </span>
          <span v-if="pick.reason" class="ai-pick-reason">{{ pick.reason }}</span>
          <el-button plain size="small" @click="adopt(pick)">Adopt</el-button>
        </li>
      </ul>

      <p v-if="proposal.suggestion.notes" class="ai-notes">{{ proposal.suggestion.notes }}</p>
      <p class="ai-footnote">Suggestions are non-deterministic advice. The generation plan itself is
        always produced by the deterministic resolver from your confirmed selections.</p>
    </template>
  </section>
</template>

<style scoped>
.ai-panel {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 16px 18px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
}

.ai-note {
  margin-top: 4px;
  font-size: 12px;
  color: var(--fx-muted);
  line-height: 1.5;
  max-width: 78ch;
}

.ai-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.ai-input {
  flex: 1;
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  color: inherit;
  resize: vertical;
}

.ai-input:focus-visible {
  outline: 2px solid var(--fx-ember);
  outline-offset: 1px;
}

.ai-error {
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  border: 1px solid #f2cdc8;
  font-size: 12px;
  color: var(--fx-rust);
}

.ai-verdict {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.ai-codes,
.ai-meta {
  font-size: 10.5px;
  color: var(--fx-muted);
}

.ai-picks {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.ai-pick {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 8px 10px;
  border: 1px solid var(--fx-line);
  border-radius: 8px;
  background: var(--fx-surface-muted);
}

.ai-pick-id {
  font-size: 12px;
  font-weight: 620;
  overflow-wrap: anywhere;
}

.ai-pick-reason {
  font-size: 11.5px;
  color: var(--fx-muted);
}

.ai-notes {
  font-size: 12px;
  color: var(--fx-ink-soft);
}

.ai-footnote {
  font-size: 11px;
  color: var(--fx-faint);
}
</style>
