import type { JsonSchemaLike, JsonSchemaProperty } from '@/api/catalog-types'
import type { ToolchainPin } from '@/api/catalog'

/**
 * Wizard-side draft state and pure helpers. The frontend never decides compatibility or
 * resolution — `buildSpec` only shapes validated user input; the backend resolver stays
 * authoritative.
 */

export type CapabilitySelectionKind = 'primary' | 'supporting'

/** Catalog build-system union (V3.5, ADR-049); the resolver remains authoritative. */
export type BuildSystem = 'maven' | 'gradle' | 'npm' | 'pip' | 'go' | 'dotnet'

export const BUILD_SYSTEMS: BuildSystem[] = ['maven', 'gradle', 'npm', 'pip', 'go', 'dotnet']

const TOOLCHAIN_LABELS: Record<BuildSystem, string> = {
  maven: 'Maven',
  gradle: 'Gradle',
  npm: 'Node',
  pip: 'Python',
  go: 'Go',
  dotnet: '.NET',
}

const FALLBACK_TOOL_VERSIONS: Record<BuildSystem, string> = {
  maven: '3.9.x',
  gradle: '8.14.x',
  npm: '22.x',
  pip: '3.12.x',
  go: '1.22.x',
  dotnet: '10.x',
}

export function isBuildSystem(value: unknown): value is BuildSystem {
  return typeof value === 'string' && (BUILD_SYSTEMS as string[]).includes(value)
}

export function toolchainLabel(buildSystem: BuildSystem): string {
  return TOOLCHAIN_LABELS[buildSystem]
}

/**
 * Default tool version for a build system: the catalog pin's first supported range when
 * available, otherwise a static fallback matching the published catalog.
 */
export function defaultToolVersion(
  buildSystem: BuildSystem,
  pins?: Record<string, ToolchainPin> | null,
): string {
  const supported = pins?.[buildSystem]?.supported
  const match = supported?.find((value) => value.trim().length > 0)
  return match?.trim() || FALLBACK_TOOL_VERSIONS[buildSystem]
}

/** Chooses a template-declared build system, keeping the current choice when it is offered. */
export function templateBuildSystem(declared: string[], current: BuildSystem): BuildSystem {
  const offered = declared.filter(isBuildSystem)
  if (offered.length === 0) {
    return current
  }
  return offered.includes(current) ? current : offered[0]
}

export type ScaffoldColumnType =
  'string' | 'int' | 'long' | 'decimal' | 'boolean' | 'date' | 'timestamp' | 'uuid'

export const SCAFFOLD_COLUMN_TYPES: ScaffoldColumnType[] = [
  'string',
  'int',
  'long',
  'decimal',
  'boolean',
  'date',
  'timestamp',
  'uuid',
]

export interface ScaffoldColumnDraft {
  name: string
  type: ScaffoldColumnType
  nullable: boolean
  primaryKey: boolean
  length: number | null
}

export interface ScaffoldTableDraft {
  name: string
  columns: ScaffoldColumnDraft[]
}

export interface CapabilityChoice {
  capability: string
  selection: CapabilitySelectionKind
  providerId: string | null
  providerVersionRange: string | null
  configuration: Record<string, string | number | boolean>
}

export interface WizardDraft {
  templateId: string | null
  templateVersion: string | null
  groupId: string
  artifactId: string
  projectName: string
  description: string
  packageName: string
  projectVersion: string
  javaVersion: '21'
  buildSystem: BuildSystem
  toolVersion: string
  capabilities: CapabilityChoice[]
  parameters: Record<string, string | number | boolean>
  /** Optional CRUD scaffolding table metadata (wizard table editor, spec.scaffolding). */
  scaffolding: ScaffoldTableDraft[]
}

/** The ten frozen wizard steps grouped into four visible phases (UI_WIREFRAMES.md §3). */
export interface WizardStep {
  id: WizardStepId
  label: string
  phase: 'Compose' | 'Capabilities' | 'Review' | 'Generate'
}

export type WizardStepId =
  | 'template'
  | 'metadata'
  | 'runtime'
  | 'infrastructure'
  | 'capabilities'
  | 'providers'
  | 'configuration'
  | 'review'
  | 'preview'
  | 'generate'

export const WIZARD_STEPS: WizardStep[] = [
  { id: 'template', label: 'Project type', phase: 'Compose' },
  { id: 'metadata', label: 'Metadata', phase: 'Compose' },
  { id: 'runtime', label: 'Runtime & build', phase: 'Compose' },
  { id: 'infrastructure', label: 'Infrastructure', phase: 'Capabilities' },
  { id: 'capabilities', label: 'Capabilities', phase: 'Capabilities' },
  { id: 'providers', label: 'Providers', phase: 'Capabilities' },
  { id: 'configuration', label: 'Configuration', phase: 'Capabilities' },
  { id: 'review', label: 'Review', phase: 'Review' },
  { id: 'preview', label: 'Preview', phase: 'Generate' },
  { id: 'generate', label: 'Generate', phase: 'Generate' },
]

