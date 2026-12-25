<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import StatusBadge from '@/components/StatusBadge.vue'
import GenerationPreviewPanel from '@/components/GenerationPreviewPanel.vue'
import AiProposalPanel from '@/components/AiProposalPanel.vue'
import type { AiSuggestionPick } from '@/api/assistant'
import { explainAiDesign } from '@/api/assistant'
import ResolverReport from './ResolverReport.vue'
import CapabilityPicker from './CapabilityPicker.vue'
import ProviderPicker from './ProviderPicker.vue'
import ConfigForm from './ConfigForm.vue'
import ScaffoldingEditor from './ScaffoldingEditor.vue'
import {
  WIZARD_STEPS,
  applySchemaDefaults,
  buildSpec,
  defaultToolVersion,
  derivePackageName,
  emptyDraft,
  INFRASTRUCTURE_DOMAINS,
  isBuildSystem,
  scaffoldingFromSpec,
  templateBuildSystem,
  toolchainLabel,
  validateStep,
  type BuildSystem,
  type CapabilityChoice,
  type CapabilityOption,
  type WizardDraft,
  type WizardStepId,
} from './wizard-spec'
import {
  getCompatibility,
  getProviderConfigurationSchema,
  getTemplateParametersSchema,
  listCapabilities,
  listProviders,
  listTemplates,
  type CompatibilityCatalog,
} from '@/api/catalog'
import type { JsonSchemaLike, ProviderSummary, TemplateSummary } from '@/api/catalog-types'
import {
  createGeneration,
  getGeneration,
  getGenerationPreview,
  resolveGeneration,
  downloadGeneration,
} from '@/api/generation'
import type { GenerationJob, GenerationPreview, ResolutionResult } from '@/api/generation-types'
import { getStack } from '@/api/stacks'
import {
  cloneProfile,
  createProfile,
  deleteProfile,
  getProfile,
  importProfile,
  listProfiles,
  profileExportUrl,
  shareProfile,
  updateProfile,
  type ProfileSummary,
} from '@/api/profiles'

/* ---------- catalog state ---------- */

const templates = ref<TemplateSummary[]>([])
const capabilities = ref<CapabilitySummaryOption[]>([])
const providersByCapability = reactive<Record<string, ProviderSummary[]>>({})
const loadingCapabilities = ref<string[]>([])
const compatibility = ref<CompatibilityCatalog | null>(null)
const providerSchemas = reactive<Record<string, JsonSchemaLike | null>>({})
const templateParameters = ref<JsonSchemaLike | null>(null)

type CapabilitySummaryOption = CapabilityOption & { standardFeatures: string[] }

interface ApiError {
  code?: string
  message?: string
}

const catalogError = ref<string | null>(null)
const catalogsLoading = ref(true)

/* ---------- wizard state ---------- */

const draft = reactive<WizardDraft>(emptyDraft())
const stepIndex = ref(0)
const currentStep = computed(() => WIZARD_STEPS[stepIndex.value])
const stepHints = computed(() => validateStep(currentStep.value.id, draft))
const visited = ref<WizardStepId[]>(['template'])

const templateProvides = computed(
  () => templates.value.find((t) => t.id === draft.templateId)?.providesCapabilities ?? [],
)

const selectedTemplate = computed(
  () => templates.value.find((template) => template.id === draft.templateId) ?? null,
)
const templateBuildSystems = computed<BuildSystem[]>(() =>
  (selectedTemplate.value?.buildSystems ?? []).filter(isBuildSystem),
)
const buildSystemPins = computed(() => compatibility.value?.platform?.buildSystemPins ?? null)
const currentPin = computed(() => {
  const lookup = buildSystemPins.value?.[draft.buildSystem]
  if (lookup) {
    return lookup
  }
  const platform = compatibility.value?.platform
  switch (draft.buildSystem) {
    case 'maven':
      return platform?.build?.maven ?? null
    case 'gradle':
      return platform?.build?.gradle ?? null
    case 'npm':
      return platform?.node ?? null
    case 'pip':
      return platform?.python ?? null
    case 'go':
      return platform?.go ?? null
    case 'dotnet':
      return platform?.dotnet ?? null
    default:
      return null
  }
})
const toolchainName = computed(() => toolchainLabel(draft.buildSystem))
const kotlinPin = computed(() => compatibility.value?.platform?.kotlin ?? null)
const showKotlinPin = computed(
  () =>
    (selectedTemplate.value?.projectKind ?? '').startsWith('kotlin') && Boolean(kotlinPin.value),
)

/** Template-derived build system: keep the current system when the template offers it. */
function syncBuildSystemToTemplate(template: TemplateSummary | null): void {
  if (!template) {
    return
  }
  const nextSystem = templateBuildSystem(template.buildSystems ?? [], draft.buildSystem)
  if (nextSystem !== draft.buildSystem || !draft.toolVersion.trim()) {
    draft.buildSystem = nextSystem
    draft.toolVersion = defaultToolVersion(nextSystem, buildSystemPins.value)
  }
}

function onBuildSystemChange(value: string): void {
  if (!isBuildSystem(value)) {
    return
  }
  draft.buildSystem = value
  draft.toolVersion = defaultToolVersion(value, buildSystemPins.value)
}

const resolveResult = ref<ResolutionResult | null>(null)
const resolving = ref(false)
const resolveError = ref<string | null>(null)
const acknowledged = ref<string[]>([])

const job = ref<GenerationJob | null>(null)
const jobPreview = ref<GenerationPreview | null>(null)
const generating = ref(false)
const generateError = ref<string | null>(null)

