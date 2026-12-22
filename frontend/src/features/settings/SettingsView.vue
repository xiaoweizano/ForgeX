<script setup lang="ts">
import { computed, onMounted } from 'vue'
import SectionCard from '@/components/SectionCard.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import PackagePolicyPanel from '@/components/PackagePolicyPanel.vue'
import AuditRetentionPanel from '@/components/AuditRetentionPanel.vue'
import PackageSigningPanel from '@/components/PackageSigningPanel.vue'
import CompatibilityMatrixPanel from '@/components/CompatibilityMatrixPanel.vue'
import DependencyMirrorPanel from '@/components/DependencyMirrorPanel.vue'
import OrganizationTemplatePanel from '@/components/OrganizationTemplatePanel.vue'
import OidcSettingsPanel from '@/components/OidcSettingsPanel.vue'
import CuratedPackagesPanel from '@/components/CuratedPackagesPanel.vue'
import PackageRegistriesPanel from '@/components/PackageRegistriesPanel.vue'
import AiEndpointsPanel from '@/components/AiEndpointsPanel.vue'
import { useSystemStore } from '@/stores/system'
import { formatBytes, formatDateTime, formatNumber, formatUptime, percentOf } from '@/utils/format'

const system = useSystemStore()

onMounted(() => system.ensureLoaded())

const settings = computed(() => system.settings)
const info = computed(() => system.info)
const storage = computed(() => system.storage)
const health = computed(() => system.health)