/** Domains offered on the infrastructure step; everything else lives on capabilities. */
export const INFRASTRUCTURE_DOMAINS = new Set(['database', 'cache', 'deployment'])

export function emptyDraft(): WizardDraft {
  return {
    templateId: null,
    templateVersion: null,
    groupId: 'com.example',
    artifactId: '',
    projectName: '',
    description: '',
    packageName: '',
    projectVersion: '0.1.0-SNAPSHOT',
    javaVersion: '21',
    buildSystem: 'maven',
    toolVersion: '3.9.x',
    capabilities: [],
    parameters: {},
    scaffolding: [],
  }
}

/** Derives the default package name from group and artifact coordinates. */
export function derivePackageName(groupId: string, artifactId: string): string {
  const group = groupId
    .toLowerCase()
    .split('.')
    .filter((segment) => /^[a-z][a-z0-9_]*$/.test(segment))
    .join('.')
  const artifact = artifactId.toLowerCase().replace(/-/g, '')
  if (!group || !/^[a-z][a-z0-9_]*$/.test(artifact)) {
    return ''
  }
  return `${group}.${artifact}`
}

export interface CapabilityOption {
  id: string
  name: string
  description: string
  domain: string
  satisfaction: 'provider-or-template' | 'provider-only' | 'template-only'
  singlePrimary: boolean
  allowSupporting: boolean
  baselineFeatures: string[]
}

/**
 * Frontend hints for a step. Empty array means the step may continue; hints are advisory and the
 * backend validation stays authoritative.
 */
export function validateStep(step: WizardStepId, draft: WizardDraft): string[] {
  switch (step) {
    case 'template':
      return draft.templateId ? [] : ['Choose a project template to continue.']
    case 'metadata':
      return metadataHints(draft)
    case 'runtime':
      return draft.toolVersion.trim()
        ? []
        : [`A ${toolchainLabel(draft.buildSystem)} tool version is required.`]
    case 'configuration':
      return scaffoldingHints(draft.scaffolding)
    default:
      return []
  }
}

function metadataHints(draft: WizardDraft): string[] {
  const hints: string[] = []
  if (!draft.groupId.trim()) {
    hints.push('Group id is required.')
  } else if (!/^[A-Za-z0-9][A-Za-z0-9._-]*$/.test(draft.groupId)) {
    hints.push('Group id must start with a letter or digit (letters, digits, dots, dashes).')
  }
  if (!draft.artifactId.trim()) {
    hints.push('Artifact id is required.')
  } else if (!/^[a-z][a-z0-9-]{0,63}$/.test(draft.artifactId)) {
    hints.push('Artifact id must be lowercase letters, digits and dashes, starting with a letter.')
  }
  if (!draft.projectName.trim()) {
    hints.push('Project name is required.')
  }
  if (!draft.packageName.trim()) {
    hints.push('Package name is required.')
  } else if (!/^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$/.test(draft.packageName)) {
    hints.push('Package name must be dot-separated lowercase segments like com.example.app.')
  }
  if (!draft.projectVersion.trim()) {
    hints.push('Project version is required.')
  } else if (!/^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$/.test(draft.projectVersion)) {
    hints.push('Version may contain letters, digits, dots, dashes and underscores.')
  }
  return hints
}

/** Builds a ProjectSpec document, or null when required coordinates are missing. */
export function buildSpec(draft: WizardDraft): Record<string, unknown> | null {
  if (!draft.templateId || !draft.templateVersion) {
    return null
  }
  const capabilities = draft.capabilities
    .filter((choice) => choice.providerId || choice.selection === 'supporting')
    .map((choice) => {
      const entry: Record<string, unknown> = {
        capability: choice.capability,
        selection: choice.selection,
      }
      if (choice.providerId && choice.providerVersionRange) {
        entry.provider = {
          id: choice.providerId,
          versionRange: choice.providerVersionRange,
        }
        if (Object.keys(choice.configuration).length > 0) {
          entry.configuration = sortConfiguration(choice.configuration)
        }
      }
      return entry
    })
  const spec: Record<string, unknown> = {
    schemaVersion: '1',
    template: { id: draft.templateId, versionRange: draft.templateVersion },
    project: {
      groupId: draft.groupId.trim(),
      artifactId: draft.artifactId.trim(),
      name: draft.projectName.trim(),
      packageName: draft.packageName.trim(),
      version: draft.projectVersion.trim(),
      javaVersion: draft.javaVersion,
    },
    build: { system: draft.buildSystem, toolVersion: draft.toolVersion.trim() },
    capabilities,
  }
  if (draft.description.trim()) {
    spec.project = {
      ...(spec.project as Record<string, unknown>),
      description: draft.description.trim(),
    }
  }
  if (Object.keys(draft.parameters).length > 0) {
    spec.parameters = draft.parameters
  }
  if (draft.scaffolding.length > 0) {
    spec.scaffolding = {
      tables: draft.scaffolding.map((table) => ({
        name: table.name.trim(),
        columns: table.columns.map((column) => {
          const entry: Record<string, unknown> = {
            name: column.name.trim(),
            type: column.type,
            nullable: column.nullable,
            primaryKey: column.primaryKey,
          }
          if (column.length !== null) {
            entry.length = column.length
          }
          return entry
        }),
      })),
    }
  }
  return spec
}

