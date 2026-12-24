<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { Download, Refresh } from '@element-plus/icons-vue'
import StatusBadge from '@/components/StatusBadge.vue'
import GenerationPreviewPanel from '@/components/GenerationPreviewPanel.vue'
import {
  agentOpen,
  agentWrite,
  agentWritePreview,
  fetchAgentInfo,
  fetchArtifactBase64,
  type AgentInfo,
} from '@/api/agent'
import {
  analyzeDrift,
  downloadGeneration,
  getBuildVerification,
  getGenerationPreview,
  listGenerations,
  previewDirectoryWrite,
  regenerateGeneration,
  upgradeGeneration,
  verifyBuild,
  writeGenerationToDirectory,
} from '@/api/generation'
import type {
  BuildVerification,
  DriftReport,
  GenerationJob,
  GenerationJobStatus,
  GenerationPreview,
  RegenerateResult,
  UpgradeDecision,
  UpgradeEntry,
  UpgradeResult,
  WriteOutcome,
  WritePreview,
} from '@/api/generation-types'
import type { Page } from '@/api/catalog-types'
import { formatBytes, formatDateTime } from '@/utils/format'

const STATUSES: GenerationJobStatus[] = ['COMPLETED', 'BLOCKED', 'FAILED', 'PLANNED', 'CANCELLED']

const data = ref<Page<GenerationJob> | null>(null)
const loading = ref(false)
const error = ref<{ code: string; message: string } | null>(null)
const page = ref(1)
const status = ref<GenerationJobStatus | ''>('')
const query = ref('')
const actorFilter = ref('')

function search(): void {
  page.value = 1
  void load()
}

const selected = ref<GenerationJob | null>(null)
const preview = ref<GenerationPreview | null>(null)
const previewLoading = ref(false)
const previewError = ref<{ code: string; message: string } | null>(null)
const buildVerification = ref<BuildVerification | null>(null)
const verifying = ref(false)
const verifyError = ref<string | null>(null)
const regeneration = ref<RegenerateResult | null>(null)
const regenerating = ref(false)
const regenerateError = ref<string | null>(null)
const confirmingRegeneration = ref(false)

const writeDirectory = ref('')
const writePreview = ref<WritePreview | null>(null)
const writeDecisions = ref<Record<string, string>>({})
const writeOutcome = ref<WriteOutcome | null>(null)
const writeError = ref<string | null>(null)
const previewingWrite = ref(false)
const writingProject = ref(false)
const writeMode = ref<'local' | 'agent'>('local')
const agentUrl = ref(sessionStorage.getItem('forgex-agent-url') ?? 'http://127.0.0.1:47654')
const agentToken = ref(sessionStorage.getItem('forgex-agent-token') ?? '')
const agentInfo = ref<AgentInfo | null>(null)
const agentError = ref<string | null>(null)
const connectingAgent = ref(false)
const openingInIde = ref(false)
const openMessage = ref<string | null>(null)

const upgradeDirectory = ref('')
const upgradePreview = ref<UpgradeResult | null>(null)
const upgradeResult = ref<UpgradeResult | null>(null)
const upgradeDecisions = ref<Record<string, string>>({})
const upgradeError = ref<string | null>(null)
const previewingUpgrade = ref(false)
const executingUpgrade = ref(false)

const driftDirectory = ref('')
const driftReport = ref<DriftReport | null>(null)
const driftError = ref<string | null>(null)
const analyzingDrift = ref(false)

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    data.value = await listGenerations({
      page: page.value,
      size: 20,
      status: status.value || undefined,
      q: query.value.trim() || undefined,
      actor: actorFilter.value.trim() || undefined,
    })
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

async function openPreview(job: GenerationJob): Promise<void> {
  selected.value = job
  preview.value = null
  previewError.value = null
  buildVerification.value = null
  verifyError.value = null
  regeneration.value = null
  regenerateError.value = null
  writeDirectory.value = ''
  writePreview.value = null
  writeDecisions.value = {}
  writeOutcome.value = null
  writeError.value = null
  upgradeDirectory.value = ''
  upgradePreview.value = null
  upgradeResult.value = null
  upgradeDecisions.value = {}
  upgradeError.value = null
  driftDirectory.value = ''
  driftReport.value = null
  driftError.value = null
  if (!job.previewAvailable) {
    return
  }
  previewLoading.value = true
  try {
    preview.value = await getGenerationPreview(job.id)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    previewError.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'Preview failed.',
    }
  } finally {
    previewLoading.value = false
  }
  // A previous verification result is informational; absence is not an error.
  try {
    buildVerification.value = await getBuildVerification(job.id)
  } catch {
    buildVerification.value = null
  }
}

async function previewRegeneration(): Promise<void> {
  if (!selected.value) {
    return
  }
  regenerating.value = true
  regenerateError.value = null
  regeneration.value = null
  try {
    regeneration.value = await regenerateGeneration(selected.value.id, false)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    regenerateError.value = apiError.message ?? 'The regeneration preview failed.'
  } finally {
    regenerating.value = false
  }
}

