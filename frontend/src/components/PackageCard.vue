<script setup lang="ts">
import { computed } from 'vue'
import StatusBadge from '@/components/StatusBadge.vue'
import type { TrustLevel } from '@/api/catalog-types'

const props = defineProps<{
  title: string
  packageId: string
  version: string
  description: string
  trustLevel: TrustLevel
  chips: string[]
}>()

const trustTone = computed(() =>
  props.trustLevel === 'OFFICIAL'
    ? 'success'
    : props.trustLevel === 'USER_APPROVED'
      ? 'info'
      : 'warning',
)
const trustLabel = computed(() =>
  props.trustLevel === 'OFFICIAL'
    ? 'Official'
    : props.trustLevel === 'USER_APPROVED'
      ? 'User approved'
      : 'Untrusted',
)
</script>

<template>
  <article class="package-card">
    <div class="card-topline">
      <h3>{{ title }}</h3>
      <StatusBadge :tone="trustTone" :label="trustLabel" />
    </div>
    <p class="package-id fx-mono">{{ packageId }}@{{ version }}</p>
    <p class="description">{{ description }}</p>
    <ul v-if="chips.length" class="chips">
      <li v-for="chip in chips" :key="chip" class="chip">{{ chip }}</li>
    </ul>
    <footer v-if="$slots.footer" class="card-footer">
      <slot name="footer" />
    </footer>
  </article>
</template>

<style scoped>
.package-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
  padding: 18px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
  box-shadow: var(--fx-shadow-sm);
}

.card-topline {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

h3 {
  font-size: 15px;
  min-width: 0;
  overflow-wrap: anywhere;
}

.package-id {
  font-size: 11px;
  color: var(--fx-muted);
  overflow-wrap: anywhere;
}

.description {
  font-size: 13px;
  line-height: 1.55;
  color: var(--fx-ink-soft);
}

.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 4px;
}

.chip {
  font-family: var(--fx-mono);
  font-size: 10px;
  letter-spacing: 0.04em;
  padding: 3px 7px;
  border-radius: 5px;
  background: var(--fx-surface-strong);
  color: var(--fx-ink-soft);
}

.card-footer {
  margin-top: 6px;
  padding-top: 10px;
  border-top: 1px dashed var(--fx-line);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
</style>
