<script setup lang="ts">
import {
  ArrowRight,
  Clock,
  Coin,
  Collection,
  FolderOpened,
  Grid,
  MagicStick,
  Monitor,
  Setting,
} from '@element-plus/icons-vue'
import type { Component } from 'vue'
import { computed, onMounted } from 'vue'
import { RouterLink } from 'vue-router'
import SectionCard from '@/components/SectionCard.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { useSystemStore } from '@/stores/system'
import { formatBytes, formatDateTime, formatNumber, formatUptime, percentOf } from '@/utils/format'

interface QuickAction {
  title: string
  description: string
  to: string
  sprint: string
  icon: Component
  available: boolean
}

const system = useSystemStore()

onMounted(() => system.ensureLoaded())

const health = computed(() => system.health)
const info = computed(() => system.info)
const storage = computed(() => system.storage)
const checks = computed(() => health.value?.checks ?? [])
const areas = computed(() => storage.value?.areas ?? [])
const largestArea = computed(() => Math.max(1, ...areas.value.map((area) => area.sizeBytes)))
const modeLabel = computed(() => system.runtimeMode?.toUpperCase() ?? '—')
const lastUpdated = computed(() => formatDateTime(system.lastUpdated))
const uptimeLabel = computed(() => formatUptime(health.value?.uptimeSeconds))
const freePercent = computed(() => {
  if (!storage.value || storage.value.totalBytes <= 0) {
    return 0
  }
  return percentOf(storage.value.usableBytes, storage.value.totalBytes)
})
const usedPercent = computed(() => {
  if (!storage.value || storage.value.totalBytes <= 0) {
    return 0
  }
  return percentOf(storage.value.totalBytes - storage.value.usableBytes, storage.value.totalBytes)
})
const isFirstLoad = computed(() => system.loading && !system.initialized)

const healthTone = computed<'success' | 'warning' | 'neutral'>(() => {
  if (!health.value) {
    return 'neutral'
  }
  return health.value.status === 'UP' ? 'success' : 'warning'
})
const healthLabel = computed(() => {
  if (!health.value) {
    return 'Awaiting data'
  }
  return health.value.status === 'UP' ? 'Operational' : 'Degraded'
})
const databaseTone = computed<'success' | 'danger' | 'neutral'>(() => {
  if (!info.value) {
    return 'neutral'
  }
  return info.value.database.status === 'UP' ? 'success' : 'danger'
})
const storageTone = computed<'success' | 'warning' | 'danger' | 'neutral'>(() => {
  if (!storage.value) {
    return 'neutral'
  }
  if (!storage.value.available) {
    return 'danger'
  }
  return storage.value.writable ? 'success' : 'warning'
})
const storageLabel = computed(() => {
  if (!storage.value) {
    return 'Unknown'
  }
  if (!storage.value.available) {
    return 'Unavailable'
  }
  return storage.value.writable ? 'Writable' : 'Read-only'
})

const pipeline = [
  {
    label: 'Template',
    detail: 'Project shape, build files and named extension slots.',
    state: 'Schema frozen',
  },
  {
    label: 'Capability',
    detail: 'Outcomes selected by the user, independent of implementation.',
    state: 'Catalog frozen',
  },
  {
    label: 'Provider',
    detail: 'Versioned, declarative implementations with pinned dependencies.',
    state: 'Contract frozen',
  },
  {
    label: 'Resolver',
    detail: 'Compatibility, conflicts and an immutable generation plan.',
    state: 'Sprint 3',
  },
  {
    label: 'Generator',
    detail: 'Deterministic rendering, file composition and ZIP assembly.',
    state: 'Sprint 4',
  },
]

const quickActions: QuickAction[] = [
  {
    title: 'Create a project',
    description: 'Wizard, resolver report and plan preview.',
    to: '/create',
    sprint: 'Sprint 5',
    icon: MagicStick,
    available: false,
  },
  {
    title: 'Browse capabilities',
    description: 'The capability taxonomy and feature coverage.',
    to: '/capabilities',
    sprint: 'Sprint 3',
    icon: Grid,
    available: false,
  },
  {
    title: 'Generation history',
    description: 'Plan snapshots, artifacts and build verification.',
    to: '/history',
    sprint: 'Sprint 6',
    icon: Clock,
    available: false,
  },
  {
    title: 'Settings and storage',
    description: 'Inspect limits, storage usage and runtime configuration.',
    to: '/settings',
    sprint: 'Sprint 1',
    icon: Setting,
    available: true,
  },
]

