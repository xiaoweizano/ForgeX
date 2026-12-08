<script setup lang="ts">
import { ArrowRight } from '@element-plus/icons-vue'
import { RouterLink } from 'vue-router'
import StatusBadge from '@/components/StatusBadge.vue'

defineProps<{
  eyebrow: string
  title: string
  description: string
  sprint: string
  bullets: string[]
}>()
</script>

<template>
  <div class="planned-page">
    <section class="planned-hero">
      <div class="hero-copy">
        <div class="hero-topline">
          <p class="fx-eyebrow">{{ eyebrow }}</p>
          <StatusBadge tone="planned" :label="`Planned · ${sprint}`" />
        </div>
        <h2>{{ title }}</h2>
        <p class="lede">{{ description }}</p>
        <div class="hero-actions">
          <RouterLink to="/" class="back-link">
            Back to overview
            <el-icon :size="14"><ArrowRight /></el-icon>
          </RouterLink>
        </div>
      </div>

      <div class="blueprint" aria-hidden="true">
        <div class="blueprint-grid" />
        <div class="blueprint-card c1">
          <span class="tag">template</span>
          <span class="line w70" />
          <span class="line w45" />
        </div>
        <div class="blueprint-card c2">
          <span class="tag ember">capability</span>
          <span class="line w55" />
          <span class="line w80" />
          <span class="line w35" />
        </div>
        <div class="blueprint-card c3">
          <span class="tag amber">provider</span>
          <span class="line w60" />
          <span class="line w40" />
        </div>
        <svg class="connector" viewBox="0 0 320 200" fill="none">
          <path d="M70 55 C 130 55, 120 100, 175 100" stroke="#c9c3b6" stroke-dasharray="4 4" />
          <path d="M155 145 C 200 145, 190 110, 235 110" stroke="#c9c3b6" stroke-dasharray="4 4" />
        </svg>
      </div>
    </section>

    <section class="planned-body">
      <div class="scope-card">
        <p class="fx-eyebrow">Intended scope</p>
        <ul class="scope-list">
          <li v-for="bullet in bullets" :key="bullet">
            <span class="bullet-marker" aria-hidden="true" />
            <span>{{ bullet }}</span>
          </li>
        </ul>
      </div>
      <aside class="guardrail-card">
        <p class="fx-eyebrow">Architecture guardrail</p>
        <p class="guardrail-copy">
          The Web UI configures and previews. Compatibility, dependency resolution, file composition
          and rendering stay in the backend core and are exposed through typed APIs.
        </p>
        <p class="guardrail-meta fx-mono">backend-authoritative · deterministic output</p>
      </aside>
    </section>
  </div>
</template>

<style scoped>
.planned-page {
  display: flex;
  flex-direction: column;
  gap: 22px;
}

.planned-hero {
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(300px, 0.95fr);
  gap: 30px;
  align-items: stretch;
  padding: 34px;
  border: 1px solid var(--fx-line);
  border-radius: var(--fx-radius-lg);
  background:
    linear-gradient(120deg, rgba(255, 255, 255, 0.97), rgba(250, 246, 240, 0.93)), var(--fx-surface);
  box-shadow: var(--fx-shadow);
  overflow: hidden;
}

.hero-copy {
  display: flex;
  flex-direction: column;
  gap: 14px;
  align-items: flex-start;
  justify-content: center;
}

.hero-topline {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

h2 {
  font-size: clamp(28px, 3.2vw, 42px);
  letter-spacing: -0.035em;
  max-width: 16ch;
}

.lede {
  max-width: 58ch;
  color: var(--fx-ink-soft);
  font-size: 15px;
  line-height: 1.65;
}

.hero-actions {
  margin-top: 8px;
}

.back-link {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 13px;
  font-weight: 600;
  color: var(--fx-ember);
}

.back-link:hover {
  color: var(--fx-ember-strong);
}

.blueprint {
  position: relative;
  min-height: 270px;
  border-radius: 14px;
  border: 1px solid var(--fx-line);
  background: #f7f4ee;
  overflow: hidden;
}

.blueprint-grid {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(23, 25, 30, 0.045) 1px, transparent 1px),
    linear-gradient(90deg, rgba(23, 25, 30, 0.045) 1px, transparent 1px);
  background-size: 24px 24px;
  mask-image: radial-gradient(circle at 50% 50%, black, transparent 92%);
}

.blueprint-card {
  position: absolute;
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 142px;
  padding: 12px;
  border-radius: 9px;
  background: var(--fx-surface);
  border: 1px solid var(--fx-line);
  box-shadow: var(--fx-shadow-sm);
}

.c1 {
  top: 26px;
  left: 22px;
  transform: rotate(-2deg);
}

.c2 {
  top: 96px;
  left: 92px;
  transform: rotate(1.3deg);
}

.c3 {
  top: 174px;
  left: 168px;
  transform: rotate(-1deg);
}

.tag {
  align-self: flex-start;
  font-family: var(--fx-mono);
  font-size: 9px;
  letter-spacing: 0.08em;
  text-transform: uppercase;
  padding: 2px 5px;
  border-radius: 4px;
  color: var(--fx-sky);
  background: var(--fx-sky-soft);
}

.tag.ember {
  color: var(--fx-ember);
  background: var(--fx-ember-soft);
}

.tag.amber {
  color: var(--fx-amber);
  background: var(--fx-amber-soft);
}

.line {
  display: block;
  height: 5px;
  border-radius: 3px;
  background: #e9e5dd;
}

.w35 {
  width: 35%;
}
.w40 {
  width: 40%;
}
.w45 {
  width: 45%;
}
.w55 {
  width: 55%;
}
.w60 {
  width: 60%;
}
.w70 {
  width: 70%;
}
.w80 {
  width: 80%;
}

.connector {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  opacity: 0.8;
}

.planned-body {
  display: grid;
  grid-template-columns: minmax(0, 1.2fr) minmax(260px, 0.8fr);
  gap: 22px;
}

.scope-card,
.guardrail-card {
  padding: 24px;
  border-radius: var(--fx-radius-lg);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
}

.scope-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
  margin-top: 16px;
}

.scope-list li {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  color: var(--fx-ink-soft);
  font-size: 14px;
  line-height: 1.55;
}

.bullet-marker {
  width: 7px;
  height: 7px;
  margin-top: 8px;
  flex: 0 0 auto;
  border-radius: 2px;
  background: var(--fx-ember);
  transform: rotate(45deg);
}

.guardrail-card {
  background: var(--fx-surface-muted);
  border-style: dashed;
}

.guardrail-copy {
  margin-top: 12px;
  color: var(--fx-ink-soft);
  font-size: 13.5px;
  line-height: 1.65;
}

.guardrail-meta {
  margin-top: 20px;
  font-size: 10px;
  letter-spacing: 0.05em;
  color: var(--fx-faint);
}

@media (max-width: 1100px) {
  .planned-hero {
    grid-template-columns: 1fr;
    padding: 26px;
  }

  .blueprint {
    min-height: 240px;
  }

  .planned-body {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 560px) {
  .planned-hero {
    padding: 20px;
  }

  .blueprint {
    display: none;
  }
}
</style>
