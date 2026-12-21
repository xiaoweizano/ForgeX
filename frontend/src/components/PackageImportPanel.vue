<script setup lang="ts">
import { computed, ref } from 'vue'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  enablePackage,
  importPackage,
  importPackageFromGit,
  type PackageType,
} from '@/api/packages'
import type { PackageReport } from '@/api/catalog-types'

const props = defineProps<{ type: PackageType; typeLabel: string }>()

const emit = defineEmits<{ imported: [id: string] }>()

const fileInput = ref<HTMLInputElement | null>(null)
const file = ref<File | null>(null)
const importing = ref(false)
const enabling = ref(false)
const report = ref<PackageReport | null>(null)
const error = ref<{ code: string; message: string } | null>(null)

const gitOpen = ref(false)
const gitUrl = ref('')
const gitCommit = ref('')
const gitImporting = ref(false)

function pick(): void {
  fileInput.value?.click()
}

function onFileChange(event: Event): void {
  const selected = (event.target as HTMLInputElement).files?.[0] ?? null
  file.value = selected
  report.value = null
  error.value = null
  if (selected) {
    void doImport(selected)
  }
}

async function doImport(selected: File): Promise<void> {
  importing.value = true
  error.value = null
  try {
    report.value = await importPackage(props.type, selected)
    emit('imported', report.value.id)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'Import failed.',
    }
  } finally {
    importing.value = false
  }
}

async function doGitImport(): Promise<void> {
  const repositoryUrl = gitUrl.value.trim()
  const commit = gitCommit.value.trim()
  if (!repositoryUrl || !commit) {
    return
  }
  gitImporting.value = true
  error.value = null
  try {
    report.value = await importPackageFromGit(props.type, repositoryUrl, commit)
    emit('imported', report.value.id)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'Git import failed.',
    }
  } finally {
    gitImporting.value = false
  }
}

async function enable(): Promise<void> {
  if (!report.value) {
    return
  }
  enabling.value = true
  error.value = null
  try {
    report.value = await enablePackage(props.type, report.value.id, report.value.version)
    emit('imported', report.value.id)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'Enable failed.',
    }
  } finally {
    enabling.value = false
  }
}

function reset(): void {
  file.value = null
  report.value = null
  error.value = null
  gitUrl.value = ''
  gitCommit.value = ''
  if (fileInput.value) {
    fileInput.value.value = ''
  }
}

const severityTone = computed(() => (report.value ? 'success' : 'neutral'))
</script>