async function confirmRegeneration(): Promise<void> {
  if (!selected.value) {
    return
  }
  confirmingRegeneration.value = true
  regenerateError.value = null
  try {
    const result = await regenerateGeneration(
      selected.value.id,
      true,
      `regenerate-${selected.value.id}-${Date.now()}`,
    )
    regeneration.value = null
    await load()
    if (result.job) {
      await openPreview(result.job)
    }
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    regenerateError.value = apiError.message ?? 'The regeneration failed.'
  } finally {
    confirmingRegeneration.value = false
  }
}

/* ---------- local-directory write (V1.3) ---------- */

const writeConflicts = computed(
  () => writePreview.value?.files.filter((file) => file.state === 'CONFLICT') ?? [],
)
const writeCounts = computed(() => {
  const files = writePreview.value?.files ?? []
  return {
    total: files.length,
    fresh: files.filter((file) => file.state === 'NEW').length,
    unchanged: files.filter((file) => file.state === 'UNCHANGED').length,
    conflicts: files.filter((file) => file.state === 'CONFLICT').length,
  }
})
const writeReady = computed(
  () =>
    writePreview.value !== null &&
    writeConflicts.value.every((file) => Boolean(writeDecisions.value[file.path])),
)

async function preflightWrite(): Promise<void> {
  if (!selected.value || !writeDirectory.value.trim()) {
    return
  }
  previewingWrite.value = true
  writeError.value = null
  writePreview.value = null
  writeOutcome.value = null
  writeDecisions.value = {}
  try {
    if (writeMode.value === 'agent') {
      const zip = await fetchArtifactBase64(downloadGeneration(selected.value.id))
      writePreview.value = await agentWritePreview(
        agentUrl.value.trim(),
        agentToken.value.trim(),
        writeDirectory.value.trim(),
        zip,
      )
    } else {
      writePreview.value = await previewDirectoryWrite(
        selected.value.id,
        writeDirectory.value.trim(),
      )
    }
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    writeError.value = apiError.message ?? 'The preflight failed.'
  } finally {
    previewingWrite.value = false
  }
}

async function executeWrite(): Promise<void> {
  if (!selected.value || !writeDirectory.value.trim()) {
    return
  }
  writingProject.value = true
  writeError.value = null
  openMessage.value = null
  try {
    if (writeMode.value === 'agent') {
      const zip = await fetchArtifactBase64(downloadGeneration(selected.value.id))
      writeOutcome.value = await agentWrite(
        agentUrl.value.trim(),
        agentToken.value.trim(),
        writeDirectory.value.trim(),
        zip,
        writeDecisions.value,
      )
    } else {
      writeOutcome.value = await writeGenerationToDirectory(
        selected.value.id,
        writeDirectory.value.trim(),
        writeDecisions.value,
      )
    }
    writePreview.value = null
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    writeError.value = apiError.message ?? 'Writing the project failed.'
  } finally {
    writingProject.value = false
  }
}

async function connectAgent(): Promise<void> {
  connectingAgent.value = true
  agentError.value = null
  agentInfo.value = null
  openMessage.value = null
  try {
    agentInfo.value = await fetchAgentInfo(agentUrl.value.trim(), agentToken.value.trim())
    sessionStorage.setItem('forgex-agent-url', agentUrl.value.trim())
    sessionStorage.setItem('forgex-agent-token', agentToken.value.trim())
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    agentError.value = apiError.message ?? 'The agent could not be reached.'
  } finally {
    connectingAgent.value = false
  }
}

async function openInIde(): Promise<void> {
  if (!writeDirectory.value.trim()) {
    return
  }
  openingInIde.value = true
  openMessage.value = null
  try {
    const result = await agentOpen(
      agentUrl.value.trim(),
      agentToken.value.trim(),
      writeDirectory.value.trim(),
    )
    openMessage.value = `Opened ${result.opened} (${result.command}).`
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    openMessage.value = null
    writeError.value = apiError.message ?? 'Opening the folder failed.'
  } finally {
    openingInIde.value = false
  }
}

/* ---------- upgrade assistant and drift analysis (V3.2) ---------- */

const upgradeModified = computed(
  () => upgradePreview.value?.diff.entries.filter((entry) => entry.requiresDecision) ?? [],
)
const upgradeReady = computed(
  () =>
    upgradePreview.value !== null &&
    upgradeModified.value.every((entry) => Boolean(upgradeDecisions.value[entry.path])),
)

function upgradeStateLabel(state: UpgradeEntry['state']): string {
  switch (state) {
    case 'NEW':
      return 'new'
    case 'UNCHANGED_SINCE_GENERATION':
      return 'unchanged since generation'
    case 'USER_MODIFIED':
      return 'locally modified'
    case 'UP_TO_DATE':
      return 'up to date'
    case 'REMOVED_FROM_PLAN':
      return 'removed from plan'
  }
}

