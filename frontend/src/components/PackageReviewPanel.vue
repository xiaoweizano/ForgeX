<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  approveReview,
  listPendingReviews,
  rejectReview,
  type PackageType,
  type PendingReview,
} from '@/api/packages'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/format'

const props = defineProps<{
  type: PackageType
  typeLabel: string
  /** Bumped by the page when the catalog changes elsewhere. */
  refreshKey?: number
}>()

const emit = defineEmits<{ changed: [] }>()

const auth = useAuthStore()

const pending = ref<PendingReview[] | null>(null)
const loading = ref(false)
const error = ref<{ code: string; message: string } | null>(null)
const actingId = ref<string | null>(null)

/** Review queue lives on the administrator surface (server mode). */
const visible = computed(() => auth.state === 'authenticated' && auth.isAdmin)
const mine = computed(() => (pending.value ?? []).filter((item) => item.type === props.type))

async function load(): Promise<void> {
  if (!visible.value) {
    return
  }
  loading.value = true
  error.value = null
  try {
    pending.value = await listPendingReviews()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'Could not load the review queue.',
    }
  } finally {
    loading.value = false
  }
}

async function decide(item: PendingReview, approve: boolean): Promise<void> {
  actingId.value = item.instanceId
  error.value = null
  try {
    if (approve) {
      await approveReview(item.type, item.packageId, item.version)
    } else {
      await rejectReview(item.type, item.packageId, item.version)
    }
    await load()
    emit('changed')
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'The review decision failed.',
    }
  } finally {
    actingId.value = null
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
    class="review-panel"
    :aria-label="`${typeLabel} submissions awaiting review`"
  >
    <div class="panel-head">
      <div class="panel-copy">
        <p class="fx-eyebrow">Review queue</p>
        <p class="panel-note">
          Approving enables the version and publishes it into the shared team catalog; rejecting
          tombstones it (history is retained). Members cannot approve their own submissions.
        </p>
      </div>
      <el-button plain :loading="loading" @click="load">Refresh</el-button>
    </div>

    <div v-if="error" class="panel-error" role="alert">
      <StatusBadge tone="danger" :label="error.code" />
      <p>{{ error.message }}</p>
    </div>

    <div v-if="loading" class="panel-loading" role="status">Loading review queue…</div>

    <ul v-else-if="mine.length" class="review-list">
      <li v-for="item in mine" :key="item.instanceId" class="review-row">
        <span class="review-name">{{ item.name }}</span>
        <span class="fx-mono review-id">{{ item.packageId }}@{{ item.version }}</span>
        <StatusBadge tone="warning" label="AWAITING REVIEW" />
        <StatusBadge tone="info" :label="item.visibility" />
        <span class="fx-mono review-submitter">{{ item.installedBy ?? '—' }}</span>
        <span class="review-date">{{ formatDateTime(item.createdAt) }}</span>
        <span class="review-actions">
          <el-button
            type="primary"
            size="small"
            :loading="actingId === item.instanceId"
            @click="decide(item, true)"
          >
            Approve
          </el-button>
          <el-button
            plain
            size="small"
            :loading="actingId === item.instanceId"
            @click="decide(item, false)"
          >
            Reject
          </el-button>
        </span>
      </li>
    </ul>

    <p v-else-if="!loading" class="panel-empty">Nothing awaiting review.</p>
  </section>
</template>

<style scoped>
.review-panel {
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

.review-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
}

.review-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 0;
  border-top: 1px solid var(--fx-line);
  font-size: 13px;
  flex-wrap: wrap;
}

.review-name {
  font-weight: 580;
}

.review-id,
.review-submitter {
  font-size: 11px;
  color: var(--fx-ink-soft);
}

.review-date {
  font-size: 11px;
  color: var(--fx-muted);
}

.review-actions {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 8px;
}
</style>