const profiles = ref<ProfileSummary[]>([])
const profileName = ref('')
const currentProfileId = ref<string | null>(null)
const profileMessage = ref<string | null>(null)
const profileError = ref<string | null>(null)
const goldenPathMessage = ref<string | null>(null)

/* ---------- load catalogs ---------- */

function toOption(summary: {
  id: string
  name: string
  description: string
  domain: string
  status: string
  satisfaction: string
  selection: { singlePrimary: boolean; allowSupporting: boolean }
  baselineFeatures: string[]
  standardFeatures: string[]
}): CapabilitySummaryOption {
  return {
    id: summary.id,
    name: summary.name,
    description: summary.description,
    domain: summary.domain,
    satisfaction: summary.satisfaction as CapabilityOption['satisfaction'],
    singlePrimary: summary.selection.singlePrimary,
    allowSupporting: summary.selection.allowSupporting,
    baselineFeatures: summary.baselineFeatures,
    standardFeatures: summary.standardFeatures,
  }
}

async function loadCatalogs(): Promise<void> {
  catalogsLoading.value = true
  catalogError.value = null
  try {
    const [templatePage, capabilityPage, compat] = await Promise.all([
      listTemplates({ size: 50 }),
      listCapabilities({ size: 200, status: 'active' }),
      getCompatibility(),
    ])
    templates.value = templatePage.items
    capabilities.value = capabilityPage.items.map(toOption)
    compatibility.value = compat
  } catch (cause) {
    const apiError = cause as ApiError
    catalogError.value = apiError.message ?? 'The catalog is unavailable right now.'
  } finally {
    catalogsLoading.value = false
  }
}

const infrastructureOptions = computed(() =>
  capabilities.value.filter((capability) => INFRASTRUCTURE_DOMAINS.has(capability.domain)),
)
const featureOptions = computed(() =>
  capabilities.value.filter((capability) => !INFRASTRUCTURE_DOMAINS.has(capability.domain)),
)

const selectedChoices = computed(() => draft.capabilities)

/**
 * Applies an AI suggestion (V3.1, ADR-045): pre-fills the draft with the proposed family and
 * capability picks. Everything stays user-editable — the plan is only ever produced by the
 * resolver from the confirmed selections.
 */
function applyAiSuggestion(payload: {
  templateId: string
  templateVersion: string
  picks: AiSuggestionPick[]
  notes: string
}): void {
  draft.templateId = payload.templateId
  draft.templateVersion = payload.templateVersion
  syncBuildSystemToTemplate(templates.value.find((t) => t.id === payload.templateId) ?? null)
  if (!draft.groupId) {
    draft.groupId = 'com.acme'
  }
  if (!draft.artifactId) {
    draft.artifactId = payload.templateId.split('.').pop() ?? 'project'
  }
  draft.projectName = payload.templateId.split('.').pop() ?? 'project'
  draft.packageName = derivePackageName(draft.groupId, draft.artifactId)
  draft.capabilities = payload.picks
    .filter((pick) => pick.capabilityId)
    .map((pick) => ({
      capability: pick.capabilityId,
      selection: 'primary' as const,
      providerId: pick.providerId ?? null,
      providerVersionRange: pick.versionRange ?? null,
      configuration: {},
    }))
  if (payload.notes) {
    draft.description = payload.notes
  }
  stepIndex.value = 0
}

/** Explains the just-resolved plan (V3.1): display-only prose from the configured AI endpoint. */
const explaining = ref(false)
const explanation = ref<string | null>(null)
const explanationMeta = ref<{ model: string; promptVersion: string } | null>(null)
const explanationError = ref<string | null>(null)

async function explainPlan(): Promise<void> {
  const spec = buildSpec(draft)
  if (!spec) {
    return
  }
  explaining.value = true
  explanationError.value = null
  explanation.value = null
  try {
    const result = await explainAiDesign(spec)
    explanation.value = result.explanation
    explanationMeta.value = {
      model: result.metadata.model,
      promptVersion: result.metadata.promptVersion,
    }
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    explanationError.value = [apiError.code, apiError.message].filter(Boolean).join(': ')
  } finally {
    explaining.value = false
  }
}
const selectedCapabilityNames = computed(() =>
  Object.fromEntries(capabilities.value.map((capability) => [capability.id, capability.name])),
)

const providerChoices = computed(() =>
  draft.capabilities.filter(
    (choice) => !templateProvides.value.includes(choice.capability) || choice.providerId,
  ),
)

const configEntries = computed(() =>
  providerChoices.value
    .filter((choice) => choice.providerId)
    .map((choice) => ({
      capability: choice.capability,
      providerId: choice.providerId as string,
      schema: providerSchemas[choice.providerId as string] ?? null,
      configuration: choice.configuration,
    })),
)

/* ---------- capability/provider interactions ---------- */

function toggleCapability(capabilityId: string): void {
  const index = draft.capabilities.findIndex((choice) => choice.capability === capabilityId)
  if (index >= 0) {
    draft.capabilities.splice(index, 1)
    return
  }
  draft.capabilities.push({
    capability: capabilityId,
    selection: 'primary',
    providerId: null,
    providerVersionRange: null,
    configuration: {},
  })
  void ensureProviders(capabilityId)
}

async function ensureProviders(capabilityId: string): Promise<void> {
  if (providersByCapability[capabilityId]) {
    return
  }
  loadingCapabilities.value = [...loadingCapabilities.value, capabilityId]
  try {
    const page = await listProviders({ capability: capabilityId, size: 50 })
    providersByCapability[capabilityId] = page.items
  } catch {
    providersByCapability[capabilityId] = []
  } finally {
    loadingCapabilities.value = loadingCapabilities.value.filter((id) => id !== capabilityId)
  }
}