function areaWidth(sizeBytes: number): string {
  if (sizeBytes <= 0) {
    return '0%'
  }
  return `max(2px, ${percentOf(sizeBytes, largestArea.value).toFixed(1)}%)`
}

function checkTone(status: string | undefined): 'success' | 'danger' | 'neutral' {
  if (status === 'UP') {
    return 'success'
  }
  return status ? 'danger' : 'neutral'
}

function refresh(): void {
  void system.refresh()
}
</script>

<template>
  <div class="dashboard" :aria-busy="isFirstLoad">
    <div v-if="system.loading" class="loading-rail" aria-hidden="true"><span /></div>

    <div v-if="system.error" class="notice notice-error" role="alert">
      <div>
        <p class="notice-title">The platform API is unreachable</p>
        <p class="notice-copy">{{ system.error.message }}</p>
        <p v-if="system.error.traceId" class="notice-trace fx-mono">
          trace {{ system.error.traceId }}
        </p>
      </div>
      <el-button plain @click="refresh">Retry</el-button>
    </div>

    <div v-if="system.warning" class="notice notice-warning" role="status">
      <p class="notice-copy">{{ system.warning }}</p>
      <el-button plain size="small" @click="refresh">Retry failed requests</el-button>
    </div>

    <section class="posture">
      <div class="posture-copy">
        <p class="fx-eyebrow">System posture</p>
        <h2>The generation foundation is online.</h2>
        <p class="lede">
          ForgeX is running in <span class="fx-mono-inline">{{ modeLabel.toLowerCase() }}</span>
          mode with a checksummed database schema and a writable artifact store. Resolution and
          rendering arrive in later sprints; everything here is reported by the backend.
        </p>
        <div class="posture-meta">
          <StatusBadge :tone="healthTone" :label="healthLabel" />
          <span class="meta-dot" aria-hidden="true">·</span>
          <span>Catalog {{ info?.catalogVersion ?? '—' }}</span>
          <span class="meta-dot" aria-hidden="true">·</span>
          <span>Updated {{ lastUpdated }}</span>
        </div>
      </div>
      <div class="posture-mark" aria-hidden="true">
        <div class="mark-ring ring-one" />
        <div class="mark-ring ring-two" />
        <div class="mark-core">
          <span class="fx-mono">SPRINT<br />01</span>
        </div>
      </div>
    </section>

    <section class="stat-grid" aria-label="Platform status">
      <article class="stat-card">
        <div class="stat-icon">
          <el-icon :size="17"><Monitor /></el-icon>
        </div>
        <div class="stat-topline">
          <p class="stat-label">Platform health</p>
          <StatusBadge :tone="healthTone" :label="healthLabel" />
        </div>
        <p class="stat-value">{{ uptimeLabel }}</p>
        <p class="stat-caption">Uptime since {{ formatDateTime(health?.startedAt) }}</p>
        <ul class="check-list">
          <li v-for="check in checks" :key="check.name">
            <span>{{ check.name }}</span>
            <StatusBadge :tone="checkTone(check.status)" :label="check.status" />
          </li>
          <li v-if="checks.length === 0" class="check-empty">Checks have not loaded.</li>
        </ul>
      </article>

      <article class="stat-card">
        <div class="stat-icon">
          <el-icon :size="17"><Coin /></el-icon>
        </div>
        <div class="stat-topline">
          <p class="stat-label">Database</p>
          <StatusBadge
            :tone="databaseTone"
            :label="info?.database.status === 'UP' ? 'Connected' : 'Unavailable'"
          />
        </div>
        <p class="stat-value stat-value-sm">
          {{ info?.database.dialect.toUpperCase() ?? '—' }}
        </p>
        <p class="stat-caption">
          Schema <span class="fx-mono">{{ info?.database.schemaVersion ?? '—' }}</span> ·
          checksummed migrations
        </p>
        <dl class="mini-facts">
          <div>
            <dt>Mode</dt>
            <dd>{{ modeLabel }}</dd>
          </div>
          <div>
            <dt>Generator</dt>
            <dd>{{ info?.generatorVersion ?? '—' }}</dd>
          </div>
        </dl>
      </article>

      <article class="stat-card">
        <div class="stat-icon">
          <el-icon :size="17"><FolderOpened /></el-icon>
        </div>
        <div class="stat-topline">
          <p class="stat-label">Storage</p>
          <StatusBadge :tone="storageTone" :label="storageLabel" />
        </div>
        <p class="stat-value stat-value-sm">{{ formatBytes(storage?.usableBytes) }} free</p>
        <p class="stat-caption">
          of {{ formatBytes(storage?.totalBytes) }} on the local filesystem
        </p>
        <div
          class="meter"
          role="progressbar"
          aria-label="Filesystem used"
          :aria-valuenow="Math.round(usedPercent)"
          aria-valuemin="0"
          aria-valuemax="100"
        >
          <span class="meter-fill" :style="{ width: `${usedPercent.toFixed(1)}%` }" />
        </div>
        <p class="stat-caption">
          {{ usedPercent.toFixed(1) }}% used · {{ freePercent.toFixed(1) }}% free
        </p>
      </article>

      <article class="stat-card">
        <div class="stat-icon">
          <el-icon :size="17"><Collection /></el-icon>
        </div>
        <div class="stat-topline">
          <p class="stat-label">Compatibility catalog</p>
          <StatusBadge tone="info" label="Frozen" />
        </div>
        <p class="stat-value stat-value-sm fx-mono">{{ info?.catalogVersion ?? '—' }}</p>
        <p class="stat-caption">
          Manifest schema v{{ info?.manifestSchemaVersion ?? '—' }} · Java 21 · Spring Boot 3.5.16
        </p>
        <dl class="mini-facts">
          <div>
            <dt>Build tool</dt>
            <dd>Maven 3.9.16</dd>
          </div>
          <div>
            <dt>Entity IDs</dt>
            <dd>ULID</dd>
          </div>
        </dl>
      </article>
    </section>

    <div class="dashboard-grid">
      <SectionCard
        title="Storage areas"
        eyebrow="Filesystem"
        description="Package blobs and generation artifacts are stored under platform-generated keys."
      >
        <template #actions>
          <StatusBadge :tone="storageTone" :label="storageLabel" />
        </template>
        <ul v-if="areas.length" class="area-list">
          <li v-for="area in areas" :key="area.name">
            <div class="area-heading">
              <span class="area-name">{{ area.name }}</span>
              <span class="area-meta">
                {{ formatNumber(area.fileCount) }} files · {{ formatBytes(area.sizeBytes) }}
              </span>
            </div>
            <div class="area-track" aria-hidden="true">
              <span :style="{ width: areaWidth(area.sizeBytes) }" />
            </div>
          </li>
        </ul>
        <p v-else class="empty-copy">Area diagnostics have not loaded.</p>
        <template #footer>
          <div class="footer-row">
            <span>Total usable {{ formatBytes(storage?.usableBytes) }}</span>
            <RouterLink to="/settings" class="text-link">Storage details</RouterLink>
          </div>
        </template>
      </SectionCard>

      <SectionCard
        title="Runtime"
        eyebrow="This process"
        description="No secrets, filesystem paths or SQL are exposed by these diagnostics."
      >
        <dl class="detail-list">
          <div class="detail-row">
            <dt>Runtime mode</dt>
            <dd class="fx-mono-value">{{ modeLabel }}</dd>
          </div>
          <div class="detail-row">
            <dt>Platform version</dt>
            <dd class="fx-mono-value">{{ info?.platformVersion ?? '—' }}</dd>
          </div>
          <div class="detail-row">
            <dt>Database</dt>
            <dd class="fx-mono-value">
              {{ info?.database.dialect ?? '—' }} / {{ info?.database.status ?? '—' }}
            </dd>
          </div>
          <div class="detail-row">
            <dt>Schema version</dt>
            <dd class="fx-mono-value">{{ info?.database.schemaVersion ?? '—' }}</dd>
          </div>
          <div class="detail-row">
            <dt>Build verification</dt>
            <dd class="fx-mono-value">
              {{ info?.buildVerification.isolation ?? '—' }}
            </dd>
          </div>
          <div class="detail-row">
            <dt>Healthy</dt>
            <dd class="fx-mono-value">{{ health?.status ?? '—' }}</dd>
          </div>
        </dl>
        <template #footer>
          <span>Trace IDs are attached to every API response and log line.</span>
        </template>
      </SectionCard>
    </div>

    <SectionCard
      title="Composition pipeline"
      eyebrow="Architecture"
      description="ForgeX composes projects from data, not hard-coded branches. The first three contracts are frozen; resolver and generator are next."
    >
      <ol class="pipeline">
        <li v-for="(step, index) in pipeline" :key="step.label" class="pipeline-step">
          <div class="step-top">
            <span class="step-index fx-mono">{{ String(index + 1).padStart(2, '0') }}</span>
            <StatusBadge :tone="index < 3 ? 'neutral' : 'planned'" :label="step.state" />
          </div>
          <h3>{{ step.label }}</h3>
          <p>{{ step.detail }}</p>
        </li>
      </ol>
      <p class="pipeline-note">
        No generation is exposed until the resolver can explain every selection and the generator
        can validate every output path.
      </p>
    </SectionCard>

    <SectionCard
      title="Next moves"
      eyebrow="Roadmap"
      description="The wizard and history remain honest placeholders until their backend contracts are usable end to end."
    >
      <div class="quick-grid">
        <RouterLink
          v-for="action in quickActions"
          :key="action.to"
          :to="action.to"
          class="quick-card"
          :class="{ available: action.available }"
        >
          <div class="quick-top">
            <span class="quick-icon"
              ><el-icon :size="16"><component :is="action.icon" /></el-icon
            ></span>
            <span class="quick-sprint" :class="{ live: action.available }">
              {{ action.available ? 'Available' : action.sprint }}
            </span>
          </div>
          <h3>{{ action.title }}</h3>
          <p>{{ action.description }}</p>
          <span class="quick-link">
            Open
            <el-icon :size="13"><ArrowRight /></el-icon>
          </span>
        </RouterLink>
      </div>
    </SectionCard>

    <SectionCard
      title="Recent generations"
      eyebrow="History"
      description="Generation records will pin exact package digests and catalog versions."
    >
      <div class="empty-state">
        <span class="empty-icon"
          ><el-icon :size="22"><Clock /></el-icon
        ></span>
        <div>
          <h3>No generation jobs yet</h3>
          <p>
            History appears after the resolver and generator land. For now, the platform exposes
            diagnostics only; no placeholder jobs are created.
          </p>
        </div>
        <RouterLink to="/history" class="text-link">Preview history scope</RouterLink>
      </div>
    </SectionCard>
  </div>
