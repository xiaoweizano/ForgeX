import { describe, expect, it } from 'vitest'
import {
  applySchemaDefaults,
  buildSpec,
  defaultToolVersion,
  derivePackageName,
  emptyDraft,
  INFRASTRUCTURE_DOMAINS,
  isBuildSystem,
  scaffoldingFromSpec,
  scaffoldingHints,
  schemaFields,
  templateBuildSystem,
  validateStep,
  WIZARD_STEPS,
} from './wizard-spec'

function validDraft() {
  const draft = emptyDraft()
  draft.templateId = 'org.forgex.template.spring-boot-web'
  draft.templateVersion = '1.0.0'
  draft.groupId = 'com.acme'
  draft.artifactId = 'demo-service'
  draft.projectName = 'Demo Service'
  draft.packageName = 'com.acme.demo'
  draft.projectVersion = '0.1.0-SNAPSHOT'
  draft.toolVersion = '3.9.x'
  return draft
}

describe('WIZARD_STEPS', () => {
  it('keeps the ten frozen steps in four phases', () => {
    expect(WIZARD_STEPS).toHaveLength(10)
    expect(WIZARD_STEPS.map((step) => step.phase)).toEqual([
      'Compose',
      'Compose',
      'Compose',
      'Capabilities',
      'Capabilities',
      'Capabilities',
      'Capabilities',
      'Review',
      'Generate',
      'Generate',
    ])
  })
})

describe('derivePackageName', () => {
  it('joins valid group segments with the sanitized artifact id', () => {
    expect(derivePackageName('com.acme', 'demo-service')).toBe('com.acme.demoservice')
    expect(derivePackageName('com.example.apps', 'web_api')).toBe('com.example.apps.web_api')
  })

  it('returns empty for invalid segments', () => {
    expect(derivePackageName('1invalid', 'demo')).toBe('')
    expect(derivePackageName('com.acme', '')).toBe('')
  })
})

describe('validateStep', () => {
  it('requires a template on the first step', () => {
    expect(validateStep('template', emptyDraft())).not.toHaveLength(0)
    expect(validateStep('template', validDraft())).toHaveLength(0)
  })

  it('reports metadata problems without deciding compatibility', () => {
    const draft = validDraft()
    draft.artifactId = 'Bad Artifact'
    const hints = validateStep('metadata', draft)
    expect(hints.some((hint) => hint.includes('Artifact'))).toBe(true)
  })

  it('requires a maven tool version', () => {
    const draft = validDraft()
    draft.toolVersion = ' '
    expect(validateStep('runtime', draft)).not.toHaveLength(0)
  })

  it('names the selected toolchain in the runtime hint', () => {
    const draft = validDraft()
    draft.buildSystem = 'dotnet'
    draft.toolVersion = ' '
    expect(validateStep('runtime', draft)).toEqual(['A .NET tool version is required.'])
  })

  it('never blocks capability or provider steps on the client', () => {
    expect(validateStep('capabilities', emptyDraft())).toHaveLength(0)
    expect(validateStep('providers', emptyDraft())).toHaveLength(0)
    expect(validateStep('configuration', emptyDraft())).toHaveLength(0)
  })
})

describe('buildSpec', () => {
  it('builds a schema-shaped spec with sorted configuration keys', () => {
    const draft = validDraft()
    draft.description = '  A demo service  '
    draft.capabilities = [
      {
        capability: 'authentication',
        selection: 'primary',
        providerId: 'org.forgex.auth.sa-token',
        providerVersionRange: '1.0.0',
        configuration: { timeoutSeconds: 86400, tokenName: 'forge-token' },
      },
    ]
    const spec = buildSpec(draft) as Record<string, unknown>
    expect(spec.schemaVersion).toBe('1')
    expect(spec.template).toEqual({ id: draft.templateId, versionRange: '1.0.0' })
    expect((spec.project as Record<string, unknown>).description).toBe('A demo service')
    expect(spec.build).toEqual({ system: 'maven', toolVersion: '3.9.x' })
    const capabilityEntry = (spec.capabilities as Array<Record<string, unknown>>)[0]
    expect(capabilityEntry.provider).toEqual({
      id: 'org.forgex.auth.sa-token',
      versionRange: '1.0.0',
    })
    expect(Object.keys(capabilityEntry.configuration as Record<string, unknown>)).toEqual([
      'timeoutSeconds',
      'tokenName',
    ])
  })

  it('omits capabilities without a provider assignment', () => {
    const draft = validDraft()
    draft.capabilities = [
      {
        capability: 'cache',
        selection: 'primary',
        providerId: null,
        providerVersionRange: null,
        configuration: {},
      },
    ]
    const spec = buildSpec(draft) as Record<string, unknown>
    expect((spec.capabilities as unknown[]).length).toBe(0)
  })

  it('returns null while the template is missing', () => {
    expect(buildSpec(emptyDraft())).toBeNull()
  })

  it('emits the template-derived build system and tool version for non-Maven drafts', () => {
    const draft = validDraft()
    draft.buildSystem = 'dotnet'
    draft.toolVersion = '10.x'
    const spec = buildSpec(draft) as Record<string, unknown>
    expect(spec.build).toEqual({ system: 'dotnet', toolVersion: '10.x' })
  })
})