async function ensureProviderSchema(providerId: string): Promise<void> {
  if (providerSchemas[providerId] !== undefined) {
    return
  }
  try {
    const schema = await getProviderConfigurationSchema(providerId)
    providerSchemas[providerId] = schema.schema
  } catch {
    providerSchemas[providerId] = null
  }
}

async function ensureTemplateParameters(): Promise<void> {
  if (!draft.templateId || templateParameters.value) {
    return
  }
  try {
    const schema = await getTemplateParametersSchema(draft.templateId)
    templateParameters.value = schema.schema
  } catch {
    templateParameters.value = null
  }
  draft.parameters = applySchemaDefaults(templateParameters.value, draft.parameters)
}

function setProvider(capability: string, providerId: string | null, version: string | null): void {
  const choice = draft.capabilities.find((item) => item.capability === capability)
  if (!choice) {
    return
  }
  choice.providerId = providerId
  choice.providerVersionRange = version
  choice.configuration = {}
  if (providerId) {
    void ensureProviderSchema(providerId).then(() => {
      const target = draft.capabilities.find((item) => item.capability === capability)
      if (target && target.providerId === providerId) {
        target.configuration = applySchemaDefaults(
          providerSchemas[providerId],
          target.configuration,
        )
      }
    })
  }
}

function setSelection(capability: string, selection: 'primary' | 'supporting'): void {
  const choice = draft.capabilities.find((item) => item.capability === capability)
  if (choice) {
    choice.selection = selection
  }
}

function updateProviderConfig(
  capability: string,
  key: string,
  value: string | number | boolean,
): void {
  const choice = draft.capabilities.find((item) => item.capability === capability)
  if (choice) {
    choice.configuration[key] = value
  }
}

function updateTemplateParameter(key: string, value: string | number | boolean): void {
  draft.parameters[key] = value
}

/* ---------- step navigation ---------- */

function markVisited(id: WizardStepId): void {
  if (!visited.value.includes(id)) {
    visited.value.push(id)
  }
}

async function goTo(index: number): Promise<void> {
  const target = WIZARD_STEPS[index]
  if (!target) {
    return
  }
  const currentIndex = stepIndex.value
  const forward = index > currentIndex
  if (forward && validateStep(currentStep.value.id, draft).length > 0) {
    return
  }
  if (forward && (target.id === 'providers' || target.id === 'configuration')) {
    for (const choice of draft.capabilities) {
      await ensureProviders(choice.capability)
    }
  }
  if (forward && target.id === 'configuration') {
    await ensureTemplateParameters()
  }
  if (forward && target.id === 'review') {
    await resolveDraft()
  }
  stepIndex.value = index
  markVisited(target.id)
}

async function next(): Promise<void> {
  await goTo(stepIndex.value + 1)
}

async function back(): Promise<void> {
  await goTo(stepIndex.value - 1)
}

/* ---------- resolve ---------- */

async function resolveDraft(): Promise<void> {
  const spec = buildSpec(draft)
  if (!spec) {
    return
  }
  resolving.value = true
  resolveError.value = null
  try {
    resolveResult.value = await resolveGeneration({
      spec,
      acknowledgedWarnings: acknowledged.value,
    })
  } catch (cause) {
    const apiError = cause as ApiError
    resolveError.value = apiError.message ?? 'Resolution failed.'
  } finally {
    resolving.value = false
  }
}

function toggleAck(code: string): void {
  if (acknowledged.value.includes(code)) {
    acknowledged.value = acknowledged.value.filter((item) => item !== code)
  } else {
    acknowledged.value = [...acknowledged.value, code]
  }
}

const blocked = computed(
  () => resolveResult.value?.status === 'blocked' || Boolean(resolveError.value),
)

/* ---------- generate ---------- */

async function generate(): Promise<void> {
  const spec = buildSpec(draft)
  if (!spec || blocked.value || generating.value) {
    return
  }
  generating.value = true
  generateError.value = null
  job.value = null
  jobPreview.value = null
  try {
    const created = await createGeneration({
      spec,
      acknowledgedWarnings: acknowledged.value,
      clientRequestId: crypto.randomUUID(),
    })
    job.value = await waitForTerminal(created)
    if (job.value.status === 'COMPLETED' && job.value.previewAvailable) {
      jobPreview.value = await getGenerationPreview(job.value.id)
    }
  } catch (cause) {
    const apiError = cause as ApiError
    generateError.value = apiError.message ?? 'Generation failed.'
  } finally {
    generating.value = false
  }
}

const TERMINAL_STATUSES = ['COMPLETED', 'BLOCKED', 'FAILED', 'CANCELLED']

async function waitForTerminal(created: GenerationJob): Promise<GenerationJob> {
  let current = created
  for (let attempt = 0; attempt < 60 && !TERMINAL_STATUSES.includes(current.status); attempt++) {
    await new Promise((resolve) => setTimeout(resolve, 500))
    current = await getGeneration(current.id)
  }
  return current
}

/* ---------- profiles (drafts) ---------- */

async function loadProfileList(): Promise<void> {
  try {
    const page = await listProfiles()
    profiles.value = page.items
  } catch {
    profiles.value = []
  }
}

async function saveDraft(): Promise<void> {
  const spec = buildSpec(draft)
  if (!spec) {
    profileError.value = 'Complete the template and metadata steps before saving a draft.'
    return
  }
  const name = profileName.value.trim()
  if (!name) {
    profileError.value = 'Give the draft a name first.'
    return
  }
  profileError.value = null
  profileMessage.value = null
  try {
    if (currentProfileId.value) {
      const updated = await updateProfile(currentProfileId.value, { name, spec })
      profileMessage.value = `Draft "${updated.name}" updated.`
    } else {
      const created = await createProfile({ name, spec })
      currentProfileId.value = created.id
      profileMessage.value = `Draft "${created.name}" saved.`
    }
    await loadProfileList()
  } catch (cause) {
    const apiError = cause as ApiError
    profileError.value = apiError.message ?? 'Saving the draft failed.'
  }
}