async function preflightUpgrade(): Promise<void> {
  if (!selected.value || !upgradeDirectory.value.trim()) {
    return
  }
  previewingUpgrade.value = true
  upgradeError.value = null
  upgradePreview.value = null
  upgradeResult.value = null
  upgradeDecisions.value = {}
  try {
    upgradePreview.value = await upgradeGeneration(selected.value.id, {
      directory: upgradeDirectory.value.trim(),
    })
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    upgradeError.value = apiError.message ?? 'The upgrade preview failed.'
  } finally {
    previewingUpgrade.value = false
  }
}

async function executeUpgrade(): Promise<void> {
  if (!selected.value || !upgradeDirectory.value.trim()) {
    return
  }
  executingUpgrade.value = true
  upgradeError.value = null
  const decisions: Record<string, UpgradeDecision> = {}
  for (const entry of upgradeModified.value) {
    decisions[entry.path] = upgradeDecisions.value[entry.path] as UpgradeDecision
  }
  try {
    upgradeResult.value = await upgradeGeneration(selected.value.id, {
      directory: upgradeDirectory.value.trim(),
      confirmed: true,
      decisions,
      clientRequestId: `upgrade-${selected.value.id}-${Date.now()}`,
    })
    upgradePreview.value = null
    await load()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    upgradeError.value = apiError.message ?? 'The upgrade failed.'
  } finally {
    executingUpgrade.value = false
  }
}

async function runDriftAnalysis(): Promise<void> {
  if (!selected.value || !driftDirectory.value.trim()) {
    return
  }
  analyzingDrift.value = true
  driftError.value = null
  driftReport.value = null
  try {
    driftReport.value = await analyzeDrift(selected.value.id, driftDirectory.value.trim())
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    driftError.value = apiError.message ?? 'The drift analysis failed.'
  } finally {
    analyzingDrift.value = false
  }
}

async function runVerification(): Promise<void> {
  if (!selected.value) {
    return
  }
  verifying.value = true
  verifyError.value = null
  try {
    buildVerification.value = await verifyBuild(selected.value.id)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    verifyError.value = apiError.message ?? 'Build verification failed.'
  } finally {
    verifying.value = false
  }
}

function verificationTone(status: BuildVerification['status']) {
  switch (status) {
    case 'PASSED':
      return 'success' as const
    case 'FAILED':
    case 'TIMED_OUT':
      return 'danger' as const
    case 'REJECTED':
      return 'warning' as const
    default:
      return 'neutral' as const
  }
}

function statusTone(value: GenerationJobStatus) {
  switch (value) {
    case 'COMPLETED':
      return 'success' as const
    case 'BLOCKED':
    case 'FAILED':
      return 'danger' as const
    case 'PLANNED':
      return 'info' as const
    default:
      return 'neutral' as const
  }
}

onMounted(load)
watch([page, status], load)

const totalPages = computed(() => data.value?.page.totalPages ?? 0)
const totalItems = computed(() => data.value?.page.totalItems ?? 0)
const hasJobs = computed(() => (data.value?.items.length ?? 0) > 0)
</script>