describe('build system helpers', () => {
  it('recognizes the catalog build-system union', () => {
    expect(isBuildSystem('dotnet')).toBe(true)
    expect(isBuildSystem('gradle')).toBe(true)
    expect(isBuildSystem('bazel')).toBe(false)
    expect(isBuildSystem(undefined)).toBe(false)
  })

  it('reads the default tool version from the catalog pin with a static fallback', () => {
    const pins = { dotnet: { supported: ['10.x'], tested: ['10.0.405'] } }
    expect(defaultToolVersion('dotnet', pins)).toBe('10.x')
    expect(defaultToolVersion('go', pins)).toBe('1.22.x')
    expect(defaultToolVersion('gradle')).toBe('8.14.x')
  })

  it('keeps the current build system when the template offers it', () => {
    expect(templateBuildSystem(['npm'], 'maven')).toBe('npm')
    expect(templateBuildSystem(['maven', 'gradle'], 'gradle')).toBe('gradle')
    expect(templateBuildSystem([], 'dotnet')).toBe('dotnet')
  })
})

describe('applySchemaDefaults', () => {
  it('fills defaults without overwriting existing values', () => {
    const schema = {
      type: 'object',
      properties: {
        tokenName: { type: 'string', default: 'forge-token' },
        timeoutSeconds: { type: 'integer', default: 86400 },
        keepMe: { type: 'string', default: 'nope' },
      },
    }
    const result = applySchemaDefaults(schema, { keepMe: 'yes' })
    expect(result).toEqual({ keepMe: 'yes', tokenName: 'forge-token', timeoutSeconds: 86400 })
  })

  it('tolerates a missing schema', () => {
    expect(applySchemaDefaults(null, { a: 1 })).toEqual({ a: 1 })
    expect(applySchemaDefaults({}, {})).toEqual({})
  })
})

describe('schemaFields', () => {
  it('lists declared properties in schema order', () => {
    const schema = {
      properties: {
        alpha: { type: 'string' },
        beta: { type: 'integer' },
      },
    }
    expect(schemaFields(schema).map((field) => field.key)).toEqual(['alpha', 'beta'])
    expect(schemaFields(null)).toEqual([])
  })
})

describe('INFRASTRUCTURE_DOMAINS', () => {
  it('covers database, cache and deployment', () => {
    expect([...INFRASTRUCTURE_DOMAINS].sort()).toEqual(['cache', 'database', 'deployment'])
  })
})

describe('scaffolding', () => {
  const table = {
    name: 'product',
    columns: [
      { name: 'id', type: 'long' as const, nullable: false, primaryKey: true, length: null },
      {
        name: 'name',
        type: 'string' as const,
        nullable: false,
        primaryKey: false,
        length: 120,
      },
      {
        name: 'created_at',
        type: 'timestamp' as const,
        nullable: true,
        primaryKey: false,
        length: null,
      },
    ],
  }

  it('includes scaffolding tables in the built spec only when declared', () => {
    const plain = buildSpec(validDraft()) as Record<string, unknown>
    expect(plain.scaffolding).toBeUndefined()

    const draft = validDraft()
    draft.scaffolding = [table]
    const spec = buildSpec(draft) as Record<string, unknown>
    expect(spec.scaffolding).toEqual({
      tables: [
        {
          name: 'product',
          columns: [
            { name: 'id', type: 'long', nullable: false, primaryKey: true },
            { name: 'name', type: 'string', nullable: false, primaryKey: false, length: 120 },
            {
              name: 'created_at',
              type: 'timestamp',
              nullable: true,
              primaryKey: false,
            },
          ],
        },
      ],
    })
  })

  it('reports advisory hints for invalid table and column metadata', () => {
    expect(scaffoldingHints([table])).toEqual([])
    expect(validateStep('configuration', { ...validDraft(), scaffolding: [table] })).toEqual([])

    const broken = {
      name: 'Bad Name',
      columns: [
        { name: 'id', type: 'long' as const, nullable: false, primaryKey: false, length: null },
        { name: 'id', type: 'string' as const, nullable: false, primaryKey: false, length: 0 },
      ],
    }
    const hints = scaffoldingHints([broken, { name: 'empty', columns: [] }])
    expect(hints).toEqual(
      expect.arrayContaining([
        'Table "Bad Name": name must be snake_case starting with a lowercase letter.',
        'Table "Bad Name" must have exactly one primary key column.',
        'Table "Bad Name": column "id" is declared more than once.',
        'Table "Bad Name", id: length must be between 1 and 4000.',
        'Table "empty" needs at least one column.',
      ]),
    )
    expect(
      validateStep('configuration', { ...validDraft(), scaffolding: [broken] }).length,
    ).toBeGreaterThan(0)
  })

  it('round-trips scaffold tables out of a saved spec', () => {
    expect(scaffoldingFromSpec({})).toEqual([])
    expect(scaffoldingFromSpec({ scaffolding: { tables: [table] } })).toEqual([table])
  })
})
