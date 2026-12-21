<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  enablePackage,
  listPackageVersions,
  rollbackPackage,
  type PackageType,
} from '@/api/packages'
import type { PackageVersion } from '@/api/catalog-types'
import { formatDateTime } from '@/utils/format'

const props = defineProps<{
  type: PackageType
  typeLabel: string
  packageId: string
  title: string
}>()

const emit = defineEmits<{ closed: []; changed: [id: string] }>()

const versions = ref<PackageVersion[] | null>(null)
const loading = ref(false)
const error = ref<{ code: string; message: string } | null>(null)
const actingVersion = ref<string | null>(null)
const confirmingVersion = ref<string | null>(null)

const enabledVersion = computed(
  () => versions.value?.find((item) => item.lifecycleStatus === 'ENABLED') ?? null,
)

watch(
  () => props.packageId,
  () => {
    confirmingVersion.value = null
    void load()
  },
  { immediate: true },
)

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    const page = await listPackageVersions(props.type, props.packageId)
    versions.value = page.items
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'Could not load versions.',
    }
  } finally {
    loading.value = false
  }
}

function actionLabel(): string {
  if (enabledVersion.value) {
    return 'Roll back here'
  }
  return 'Enable'
}

function canAct(item: PackageVersion): boolean {
  return item.validationStatus === 'VALID' && item.lifecycleStatus !== 'ENABLED'
}

function onAction(item: PackageVersion): void {
  if (confirmingVersion.value === item.version) {
    confirmingVersion.value = null
    void perform(item)
    return
  }
  confirmingVersion.value = item.version
}

async function perform(item: PackageVersion): Promise<void> {
  actingVersion.value = item.version
  error.value = null
  try {
    if (enabledVersion.value) {
      await rollbackPackage(props.type, props.packageId, item.version)
    } else {
      await enablePackage(props.type, props.packageId, item.version)
    }
    await load()
    emit('changed', props.packageId)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'The action failed.',
    }
  } finally {
    actingVersion.value = null
  }
}

function close(): void {
  confirmingVersion.value = null
  emit('closed')
}

const validationTone = (status: string) =>
  status === 'VALID' ? 'success' : status === 'INVALID' ? 'danger' : 'neutral'
const trustTone = (level: string) =>
  level === 'OFFICIAL' ? 'success' : level === 'USER_APPROVED' ? 'info' : 'warning'
</script>

<template>
  <section class="versions-panel" :aria-label="`Installed versions of ${title}`">
    <header class="panel-head">
      <div class="panel-copy">
        <p class="fx-eyebrow">Installed versions</p>
        <p class="panel-title">
          {{ title }} <span class="fx-mono package-id">{{ packageId }}</span>
        </p>
        <p class="panel-note">
          One version is enabled at a time and is what new generations use. Enabling another valid
          version (or rolling back) disables the previous one automatically; nothing is deleted and
          every change is recorded in the audit log.
        </p>
      </div>
      <el-button plain @click="close">Close</el-button>
    </header>

    <div v-if="error" class="panel-error" role="alert">
      <StatusBadge tone="danger" :label="error.code" />
      <p>{{ error.message }}</p>
    </div>

    <div v-if="loading" class="panel-loading" role="status">Loading versions…</div>

    <ul v-else-if="versions && versions.length" class="version-list">
      <li v-for="item in versions" :key="item.instanceId" class="version-row">
        <span class="fx-mono version-name">{{ item.version }}</span>
        <StatusBadge v-if="item.lifecycleStatus === 'ENABLED'" tone="success" label="Active" />
        <StatusBadge :tone="validationTone(item.validationStatus)" :label="item.validationStatus" />
        <StatusBadge :tone="trustTone(item.trustLevel)" :label="item.trustLevel" />
        <StatusBadge v-if="item.visibility" tone="info" :label="item.visibility" />
        <span class="version-date">{{ formatDateTime(item.createdAt) }}</span>
        <span class="version-actions">
          <template v-if="item.lifecycleStatus === 'ENABLED'">
            <span class="active-note">Current version</span>
          </template>
          <template v-else-if="canAct(item)">
            <el-button
              v-if="confirmingVersion === item.version"
              type="warning"
              size="small"
              :loading="actingVersion === item.version"
              @click="onAction(item)"
            >
              Confirm {{ actionLabel() }}
            </el-button>
            <el-button v-else plain size="small" @click="onAction(item)">
              {{ actionLabel() }}
            </el-button>
            <el-button
              v-if="confirmingVersion === item.version"
              plain
              size="small"
              @click="confirmingVersion = null"
            >
              Cancel
            </el-button>
          </template>
          <template v-else>
            <span class="inactive-note fx-mono">{{ item.validationStatus }}</span>
          </template>
        </span>
      </li>
    </ul>

    <p v-else-if="!loading && !error" class="panel-empty">No installed versions.</p>
  </section>
</template>

<style scoped>
.versions-panel {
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
  max-width: 72ch;
}

.panel-title {
  font-size: 14px;
  font-weight: 620;
  margin-top: 2px;
}

.package-id {
  margin-left: 6px;
  font-size: 11px;
  color: var(--fx-muted);
  font-weight: 400;
}

.panel-note {
  margin-top: 5px;
  font-size: 12px;
  color: var(--fx-muted);
  line-height: 1.5;
}

.panel-error {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  border: 1px solid #f2cdc8;
  font-size: 12px;
  color: var(--fx-rust);
  flex-wrap: wrap;
}

.panel-loading,
.panel-empty {
  font-size: 12.5px;
  color: var(--fx-muted);
}

.version-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.version-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 8px 10px;
  border: 1px solid var(--fx-line);
  border-radius: 8px;
  background: var(--fx-surface-muted);
}

.version-name {
  font-size: 12px;
  min-width: 90px;
}

.version-date {
  font-size: 11px;
  color: var(--fx-muted);
}

.version-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 6px;
}

.active-note {
  font-size: 11px;
  color: var(--fx-moss);
}

.inactive-note {
  font-size: 10px;
  color: var(--fx-muted);
}
</style>
