<script setup lang="ts">
import StatusBadge from '@/components/StatusBadge.vue'
import type { ProviderSummary } from '@/api/catalog-types'
import type { CapabilityChoice } from './wizard-spec'

const props = defineProps<{
  choices: CapabilityChoice[]
  capabilityNames: Record<string, string>
  providersByCapability: Record<string, ProviderSummary[]>
  loadingCapabilities: string[]
}>()

const emit = defineEmits<{
  'set-provider': [capability: string, providerId: string | null, version: string | null]
  'set-selection': [capability: string, selection: 'primary' | 'supporting']
}>()

function providersFor(capability: string): ProviderSummary[] {
  return props.providersByCapability[capability] ?? []
}

function isLoading(capability: string): boolean {
  return props.loadingCapabilities.includes(capability)
}
</script>

<template>
  <div class="provider-picker">
    <p class="picker-note">
      Each capability takes one primary provider implementation. Selections here are suggestions —
      the backend resolver enforces conflicts, feature coverage and compatibility.
    </p>
    <ul class="choice-list">
      <li v-for="choice in choices" :key="choice.capability" class="choice">
        <header class="choice-head">
          <h3>{{ capabilityNames[choice.capability] ?? choice.capability }}</h3>
          <span class="capability fx-mono">{{ choice.capability }}</span>
        </header>
        <div v-if="isLoading(choice.capability)" class="provider-loading">Loading providers…</div>
        <div v-else-if="!providersFor(choice.capability).length" class="provider-empty">
          No enabled provider declares this capability yet. Keep it unassigned to see the resolver
          diagnostics, or remove it on the previous step.
        </div>
        <ul
          v-else
          class="provider-list"
          role="radiogroup"
          :aria-label="`Provider for ${choice.capability}`"
        >
          <li
            v-for="provider in providersFor(choice.capability)"
            :key="provider.id"
            class="provider-row"
            :class="{ selected: choice.providerId === provider.id }"
          >
            <label class="provider-main">
              <input
                type="radio"
                :name="`provider-${choice.capability}`"
                :checked="choice.providerId === provider.id"
                @change="emit('set-provider', choice.capability, provider.id, provider.version)"
              />
              <span class="provider-text">
                <span class="provider-name">{{ provider.name }}</span>
                <span class="provider-id fx-mono">{{ provider.id }}@{{ provider.version }}</span>
              </span>
            </label>
            <div class="provider-meta">
              <StatusBadge
                :tone="
                  provider.trustLevel === 'OFFICIAL'
                    ? 'success'
                    : provider.trustLevel === 'USER_APPROVED'
                      ? 'warning'
                      : 'danger'
                "
                :label="provider.trustLevel"
              />
              <label
                v-if="provider.capabilities.length > 1"
                class="supporting"
                :aria-label="`Selection kind for ${choice.capability}`"
              >
                <select
                  :value="choice.selection"
                  @change="
                    emit(
                      'set-selection',
                      choice.capability,
                      ($event.target as HTMLSelectElement).value as 'primary' | 'supporting',
                    )
                  "
                >
                  <option value="primary">primary</option>
                  <option value="supporting">supporting</option>
                </select>
              </label>
            </div>
          </li>
          <li v-if="providersFor(choice.capability).length" class="provider-none">
            <label class="provider-main">
              <input
                type="radio"
                :name="`provider-${choice.capability}`"
                :checked="choice.providerId === null"
                @change="emit('set-provider', choice.capability, null, null)"
              />
              <span class="provider-text"><span class="provider-name">Leave unassigned</span></span>
            </label>
          </li>
        </ul>
      </li>
    </ul>
  </div>
</template>

<style scoped>
.picker-note {
  font-size: 12px;
  color: var(--fx-muted);
  margin-bottom: 4px;
}

.choice-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.choice {
  padding: 14px;
  border: 1px solid var(--fx-line);
  border-radius: var(--fx-radius);
  background: var(--fx-surface);
}

.choice-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 8px;
}

.choice-head h3 {
  font-size: 13.5px;
}

.capability {
  font-size: 10px;
  color: var(--fx-faint);
}

.provider-loading,
.provider-empty {
  font-size: 12px;
  color: var(--fx-muted);
}

.provider-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.provider-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 10px;
  border: 1px solid var(--fx-line);
  border-radius: 8px;
  background: var(--fx-surface-muted);
}

.provider-row.selected {
  border-color: var(--fx-ember);
  background: var(--fx-ember-soft);
}

.provider-main {
  display: flex;
  align-items: center;
  gap: 9px;
  cursor: pointer;
  min-width: 0;
}

.provider-main input {
  accent-color: var(--fx-ember);
}

.provider-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.provider-name {
  font-size: 12.5px;
  font-weight: 580;
}

.provider-id {
  font-size: 10px;
  color: var(--fx-muted);
}

.provider-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.supporting select {
  padding: 4px 6px;
  border-radius: 6px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
  font: inherit;
  font-size: 11px;
  color: inherit;
}

.provider-none {
  padding: 8px 10px;
  border: 1px dashed var(--fx-line);
  border-radius: 8px;
}

@media (max-width: 640px) {
  .provider-row {
    flex-direction: column;
    align-items: stretch;
  }
}
</style>
