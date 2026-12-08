<script setup lang="ts">
defineProps<{
  title: string
  eyebrow?: string
  description?: string
  accent?: boolean
}>()
</script>

<template>
  <section class="section-card" :class="{ accent }">
    <header class="section-header">
      <div class="heading">
        <p v-if="eyebrow" class="fx-eyebrow">{{ eyebrow }}</p>
        <h2>{{ title }}</h2>
        <p v-if="description" class="description">{{ description }}</p>
      </div>
      <div v-if="$slots.actions" class="actions">
        <slot name="actions" />
      </div>
    </header>
    <div class="section-body">
      <slot />
    </div>
    <footer v-if="$slots.footer" class="section-footer">
      <slot name="footer" />
    </footer>
  </section>
</template>

<style scoped>
.section-card {
  display: flex;
  flex-direction: column;
  min-width: 0;
  background: var(--fx-surface);
  border: 1px solid var(--fx-line);
  border-radius: var(--fx-radius-lg);
  box-shadow: var(--fx-shadow-sm);
}

.section-card.accent {
  border-color: #f0cdb8;
  background:
    linear-gradient(180deg, rgba(255, 243, 235, 0.75), transparent 120px), var(--fx-surface);
}

.section-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding: 20px 22px 0;
}

.heading {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 0;
}

h2 {
  font-size: 18px;
}

.description {
  color: var(--fx-muted);
  font-size: 13.5px;
  max-width: 70ch;
}

.actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.section-body {
  padding: 18px 22px 22px;
  flex: 1;
}

.section-footer {
  padding: 14px 22px;
  border-top: 1px solid var(--fx-line);
  color: var(--fx-muted);
  font-size: 13px;
}

@media (max-width: 640px) {
  .section-header {
    flex-direction: column;
    padding: 18px 18px 0;
  }

  .section-body {
    padding: 16px 18px 20px;
  }

  .section-footer {
    padding: 12px 18px;
  }
}
</style>