const profileImportInput = ref<HTMLInputElement | null>(null)

function pickProfileImport(): void {
  profileImportInput.value?.click()
}

async function onProfileImportFile(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0] ?? null
  input.value = ''
  if (!file) {
    return
  }
  profileError.value = null
  profileMessage.value = null
  try {
    const created = await importProfile(file)
    profileMessage.value = `Draft "${created.name}" imported.`
    await loadProfileList()
  } catch (cause) {
    const apiError = cause as ApiError
    profileError.value = apiError.message ?? 'Importing the draft failed.'
  }
}

function exportProfile(id: string): void {
  const link = document.createElement('a')
  link.href = profileExportUrl(id)
  link.rel = 'noopener'
  document.body.appendChild(link)
  link.click()
  link.remove()
}

function applyProfile(summary: ProfileSummary, spec: Record<string, unknown>): void {
  const nextDraft = emptyDraft()
  const template = spec['template'] as Record<string, unknown> | undefined
  const project = spec['project'] as Record<string, unknown> | undefined
  const build = spec['build'] as Record<string, unknown> | undefined
  const specCapabilities = (spec['capabilities'] as Array<Record<string, unknown>>) ?? []
  const parameters = (spec['parameters'] as Record<string, string | number | boolean>) ?? {}
  nextDraft.templateId = (template?.['id'] as string) ?? null
  nextDraft.templateVersion = (template?.['versionRange'] as string) ?? null
  nextDraft.groupId = (project?.['groupId'] as string) ?? ''
  nextDraft.artifactId = (project?.['artifactId'] as string) ?? ''
  nextDraft.projectName = (project?.['name'] as string) ?? ''
  nextDraft.description = (project?.['description'] as string) ?? ''
  nextDraft.packageName = (project?.['packageName'] as string) ?? ''
  nextDraft.projectVersion = (project?.['version'] as string) ?? '0.1.0-SNAPSHOT'
  nextDraft.javaVersion = '21'
  const savedSystem = build?.['system']
  const buildSystem: BuildSystem = isBuildSystem(savedSystem) ? savedSystem : 'maven'
  nextDraft.buildSystem = buildSystem
  const savedToolVersion = ((build?.['toolVersion'] as string) ?? '').trim()
  nextDraft.toolVersion = savedToolVersion || defaultToolVersion(buildSystem, buildSystemPins.value)
  nextDraft.parameters = { ...parameters }
  nextDraft.scaffolding = scaffoldingFromSpec(spec)
  nextDraft.capabilities = specCapabilities.map((entry) => {
    const provider = entry['provider'] as Record<string, unknown> | undefined
    const configuration =
      (entry['configuration'] as Record<string, string | number | boolean>) ?? {}
    return {
      capability: entry['capability'] as string,
      selection: (entry['selection'] as 'primary' | 'supporting') ?? 'primary',
      providerId: (provider?.['id'] as string) ?? null,
      providerVersionRange: (provider?.['versionRange'] as string) ?? null,
      configuration: { ...configuration },
    } satisfies CapabilityChoice
  })
  Object.assign(draft, nextDraft)
  currentProfileId.value = summary.id
  profileName.value = summary.name
  resolveResult.value = null
  job.value = null
  jobPreview.value = null
  acknowledged.value = []
  visited.value = [
    'template',
    'metadata',
    'runtime',
    'infrastructure',
    'capabilities',
    'providers',
    'configuration',
    'review',
  ]
  stepIndex.value = 0
  for (const choice of draft.capabilities) {
    void ensureProviders(choice.capability)
    if (choice.providerId) {
      void ensureProviderSchema(choice.providerId)
    }
  }
}

async function loadProfile(id: string): Promise<void> {
  try {
    const profile = await getProfile(id)
    applyProfile(
      {
        id: profile.id,
        name: profile.name,
        templateId: null,
        artifactId: null,
        createdAt: profile.createdAt,
        updatedAt: profile.updatedAt,
      },
      profile.spec,
    )
    profileMessage.value = `Draft "${profile.name}" loaded.`
    profileError.value = null
  } catch (cause) {
    const apiError = cause as ApiError
    profileError.value = apiError.message ?? 'Loading the draft failed.'
  }
}

async function removeProfile(id: string): Promise<void> {
  try {
    await deleteProfile(id)
    if (currentProfileId.value === id) {
      currentProfileId.value = null
    }
    await loadProfileList()
  } catch (cause) {
    const apiError = cause as ApiError
    profileError.value = apiError.message ?? 'Deleting the draft failed.'
  }
}

async function toggleShared(profile: ProfileSummary): Promise<void> {
  profileError.value = null
  profileMessage.value = null
  try {
    const updated = await shareProfile(profile.id, !profile.shared)
    profileMessage.value = updated.shared
      ? `Draft "${updated.name}" is now shared with the team.`
      : `Draft "${updated.name}" is private again.`
    await loadProfileList()
  } catch (cause) {
    const apiError = cause as ApiError
    profileError.value = apiError.message ?? 'Updating sharing failed.'
  }
}

async function cloneDraft(id: string): Promise<void> {
  profileError.value = null
  profileMessage.value = null
  try {
    const cloned = await cloneProfile(id)
    profileMessage.value = `Draft "${cloned.name}" created from the shared profile.`
    await loadProfileList()
  } catch (cause) {
    const apiError = cause as ApiError
    profileError.value = apiError.message ?? 'Cloning the draft failed.'
  }
}