<template>
  <div class="history-page" :aria-busy="loading">
    <div v-if="error" class="notice" role="alert">
      <div>
        <p class="notice-title">Generation history is unavailable</p>
        <p class="notice-copy">{{ error.message }}</p>
        <p class="notice-trace fx-mono">{{ error.code }}</p>
      </div>
      <el-button plain @click="load">Retry</el-button>
    </div>

    <section class="filters">
      <div class="filter-row">
        <input
          v-model="query"
          class="filter-input"
          type="search"
          placeholder="Search artifact, group, template or request id"
          aria-label="Search generation history"
          @keydown.enter="search"
        />
        <select v-model="status" class="filter-select" aria-label="Filter by status">
          <option value="">All statuses</option>
          <option v-for="item in STATUSES" :key="item" :value="item">{{ item }}</option>
        </select>
        <input
          v-model="actorFilter"
          class="filter-input"
          type="search"
          placeholder="Filter by member"
          aria-label="Filter by requesting member"
          @keydown.enter="search"
        />
        <el-button plain @click="search">Search</el-button>
        <el-button plain @click="load">
          <el-icon :size="14"><Refresh /></el-icon>
          <span>Refresh</span>
        </el-button>
        <span class="count fx-mono">{{ totalItems }} jobs</span>
      </div>
      <p class="filter-note">
        Every job pins an immutable plan snapshot and the artifact SHA-256. Plans are reproducible
        from the saved project specification and package versions.
      </p>
    </section>

    <div v-if="hasJobs" class="job-layout">
      <table class="job-table">
        <thead>
          <tr>
            <th scope="col">Project</th>
            <th scope="col">Template</th>
            <th scope="col">Status</th>
            <th scope="col">Requested by</th>
            <th scope="col">Created</th>
            <th scope="col">Artifact</th>
            <th scope="col"><span class="fx-visually-hidden">Actions</span></th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="job in data?.items"
            :key="job.id"
            :class="{ selected: selected?.id === job.id }"
            @click="openPreview(job)"
          >
            <td>
              <span class="project-name">{{ job.project?.artifactId ?? '—' }}</span>
              <span class="project-group fx-mono">{{ job.project?.groupId }}</span>
            </td>
            <td class="fx-mono cell-version">
              {{ job.template?.id?.split('.').pop() ?? '—' }}@{{ job.template?.version ?? '—' }}
            </td>
            <td><StatusBadge :tone="statusTone(job.status)" :label="job.status" /></td>
            <td class="fx-mono cell-actor">{{ job.requestedBy ?? '—' }}</td>
            <td class="fx-mono cell-date">{{ formatDateTime(job.createdAt) }}</td>
            <td class="fx-mono cell-version">
              {{ job.artifact ? formatBytes(job.artifact.sizeBytes) : '—' }}
            </td>
            <td class="cell-actions">
              <a
                v-if="job.artifact"
                class="download-link"
                :href="downloadGeneration(job.id)"
                :aria-label="`Download ${job.artifact.fileName}`"
                @click.stop
              >
                <el-icon :size="14"><Download /></el-icon>
                ZIP
              </a>
            </td>
          </tr>
        </tbody>
      </table>

      <aside class="detail-panel" aria-live="polite">
        <div v-if="!selected" class="detail-empty">
          <p class="fx-eyebrow">Detail</p>
          <p>Select a generation job to inspect its plan preview and diagnostics.</p>
        </div>
        <template v-else>
          <header class="detail-header">
            <div>
              <p class="fx-eyebrow">Job {{ selected.id }}</p>
              <h3>{{ selected.project?.artifactId ?? 'Generation' }}</h3>
            </div>
            <StatusBadge :tone="statusTone(selected.status)" :label="selected.status" />
          </header>

          <dl class="detail-meta">
            <div>
              <dt>Requested by</dt>
              <dd class="fx-mono">{{ selected.requestedBy ?? '—' }}</dd>
            </div>
            <div>
              <dt>Plan hash</dt>
              <dd class="fx-mono">{{ selected.planHash ?? '—' }}</dd>
            </div>
            <div>
              <dt>Template</dt>
              <dd class="fx-mono">
                {{ selected.template?.id ?? '—' }}@{{ selected.template?.version ?? '—' }}
              </dd>
            </div>
            <div v-if="selected.artifact">
              <dt>Artifact</dt>
              <dd class="fx-mono">
                {{ selected.artifact.fileName }} · {{ formatBytes(selected.artifact.sizeBytes) }}
              </dd>
            </div>
            <div v-if="selected.artifact">
              <dt>SHA-256</dt>
              <dd class="fx-mono break">{{ selected.artifact.sha256 }}</dd>
            </div>
          </dl>

          <div v-if="selected.errorCode" class="error-banner" role="alert">
            <StatusBadge tone="danger" :label="selected.errorCode" />
            <p>{{ selected.errorMessage ?? 'Generation was blocked.' }}</p>
          </div>

          <ul v-if="selected.diagnostics.length" class="diagnostics">
            <li
              v-for="diagnostic in selected.diagnostics"
              :key="diagnostic.code + diagnostic.message"
            >
              <StatusBadge
                :tone="diagnostic.severity === 'blocked' ? 'danger' : 'warning'"
                :label="diagnostic.code"
              />
              <p>{{ diagnostic.message }}</p>
              <p v-if="diagnostic.remediation" class="remediation">{{ diagnostic.remediation }}</p>
            </li>
          </ul>

          <div v-if="previewError" class="preview-error" role="alert">
            {{ previewError.message }}
          </div>
          <div v-else-if="previewLoading" class="preview-loading">Loading plan preview…</div>
          <GenerationPreviewPanel v-else-if="preview" :preview="preview" />

          <section class="regenerate">
            <div class="verification-heading">
              <h4>Regenerate</h4>
              <StatusBadge
                v-if="regeneration"
                :tone="regeneration.status === 'blocked' ? 'danger' : 'neutral'"
                :label="regeneration.mode === 'preview' ? 'Preview' : 'Executed'"
              />
            </div>
            <p class="verification-note">
              Re-resolves this job's saved specification against the current packages and reports
              the plan differences. The preview never changes anything; only an explicit
              confirmation creates a new job, and the previous artifact always stays available.
            </p>
            <el-button plain :loading="regenerating" @click="previewRegeneration">
              Preview regeneration
            </el-button>
            <p v-if="regenerateError" class="regenerate-error" role="alert">
              {{ regenerateError }}
            </p>
            <template v-if="regeneration">
              <p v-if="regeneration.status === 'blocked'" class="regenerate-note">
                The new resolution is blocked — the diagnostics below explain why. Confirming would
                record a blocked job.
              </p>
              <p
                v-else-if="regeneration.diff && regeneration.diff.identical"
                class="regenerate-note"
              >
                The regeneration resolves to the same plan.
              </p>
              <ul v-else-if="regeneration.diff" class="regenerate-diff">
                <li v-if="regeneration.diff.template.kind === 'changed'" class="fx-mono">
                  template {{ regeneration.diff.template.leftId }}@{{
                    regeneration.diff.template.leftVersion
                  }}
                  → {{ regeneration.diff.template.rightId }}@{{
                    regeneration.diff.template.rightVersion
                  }}
                </li>
                <li
                  v-for="change in regeneration.diff.capabilities"
                  :key="change.kind + change.capability"
                  class="fx-mono"
                >
                  capability {{ change.kind }} · {{ change.capability }} ({{ change.selection }})
                </li>
                <li
                  v-for="change in regeneration.diff.dependencies"
                  :key="change.kind + change.groupId + change.artifactId"
                  class="fx-mono"
                >
                  dependency {{ change.kind }} · {{ change.groupId }}:{{ change.artifactId }}
                  {{ change.leftVersion === null ? '' : change.leftVersion + ' → '
                  }}{{ change.rightVersion ?? '' }}
                </li>
                <li
                  v-for="change in regeneration.diff.files"
                  :key="change.kind + change.path"
                  class="fx-mono"
                >
                  file {{ change.kind }} · {{ change.path }}
                </li>
              </ul>
              <el-button
                v-if="regeneration.mode === 'preview' && regeneration.status !== 'blocked'"
                type="primary"
                plain
                :loading="confirmingRegeneration"
                @click="confirmRegeneration"
              >
                Confirm regenerate
              </el-button>
            </template>
          </section>

          <section v-if="selected.status === 'COMPLETED'" class="write-directory">
            <div class="verification-heading">
              <h4>Write to local directory</h4>
            </div>
            <p class="verification-note">
              Local runtime mode only. Preflight reports new, unchanged and conflicting files
              without writing anything; every conflict needs an explicit decision, and each
              overwrite is backed up under <span class="fx-mono">.forgex-backup/</span> first, so it
              is reversible.
            </p>
            <div class="write-mode" role="radiogroup" aria-label="Write channel">
              <button
                type="button"
                class="write-mode-button"
                :class="{ active: writeMode === 'local' }"
                @click="writeMode = 'local'"
              >
                Local API
              </button>
              <button
                type="button"
                class="write-mode-button"
                :class="{ active: writeMode === 'agent' }"
                @click="writeMode = 'agent'"
              >
                Local Agent
              </button>
            </div>
            <div v-if="writeMode === 'agent'" class="write-agent">
              <div class="write-row">
                <input
                  v-model="agentUrl"
                  class="write-input"
                  type="text"
                  placeholder="Agent URL, e.g. http://127.0.0.1:47654"
                  aria-label="Agent base URL"
                />
                <input
                  v-model="agentToken"
                  class="write-input"
                  type="password"
                  placeholder="Agent bearer token (printed on agent start)"
                  aria-label="Agent bearer token"
                />
                <el-button
                  plain
                  :loading="connectingAgent"
                  :disabled="!agentUrl.trim() || !agentToken.trim()"
                  @click="connectAgent"
                >
                  Connect
                </el-button>
              </div>
              <p v-if="agentError" class="regenerate-error" role="alert">{{ agentError }}</p>
              <p v-else-if="agentInfo" class="regenerate-note">
                Agent {{ agentInfo.version }} connected · approved workspaces:
                <span class="fx-mono">{{ agentInfo.workspaces.join(', ') || '(none)' }}</span>
              </p>
              <p class="regenerate-note">
                The artifact is downloaded by this browser and handed to the agent, which enforces
                its workspace boundary, the same preflight/decisions and backups server-side.
              </p>
            </div>
            <div class="write-row">
              <input
                v-model="writeDirectory"
                class="write-input"
                type="text"
                placeholder="Existing absolute directory, e.g. D:\projects\my-app"
                aria-label="Target directory for the generated project"
                @keydown.enter="preflightWrite"
              />
              <el-button
                plain
                :loading="previewingWrite"
                :disabled="!writeDirectory.trim()"
                @click="preflightWrite"
              >
                Preflight
              </el-button>
            </div>
            <p v-if="writeError" class="regenerate-error" role="alert">{{ writeError }}</p>
            <template v-if="writePreview">
              <p class="regenerate-note">
                {{ writeCounts.total }} files · {{ writeCounts.fresh }} new ·
                {{ writeCounts.unchanged }} unchanged ·
                <strong>{{ writeCounts.conflicts }} conflict(s)</strong>
              </p>
              <ul v-if="writeConflicts.length" class="write-conflicts">
                <li v-for="file in writeConflicts" :key="file.path" class="write-conflict">
                  <span class="fx-mono write-path">{{ file.path }}</span>
                  <select
                    v-model="writeDecisions[file.path]"
                    class="filter-select"
                    :aria-label="`Decision for ${file.path}`"
                  >
                    <option value="">Choose…</option>
                    <option value="overwrite">overwrite (backup first)</option>
                    <option value="skip">skip</option>
                  </select>
                </li>
              </ul>
              <el-button
                type="primary"
                plain
                :loading="writingProject"
                :disabled="!writeReady"
                @click="executeWrite"
              >
                Write project
              </el-button>
            </template>
            <p v-if="writeOutcome" class="regenerate-note ok-note" role="status">
              Written {{ writeOutcome.written.length }} · unchanged
              {{ writeOutcome.unchanged.length }} · skipped {{ writeOutcome.skipped.length }} ·
              backed up {{ writeOutcome.backedUp.length }} to {{ writeOutcome.directory }}
            </p>
            <div
              v-if="writeMode === 'agent' && (writeOutcome || writeDirectory.trim())"
              class="write-row"
            >
              <el-button v-if="writeOutcome" plain :loading="openingInIde" @click="openInIde">
                Open in IDE
              </el-button>
              <p v-if="openMessage" class="regenerate-note ok-note" role="status">
                {{ openMessage }}
              </p>
            </div>
          </section>

          <section v-if="selected.status === 'COMPLETED'" class="write-directory">
            <div class="verification-heading">
              <h4>Upgrade project</h4>
            </div>
            <p class="verification-note">
              Local runtime mode only. Compares the job's freshly resolved plan with the directory
              using the generation report checksums. Untouched files are updated automatically;
              locally modified files need an explicit replace / keep / merge-later decision; every
              overwrite is backed up under <span class="fx-mono">.forgex-backup/</span>, files
              removed from the plan are never deleted, and the previous artifact stays available as
              the backup.
            </p>
            <div class="write-row">
              <input
                v-model="upgradeDirectory"
                class="write-input"
                type="text"
                placeholder="Existing absolute directory, e.g. D:\projects\my-app"
                aria-label="Target directory for the upgrade"
                @keydown.enter="preflightUpgrade"
              />
              <el-button
                plain
                :loading="previewingUpgrade"
                :disabled="!upgradeDirectory.trim()"
                @click="preflightUpgrade"
              >
                Preview upgrade
              </el-button>
            </div>
            <p v-if="upgradeError" class="regenerate-error" role="alert">{{ upgradeError }}</p>
            <template v-if="upgradePreview">
              <p class="regenerate-note">
                {{ upgradePreview.diff.entries.length }} changed files ·
                {{ upgradePreview.diff.summary.newFiles }} new ·
                {{ upgradePreview.diff.summary.unchangedSinceGeneration }} safe to update ·
                <strong>{{ upgradePreview.diff.summary.userModified }} locally modified</strong> ·
                {{ upgradePreview.diff.summary.upToDate }} up to date ·
                {{ upgradePreview.diff.summary.removedFromPlan }} removed from plan
              </p>
              <div v-if="upgradePreview.migrations.length" class="regenerate-note">
                <p>
                  <strong>Template migration notes</strong> (advisory, never applied automatically):
                </p>
                <ul>
                  <li
                    v-for="migration in upgradePreview.migrations"
                    :key="migration.fromRange + '->' + migration.toRange"
                  >
                    <span class="fx-mono">{{ migration.fromRange }} → {{ migration.toRange }}</span
                    >:
                    {{ migration.notes }}
                    <span v-if="migration.renamedFiles.length">
                      · renamed:
                      {{
                        migration.renamedFiles.map((item) => item.from + ' → ' + item.to).join(', ')
                      }}
                    </span>
                    <span v-if="migration.removedFiles.length">
                      · removed: {{ migration.removedFiles.join(', ') }}
                    </span>
                    <span v-if="migration.newParameters.length">
                      · new parameters:
                      {{ migration.newParameters.map((item) => item.name).join(', ') }}
                    </span>
                  </li>
                </ul>
              </div>
              <ul v-if="upgradePreview.diff.entries.length" class="write-conflicts">
                <li
                  v-for="entry in upgradePreview.diff.entries"
                  :key="entry.path"
                  class="write-conflict"
                >
                  <span class="fx-mono write-path">{{ entry.path }}</span>
                  <span class="fx-mono">{{ upgradeStateLabel(entry.state) }}</span>
                  <select
                    v-if="entry.requiresDecision"
                    v-model="upgradeDecisions[entry.path]"
                    class="filter-select"
                    :aria-label="`Upgrade decision for ${entry.path}`"
                  >
                    <option value="">Choose…</option>
                    <option value="replace">replace (backup first)</option>
                    <option value="keep">keep local version</option>
                    <option value="merge-later">merge later</option>
                  </select>
                </li>
              </ul>
              <p v-else class="regenerate-note">No files changed by the new plan.</p>
              <el-button
                type="primary"
                plain
                :loading="executingUpgrade"
                :disabled="!upgradeReady"
                @click="executeUpgrade"
              >
                Confirm upgrade
              </el-button>
            </template>
            <p v-if="upgradeResult" class="regenerate-note ok-note" role="status">
              Upgraded{{ upgradeResult.job ? ` to job ${upgradeResult.job.id}` : '' }}: written
              {{ upgradeResult.write?.written.length ?? 0 }} · skipped
              {{ upgradeResult.write?.skipped.length ?? 0 }} · backed up
              {{ upgradeResult.write?.backedUp.length ?? 0 }} in {{ upgradeResult.directory }}
            </p>
          </section>

          <section v-if="selected.status === 'COMPLETED'" class="verification">
            <div class="verification-heading">
              <h4>Drift analysis</h4>
            </div>
            <p class="verification-note">
              Read-only comparison of the directory with this generation's report checksums. Build,
              VCS, cache and backup directories are ignored; nothing is written or executed.
            </p>
            <div class="write-row">
              <input
                v-model="driftDirectory"
                class="write-input"
                type="text"
                placeholder="Existing absolute directory, e.g. D:\projects\my-app"
                aria-label="Target directory for drift analysis"
                @keydown.enter="runDriftAnalysis"
              />
              <el-button
                plain
                :loading="analyzingDrift"
                :disabled="!driftDirectory.trim()"
                @click="runDriftAnalysis"
              >
                Analyze drift
              </el-button>
            </div>
            <p v-if="driftError" class="preview-error" role="alert">{{ driftError }}</p>
            <template v-if="driftReport">
              <p v-if="driftReport.inSync" class="regenerate-note ok-note" role="status">
                In sync — {{ driftReport.summary.unchanged }} files match the generation report.
              </p>
              <template v-else>
                <p class="regenerate-note">
                  {{ driftReport.summary.unchanged }} unchanged ·
                  <strong>{{ driftReport.summary.modified }} modified</strong> ·
                  {{ driftReport.summary.deleted }} deleted · {{ driftReport.summary.added }} added
                  in {{ driftReport.directory }}
                </p>
                <ul class="write-conflicts">
                  <li v-for="entry in driftReport.files" :key="entry.path" class="write-conflict">
                    <span class="fx-mono write-path">{{ entry.path }}</span>
                    <span class="fx-mono">{{ entry.state }}</span>
                  </li>
                </ul>
              </template>
            </template>
          </section>

          <section v-if="selected.status === 'COMPLETED'" class="verification">
            <div class="verification-heading">
              <h4>Build verification</h4>
              <StatusBadge
                v-if="buildVerification"
                :tone="verificationTone(buildVerification.status)"
                :label="buildVerification.status"
              />
            </div>
            <p class="verification-note">
              Runs the generated build in a disposable workspace with a scrubbed environment and a
              timeout. The artifact itself is never changed.
            </p>
            <el-button plain :loading="verifying" @click="runVerification">
              {{ buildVerification ? 'Run again' : 'Verify build' }}
            </el-button>
            <p v-if="verifyError" class="preview-error" role="alert">{{ verifyError }}</p>
            <template v-if="buildVerification">
              <dl class="verification-meta">
                <div>
                  <dt>Command</dt>
                  <dd class="fx-mono break">{{ buildVerification.commandProfile }}</dd>
                </div>
                <div v-if="buildVerification.exitCode !== null">
                  <dt>Exit code</dt>
                  <dd class="fx-mono">{{ buildVerification.exitCode }}</dd>
                </div>
                <div v-if="buildVerification.durationMs !== null">
                  <dt>Duration</dt>
                  <dd class="fx-mono">{{ (buildVerification.durationMs / 1000).toFixed(1) }} s</dd>
                </div>
              </dl>
              <details v-if="buildVerification.logExcerpt" class="verification-log">
                <summary class="fx-mono">Log excerpt</summary>
                <pre class="file-preview">{{ buildVerification.logExcerpt }}</pre>
              </details>
            </template>
          </section>
        </template>
      </aside>
    </div>

    <div v-else-if="!loading && !error" class="empty-state">
      <h3>No generation jobs yet</h3>
      <p>
        Create a project through the API (<code>POST /api/v1/generations</code>) or the upcoming
        wizard. Each completed job appears here with its plan hash and downloadable artifact.
      </p>
    </div>

    <div v-if="totalPages > 1" class="pagination">
      <el-button plain :disabled="page <= 1" @click="page -= 1">Previous</el-button>
      <span class="page-label fx-mono">Page {{ page }} / {{ totalPages }}</span>
      <el-button plain :disabled="page >= totalPages" @click="page += 1">Next</el-button>
    </div>
  </div>