const areas = computed(() => storage.value?.areas ?? [])
const largestArea = computed(() => Math.max(1, ...areas.value.map((area) => area.sizeBytes)))
const usedPercent = computed(() => {
  if (!storage.value || storage.value.totalBytes <= 0) {
    return 0
  }
  return percentOf(storage.value.totalBytes - storage.value.usableBytes, storage.value.totalBytes)
})
const storageTone = computed<'success' | 'warning' | 'danger'>(() => {
  if (!storage.value) {
    return 'warning'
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
const runtimeTone = computed<'success' | 'warning' | 'neutral'>(() => {
  if (!health.value) {
    return 'neutral'
  }
  return health.value.status === 'UP' ? 'success' : 'warning'
})
const runtimeLabel = computed(() => {
  if (!health.value) {
    return 'No data'
  }
  return health.value.status === 'UP' ? 'Operational' : 'Degraded'
})
const modeLabel = computed(() => system.runtimeMode?.toUpperCase() ?? '—')
const corsOrigins = computed(() => settings.value?.corsAllowedOrigins ?? [])
const isLoading = computed(() => system.loading && !system.initialized)

function areaWidth(sizeBytes: number): string {
  if (sizeBytes <= 0) {
    return '0%'
  }
  return `max(2px, ${percentOf(sizeBytes, largestArea.value).toFixed(1)}%)`
}

function refresh(): void {
  void system.refresh()
}
</script>

<template>
  <div class="settings-page" :aria-busy="isLoading">
    <div v-if="system.error" class="notice notice-error" role="alert">
      <div>
        <p class="notice-title">Diagnostics are unavailable</p>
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

    <div class="settings-grid">
      <SectionCard
        title="Runtime"
        eyebrow="Platform"
        description="Deployment mode and the versions this instance is serving."
      >
        <template #actions>
          <StatusBadge :tone="runtimeTone" :label="runtimeLabel" />
        </template>
        <dl class="detail-list">
          <div class="detail-row">
            <dt>Mode</dt>
            <dd class="fx-mono-value">{{ modeLabel }}</dd>
          </div>
          <div class="detail-row">
            <dt>Platform version</dt>
            <dd class="fx-mono-value">{{ info?.platformVersion ?? '—' }}</dd>
          </div>
          <div class="detail-row">
            <dt>Generator version</dt>
            <dd class="fx-mono-value">{{ info?.generatorVersion ?? '—' }}</dd>
          </div>
          <div class="detail-row">
            <dt>Catalog version</dt>
            <dd class="fx-mono-value">{{ info?.catalogVersion ?? '—' }}</dd>
          </div>
          <div class="detail-row">
            <dt>Manifest schema</dt>
            <dd class="fx-mono-value">v{{ info?.manifestSchemaVersion ?? '—' }}</dd>
          </div>
          <div class="detail-row">
            <dt>Uptime</dt>
            <dd class="fx-mono-value">{{ formatUptime(health?.uptimeSeconds) }}</dd>
          </div>
          <div class="detail-row">
            <dt>Started</dt>
            <dd class="fx-mono-value">{{ formatDateTime(health?.startedAt) }}</dd>
          </div>
        </dl>
      </SectionCard>

      <SectionCard
        title="Limits and verification"
        eyebrow="Safety"
        description="Read-only values currently enforced by the backend process."
      >
        <template #actions>
          <StatusBadge
            :tone="settings?.buildVerificationEnabled ? 'success' : 'neutral'"
            :label="
              settings?.buildVerificationEnabled ? 'Verification enabled' : 'Verification off'
            "
          />
        </template>
        <dl class="detail-list">
          <div class="detail-row">
            <dt>Artifact retention</dt>
            <dd class="fx-mono-value">
              {{ settings ? `${settings.artifactRetentionDays} days` : '—' }}
            </dd>
          </div>
          <div class="detail-row">
            <dt>Max package archive</dt>
            <dd class="fx-mono-value">{{ formatBytes(settings?.maxPackageArchiveBytes) }}</dd>
          </div>
          <div class="detail-row">
            <dt>Max archive entries</dt>
            <dd class="fx-mono-value">{{ formatNumber(settings?.maxPackageEntries) }}</dd>
          </div>
          <div class="detail-row">
            <dt>Build verification</dt>
            <dd class="fx-mono-value">
              {{ info?.buildVerification.isolation ?? '—' }}
            </dd>
          </div>
          <div class="detail-row">
            <dt>Verification timeout</dt>
            <dd class="fx-mono-value">
              {{ settings ? `${settings.buildVerificationTimeoutSeconds} seconds` : '—' }}
            </dd>
          </div>
          <div class="detail-row">
            <dt>CORS origins</dt>
            <dd class="fx-mono-value">
              <span v-if="corsOrigins.length === 0">Same-origin only</span>
              <span v-else>{{ corsOrigins.join(', ') }}</span>
            </dd>
          </div>
        </dl>
      </SectionCard>
    </div>

    <PackagePolicyPanel />

    <AuditRetentionPanel />

    <PackageSigningPanel />

    <CompatibilityMatrixPanel />

    <DependencyMirrorPanel />

    <OrganizationTemplatePanel />

    <OidcSettingsPanel />

    <CuratedPackagesPanel />

    <PackageRegistriesPanel />

    <AiEndpointsPanel />

    <SectionCard
      title="Storage diagnostics"
      eyebrow="Local filesystem"
      description="Absolute paths are intentionally not exposed. Usage scans are bounded and do not follow symlinks."
    >
      <template #actions>
        <StatusBadge :tone="storageTone" :label="storageLabel" />
      </template>

      <div v-if="storage" class="storage-summary">
        <div class="capacity">
          <div class="capacity-topline">
            <span class="capacity-label">Free space</span>
            <span class="capacity-value">
              {{ formatBytes(storage.usableBytes) }}
              <span class="capacity-total">of {{ formatBytes(storage.totalBytes) }}</span>
            </span>
          </div>
          <div
            class="capacity-track"
            role="progressbar"
            aria-label="Storage used"
            :aria-valuenow="Math.round(usedPercent)"
            aria-valuemin="0"
            aria-valuemax="100"
          >
            <span class="capacity-fill" :style="{ width: `${usedPercent.toFixed(1)}%` }" />
          </div>
          <p class="capacity-caption">
            {{ usedPercent.toFixed(1) }}% of the backing filesystem is in use.
          </p>
        </div>

        <table class="area-table">
          <thead>
            <tr>
              <th scope="col">Area</th>
              <th scope="col">Files</th>
              <th scope="col">Size</th>
              <th scope="col" class="bar-column">Relative size</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="area in areas" :key="area.name">
              <th scope="row">{{ area.name }}</th>
              <td class="fx-mono-value">{{ formatNumber(area.fileCount) }}</td>
              <td class="fx-mono-value">{{ formatBytes(area.sizeBytes) }}</td>
              <td>
                <div class="area-bar" aria-hidden="true">
                  <span :style="{ width: areaWidth(area.sizeBytes) }" />
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-else class="empty-copy">Storage diagnostics have not loaded yet.</p>

      <ul v-if="storage?.messages.length" class="storage-messages">
        <li v-for="message in storage.messages" :key="message">{{ message }}</li>
      </ul>

      <template #footer>
        <div class="footer-row">
          <span>Last refreshed {{ formatDateTime(system.lastUpdated) }}</span>
          <span>Settings are read-only in Sprint 1.</span>
        </div>
      </template>
    </SectionCard>

    <p class="read-only-note">
      Mutable settings will require server-side authorization. Local mode is loopback-bound and has
      no platform login; server mode fails closed until authentication is implemented.
    </p>
  </div>
</template>

<style scoped>
.settings-page {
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

.settings-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 20px;
}

.detail-list {
  display: flex;
  flex-direction: column;
}

.detail-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 20px;
  padding: 10px 0;
  border-bottom: 1px dashed var(--fx-line);
}

.detail-row:last-child {
  border-bottom: 0;
  padding-bottom: 0;
}

.detail-row dt {
  color: var(--fx-muted);
  font-size: 13px;
}

.detail-row dd {
  margin: 0;
  text-align: right;
  color: var(--fx-ink);
  overflow-wrap: anywhere;
}

.storage-summary {
  display: flex;
  flex-direction: column;
  gap: 24px;
}

.capacity-topline {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 16px;
}

.capacity-label {
  color: var(--fx-muted);
  font-size: 13px;
}

.capacity-value {
  font-family: var(--fx-mono);
  font-size: 14px;
  font-weight: 600;
}

.capacity-total {
  color: var(--fx-faint);
  font-weight: 400;
}

.capacity-track {
  margin-top: 9px;
  height: 9px;
  border-radius: 999px;
  background: var(--fx-surface-strong);
  overflow: hidden;
}

.capacity-fill {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: linear-gradient(90deg, #e8590c, #f59f00);
}

.capacity-caption {
  margin-top: 7px;
  font-size: 12px;
  color: var(--fx-faint);
}

.area-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.area-table th,
.area-table td {
  padding: 10px 10px;
  text-align: left;
  border-bottom: 1px solid var(--fx-line);
}

.area-table thead th {
  font-family: var(--fx-mono);
  font-size: 10px;
  letter-spacing: 0.08em;
  text-transform: uppercase;
  color: var(--fx-faint);
  font-weight: 600;
}

.area-table tbody th {
  font-weight: 560;
  text-transform: capitalize;
}

.area-table tbody tr:last-child th,
.area-table tbody tr:last-child td {
  border-bottom: 0;
}

.area-table td:nth-child(2),
.area-table td:nth-child(3) {
  width: 96px;
}

.area-bar {
  min-width: 90px;
  height: 6px;
  border-radius: 999px;
  background: var(--fx-surface-strong);
  overflow: hidden;
}

.area-bar span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--fx-ember);
  opacity: 0.75;
}

.storage-messages {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-top: 16px;
  padding: 12px 14px;
  border-radius: 8px;
  background: var(--fx-amber-soft);
  color: var(--fx-amber);
  font-size: 12px;
}

.empty-copy {
  color: var(--fx-muted);
  font-size: 13px;
}

.footer-row {
  display: flex;
  justify-content: space-between;
  gap: 16px;
}

.read-only-note {
  max-width: 90ch;
  color: var(--fx-faint);
  font-size: 12px;
  line-height: 1.6;
}

@media (max-width: 980px) {
  .settings-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 640px) {
  .notice {
    flex-direction: column;
    align-items: flex-start;
  }

  .area-table .bar-column,
  .area-table td:last-child {
    display: none;
  }

  .footer-row {
    flex-direction: column;
    gap: 4px;
  }
}
</style>
