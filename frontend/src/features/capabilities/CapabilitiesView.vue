<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { listCapabilities, type CapabilityFilters } from '@/api/catalog'
import type { CapabilitySummary, Page } from '@/api/catalog-types'

const DOMAINS = [
  'identity',
  'authorization',
  'data-access',
  'database',
  'cache',
  'system-foundation',
  'observability',
  'integration',
  'developer-productivity',
  'deployment',
]
const STATUSES = ['active', 'planned']

const data = ref<Page<CapabilitySummary> | null>(null)
const loading = ref(false)
const error = ref<{ code: string; message: string } | null>(null)
const page = ref(1)
const domain = ref('')
const status = ref('')

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  const filters: CapabilityFilters = {
    page: page.value,
    size: 24,
    domain: domain.value || undefined,
    status: status.value || undefined,
  }
  try {
    data.value = await listCapabilities(filters)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'Request failed.',
    }
  } finally {
    loading.value = false
  }
}

onMounted(load)
watch([page, domain, status], load)

const totalPages = computed(() => data.value?.page.totalPages ?? 0)
const totalItems = computed(() => data.value?.page.totalItems ?? 0)

function statusTone(item: CapabilitySummary): 'success' | 'planned' | 'neutral' {
  if (item.status === 'active') {
    return 'success'
  }
  return item.status === 'planned' ? 'planned' : 'neutral'
}

function featurePreview(item: CapabilitySummary): string[] {
  return item.baselineFeatures.length > 0 ? item.baselineFeatures : item.standardFeatures
}
</script>

<template>
  <div class="capabilities-page" :aria-busy="loading">
    <div v-if="error" class="notice" role="alert">
      <div>
        <p class="notice-title">The capability catalog is unavailable</p>
        <p class="notice-copy">{{ error.message }}</p>
        <p class="notice-trace fx-mono">{{ error.code }}</p>
      </div>
      <el-button plain @click="load">Retry</el-button>
    </div>

    <section class="filters">
      <div class="filter-row">
        <select v-model="domain" class="filter-select" aria-label="Capability domain">
          <option value="">All domains</option>
          <option v-for="item in DOMAINS" :key="item" :value="item">{{ item }}</option>
        </select>
        <select v-model="status" class="filter-select" aria-label="Capability status">
          <option value="">All statuses</option>
          <option v-for="item in STATUSES" :key="item" :value="item">{{ item }}</option>
        </select>
        <span class="count fx-mono">{{ totalItems }} capabilities</span>
      </div>
      <p class="filter-note">
        Capabilities describe outcomes; providers implement them. Authentication does not imply data
        scope, and the backend resolver — not this page — enforces selection rules and conflicts.
      </p>
    </section>

    <div v-if="data && data.items.length" class="capability-grid">
      <article v-for="item in data.items" :key="item.id" class="capability-card">
        <div class="card-topline">
          <div class="title-block">
            <h3>{{ item.name }}</h3>
            <p class="capability-id fx-mono">{{ item.id }}</p>
          </div>
          <StatusBadge :tone="statusTone(item)" :label="item.status" />
        </div>
        <p class="description">{{ item.description }}</p>
        <div class="chips">
          <span class="chip domain">{{ item.domain }}</span>
          <span class="chip">satisfied by: {{ item.satisfaction }}</span>
          <span class="chip">{{ item.release }}</span>
          <span v-if="item.selection.singlePrimary" class="chip rule">one primary</span>
          <span v-if="item.selection.allowSupporting" class="chip rule">supporting allowed</span>
        </div>
        <div v-if="featurePreview(item).length" class="feature-block">
          <p class="feature-label fx-eyebrow">Baseline features</p>
          <ul class="feature-list">
            <li v-for="feature in featurePreview(item)" :key="feature">{{ feature }}</li>
          </ul>
        </div>
      </article>
    </div>

    <div v-else-if="!loading && !error" class="empty-state">
      <h3>No capabilities match</h3>
      <p>Clear the domain or status filter to see the full official taxonomy.</p>
    </div>

    <div v-if="totalPages > 1" class="pagination">
      <el-button plain :disabled="page <= 1" @click="page -= 1">Previous</el-button>
      <span class="page-label fx-mono">Page {{ page }} / {{ totalPages }}</span>
      <el-button plain :disabled="page >= totalPages" @click="page += 1">Next</el-button>
    </div>
  </div>
</template>

<style scoped>
.capabilities-page {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.notice {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  padding: 14px 18px;
  border-radius: var(--fx-radius);
  border: 1px solid #f0cdc8;
  background: var(--fx-rust-soft);
}

.notice-title {
  font-weight: 620;
  font-size: 14px;
}

.notice-copy {
  margin-top: 2px;
  color: var(--fx-ink-soft);
  font-size: 13px;
}

.notice-trace {
  margin-top: 4px;
  font-size: 10px;
  color: var(--fx-muted);
}

.filters {
  padding: 16px 18px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
}

.filter-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.filter-select {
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

.filter-note {
  margin-top: 10px;
  color: var(--fx-faint);
  font-size: 12px;
}

.capability-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.capability-card {
  display: flex;
  flex-direction: column;
  gap: 9px;
  min-width: 0;
  padding: 18px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
  box-shadow: var(--fx-shadow-sm);
}

.card-topline {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.title-block {
  min-width: 0;
}

h3 {
  font-size: 15px;
}

.capability-id {
  margin-top: 2px;
  font-size: 10.5px;
  color: var(--fx-muted);
  overflow-wrap: anywhere;
}

.description {
  font-size: 12.5px;
  line-height: 1.55;
  color: var(--fx-ink-soft);
}

.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.chip {
  font-family: var(--fx-mono);
  font-size: 9.5px;
  letter-spacing: 0.03em;
  padding: 3px 6px;
  border-radius: 5px;
  background: var(--fx-surface-strong);
  color: var(--fx-ink-soft);
}

.chip.domain {
  background: var(--fx-sky-soft);
  color: var(--fx-sky);
}

.chip.rule {
  background: var(--fx-amber-soft);
  color: var(--fx-amber);
}

.feature-block {
  margin-top: auto;
  padding-top: 10px;
  border-top: 1px dashed var(--fx-line);
}

.feature-label {
  font-size: 9px;
}

.feature-list {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 10px;
  margin-top: 6px;
}

.feature-list li {
  font-size: 11px;
  color: var(--fx-muted);
}

.empty-state {
  padding: 30px;
  border: 1px dashed var(--fx-line-strong);
  border-radius: 10px;
  background: var(--fx-surface-muted);
  text-align: center;
}

.empty-state h3 {
  font-size: 15px;
}

.empty-state p {
  margin-top: 6px;
  color: var(--fx-muted);
  font-size: 13px;
}

.pagination {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 14px;
}

.page-label {
  font-size: 11px;
  color: var(--fx-muted);
}

@media (max-width: 1100px) {
  .capability-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .capability-grid {
    grid-template-columns: 1fr;
  }
}
</style>