/** Advisory scaffolding hints mirroring the spec schema; the backend resolver stays authoritative. */
export function scaffoldingHints(tables: ScaffoldTableDraft[]): string[] {
  const hints: string[] = []
  const seenTables = new Set<string>()
  tables.forEach((table, tableIndex) => {
    const tableName = table.name.trim()
    const tableLabel = tableName || `Table ${tableIndex + 1}`
    if (!/^[a-z][a-z0-9_]{0,62}$/.test(tableName)) {
      hints.push(`Table "${tableLabel}": name must be snake_case starting with a lowercase letter.`)
    }
    if (tableName && seenTables.has(tableName)) {
      hints.push(`Table "${tableName}" is declared more than once.`)
    }
    seenTables.add(tableName)
    if (table.columns.length === 0) {
      hints.push(`Table "${tableLabel}" needs at least one column.`)
    }
    const primaryKeys = table.columns.filter((column) => column.primaryKey).length
    if (table.columns.length > 0 && primaryKeys !== 1) {
      hints.push(`Table "${tableLabel}" must have exactly one primary key column.`)
    }
    const seenColumns = new Set<string>()
    table.columns.forEach((column, columnIndex) => {
      const columnName = column.name.trim()
      const columnLabel = columnName || `column ${columnIndex + 1}`
      if (!/^[a-z][a-zA-Z0-9_]{0,62}$/.test(columnName)) {
        hints.push(
          `Table "${tableLabel}", ${columnLabel}: name must start lowercase and use letters, digits or underscores.`,
        )
      }
      if (columnName && seenColumns.has(columnName)) {
        hints.push(`Table "${tableLabel}": column "${columnName}" is declared more than once.`)
      }
      seenColumns.add(columnName)
      if (
        column.length !== null &&
        (!Number.isInteger(column.length) || column.length < 1 || column.length > 4000)
      ) {
        hints.push(`Table "${tableLabel}", ${columnLabel}: length must be between 1 and 4000.`)
      }
    })
  })
  return hints
}

/** Reads scaffold tables from a saved ProjectSpec (profile round-trip). */
export function scaffoldingFromSpec(spec: Record<string, unknown>): ScaffoldTableDraft[] {
  const scaffolding = spec['scaffolding'] as Record<string, unknown> | undefined
  const tables = (scaffolding?.['tables'] as Array<Record<string, unknown>>) ?? []
  return tables.map((table) => ({
    name: (table['name'] as string) ?? '',
    columns: ((table['columns'] as Array<Record<string, unknown>>) ?? []).map((column) => ({
      name: (column['name'] as string) ?? '',
      type: ((column['type'] as ScaffoldColumnType) ?? 'string') as ScaffoldColumnType,
      nullable: Boolean(column['nullable']),
      primaryKey: Boolean(column['primaryKey']),
      length: typeof column['length'] === 'number' ? column['length'] : null,
    })),
  }))
}

function sortConfiguration(configuration: Record<string, string | number | boolean>) {
  const sorted: Record<string, string | number | boolean> = {}
  for (const key of Object.keys(configuration).sort()) {
    sorted[key] = configuration[key]
  }
  return sorted
}

/** Applies JSON Schema defaults over an existing configuration (schema data, not code). */
export function applySchemaDefaults(
  schema: JsonSchemaLike | null,
  existing: Record<string, string | number | boolean>,
): Record<string, string | number | boolean> {
  const result: Record<string, string | number | boolean> = { ...existing }
  const properties = schema?.properties ?? {}
  for (const [key, property] of Object.entries(properties)) {
    if (
      result[key] === undefined &&
      property.default !== undefined &&
      isConfigScalar(property.default)
    ) {
      result[key] = property.default
    }
  }
  return result
}

function isConfigScalar(value: unknown): value is string | number | boolean {
  return typeof value === 'string' || typeof value === 'number' || typeof value === 'boolean'
}

/** Ordered schema fields for configuration forms; undeclared keys keep their original order after. */
export function schemaFields(
  schema: JsonSchemaLike | null,
): Array<{ key: string; property: JsonSchemaProperty }> {
  const properties = schema?.properties ?? {}
  const declared = Object.entries(properties).map(([key, property]) => ({ key, property }))
  return declared
}
