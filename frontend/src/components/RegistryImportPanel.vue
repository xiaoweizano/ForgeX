<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import SectionCard from '@/components/SectionCard.vue'
import {
  importFromRegistry,
  listRegistries,
  listRegistryPackages,
  type PrivateRegistryView,
  type RegistryPackage,
} from '@/api/registries'
import { formatBytes } from '@/utils/format'
import type { PackageType } from '@/api/packages'

const props = defineProps<{
  type: PackageType
  typeLabel: string
}>()

const emit = defineEmits<{ imported: [packageId: string] }>()

const registries = ref<PrivateRegistryView[]>([])
const registryId = ref('')
const packages = ref<RegistryPackage[]>([])
const loadingRegistries = ref(false)
const loadingPackages = ref(false)
const importingId = ref<string | null>(null)
const error = ref<string | null>(null)
const message = ref<string | null>(null)
const confirmingId = ref<string | null>(null)

const typedPackages = computed(() => packages.value.filter((item) => item.type === props.type))

async function load(): Promise<void> {
  loadingRegistries.value = true
  error.value = null
  try {
    registries.value = await listRegistries()
    if (registries.value.length && !registryId.value) {
      registryId.value = registries.value[0].id
      await loadPackages()
    }
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Could not load the registries.'
  } finally {
    loadingRegistries.value = false
  }
}

async function loadPackages(): Promise<void> {
  if (!registryId.value) {
    packages.value = []
    return
  }
  loadingPackages.value = true
  error.value = null
  try {
    packages.value = await listRegistryPackages(registryId.value)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Could not load the registry listing.'
  } finally {
    loadingPackages.value = false
  }
}

async function pull(pkg: RegistryPackage): Promise<void> {
  if (confirmingId.value !== pkg.packageId + '@' + pkg.version) {
    confirmingId.value = pkg.packageId + '@' + pkg.version
    return
  }
  confirmingId.value = null
  importingId.value = pkg.packageId
  error.value = null
  message.value = null
  try {
    await importFromRegistry(registryId.value, {
      type: pkg.type,
      packageId: pkg.packageId,
      version: pkg.version,
      archiveSha256: pkg.archiveSha256 ?? undefined,
    })
    message.value = `Pulled ${pkg.packageId}@${pkg.version}. It starts disabled and untrusted — enable it after review.`
    emit('imported', pkg.packageId)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Pulling the package failed.'
  } finally {
    importingId.value = null
  }
}

onMounted(load)
</script>

<template>
  <SectionCard
    title="Pull from a private registry"
    :subtitle="`Browse and pull ${typeLabel} packages from configured registries`"
  >
    <div v-if="error" class="panel-error" role="alert">{{ error }}</div>
    <p v-if="message" class="panel-message" role="status">{{ message }}</p>

    <div class="registry-picker">
      <label class="picker-label" for="registry-select">Registry</label>
      <select
        id="registry-select"
        v-model="registryId"
        class="picker-select"
        :disabled="!registries.length"
        @change="loadPackages"
      >
        <option v-for="registry in registries" :key="registry.id" :value="registry.id">
          {{ registry.name }} ({{ registry.id }})
        </option>
        <option v-if="!registries.length" value="">No registries configured</option>
      </select>
    </div>

    <div v-if="loadingPackages" class="panel-loading" role="status">Loading registry packages…</div>

    <ul v-else-if="typedPackages.length" class="remote-list">
      <li v-for="pkg in typedPackages" :key="pkg.packageId + '@' + pkg.version" class="remote-row">
        <span class="remote-id fx-mono">{{ pkg.packageId }}@{{ pkg.version }}</span>
        <span class="remote-name">{{ pkg.name }}</span>
        <span v-if="pkg.license" class="remote-meta fx-mono">{{ pkg.license }}</span>
        <span class="remote-meta fx-mono">{{ formatBytes(pkg.archiveSizeBytes) }}</span>
        <span class="remote-actions">
          <el-button
            :type="confirmingId === pkg.packageId + '@' + pkg.version ? 'primary' : undefined"
            :plain="confirmingId !== pkg.packageId + '@' + pkg.version"
            size="small"
            :loading="importingId === pkg.packageId"
            @click="pull(pkg)"
          >
            {{ confirmingId === pkg.packageId + '@' + pkg.version ? 'Confirm pull' : 'Pull' }}
          </el-button>
        </span>
      </li>
    </ul>
    <p v-else-if="!loadingPackages" class="panel-empty">
      {{
        registries.length
          ? `No ${typeLabel} packages on this registry.`
          : 'Ask an administrator to configure a registry in Settings first.'
      }}
    </p>
  </SectionCard>
</template>

<style scoped>
.panel-error {
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  border: 1px solid #f2cdc8;
  font-size: 12px;
  color: var(--fx-rust);
}

.panel-message {
  font-size: 12px;
  color: var(--fx-moss);
}

.panel-loading,
.panel-empty {
  font-size: 12.5px;
  color: var(--fx-muted);
}

.registry-picker {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 4px 0 10px;
}

.picker-label {
  font-size: 11px;
  color: var(--fx-muted);
}

.picker-select {
  padding: 7px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  color: inherit;
}

.remote-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.remote-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  padding: 8px 10px;
  border: 1px solid var(--fx-line);
  border-radius: 8px;
  background: var(--fx-surface-muted);
}

.remote-id {
  font-size: 12px;
  font-weight: 620;
  overflow-wrap: anywhere;
}

.remote-name {
  font-size: 12px;
  color: var(--fx-ink-soft);
}

.remote-meta {
  font-size: 10.5px;
  color: var(--fx-muted);
}

.remote-actions {
  margin-left: auto;
}
</style>