</template>

<style scoped>
.dashboard {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 22px;
}

.loading-rail {
  position: absolute;
  top: -1px;
  left: 0;
  right: 0;
  height: 2px;
  background: var(--fx-line);
  overflow: hidden;
  border-radius: 2px;
}

.loading-rail span {
  display: block;
  width: 35%;
  height: 100%;
  background: linear-gradient(90deg, transparent, var(--fx-ember), transparent);
  animation: rail 1.2s ease-in-out infinite;
}

@keyframes rail {
  from {
    transform: translateX(-100%);
  }
  to {
    transform: translateX(300%);
  }
}

.notice {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  padding: 14px 18px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
}

.notice-error {
  border-color: #f0cdc8;
  background: var(--fx-rust-soft);
}

.notice-warning {
  border-color: #eeddb9;
  background: var(--fx-amber-soft);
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

.posture {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 30px;
  padding: 30px 32px;
  border: 1px solid var(--fx-line);
  border-radius: var(--fx-radius-lg);
  background:
    linear-gradient(118deg, rgba(255, 255, 255, 0.98), rgba(251, 246, 239, 0.94)), var(--fx-surface);
  box-shadow: var(--fx-shadow);
  overflow: hidden;
}

.posture::after {
  content: '';
  position: absolute;
  width: 280px;
  height: 280px;
  right: -110px;
  top: -150px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(232, 89, 12, 0.14), transparent 66%);
  pointer-events: none;
}

