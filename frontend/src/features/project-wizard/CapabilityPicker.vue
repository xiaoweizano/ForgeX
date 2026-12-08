<script setup lang="ts">
import StatusBadge from '@/components/StatusBadge.vue'
import type { CapabilityOption } from './wizard-spec'

const props = defineProps<{
  options: CapabilityOption[]
  selected: string[]
  templateProvides: string[]
  groupTitle: string
  groupNote: string
  loading?: boolean
}>()

const emit = defineEmits<{ toggle: [capability: string] }>()

function isSelected(capability: string): boolean {
  return props.selected.includes(capability)
}

function isTemplateProvided(capability: string): boolean {
  return props.templateProvides.includes(capability)
}
</script>

<template>
  <section class="capability-group">
    <h3 class="group-title">{{ groupTitle }}</h3>
    <p class="group-note">{{ groupNote }}</p>
    <div v-if="loading" class="loading">Loading capability catalog…</div>
    <p v-else-if="!options.length" class="empty">
      No {{ groupTitle.toLowerCase() }} capabilities in the catalog yet.
    </p>
    <ul v-else class="capability-list">
      <li
        v-for="option in options"
        :key="option.id"
        class="capability-row"
        :class="{ selected: isSelected(option.id) }"
      >
        <label class="capability-main">
          <input
            type="checkbox"
            :checked="isSelected(option.id)"
            :disabled="isTemplateProvided(option.id)"
            :aria-label="`Select capability ${option.name}`"
            @change="emit('toggle', option.id)"
          />
          <span class="capability-text">
            <span class="capability-name">{{ option.name }}</span>
            <span class="capability-description">{{ option.description }}</span>
          </span>
        </label>
        <div class="capability-meta">
          <span class="domain fx-mono">{{ option.domain }}</span>
          <StatusBadge
            v-if="isTemplateProvided(option.id)"
            tone="success"
            label="provided by template"
          />
          <span v-else-if="option.satisfaction === 'template-only'" class="fx-mono hint"
            >template-only</span
          >
          <span v-else class="fx-mono hint">{{
            option.singlePrimary ? 'one primary' : 'multiple allowed'
          }}</span>
        </div>
      </li>
    </ul>
  </section>
</template>

<style scoped>
.capability-group {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.group-title {
  font-size: 13px;
  text-transform: uppercase;
  letter-spacing: 0.06em;
  color: var(--fx-faint);
}

.group-note {
  font-size: 12px;
  color: var(--fx-muted);
}

.loading,
.empty {
  font-size: 12.5px;
  color: var(--fx-muted);
}

.capability-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.capability-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 11px 14px;
  border: 1px solid var(--fx-line);
  border-radius: var(--fx-radius);
  background: var(--fx-surface);
}

.capability-row.selected {
  border-color: var(--fx-ember);
  background: var(--fx-ember-soft);
}

.capability-main {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  cursor: pointer;
  min-width: 0;
}

.capability-main input {
  margin-top: 3px;
  accent-color: var(--fx-ember);
}

.capability-main input:disabled {
  cursor: not-allowed;
}

.capability-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.capability-name {
  font-weight: 600;
  font-size: 13px;
}

.capability-description {
  font-size: 12px;
  color: var(--fx-muted);
}

.capability-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.domain {
  font-size: 10px;
  color: var(--fx-faint);
}

.hint {
  font-size: 10px;
  color: var(--fx-muted);
}

@media (max-width: 640px) {
  .capability-row {
    flex-direction: column;
    align-items: stretch;
  }
}
</style>
