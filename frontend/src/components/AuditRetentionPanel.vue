<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import SectionCard from '@/components/SectionCard.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  getAuditRetention,
  runAuditRetentionPurge,
  updateAuditRetention,
  type AuditRetentionPolicy,
} from '@/api/audit'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const current = ref<number | null>(null)
const daysInput = ref<string | number>('')
const loading = ref(false)
const saving = ref(false)
const purging = ref(false)
const error = ref<string | null>(null)
const message = ref<string | null>(null)

const visible = computed(() => auth.isAdmin)
const active = computed(() => current.value !== null)

function apply(policy: AuditRetentionPolicy): void {
  current.value = policy.retentionDays ?? null
  daysInput.value = policy.retentionDays ? String(policy.retentionDays) : ''
}

async function load(): Promise<void> {
  if (!visible.value) {
    return
  }
  loading.value = true
  error.value = null
  try {
    apply(await getAuditRetention())
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Could not load the audit retention policy.'
  } finally {
    loading.value = false
  }
}

async function save(): Promise<void> {
  // v-model on a number input yields a number; normalize both shapes to text.
  const trimmed = String(daysInput.value ?? '').trim()
  let days: number | null = null
  if (trimmed) {
    const parsed = Number(trimmed)
    if (!Number.isInteger(parsed) || parsed < 1 || parsed > 3650) {
      error.value =
        'Retention days must be a whole number between 1 and 3650, or blank to keep events forever.'
      return
    }
    days = parsed
  }
  saving.value = true
  error.value = null
  message.value = null
  try {
    apply(await updateAuditRetention(days))
    message.value = 'Audit retention updated.'
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'The audit retention policy could not be saved.'
  } finally {
    saving.value = false
  }
}

async function purge(): Promise<void> {
  purging.value = true
  error.value = null
  message.value = null
  try {
    const result = await runAuditRetentionPurge()
    message.value = result.configured
      ? `Purged ${result.deleted} event(s) older than ${result.cutoff}.`
      : 'No retention window is configured; events are kept forever.'
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'The purge run failed.'
  } finally {
    purging.value = false
  }
}

onMounted(load)
</script>

<template>
  <SectionCard
    v-if="visible"
    title="Audit retention"
    eyebrow="Governance"
    description="How long audit events are kept. Leave blank to keep events forever (the default); otherwise the scheduled sweeper and the manual purge remove events older than the window. Every configuration change and purge run is itself audited."
  >
    <template #actions>
      <StatusBadge
        :tone="active ? 'success' : 'neutral'"
        :label="active ? `Keep ${current} days` : 'Keep forever'"
      />
    </template>

    <div v-if="loading" class="retention-loading" role="status">
      Loading the audit retention policy…
    </div>

    <template v-else>
      <div v-if="error" class="retention-error" role="alert">{{ error }}</div>

      <div class="retention-row">
        <label class="retention-field">
          <span class="retention-label">Retention days</span>
          <input
            v-model="daysInput"
            class="retention-input"
            type="number"
            min="1"
            max="3650"
            step="1"
            placeholder="blank = keep forever"
            aria-label="Audit retention days"
          />
        </label>
        <div class="retention-actions">
          <el-button type="primary" plain :loading="saving" @click="save">
            Save retention
          </el-button>
          <el-button plain :loading="purging" @click="purge">Run purge now</el-button>
        </div>
      </div>

      <p v-if="message" class="retention-message" role="status">{{ message }}</p>
      <p class="retention-note">
        Purging deletes only events strictly older than the cutoff; export anything you need to keep
        first.
      </p>
    </template>
  </SectionCard>
</template>

<style scoped>
.retention-loading {
  font-size: 13px;
  color: var(--fx-muted);
}

.retention-error {
  margin-bottom: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  border: 1px solid #f2cdc8;
  font-size: 12.5px;
  color: var(--fx-rust);
}

.retention-row {
  display: flex;
  align-items: flex-end;
  gap: 16px;
  flex-wrap: wrap;
}

.retention-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.retention-label {
  font-size: 11px;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--fx-faint);
  font-weight: 600;
}

.retention-input {
  width: 220px;
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  font-size: 13px;
  color: inherit;
}

.retention-actions {
  display: inline-flex;
  gap: 8px;
  align-items: center;
}

.retention-message {
  margin: 10px 0 0;
  font-size: 12.5px;
  color: var(--fx-moss);
}

.retention-note {
  margin: 8px 0 0;
  font-size: 12px;
  color: var(--fx-muted);
}
</style>