<template>
  <section class="import-panel">
    <div class="import-row">
      <div class="import-copy">
        <p class="fx-eyebrow">Import a {{ typeLabel }} package</p>
        <p class="import-note">
          Upload a package ZIP or fetch a Git repository pinned to a commit to validate it. Imported
          versions always start <strong>disabled and untrusted</strong>; enabling is an explicit
          operator action. Packages are declarative — ForgeX never executes scripts from a package.
        </p>
      </div>
      <div class="import-actions">
        <input
          ref="fileInput"
          type="file"
          accept=".zip,application/zip"
          class="fx-visually-hidden"
          :aria-label="`Choose a ${typeLabel} package ZIP`"
          @change="onFileChange"
        />
        <el-button plain :loading="importing" @click="pick">Choose ZIP…</el-button>
        <el-button plain :type="gitOpen ? 'primary' : undefined" @click="gitOpen = !gitOpen">
          From Git…
        </el-button>
        <el-button v-if="report || error" plain @click="reset">Clear</el-button>
      </div>
    </div>

    <div v-if="gitOpen" class="git-form">
      <el-input
        v-model="gitUrl"
        class="git-input"
        placeholder="Repository URL — https://… or file:///path (local mode only)"
        :aria-label="`Repository URL for the ${typeLabel} package`"
      />
      <el-input
        v-model="gitCommit"
        class="git-input git-commit"
        placeholder="Full commit SHA (40 or 64 hex)"
        :aria-label="`Commit SHA for the ${typeLabel} package`"
      />
      <el-button
        type="primary"
        plain
        :loading="gitImporting"
        :disabled="!gitUrl.trim() || !gitCommit.trim()"
        @click="doGitImport"
      >
        Fetch &amp; validate
      </el-button>
    </div>
    <p v-if="gitOpen" class="git-note">
      The repository is cloned read-only in a constrained subprocess and checked out at the pinned
      commit; nothing from it is executed. The resolved SHA is verified and recorded as provenance.
    </p>

    <div v-if="error" class="import-error" role="alert">
      <StatusBadge tone="danger" :label="error.code" />
      <p>{{ error.message }}</p>
    </div>

    <div v-else-if="importing || gitImporting" class="import-loading" role="status">
      {{
        gitImporting
          ? 'Fetching the pinned commit and validating the package…'
          : 'Validating the archive and manifest…'
      }}
    </div>

    <div v-else-if="report" class="report">
      <header class="report-head">
        <StatusBadge
          :tone="report.validationStatus === 'VALID' ? severityTone : 'danger'"
          :label="report.validationStatus"
        />
        <span class="fx-mono report-id">{{ report.id }}@{{ report.version }}</span>
        <span v-if="report.idempotent" class="fx-mono idempotent">identical re-import</span>
        <StatusBadge
          :tone="report.trustLevel === 'OFFICIAL' ? 'success' : 'warning'"
          :label="report.trustLevel"
        />
        <StatusBadge
          :tone="report.lifecycleStatus === 'ENABLED' ? 'success' : 'neutral'"
          :label="report.lifecycleStatus"
        />
        <StatusBadge v-if="report.visibility" tone="info" :label="report.visibility" />
        <StatusBadge
          v-if="report.signature"
          :tone="report.signature.status === 'VERIFIED' ? 'success' : 'neutral'"
          :label="
            report.signature.status === 'VERIFIED'
              ? `SIGNED · ${report.signature.publisherId ?? ''}`
              : 'UNSIGNED'
          "
        />
      </header>
      <dl class="report-meta">
        <div>
          <dt>Archive SHA-256</dt>
          <dd class="fx-mono break">{{ report.archiveSha256 }}</dd>
        </div>
        <div>
          <dt>Files</dt>
          <dd class="fx-mono">{{ report.fileCount }} files · {{ report.entryCount }} entries</dd>
        </div>
      </dl>
      <ul v-if="report.diagnostics.length" class="diagnostics">
        <li v-for="diagnostic in report.diagnostics" :key="diagnostic.code + diagnostic.message">
          <StatusBadge
            :tone="
              diagnostic.severity === 'blocked'
                ? 'danger'
                : diagnostic.severity === 'warning'
                  ? 'warning'
                  : 'info'
            "
            :label="diagnostic.code"
          />
          <span>{{ diagnostic.message }}</span>
          <span v-if="diagnostic.remediation" class="remediation">{{
            diagnostic.remediation
          }}</span>
        </li>
      </ul>
      <div
        v-if="report.validationStatus === 'VALID' && report.lifecycleStatus !== 'ENABLED'"
        class="enable-row"
      >
        <p class="enable-note">
          Enabling trusts this package for generation and records an audit event.
        </p>
        <el-button type="primary" :loading="enabling" @click="enable">
          Enable {{ report.id }}@{{ report.version }}
        </el-button>
      </div>
      <p v-else-if="report.lifecycleStatus === 'ENABLED'" class="enabled-note" role="status">
        This version is enabled and selectable in the project wizard.
      </p>
    </div>
  </section>
</template>

<style scoped>
.import-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px 18px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
}

.import-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
  flex-wrap: wrap;
}

.import-copy {
  max-width: 68ch;
}

.import-note {
  margin-top: 3px;
  font-size: 12px;
  color: var(--fx-muted);
  line-height: 1.5;
}

.import-note strong {
  color: var(--fx-ink-soft);
}

.import-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.import-loading {
  font-size: 12.5px;
  color: var(--fx-muted);
}

.git-form {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.git-input {
  flex: 1 1 320px;
}

.git-input.git-commit {
  flex: 0 1 340px;
}

.git-commit :deep(input) {
  font-family: var(--fx-mono, monospace);
  font-size: 12px;
}

.git-note {
  margin: 0;
  font-size: 11.5px;
  color: var(--fx-muted);
  line-height: 1.5;
}

.import-error {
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

.report {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--fx-line);
}

.report-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.report-id {
  font-size: 11px;
  color: var(--fx-ink-soft);
}

.idempotent {
  font-size: 10px;
  color: var(--fx-muted);
  border: 1px solid var(--fx-line);
  border-radius: 999px;
  padding: 2px 8px;
}

.report-meta {
  display: flex;
  flex-direction: column;
  gap: 5px;
  margin: 0;
  font-size: 11.5px;
}

.report-meta div {
  display: flex;
  justify-content: space-between;
  gap: 12px;
}

.report-meta dt {
  color: var(--fx-muted);
}

.report-meta dd {
  margin: 0;
  text-align: right;
}

.break {
  overflow-wrap: anywhere;
}

.diagnostics {
  display: flex;
  flex-direction: column;
  gap: 5px;
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 12px;
}

.diagnostics li {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
}

.remediation {
  color: var(--fx-muted);
  font-size: 11px;
}

.enable-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding-top: 8px;
  border-top: 1px dashed var(--fx-line);
}

.enable-note {
  font-size: 12px;
  color: var(--fx-muted);
}

.enabled-note {
  font-size: 12px;
  color: var(--fx-moss);
}
</style>
