<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  listSubmissions,
  withdrawSubmission,
  type PackageSubmission,
  type PackageType,
} from '@/api/packages'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/format'

const props = defineProps<{
  type: PackageType
  typeLabel: string
  /** Bumped by the page when a new import finishes. */
  refreshKey?: number
}>()

const emit = defineEmits<{ changed: [] }>()

const auth = useAuthStore()

const submissions = ref<PackageSubmission[] | null>(null)
const loading = ref(false)
const error = ref<{ code: string; message: string } | null>(null)
const confirmingId = ref<string | null>(null)
const withdrawingId = ref<string | null>(null)

/** Private catalogs exist for signed-in members; local mode has a single operator. */
const visible = computed(() => auth.state === 'authenticated')
const mine = computed(() =>
  (submissions.value ?? []).filter((item) => item.packageType === props.type),
)

async function load(): Promise<void> {
  if (!visible.value) {
    return
  }
  loading.value = true
  error.value = null
  try {
    submissions.value = await listSubmissions()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'Could not load your submissions.',
    }
  } finally {
    loading.value = false
  }
}

function onWithdraw(item: PackageSubmission): void {
  if (confirmingId.value !== item.instanceId) {
    confirmingId.value = item.instanceId
    return
  }
  confirmingId.value = null
  void withdraw(item)
}

async function withdraw(item: PackageSubmission): Promise<void> {
  withdrawingId.value = item.instanceId
  error.value = null
  try {
    await withdrawSubmission(item.packageType, item.id, item.version)
    await load()
    emit('changed')
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'The submission could not be withdrawn.',
    }
  } finally {
    withdrawingId.value = null
  }
}

onMounted(load)
watch(visible, load)
watch(
  () => props.refreshKey,
  () => void load(),
)
</script>

<template>
  <section
    v-if="visible"
    class="submissions-panel"
    :aria-label="`Your private ${typeLabel} submissions`"
  >
    <div class="panel-head">
      <div class="panel-copy">
        <p class="fx-eyebrow">My submissions</p>
        <p class="panel-note">
          Imported versions start in your <strong>private catalog</strong>: only you and the
          administrators see them. An administrator approval publishes a version into the shared
          team catalog. You may withdraw a submission while it awaits review.
        </p>
      </div>
      <el-button plain :loading="loading" @click="load">Refresh</el-button>
    </div>

    <div v-if="error" class="panel-error" role="alert">
      <StatusBadge tone="danger" :label="error.code" />
      <p>{{ error.message }}</p>
    </div>

    <div v-if="loading" class="panel-loading" role="status">Loading submissions…</div>

    <ul v-else-if="mine.length" class="submission-list">
      <li v-for="item in mine" :key="item.instanceId" class="submission-row">
        <span class="submission-name">{{ item.name }}</span>
        <span class="fx-mono submission-id">{{ item.id }}@{{ item.version }}</span>
        <StatusBadge
          :tone="item.reviewState === 'PENDING_REVIEW' ? 'warning' : 'neutral'"
          :label="item.reviewState === 'PENDING_REVIEW' ? 'AWAITING REVIEW' : item.lifecycleStatus"
        />
        <StatusBadge tone="info" :label="item.visibility" />
        <span class="submission-date">{{ formatDateTime(item.createdAt) }}</span>
        <span class="submission-actions">
          <template v-if="item.reviewState === 'PENDING_REVIEW'">
            <el-button
              v-if="confirmingId === item.instanceId"
              type="warning"
              size="small"
              :loading="withdrawingId === item.instanceId"
              @click="onWithdraw(item)"
            >
              Confirm withdraw
            </el-button>
            <el-button v-else plain size="small" @click="onWithdraw(item)">Withdraw</el-button>
            <el-button
              v-if="confirmingId === item.instanceId"
              plain
              size="small"
              @click="confirmingId = null"
            >
              Cancel
            </el-button>
          </template>
          <span v-else class="shared-note fx-mono">shared</span>
        </span>
      </li>
    </ul>

    <p v-else-if="!loading" class="panel-empty">No private submissions.</p>
  </section>
</template>

<style scoped>
.submissions-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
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
}

.panel-copy {
  max-width: 76ch;
}

.panel-note {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--fx-muted);
  line-height: 1.5;
}

.panel-error {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
  color: var(--fx-rust);
}

.panel-loading,
.panel-empty {
  margin: 0;
  font-size: 13px;
  color: var(--fx-muted);
}

.submission-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
}

.submission-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 0;
  border-top: 1px solid var(--fx-line);
  font-size: 13px;
  flex-wrap: wrap;
}

.submission-name {
  font-weight: 580;
}

.submission-id {
  font-size: 11px;
  color: var(--fx-ink-soft);
}

.submission-date {
  font-size: 11px;
  color: var(--fx-muted);
}

.submission-actions {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.shared-note {
  font-size: 11px;
  color: var(--fx-moss);
}
</style>
