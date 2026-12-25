<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import PackageCard from '@/components/PackageCard.vue'
import PackageImportPanel from '@/components/PackageImportPanel.vue'
import OfflineCatalogPanel from '@/components/OfflineCatalogPanel.vue'
import PackageReviewPanel from '@/components/PackageReviewPanel.vue'
import PackageSubmissionsPanel from '@/components/PackageSubmissionsPanel.vue'
import PackageVersionsPanel from '@/components/PackageVersionsPanel.vue'
import PackageReviewsPanel from '@/components/PackageReviewsPanel.vue'
import RegistryImportPanel from '@/components/RegistryImportPanel.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { listProjectFamilies, listTemplates, type TemplateFilters } from '@/api/catalog'
import type { Page, TemplateSummary } from '@/api/catalog-types'

/** Non-binding hint list; the authoritative families come from the compatibility catalog (ADR-044). */
const FALLBACK_PROJECT_KINDS = [
  'java-basic',
  'java-multi-module',
  'spring-boot-web',
  'spring-boot-mybatis',
  'spring-boot-web-jpa',
  'spring-boot-jpa',
  'spring-boot-enterprise',
  'kotlin-gradle-service',
  'node-ts-service',
  'python-pytest-service',
  'go-http-service',
  'node-ts-event-service',
  'web-typescript-app',
  'dotnet-web-api',
]
const BUILD_SYSTEMS = ['maven', 'gradle', 'npm', 'pip', 'go', 'dotnet']

const data = ref<Page<TemplateSummary> | null>(null)
const loading = ref(false)
const error = ref<{ code: string; message: string } | null>(null)
const page = ref(1)
const projectKind = ref('')
const buildSystem = ref('')
const q = ref('')
const publisher = ref('')
const license = ref('')
const tag = ref('')
const curatedOnly = ref<'' | 'true' | 'false'>('')
const versionsTarget = ref<{ id: string; name: string } | null>(null)
const reviewsTarget = ref<{ id: string; name: string } | null>(null)
const catalogRefresh = ref(0)
const kindOptions = ref<string[]>(FALLBACK_PROJECT_KINDS)