function startNewDraft(): void {
  Object.assign(draft, emptyDraft())
  currentProfileId.value = null
  profileName.value = ''
  stepIndex.value = 0
  visited.value = ['template']
  resolveResult.value = null
  job.value = null
  jobPreview.value = null
  acknowledged.value = []
  templateParameters.value = null
  profileMessage.value = null
  profileError.value = null
}

/* ---------- metadata helpers ---------- */

function chooseTemplate(template: TemplateSummary): void {
  draft.templateId = template.id
  draft.templateVersion = template.version
  if (!draft.artifactId) {
    const derived = template.id.split('.').pop() ?? ''
    draft.artifactId = `${derived.replace(/^spring-boot-/, '')}-service`
  }
  if (!draft.projectName) {
    draft.projectName = template.name
  }
  if (!draft.packageName) {
    draft.packageName = derivePackageName(draft.groupId, draft.artifactId)
  }
  syncBuildSystemToTemplate(template)
}

function onArtifactInput(): void {
  if (
    !draft.packageName ||
    draft.packageName === derivePackageName(draft.groupId, draft.artifactId)
  ) {
    draft.packageName = derivePackageName(draft.groupId, draft.artifactId)
  }
}

const javaPin = computed(() => compatibility.value?.platform?.java ?? null)

const artifactDownloadUrl = computed(() =>
  job.value?.artifact ? downloadGeneration(job.value.id) : null,
)

const phaseLabel = computed(() => currentStep.value.phase)

/* ---------- lifecycle ---------- */

/** Applies an approved technology stack passed as ?stack=<id> (V2.1 golden paths). */
async function applyStackFromQuery(): Promise<void> {
  const stackId = new URLSearchParams(window.location.search).get('stack')
  if (!stackId) {
    return
  }
  try {
    const stack = await getStack(stackId)
    draft.templateId = stack.template.id
    draft.templateVersion = stack.template.versionRange
    const stackSystem: BuildSystem = isBuildSystem(stack.build.system)
      ? stack.build.system
      : 'maven'
    draft.buildSystem = stackSystem
    draft.toolVersion = defaultToolVersion(stackSystem, buildSystemPins.value)
    draft.capabilities = stack.capabilities.map((entry) => ({
      capability: entry.capability,
      selection: entry.selection,
      providerId: entry.provider.id,
      providerVersionRange: entry.provider.versionRange,
      configuration: { ...(entry.configuration as Record<string, string | number | boolean>) },
    }))
    draft.parameters = { ...(stack.parameters as Record<string, string | number | boolean>) }
    resolveResult.value = null
    job.value = null
    jobPreview.value = null
    acknowledged.value = []
    for (const choice of draft.capabilities) {
      void ensureProviders(choice.capability)
      if (choice.providerId) {
        void ensureProviderSchema(choice.providerId)
      }
    }
    goldenPathMessage.value = `Golden path "${stack.name}" applied.`
  } catch (cause) {
    const apiError = cause as ApiError
    profileError.value = apiError.message ?? 'The golden path could not be applied.'
  }
}

onMounted(() => {
  void loadCatalogs()
  void loadProfileList()
  void applyStackFromQuery()
})

watch(
  () => [draft.groupId, draft.artifactId],
  () => {
    if (draft.packageName === derivePackageName(draft.groupId, draft.artifactId)) {
      draft.packageName = derivePackageName(draft.groupId, draft.artifactId)
    }
  },
)
</script>

