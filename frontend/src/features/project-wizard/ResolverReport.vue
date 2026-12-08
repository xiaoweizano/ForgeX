<script setup lang="ts">
import StatusBadge from '@/components/StatusBadge.vue'
import type { ResolutionDiagnostic } from '@/api/generation-types'

const props = defineProps<{
  diagnostics: ResolutionDiagnostic[]
  acknowledged: string[]
}>()

const emit = defineEmits<{ 'toggle-ack': [code: string] }>()

function tone(severity: string): 'danger' | 'warning' | 'info' | 'neutral' {
  switch (severity) {
    case 'blocked':
      return 'danger'
    case 'warning':
      return 'warning'
    case 'info':
      return 'info'
    default:
      return 'neutral'
  }
}

function severityLabel(severity: string): string {
  switch (severity) {
    case 'blocked':
      return 'BLOCKED'
    case 'warning':
      return 'WARNING'
    case 'info':
      return 'INFO'
    default:
      return severity.toUpperCase()
  }
}

function isAcknowledged(diagnostic: ResolutionDiagnostic): boolean {
  return props.acknowledged.includes(diagnostic.code)
}

function needsAck(diagnostic: ResolutionDiagnostic): boolean {
  return diagnostic.severity === 'warning'
}

function relatedText(diagnostic: ResolutionDiagnostic): string[] {
  return (diagnostic.relatedSelections ?? [])
    .map((selection) => {
      if (selection.providerId) {
        return selection.capability
          ? `${selection.capability} ← ${selection.providerId}`
          : selection.providerId
      }
      if (selection.templateId) {
        return selection.templateId
      }
      return selection.capability ?? ''
    })
    .filter((text) => text.length > 0)
}
</script>

<template>
  <ul class="resolver-report">
    <li
      v-for="diagnostic in diagnostics"
      :key="diagnostic.code + diagnostic.message"
      class="diagnostic"
      :class="`severity-${diagnostic.severity}`"
    >
      <div class="diagnostic-head">
        <StatusBadge
          :tone="tone(diagnostic.severity)"
          :label="severityLabel(diagnostic.severity)"
        />
        <span class="code fx-mono">{{ diagnostic.code }}</span>
      </div>
      <p class="message">{{ diagnostic.message }}</p>
      <p v-if="diagnostic.impact" class="detail">
        <strong>Impact:</strong> {{ diagnostic.impact }}
      </p>
      <p v-if="diagnostic.remediation" class="detail">
        <strong>Fix:</strong> {{ diagnostic.remediation }}
      </p>
      <p v-if="relatedText(diagnostic).length" class="detail">
        <strong>Selections:</strong>
        <span v-for="text in relatedText(diagnostic)" :key="text" class="fx-mono related">{{
          text
        }}</span>
      </p>
      <label v-if="needsAck(diagnostic)" class="ack">
        <input
          type="checkbox"
          :checked="isAcknowledged(diagnostic)"
          :aria-label="`Acknowledge warning ${diagnostic.code}`"
          @change="emit('toggle-ack', diagnostic.code)"
        />
        <span>I understand this warning and want to continue.</span>
      </label>
    </li>
  </ul>
</template>

<style scoped>
.resolver-report {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.diagnostic {
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 12px 14px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font-size: 12.5px;
}

.diagnostic.severity-blocked {
  border-color: #f0cdc8;
  background: var(--fx-rust-soft);
}

.diagnostic-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.code {
  font-size: 10.5px;
  color: var(--fx-muted);
}

.message {
  font-weight: 560;
}

.detail {
  color: var(--fx-ink-soft);
}

.detail strong {
  font-weight: 600;
  color: var(--fx-muted);
}

.related {
  display: inline-block;
  margin-left: 6px;
  padding: 1px 6px;
  border-radius: 5px;
  background: var(--fx-surface);
  border: 1px solid var(--fx-line);
  font-size: 10px;
}

.ack {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 4px;
  padding-top: 8px;
  border-top: 1px dashed var(--fx-line);
  cursor: pointer;
  color: var(--fx-ink-soft);
}

.ack input {
  accent-color: var(--fx-ember);
}
</style>
