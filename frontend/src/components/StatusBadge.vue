<script setup lang="ts">
defineProps<{
  tone: 'success' | 'danger' | 'warning' | 'neutral' | 'planned' | 'info'
  label: string
}>()
</script>

<template>
  <span class="status-badge" :class="`tone-${tone}`">
    <span class="dot" aria-hidden="true" />
    <span>{{ label }}</span>
  </span>
</template>

<style scoped>
.status-badge {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 4px 9px 4px 8px;
  border-radius: 999px;
  border: 1px solid transparent;
  font-family: var(--fx-mono);
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.04em;
  line-height: 1.4;
  white-space: nowrap;
}

.dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentColor;
}

.tone-success {
  color: var(--fx-moss);
  background: var(--fx-moss-soft);
  border-color: #cbe4d5;
}

.tone-danger {
  color: var(--fx-rust);
  background: var(--fx-rust-soft);
  border-color: #f2cdc8;
}

.tone-warning {
  color: var(--fx-amber);
  background: var(--fx-amber-soft);
  border-color: #efdcb3;
}

.tone-info {
  color: var(--fx-sky);
  background: var(--fx-sky-soft);
  border-color: #c6dfeb;
}

.tone-neutral {
  color: var(--fx-muted);
  background: var(--fx-surface-strong);
  border-color: var(--fx-line);
}

.tone-planned {
  color: var(--fx-ember);
  background: var(--fx-ember-soft);
  border-color: #f5d0bc;
}
</style>