<template>
  <div class="wizard-page" :aria-busy="catalogsLoading">
    <div v-if="catalogError" class="notice" role="alert">
      <div>
        <p class="notice-title">The catalog is unavailable</p>
        <p class="notice-copy">{{ catalogError }}</p>
      </div>
      <el-button plain @click="loadCatalogs">Retry</el-button>
    </div>

    <template v-else>
      <AiProposalPanel @adopt="applyAiSuggestion" />
      <section class="drafts">
        <div class="draft-row">
          <p class="fx-eyebrow">Drafts</p>
          <div class="draft-actions">
            <input
              v-model="profileName"
              class="draft-name"
              placeholder="Draft name"
              aria-label="Draft name"
              maxlength="200"
            />
            <el-button
              plain
              size="small"
              :disabled="stepIndex < 1 && !draft.templateId"
              @click="saveDraft"
            >
              {{ currentProfileId ? 'Update draft' : 'Save draft' }}
            </el-button>
            <el-button plain size="small" @click="startNewDraft">New</el-button>
            <el-button plain size="small" @click="pickProfileImport">Import…</el-button>
            <input
              ref="profileImportInput"
              type="file"
              accept=".json,application/json"
              class="fx-visually-hidden"
              aria-label="Import a draft export file"
              @change="onProfileImportFile"
            />
          </div>
        </div>
        <p class="draft-hint">
          Drafts export as a portable <span class="fx-mono">forgex.profile</span> JSON document
          (version 1) that can be imported on any ForgeX instance.
        </p>
        <p v-if="profileMessage" class="draft-note ok" role="status">{{ profileMessage }}</p>
        <p v-if="goldenPathMessage" class="draft-note ok" role="status">{{ goldenPathMessage }}</p>
        <p v-if="profileError" class="draft-note error" role="alert">{{ profileError }}</p>
        <ul v-if="profiles.length" class="draft-list">
          <li v-for="profile in profiles" :key="profile.id" class="draft-item">
            <button class="draft-load" type="button" @click="loadProfile(profile.id)">
              <span class="draft-item-name">{{ profile.name }}</span>
              <span v-if="profile.shared" class="fx-mono draft-item-meta shared-tag">shared</span>
              <span class="fx-mono draft-item-meta">
                {{ profile.artifactId ?? '—' }} · {{ profile.templateId?.split('.').pop() ?? '—' }}
              </span>
            </button>
            <span class="draft-item-actions">
              <button
                class="draft-export"
                type="button"
                :aria-label="`${profile.shared ? 'Unshare' : 'Share'} draft ${profile.name}`"
                @click="toggleShared(profile)"
              >
                {{ profile.shared ? 'Unshare' : 'Share' }}
              </button>
              <button
                class="draft-export"
                type="button"
                :aria-label="`Clone draft ${profile.name}`"
                @click="cloneDraft(profile.id)"
              >
                Clone
              </button>
              <button
                class="draft-export"
                type="button"
                :aria-label="`Export draft ${profile.name}`"
                @click="exportProfile(profile.id)"
              >
                Export
              </button>
              <button
                class="draft-delete"
                type="button"
                :aria-label="`Delete draft ${profile.name}`"
                @click="removeProfile(profile.id)"
              >
                ✕
              </button>
            </span>
          </li>
        </ul>
      </section>

      <nav class="steps" aria-label="Wizard steps">
        <ol class="step-list">
          <li v-for="(step, index) in WIZARD_STEPS" :key="step.id" class="step">
            <button
              type="button"
              class="step-button"
              :class="{
                active: index === stepIndex,
                done: index < stepIndex,
                reachable: visited.includes(step.id) || index <= stepIndex + 1,
              }"
              :disabled="!(visited.includes(step.id) || index <= stepIndex + 1)"
              :aria-current="index === stepIndex ? 'step' : undefined"
              @click="goTo(index)"
            >
              <span class="step-index fx-mono">{{ index + 1 }}</span>
              <span class="step-label">{{ step.label }}</span>
            </button>
          </li>
        </ol>
        <p class="phase-label fx-mono">{{ phaseLabel }}</p>
      </nav>

      <section class="panel">
        <!-- Step 1: template -->
        <div v-if="currentStep.id === 'template'" class="step-body">
          <h2 class="step-title">Project type</h2>
          <p class="step-note">
            Templates define the project shape and the slots providers fill in.
          </p>
          <div v-if="catalogsLoading" class="loading">Loading templates…</div>
          <div v-else class="template-grid">
            <button
              v-for="template in templates"
              :key="template.id"
              type="button"
              class="template-card"
              :class="{ selected: draft.templateId === template.id }"
              @click="chooseTemplate(template)"
            >
              <span class="template-name">{{ template.name }}</span>
              <span class="fx-mono template-id">{{ template.id }}@{{ template.version }}</span>
              <span class="template-description">{{ template.description }}</span>
              <span class="template-meta">
                <StatusBadge :label="template.projectKind" tone="info" />
                <StatusBadge
                  :label="template.trustLevel"
                  :tone="template.trustLevel === 'OFFICIAL' ? 'success' : 'warning'"
                />
              </span>
            </button>
          </div>
          <p v-if="!catalogsLoading && !templates.length" class="loading">
            No enabled templates yet.
          </p>
        </div>

        <!-- Step 2: metadata -->
        <div v-else-if="currentStep.id === 'metadata'" class="step-body">
          <h2 class="step-title">Project metadata</h2>
          <div class="form-grid">
            <label class="field">
              <span>Group id</span>
              <input v-model="draft.groupId" type="text" placeholder="com.example" />
            </label>
            <label class="field">
              <span>Artifact id</span>
              <input
                v-model="draft.artifactId"
                type="text"
                placeholder="demo-service"
                @input="onArtifactInput"
              />
            </label>
            <label class="field">
              <span>Project name</span>
              <input v-model="draft.projectName" type="text" placeholder="Demo Service" />
            </label>
            <label class="field">
              <span>Version</span>
              <input v-model="draft.projectVersion" type="text" placeholder="0.1.0-SNAPSHOT" />
            </label>
            <label class="field wide">
              <span>Base package</span>
              <input v-model="draft.packageName" type="text" placeholder="com.example.demo" />
            </label>
            <label class="field wide">
              <span>Description (optional)</span>
              <input v-model="draft.description" type="text" placeholder="What this service does" />
            </label>
          </div>
        </div>

        <!-- Step 3: runtime -->
        <div v-else-if="currentStep.id === 'runtime'" class="step-body">
          <h2 class="step-title">Runtime &amp; build</h2>
          <p class="step-note">
            The build system comes from the selected template and tool versions come from the
            compatibility catalog; the resolver remains authoritative.
          </p>
          <div class="pin-grid">
            <div class="pin">
              <p class="fx-eyebrow">Java</p>
              <p class="pin-value fx-mono">{{ javaPin?.required ?? '21' }}</p>
              <p class="pin-meta">tested {{ javaPin?.tested?.join(', ') ?? '—' }}</p>
            </div>
            <div class="pin">
              <p class="fx-eyebrow">Build system</p>
              <select
                v-if="templateBuildSystems.length > 1"
                class="pin-input fx-mono"
                aria-label="Build system"
                :value="draft.buildSystem"
                @change="onBuildSystemChange(($event.target as HTMLSelectElement).value)"
              >
                <option v-for="system in templateBuildSystems" :key="system" :value="system">
                  {{ system }}
                </option>
              </select>
              <p v-else class="pin-value fx-mono">{{ draft.buildSystem }}</p>
              <p class="pin-meta">supported {{ currentPin?.supported?.join(', ') ?? '—' }}</p>
            </div>
            <div class="pin">
              <p class="fx-eyebrow">{{ toolchainName }} tool version</p>
              <input
                v-model="draft.toolVersion"
                class="pin-input fx-mono"
                type="text"
                :aria-label="`${toolchainName} tool version`"
              />
              <p class="pin-meta">tested {{ currentPin?.tested?.join(', ') ?? '—' }}</p>
            </div>
            <div v-if="showKotlinPin" class="pin">
              <p class="fx-eyebrow">Kotlin</p>
              <p class="pin-value fx-mono">{{ kotlinPin?.supported?.join(', ') ?? '—' }}</p>
              <p class="pin-meta">tested {{ kotlinPin?.tested?.join(', ') ?? '—' }}</p>
            </div>
          </div>
        </div>

        <!-- Step 4: infrastructure -->
        <div v-else-if="currentStep.id === 'infrastructure'" class="step-body">
          <h2 class="step-title">Infrastructure</h2>
          <CapabilityPicker
            group-title="Infrastructure"
            group-note="Database, cache and deployment capabilities. Selecting infrastructure never implies other capabilities."
            :options="infrastructureOptions"
            :selected="selectedChoices.map((choice) => choice.capability)"
            :template-provides="templateProvides"
            :loading="catalogsLoading"
            @toggle="toggleCapability"
          />
        </div>

        <!-- Step 5: capabilities -->
        <div v-else-if="currentStep.id === 'capabilities'" class="step-body">
          <h2 class="step-title">Capabilities</h2>
          <CapabilityPicker
            group-title="Capabilities"
            group-note="Authentication, authorization, data access and platform capabilities. Selecting authentication does not select data scope — they are separate choices."
            :options="featureOptions"
            :selected="selectedChoices.map((choice) => choice.capability)"
            :template-provides="templateProvides"
            :loading="catalogsLoading"
            @toggle="toggleCapability"
          />
        </div>

        <!-- Step 6: providers -->
        <div v-else-if="currentStep.id === 'providers'" class="step-body">
          <h2 class="step-title">Provider implementations</h2>
          <ProviderPicker
            :choices="providerChoices"
            :capability-names="selectedCapabilityNames"
            :providers-by-capability="providersByCapability"
            :loading-capabilities="loadingCapabilities"
            @set-provider="setProvider"
            @set-selection="setSelection"
          />
        </div>

        <!-- Step 7: configuration -->
        <div v-else-if="currentStep.id === 'configuration'" class="step-body">
          <h2 class="step-title">Configuration</h2>
          <ConfigForm :entries="configEntries" @update-config="updateProviderConfig" />
          <section
            v-if="templateParameters && Object.keys(templateParameters.properties ?? {}).length"
            class="template-params"
          >
            <h3 class="params-title">Template parameters</h3>
            <div class="field-grid">
              <label
                v-for="(property, key) in templateParameters.properties"
                :key="key"
                class="field"
              >
                <span class="fx-mono param-key">{{ key }}</span>
                <input
                  :type="
                    property.type === 'integer' || property.type === 'number' ? 'number' : 'text'
                  "
                  :value="String(draft.parameters[key] ?? '')"
                  @input="
                    updateTemplateParameter(
                      String(key),
                      property.type === 'integer' || property.type === 'number'
                        ? ($event.target as HTMLInputElement).value === ''
                          ? ''
                          : Number(($event.target as HTMLInputElement).value)
                        : ($event.target as HTMLInputElement).value,
                    )
                  "
                />
                <span v-if="property.description" class="field-description">{{
                  property.description
                }}</span>
              </label>
            </div>
          </section>
          <ScaffoldingEditor v-model="draft.scaffolding" />
        </div>

        <!-- Step 8: review -->
        <div v-else-if="currentStep.id === 'review'" class="step-body">
          <h2 class="step-title">Resolver review</h2>
          <div v-if="resolving" class="loading" role="status">Resolving the selection…</div>
          <div v-else-if="resolveError" class="error-banner" role="alert">
            <StatusBadge tone="danger" label="RESOLVE_FAILED" />
            <p>{{ resolveError }}</p>
            <el-button plain @click="resolveDraft">Retry</el-button>
          </div>
          <template v-else-if="resolveResult">
            <div class="resolve-head">
              <StatusBadge
                :tone="
                  resolveResult.status === 'valid'
                    ? 'success'
                    : resolveResult.status === 'warning'
                      ? 'warning'
                      : 'danger'
                "
                :label="resolveResult.status.toUpperCase()"
              />
              <span v-if="resolveResult.template" class="fx-mono resolve-template">
                {{ resolveResult.template.id }}@{{ resolveResult.template.version }}
              </span>
              <el-button plain size="small" class="recheck" @click="resolveDraft"
                >Re-check</el-button
              >
              <el-button plain size="small" :loading="explaining" @click="explainPlan"
                >Explain plan</el-button
              >
            </div>
            <div v-if="explanationError" class="ai-explain-error" role="alert">
              {{ explanationError }}
            </div>
            <p v-if="explanation" class="ai-explanation" role="status">
              {{ explanation }}
              <span class="fx-mono ai-explain-meta">
                — {{ explanationMeta?.model }} · prompt v{{ explanationMeta?.promptVersion }} ·
                non-deterministic advice, display-only
              </span>
            </p>
            <ResolverReport
              :diagnostics="resolveResult.diagnostics"
              :acknowledged="acknowledged"
              @toggle-ack="toggleAck"
            />
            <div v-if="resolveResult.dependencies.length" class="table-block">
              <h3 class="block-title">Dependencies ({{ resolveResult.dependencies.length }})</h3>
              <ul class="dependency-list">
                <li
                  v-for="dependency in resolveResult.dependencies"
                  :key="dependency.groupId + dependency.artifactId"
                  class="fx-mono"
                >
                  {{ dependency.groupId }}:{{ dependency.artifactId }}:{{ dependency.version }}
                </li>
              </ul>
            </div>
            <div v-if="resolveResult.capabilities.length" class="table-block">
              <h3 class="block-title">Capability plan</h3>
              <ul class="capability-plan">
                <li v-for="capability in resolveResult.capabilities" :key="capability.capability">
                  <span class="fx-mono">{{ capability.capability }}</span>
                  <span class="plan-meta"
                    >{{ capability.selection }} · {{ capability.providedBy }}</span
                  >
                </li>
              </ul>
            </div>
            <p v-if="blocked" class="blocked-note">
              Blocked diagnostics disable generation. Fix the selections named above and re-check.
            </p>
          </template>
        </div>

        <!-- Step 9: preview -->
        <div v-else-if="currentStep.id === 'preview'" class="step-body">
          <h2 class="step-title">Plan preview</h2>
          <div v-if="resolving" class="loading" role="status">Resolving…</div>
          <template v-else-if="resolveResult && !blocked">
            <dl class="plan-meta">
              <div>
                <dt>Plan hash</dt>
                <dd class="fx-mono">{{ resolveResult.planHash ?? '—' }}</dd>
              </div>
              <div>
                <dt>Template</dt>
                <dd class="fx-mono">
                  {{ resolveResult.template?.id ?? '—' }}@{{
                    resolveResult.template?.version ?? '—'
                  }}
                </dd>
              </div>
              <div>
                <dt>Planned files</dt>
                <dd class="fx-mono">{{ resolveResult.fileCount }}</dd>
              </div>
              <div>
                <dt>Dependencies</dt>
                <dd class="fx-mono">{{ resolveResult.dependencies.length }}</dd>
              </div>
            </dl>
            <p class="step-note">
              The immutable plan is frozen at generation time; the file tree and checksums appear on
              the result panel and in the generation history.
            </p>
            <ul v-if="resolveResult.diagnostics.length" class="mini-diagnostics">
              <li v-for="diagnostic in resolveResult.diagnostics" :key="diagnostic.code">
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
              </li>
            </ul>
          </template>
          <div v-else class="error-banner" role="alert">
            <StatusBadge tone="danger" label="BLOCKED" />
            <p>Resolve the diagnostics on the review step before generating.</p>
          </div>
        </div>

        <!-- Step 10: generate -->
        <div v-else class="step-body">
          <h2 class="step-title">Generate</h2>
          <div v-if="generating" class="loading" role="status">Generating the project…</div>
          <template v-else-if="job">
            <div v-if="job.status === 'COMPLETED' && job.artifact" class="result">
              <div class="result-head">
                <StatusBadge tone="success" label="COMPLETED" />
                <a class="download-link" :href="artifactDownloadUrl ?? '#'">
                  {{ job.artifact.fileName }} · {{ (job.artifact.sizeBytes / 1024).toFixed(1) }} kB
                </a>
              </div>
              <dl class="plan-meta">
                <div>
                  <dt>Plan hash</dt>
                  <dd class="fx-mono">{{ job.planHash ?? '—' }}</dd>
                </div>
                <div>
                  <dt>Artifact SHA-256</dt>
                  <dd class="fx-mono break">{{ job.artifact.sha256 }}</dd>
                </div>
                <div>
                  <dt>Expires</dt>
                  <dd class="fx-mono">{{ job.artifact.expiresAt }}</dd>
                </div>
              </dl>
              <GenerationPreviewPanel v-if="jobPreview" :preview="jobPreview" />
              <p class="result-note">
                The job stays reproducible in the generation history — plan, diagnostics and report.
              </p>
            </div>
            <div v-else class="error-banner" role="alert">
              <StatusBadge tone="danger" :label="job.status" />
              <p>{{ job.errorMessage ?? 'Generation did not complete.' }}</p>
              <ul v-if="job.diagnostics.length" class="mini-diagnostics">
                <li
                  v-for="diagnostic in job.diagnostics"
                  :key="diagnostic.code + diagnostic.message"
                >
                  <StatusBadge
                    :tone="diagnostic.severity === 'blocked' ? 'danger' : 'warning'"
                    :label="diagnostic.code"
                  />
                  <span>{{ diagnostic.message }}</span>
                  <span v-if="diagnostic.remediation" class="remediation">{{
                    diagnostic.remediation
                  }}</span>
                </li>
              </ul>
            </div>
          </template>
          <div v-else-if="generateError" class="error-banner" role="alert">
            <StatusBadge tone="danger" label="GENERATION_FAILED" />
            <p>{{ generateError }}</p>
          </div>
          <div v-else class="generate-ready">
            <p class="step-note">
              Creates a generation job from the frozen plan. The output ZIP is delivered in the
              history and here; the generated files are never modified afterwards.
            </p>
            <el-button type="primary" :disabled="blocked || !resolveResult" @click="generate">
              Generate project
            </el-button>
            <p v-if="blocked" class="blocked-note">Blocked diagnostics prevent generation.</p>
          </div>
        </div>
      </section>

      <div class="wizard-nav">
        <el-button plain :disabled="stepIndex === 0" @click="back">Back</el-button>
        <el-button
          v-if="stepIndex < WIZARD_STEPS.length - 1"
          type="primary"
          :disabled="stepHints.length > 0"
          @click="next"
        >
          Continue
        </el-button>
      </div>
      <p v-if="stepHints.length" class="step-hints" role="alert">
        <span v-for="hint in stepHints" :key="hint">{{ hint }}</span>
      </p>
    </template>
  </div>
</template>

<style scoped src="./wizard.css"></style>
