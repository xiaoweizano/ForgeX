<script setup lang="ts">
import type { JsonSchemaLike, JsonSchemaProperty } from '@/api/catalog-types'

export interface ConfigEntry {
  capability: string
  providerId: string
  schema: JsonSchemaLike | null
  configuration: Record<string, string | number | boolean>
}

defineProps<{ entries: ConfigEntry[] }>()

const emit = defineEmits<{
  'update-config': [capability: string, key: string, value: string | number | boolean]
}>()

function fields(entry: ConfigEntry): Array<{ key: string; property: JsonSchemaProperty }> {
  const properties = entry.schema?.properties ?? {}
  return Object.entries(properties)
    .map(([key, property]) => ({ key, property }))
    .filter(({ property }) => {
      const type = property.type ?? 'string'
      return ['string', 'integer', 'number', 'boolean'].includes(type) || property.enum
    })
}

function displayKey(key: string): string {
  return key.replace(/([a-z])([A-Z])/g, '$1 $2').replace(/^[a-z]/, (c) => c.toUpperCase())
}

function inputType(property: JsonSchemaProperty): string {
  if (property.enum) {
    return 'select'
  }
  switch (property.type) {
    case 'integer':
    case 'number':
      return 'number'
    default:
      return 'text'
  }
}

function onInput(entry: ConfigEntry, key: string, property: JsonSchemaProperty, event: Event) {
  const raw = (event.target as HTMLInputElement).value
  let value: string | number | boolean = raw
  if (inputType(property) === 'number') {
    value = raw === '' ? '' : Number(raw)
  }
  emit('update-config', entry.capability, key, value)
}
</script>

<template>
  <div class="config-form">
    <p class="form-note">
      Values come from the provider's bundled JSON Schema. Secrets are never stored here — generated
      projects read them from environment references at runtime.
    </p>
    <p v-if="!entries.length" class="form-empty">
      No provider configuration to review. Providers without a configuration schema use their
      built-in defaults.
    </p>
    <section
      v-for="entry in entries"
      :key="entry.capability + entry.providerId"
      class="config-section"
    >
      <header class="config-head">
        <h3>{{ displayKey(entry.capability) }}</h3>
        <span class="provider fx-mono">{{ entry.providerId }}</span>
      </header>
      <p v-if="!fields(entry).length" class="form-empty">
        This provider declares no editable fields.
      </p>
      <div v-else class="field-grid">
        <label v-for="{ key, property } in fields(entry)" :key="key" class="field">
          <span class="field-label">
            {{ displayKey(key) }}
            <span class="field-key fx-mono">{{ key }}</span>
          </span>
          <select
            v-if="inputType(property) === 'select'"
            :value="String(entry.configuration[key] ?? '')"
            @change="onInput(entry, key, property, $event)"
          >
            <option v-for="choice in property.enum" :key="String(choice)" :value="String(choice)">
              {{ String(choice) }}
            </option>
          </select>
          <input
            v-else
            :type="inputType(property)"
            :value="entry.configuration[key] ?? ''"
            :min="property.minimum"
            :max="property.maximum"
            @input="onInput(entry, key, property, $event)"
          />
          <span v-if="property.description" class="field-description">{{
            property.description
          }}</span>
          <span
            v-if="property.minimum !== undefined || property.maximum !== undefined"
            class="field-hint fx-mono"
          >
            {{ property.minimum ?? '−' }} … {{ property.maximum ?? '∞' }}
          </span>
        </label>
      </div>
    </section>
  </div>
</template>

<style scoped>
.form-note,
.form-empty {
  font-size: 12px;
  color: var(--fx-muted);
  margin-bottom: 4px;
}

.config-section {
  padding: 14px;
  border: 1px solid var(--fx-line);
  border-radius: var(--fx-radius);
  background: var(--fx-surface);
}

.config-section + .config-section {
  margin-top: 12px;
}

.config-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 10px;
}

.config-head h3 {
  font-size: 13.5px;
}

.provider {
  font-size: 10px;
  color: var(--fx-faint);
}

.field-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 12px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.field-label {
  display: flex;
  flex-direction: column;
  font-size: 12px;
  font-weight: 600;
}

.field-key {
  font-weight: 400;
  font-size: 9.5px;
  color: var(--fx-faint);
}

.field input,
.field select {
  padding: 7px 9px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  font-size: 12.5px;
  color: inherit;
}

.field-description {
  font-size: 11px;
  color: var(--fx-muted);
}

.field-hint {
  font-size: 9.5px;
  color: var(--fx-faint);
}
</style>