function onImported(): void {
  catalogRefresh.value += 1
  void load()
}

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  const filters: TemplateFilters = {
    page: page.value,
    size: 12,
    projectKind: projectKind.value || undefined,
    buildSystem: buildSystem.value || undefined,
    q: q.value || undefined,
    publisher: publisher.value.trim() || undefined,
    license: license.value.trim() || undefined,
    tag: tag.value.trim() || undefined,
    curated: curatedOnly.value === '' ? undefined : curatedOnly.value === 'true',
  }
  try {
    data.value = await listTemplates(filters)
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

function search(): void {
  page.value = 1
  void load()
}

function onVersionsChanged(): void {
  versionsTarget.value = null
  catalogRefresh.value += 1
  void load()
}

function onReviewsChanged(): void {
  reviewsTarget.value = null
  void load()
}

/** The backend catalog is authoritative for project kinds; failures keep the hint list. */
async function loadKindOptions(): Promise<void> {
  try {
    const families = await listProjectFamilies()
    if (families && families.length) {
      kindOptions.value = families.map((family) => family.id)
    }
  } catch {
    // Hint list stays; the backend still validates the filter value.
  }
}

onMounted(() => {
  void loadKindOptions()
  void load()
})
watch([page, projectKind, buildSystem, publisher, license, tag, curatedOnly], load)

const totalPages = computed(() => data.value?.page.totalPages ?? 0)
const totalItems = computed(() => data.value?.page.totalItems ?? 0)
</script>

<template>
  <div class="catalog-page" :aria-busy="loading">
    <div v-if="error" class="notice" role="alert">
      <div>
        <p class="notice-title">The catalog is unavailable</p>
        <p class="notice-copy">{{ error.message }}</p>
        <p class="notice-trace fx-mono">{{ error.code }}</p>
      </div>
      <el-button plain @click="search">Retry</el-button>
    </div>

    <PackageImportPanel type="template" type-label="template" @imported="onImported" />

    <RegistryImportPanel type="template" type-label="template" @imported="onImported" />

    <OfflineCatalogPanel @imported="onImported" />

    <PackageSubmissionsPanel type="template" type-label="template" :refresh-key="catalogRefresh" />

    <PackageReviewPanel
      type="template"
      type-label="template"
      :refresh-key="catalogRefresh"
      @changed="onImported"
    />

    <PackageVersionsPanel
      v-if="versionsTarget"
      type="template"
      type-label="template"
      :package-id="versionsTarget.id"
      :title="versionsTarget.name"
      @closed="versionsTarget = null"
      @changed="onVersionsChanged"
    />

    <PackageReviewsPanel
      v-if="reviewsTarget"
      type="template"
      type-label="template"
      :package-id="reviewsTarget.id"
      :title="reviewsTarget.name"
      @closed="reviewsTarget = null"
      @changed="onReviewsChanged"
    />

    <section class="filters">
      <div class="filter-row">
        <input
          v-model="q"
          class="filter-input"
          type="search"
          placeholder="Search name or package id"
          aria-label="Search templates"
          @keydown.enter="search"
        />
        <select v-model="projectKind" class="filter-select" aria-label="Project kind">
          <option value="">All project kinds</option>
          <option v-for="kind in kindOptions" :key="kind" :value="kind">{{ kind }}</option>
        </select>
        <select v-model="buildSystem" class="filter-select" aria-label="Build system">
          <option value="">All build systems</option>
          <option v-for="system in BUILD_SYSTEMS" :key="system" :value="system">
            {{ system }}
          </option>
        </select>
        <input
          v-model="publisher"
          class="filter-input"
          type="search"
          placeholder="Publisher id, e.g. com.acme.publishing"
          aria-label="Filter by publisher"
          @keydown.enter="search"
        />
        <input
          v-model="license"
          class="filter-input"
          type="search"
          placeholder="License, e.g. Apache-2.0"
          aria-label="Filter by license"
          @keydown.enter="search"
        />
        <input
          v-model="tag"
          class="filter-input"
          type="search"
          placeholder="Tag, e.g. api"
          aria-label="Filter by tag"
          @keydown.enter="search"
        />
        <select v-model="curatedOnly" class="filter-select" aria-label="Filter by curation">
          <option value="">All packages</option>
          <option value="true">Curated only</option>
          <option value="false">Not curated</option>
        </select>
        <el-button type="primary" plain @click="search">Search</el-button>
      </div>
      <p class="filter-note">
        Only enabled, validated template versions are listed. Slot compatibility is enforced by the
        backend resolver, not by this page.
      </p>
    </section>

    <div v-if="data && data.items.length" class="card-grid">
      <PackageCard
        v-for="template in data.items"
        :key="template.id"
        :title="template.name"
        :package-id="template.id"
        :version="template.version"
        :description="template.description"
        :trust-level="template.trustLevel"
        :chips="template.providesCapabilities"
        :installed-versions="template.installedVersions"
        :update-available="template.updateAvailable"
        :metadata="template.metadata"
        :curated="template.curated"
        :review-count="template.reviewCount"
        :average-rating="template.averageRating"
        @show-versions="versionsTarget = { id: template.id, name: template.name }"
        @show-reviews="reviewsTarget = { id: template.id, name: template.name }"
      >
        <template #footer>
          <StatusBadge
            :tone="template.lifecycleStatus === 'ENABLED' ? 'success' : 'neutral'"
            :label="template.lifecycleStatus === 'ENABLED' ? 'Enabled' : 'Disabled'"
          />
          <span class="kind-label fx-mono">
            {{ template.projectKind }} · {{ template.buildSystems.join(' / ') }}
          </span>
        </template>
      </PackageCard>
    </div>

    <div v-else-if="!loading && !error" class="empty-state">
      <h3>No templates match</h3>
      <p>
        Adjust the filters, or import a template package ZIP. Imported versions start disabled and
        untrusted.
      </p>
    </div>

    <div v-if="totalPages > 1" class="pagination">
      <el-button plain :disabled="page <= 1" @click="page -= 1">Previous</el-button>
      <span class="page-label fx-mono"
        >Page {{ page }} / {{ totalPages }} · {{ totalItems }} packages</span
      >
      <el-button plain :disabled="page >= totalPages" @click="page += 1">Next</el-button>
    </div>
  </div>
</template>

<style scoped>
.catalog-page {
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
  gap: 10px;
}

.filter-input {
  flex: 1 1 240px;
  padding: 8px 12px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  color: inherit;
}

.filter-input:focus-visible {
  outline: 2px solid var(--fx-ember);
  outline-offset: 1px;
}

.filter-select {
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  color: inherit;
}

.filter-note {
  margin-top: 10px;
  color: var(--fx-faint);
  font-size: 12px;
}

.card-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.kind-label {
  font-size: 10.5px;
  color: var(--fx-muted);
  overflow-wrap: anywhere;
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
  .card-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .card-grid {
    grid-template-columns: 1fr;
  }

  .filter-input,
  .filter-select {
    flex: 1 1 100%;
  }
}
</style>