.posture-copy {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-width: 74ch;
}

h2 {
  font-size: clamp(25px, 2.7vw, 34px);
  letter-spacing: -0.032em;
  max-width: 20ch;
}

.lede {
  color: var(--fx-ink-soft);
  font-size: 14px;
  line-height: 1.65;
  max-width: 68ch;
}

.fx-mono-inline {
  font-family: var(--fx-mono);
  font-size: 12px;
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--fx-surface-strong);
}

.posture-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 9px;
  margin-top: 4px;
  font-family: var(--fx-mono);
  font-size: 10.5px;
  letter-spacing: 0.03em;
  color: var(--fx-muted);
}

.meta-dot {
  color: var(--fx-line-strong);
}

.posture-mark {
  position: relative;
  flex: 0 0 auto;
  width: 150px;
  height: 150px;
  display: grid;
  place-items: center;
}

.mark-ring {
  position: absolute;
  border-radius: 50%;
  border: 1px dashed var(--fx-line-strong);
}

.ring-one {
  inset: 8px;
  animation: spin 28s linear infinite;
}

.ring-two {
  inset: 26px;
  border-style: solid;
  border-color: var(--fx-line);
}

.mark-core {
  width: 74px;
  height: 74px;
  display: grid;
  place-items: center;
  border-radius: 22px;
  background: var(--fx-sidebar);
  color: #f4b183;
  box-shadow: 0 18px 34px -22px rgba(23, 25, 30, 0.65);
}