</template>

<style scoped>
.history-page {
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

.job-layout {
  display: grid;
  grid-template-columns: minmax(0, 1.4fr) minmax(320px, 1fr);
  gap: 20px;
  align-items: start;
}

.job-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
  border: 1px solid var(--fx-line);
  border-radius: var(--fx-radius);
  background: var(--fx-surface);
  overflow: hidden;
}

.job-table th,
.job-table td {
  padding: 11px 12px;
  text-align: left;
  border-bottom: 1px solid var(--fx-line);
  vertical-align: middle;
}

.job-table thead th {
  font-family: var(--fx-mono);
  font-size: 10px;
  letter-spacing: 0.07em;
  text-transform: uppercase;
  color: var(--fx-faint);
  font-weight: 600;
  background: var(--fx-surface-muted);
}

.job-table tbody tr {
  cursor: pointer;
}

.job-table tbody tr:hover {
  background: var(--fx-surface-muted);
}

.job-table tbody tr.selected {
  background: var(--fx-ember-soft);
}

.job-table tbody tr:last-child td {
  border-bottom: 0;
}

.project-name {
  display: block;
  font-weight: 580;
}

.project-group {
  display: block;
  margin-top: 2px;
  font-size: 10px;
  color: var(--fx-muted);
}

.cell-version,
.cell-date,
.cell-actor {
  font-size: 11px;
  color: var(--fx-ink-soft);
  white-space: nowrap;
}

