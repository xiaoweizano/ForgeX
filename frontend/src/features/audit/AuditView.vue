<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { listAuditEvents, auditExportUrl, type AuditEvent } from '@/api/audit'
import type { Page } from '@/api/catalog-types'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/format'

const auth = useAuthStore()
const data = ref<Page<AuditEvent> | null>(null)
const loading = ref(false)
const error = ref<string | null>(null)
const page = ref(1)
const query = ref('')
const eventType = ref('')

async function load(): Promise<void> {
  if (!auth.isAdmin) {
    return
  }
  loading.value = true
  error.value = null
  try {
    data.value = await listAuditEvents({
      page: page.value,
      size: 50,
      q: query.value.trim() || undefined,
      eventType: eventType.value.trim() || undefined,
    })
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Could not load audit events.'
  } finally {
    loading.value = false
  }
}

function search(): void {
  page.value = 1
  void load()
}

function exportUrl(format: 'csv' | 'json'): string {
  return auditExportUrl(format, {
    q: query.value.trim() || undefined,
    eventType: eventType.value.trim() || undefined,
  })
}

watch(page, load)
onMounted(load)

const totalPages = computed(() => data.value?.page.totalPages ?? 0)
const totalItems = computed(() => data.value?.page.totalItems ?? 0)
</script>

<template>
  <div class="audit-page" :aria-busy="loading">
    <div v-if="!auth.isAdmin" class="notice" role="alert">
      <p>The audit log is available to administrators only.</p>
    </div>
    <template v-else>
      <section class="filters">
        <input
          v-model="query"
          type="search"
          class="filter-input"
          placeholder="Search event type, actor, subject or trace id"
          aria-label="Search audit events"
          @keydown.enter="search"
        />
        <input
          v-model="eventType"
          type="search"
          class="filter-input"
          placeholder="Exact event type, e.g. user.create"
          aria-label="Filter by event type"
          @keydown.enter="search"
        />
        <el-button type="primary" plain @click="search">Search</el-button>
        <a class="export-link" :href="exportUrl('csv')" download>Export CSV</a>
        <a class="export-link" :href="exportUrl('json')" download>Export JSON</a>
        <span class="count fx-mono">{{ totalItems }} events</span>
      </section>
      <p v-if="error" class="error-banner" role="alert">{{ error }}</p>
      <table class="audit-table">
        <thead>
          <tr>
            <th>Time</th>
            <th>Event</th>
            <th>Actor</th>
            <th>Subject</th>
            <th>Trace</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="event in data?.items ?? []" :key="event.id">
            <td class="nowrap">{{ formatDateTime(event.occurredAt) }}</td>
            <td><StatusBadge tone="info" :label="event.eventType" /></td>
            <td class="fx-mono">{{ event.actor ?? '—' }}</td>
            <td class="fx-mono">{{ event.subjectId ?? '—' }}</td>
            <td class="fx-mono trace">{{ event.traceId ?? '—' }}</td>
          </tr>
        </tbody>
      </table>
      <p v-if="!loading && data && !data.items.length" class="empty">No audit events match.</p>
      <div v-if="totalPages > 1" class="pagination">
        <el-button plain :disabled="page <= 1" @click="page -= 1">Previous</el-button>
        <span class="fx-mono">Page {{ page }} / {{ totalPages }}</span>
        <el-button plain :disabled="page >= totalPages" @click="page += 1">Next</el-button>
      </div>
    </template>
  </div>
</template>

<style scoped>
.audit-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.notice,
.filters {
  padding: 14px 16px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
}

.filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.filter-input {
  flex: 1 1 220px;
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  color: inherit;
}

.count {
  margin-left: auto;
  font-size: 11px;
  color: var(--fx-muted);
}

.export-link {
  border: 1px solid var(--fx-line);
  border-radius: 999px;
  background: var(--fx-surface-muted);
  color: var(--fx-ink-soft);
  font-size: 11.5px;
  padding: 6px 12px;
  text-decoration: none;
}

.export-link:hover {
  border-color: var(--fx-ember);
}

.error-banner {
  font-size: 12px;
  color: var(--fx-rust);
}

.audit-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}

.audit-table th,
.audit-table td {
  padding: 8px 10px;
  border-bottom: 1px solid var(--fx-line);
  text-align: left;
}

.audit-table th {
  font-size: 11px;
  color: var(--fx-muted);
}

.nowrap {
  white-space: nowrap;
}

.trace {
  font-size: 10.5px;
  color: var(--fx-muted);
  overflow-wrap: anywhere;
}

.empty {
  font-size: 12px;
  color: var(--fx-muted);
}

.pagination {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  font-size: 11px;
  color: var(--fx-muted);
}
</style>