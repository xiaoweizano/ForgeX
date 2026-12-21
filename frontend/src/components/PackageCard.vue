<script setup lang="ts">
import { computed } from 'vue'
import StatusBadge from '@/components/StatusBadge.vue'
import type { PackageMetadata, TrustLevel } from '@/api/catalog-types'

const props = defineProps<{
  title: string
  packageId: string
  version: string
  description: string
  trustLevel: TrustLevel
  chips: string[]
  installedVersions?: number
  updateAvailable?: boolean
  metadata?: PackageMetadata | null
  curated?: boolean
  reviewCount?: number | null
  averageRating?: number | null
}>()

const emit = defineEmits<{ 'show-versions': []; 'show-reviews': [] }>()

const deprecated = computed(() => Boolean(props.metadata?.deprecationStatus))
const deprecationLabel = computed(() => {
  const status = props.metadata?.deprecationStatus
  if (!status) {
    return ''
  }
  const replacement = props.metadata?.replacementId
  return replacement ? `${status.toUpperCase()} → ${replacement}` : status.toUpperCase()
})
const metaLine = computed(() => {
  const parts: string[] = []
  if (props.metadata?.publisherId) {
    parts.push(props.metadata.publisherId)
  }
  if (props.metadata?.license) {
    parts.push(props.metadata.license)
  }
  return parts.join(' · ')
})
const tags = computed(() => props.metadata?.tags ?? [])
const ratingLine = computed(() => {
  if (!props.reviewCount) {
    return ''
  }
  const average = props.averageRating != null ? props.averageRating.toFixed(1) : '—'
  return `★ ${average} (${props.reviewCount})`
})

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
      <span class="topline-badges">
        <StatusBadge v-if="curated" tone="success" label="Curated" />
        <StatusBadge v-if="deprecated" tone="danger" :label="deprecationLabel" />
        <StatusBadge v-if="updateAvailable" tone="warning" label="Update available" />
        <StatusBadge :tone="trustTone" :label="trustLabel" />
      </span>
    </div>
    <p class="package-id fx-mono">{{ packageId }}@{{ version }}</p>
    <p v-if="metaLine" class="package-meta fx-mono">{{ metaLine }}</p>
    <p v-if="ratingLine" class="rating-line">{{ ratingLine }}</p>
    <p v-if="deprecated && metadata?.deprecationMessage" class="deprecation-note">
      {{ metadata.deprecationMessage }}
    </p>
    <p class="description">{{ description }}</p>
    <ul v-if="tags.length" class="tag-chips" aria-label="Discovery tags">
      <li v-for="tag in tags" :key="tag" class="tag-chip fx-mono">#{{ tag }}</li>
    </ul>
    <ul v-if="chips.length" class="chips">
      <li v-for="chip in chips" :key="chip" class="chip">{{ chip }}</li>
    </ul>
    <footer v-if="$slots.footer || installedVersions" class="card-footer">
      <slot name="footer" />
      <button
        v-if="installedVersions"
        class="versions-link fx-mono"
        type="button"
        :aria-label="`Manage versions of ${packageId}`"
        @click="emit('show-versions')"
      >
        Versions ({{ installedVersions }})
      </button>
      <button
        class="reviews-link fx-mono"
        type="button"
        :aria-label="`Community reviews of ${packageId}`"
        @click="emit('show-reviews')"
      >
        Reviews ({{ reviewCount ?? 0 }})
      </button>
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

.topline-badges {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.versions-link {
  margin-left: auto;
  border: 1px solid var(--fx-line);
  border-radius: 999px;
  background: var(--fx-surface-strong);
  color: var(--fx-ink-soft);
  font-size: 10px;
  padding: 4px 10px;
  cursor: pointer;
}

.versions-link:hover {
  border-color: var(--fx-ember);
  color: var(--fx-ink);
}

.rating-line {
  font-size: 11px;
  color: var(--fx-rust);
}

.reviews-link {
  border: 1px solid var(--fx-line);
  border-radius: 999px;
  background: var(--fx-surface-strong);
  color: var(--fx-ink-soft);
  font-size: 10px;
  padding: 4px 10px;
  cursor: pointer;
}

.reviews-link:hover {
  border-color: var(--fx-ember);
  color: var(--fx-ink);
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

.package-meta {
  font-size: 10.5px;
  color: var(--fx-faint);
  overflow-wrap: anywhere;
}

.deprecation-note {
  font-size: 11.5px;
  color: var(--fx-rust);
  line-height: 1.45;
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

.tag-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
}

.tag-chip {
  font-size: 10px;
  letter-spacing: 0.02em;
  padding: 2px 6px;
  border-radius: 999px;
  border: 1px solid var(--fx-line);
  background: transparent;
  color: var(--fx-muted);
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