.cell-actions {
  text-align: right;
  width: 72px;
}

.download-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  font-weight: 600;
  color: var(--fx-ember);
}

.detail-panel {
  position: sticky;
  top: calc(var(--fx-topbar-height) + 16px);
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 18px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
  max-height: calc(100vh - var(--fx-topbar-height) - 48px);
  overflow: auto;
}

.detail-empty {
  display: flex;
  flex-direction: column;
  gap: 8px;
  color: var(--fx-muted);
  font-size: 13px;
}

.detail-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.detail-header h3 {
  font-size: 16px;
  margin-top: 2px;
}

.detail-header .fx-eyebrow {
  overflow-wrap: anywhere;
}

.detail-meta {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
  padding-top: 10px;
  border-top: 1px dashed var(--fx-line);
}

.detail-meta div {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  font-size: 11.5px;
}

.detail-meta dt {
  color: var(--fx-muted);
  flex-shrink: 0;
}

.detail-meta dd {
  margin: 0;
  text-align: right;
}

.break {
  overflow-wrap: anywhere;
}

.diagnostics {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-top: 10px;
  border-top: 1px dashed var(--fx-line);
}

.error-banner {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  border: 1px solid #f2cdc8;
}

.error-banner p {
  color: var(--fx-rust);
  font-size: 12px;
}