.mark-core span {
  font-size: 10px;
  letter-spacing: 0.14em;
  text-align: center;
  line-height: 1.3;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.stat-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
  padding: 18px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
  box-shadow: var(--fx-shadow-sm);
}

.stat-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 8px;
  color: var(--fx-ember);
  background: var(--fx-ember-soft);
}

.stat-topline {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.stat-label {
  font-family: var(--fx-mono);
  font-size: 10px;
  letter-spacing: 0.09em;
  text-transform: uppercase;
  color: var(--fx-muted);
}

.stat-value {
  font-size: 30px;
  font-weight: 640;
  letter-spacing: -0.04em;
  line-height: 1.1;
}

.stat-value-sm {
  font-size: 21px;
  letter-spacing: -0.02em;
}

.stat-caption {
  font-size: 12px;
  color: var(--fx-muted);
  line-height: 1.5;
}

.check-list {
  display: flex;
  flex-direction: column;
  gap: 5px;
  margin-top: 4px;
  padding-top: 10px;
  border-top: 1px dashed var(--fx-line);
}

.check-list li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 12px;
  color: var(--fx-ink-soft);
  text-transform: capitalize;
}

.check-empty {
  color: var(--fx-faint);
}

.mini-facts {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-top: auto;
  padding-top: 10px;
  border-top: 1px dashed var(--fx-line);
}

.mini-facts div {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  font-size: 11.5px;
}

.mini-facts dt {
  color: var(--fx-faint);
}

.mini-facts dd {
  margin: 0;
  font-family: var(--fx-mono);
  color: var(--fx-ink-soft);
}

.meter {
  height: 7px;
  margin-top: 2px;
  border-radius: 999px;
  background: var(--fx-surface-strong);
  overflow: hidden;
}

.meter-fill {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: linear-gradient(90deg, #e8590c, #f59f00);
}

.dashboard-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(0, 0.85fr);
  gap: 20px;
}

.area-list {
  display: flex;
  flex-direction: column;
  gap: 15px;
}

.area-heading {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 6px;
}

.area-name {
  font-size: 13.5px;
  font-weight: 580;
  text-transform: capitalize;
}

.area-meta {
  font-family: var(--fx-mono);
  font-size: 10.5px;
  color: var(--fx-muted);
}

.area-track {
  height: 6px;
  border-radius: 999px;
  background: var(--fx-surface-strong);
  overflow: hidden;
}

.area-track span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--fx-ember);
  opacity: 0.72;
}

.empty-copy {
  color: var(--fx-muted);
  font-size: 13px;
}