.diagnostics li {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
}

.remediation {
  color: var(--fx-muted);
}

.preview-error {
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  color: var(--fx-rust);
  font-size: 12px;
}

.preview-loading {
  color: var(--fx-muted);
  font-size: 12px;
}

.file-preview {
  margin: 6px 0;
  padding: 10px;
  border-radius: 8px;
  background: var(--fx-surface-muted);
  border: 1px solid var(--fx-line);
  font-size: 10.5px;
  line-height: 1.5;
  max-height: 260px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-word;
}

.build-command {
  margin-top: 8px;
  font-size: 11px;
  color: var(--fx-muted);
}

.verification {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-top: 12px;
  border-top: 1px dashed var(--fx-line);
}

.verification-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.verification-heading h4 {
  font-size: 13px;
}

.verification-note {
  font-size: 11.5px;
  color: var(--fx-muted);
  line-height: 1.5;
}

.regenerate {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.regenerate-error {
  font-size: 12px;
  color: var(--fx-rust);
}

.regenerate-note {
  font-size: 12px;
  color: var(--fx-muted);
}

.regenerate-diff {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin: 0;
  padding: 8px 10px;
  border: 1px solid var(--fx-line);
  border-radius: 8px;
  background: var(--fx-surface-muted);
  list-style: none;
  font-size: 11px;
  color: var(--fx-ink-soft);
}

.write-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.write-directory {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.write-mode {
  display: inline-flex;
  gap: 4px;
}

.write-mode-button {
  border: 1px solid var(--fx-line);
  border-radius: 999px;
  background: var(--fx-surface-muted);
  color: var(--fx-ink-soft);
  font: inherit;
  font-size: 11.5px;
  padding: 4px 12px;
  cursor: pointer;
}

.write-mode-button.active {
  border-color: var(--fx-ember);
  color: var(--fx-ink);
  background: var(--fx-surface);
}

.write-agent {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.write-input {
  flex: 1 1 280px;
  padding: 8px 12px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  color: inherit;
}

.write-input:focus-visible {
  outline: 2px solid var(--fx-ember);
  outline-offset: 1px;
}

.write-conflicts {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
  max-height: 220px;
  overflow-y: auto;
}

.write-conflict {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 6px 10px;
  border: 1px solid var(--fx-line);
  border-radius: 8px;
  background: var(--fx-surface-muted);
}

.write-path {
  font-size: 11px;
  overflow-wrap: anywhere;
}

.ok-note {
  color: var(--fx-moss);
}

.verification-meta {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 4px 0 0;
}

.verification-meta div {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  font-size: 11.5px;
}

.verification-meta dt {
  color: var(--fx-muted);
  flex-shrink: 0;
}

.verification-meta dd {
  margin: 0;
  text-align: right;
}

.verification-log summary {
  cursor: pointer;
  font-size: 11px;
  color: var(--fx-sky);
}

.empty-state {
  padding: 34px;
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
  max-width: 60ch;
  margin-left: auto;
  margin-right: auto;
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
  .job-layout {
    grid-template-columns: 1fr;
  }

  .detail-panel {
    position: static;
    max-height: none;
  }
}

@media (max-width: 640px) {
  .job-table .cell-actor,
  .job-table .cell-date,
  .job-table thead th:nth-child(4),
  .job-table thead th:nth-child(5) {
    display: none;
  }
}
</style>