.footer-row {
  display: flex;
  justify-content: space-between;
  gap: 12px;
}

.text-link {
  color: var(--fx-ember);
  font-weight: 600;
  font-size: 12.5px;
}

.text-link:hover {
  color: var(--fx-ember-strong);
}

.detail-list {
  display: flex;
  flex-direction: column;
}

.detail-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 16px;
  padding: 9px 0;
  border-bottom: 1px dashed var(--fx-line);
}

.detail-row:last-child {
  border-bottom: 0;
  padding-bottom: 0;
}

.detail-row dt {
  color: var(--fx-muted);
  font-size: 12.5px;
}

.detail-row dd {
  margin: 0;
  text-align: right;
  overflow-wrap: anywhere;
}

.pipeline {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 12px;
}

.pipeline-step {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 150px;
  padding: 14px;
  border-radius: 10px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
}

.pipeline-step::after {
  content: '→';
  position: absolute;
  right: -12px;
  top: 42%;
  color: var(--fx-line-strong);
  font-size: 13px;
}

.pipeline-step:last-child::after {
  display: none;
}

.step-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.step-index {
  font-size: 10px;
  color: var(--fx-faint);
  letter-spacing: 0.08em;
}

.pipeline-step h3 {
  font-size: 14px;
}

.pipeline-step p {
  font-size: 11.5px;
  line-height: 1.5;
  color: var(--fx-muted);
}

.pipeline-note {
  margin-top: 16px;
  color: var(--fx-faint);
  font-size: 12px;
}

.quick-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.quick-card {
  display: flex;
  flex-direction: column;
  gap: 7px;
  padding: 15px;
  border-radius: 10px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  transition:
    border-color 120ms ease,
    transform 120ms ease,
    background 120ms ease;
}

.quick-card:hover {
  border-color: var(--fx-line-strong);
  transform: translateY(-1px);
  background: var(--fx-surface);
}

.quick-card.available {
  border-color: #f0cdb8;
  background: linear-gradient(180deg, rgba(255, 243, 235, 0.7), var(--fx-surface));
}

.quick-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.quick-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 7px;
  background: var(--fx-surface-strong);
  color: var(--fx-ink-soft);
}

.quick-sprint {
  font-family: var(--fx-mono);
  font-size: 9px;
  letter-spacing: 0.07em;
  text-transform: uppercase;
  padding: 2px 5px;
  border-radius: 4px;
  color: var(--fx-muted);
  background: var(--fx-surface-strong);
}

.quick-sprint.live {
  color: var(--fx-moss);
  background: var(--fx-moss-soft);
}

.quick-card h3 {
  font-size: 13.5px;
}

.quick-card p {
  font-size: 11.5px;
  line-height: 1.45;
  color: var(--fx-muted);
}

.quick-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: auto;
  padding-top: 4px;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--fx-ember);
}

.empty-state {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 18px;
  border: 1px dashed var(--fx-line-strong);
  border-radius: 10px;
  background: var(--fx-surface-muted);
}

.empty-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  flex: 0 0 auto;
  border-radius: 12px;
  background: var(--fx-surface);
  border: 1px solid var(--fx-line);
  color: var(--fx-muted);
}

.empty-state h3 {
  font-size: 14px;
}

.empty-state p {
  margin-top: 3px;
  font-size: 12.5px;
  color: var(--fx-muted);
  max-width: 78ch;
}

.empty-state .text-link {
  margin-left: auto;
  flex: 0 0 auto;
}

@media (max-width: 1240px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .quick-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .pipeline {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }

  .pipeline-step:nth-child(3)::after {
    display: none;
  }
}

@media (max-width: 980px) {
  .dashboard-grid {
    grid-template-columns: 1fr;
  }

  .pipeline {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .pipeline-step::after {
    display: none;
  }
}

@media (max-width: 720px) {
  .posture {
    padding: 22px;
  }

  .posture-mark {
    display: none;
  }

  .stat-grid,
  .quick-grid,
  .pipeline {
    grid-template-columns: 1fr;
  }

  .empty-state {
    flex-direction: column;
    align-items: flex-start;
  }

  .empty-state .text-link {
    margin-left: 0;
  }
}

@media (max-width: 520px) {
  .notice {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
