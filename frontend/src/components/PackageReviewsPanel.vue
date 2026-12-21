<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useAuthStore } from '@/stores/auth'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  deleteOwnReview,
  listReviews,
  moderateReview,
  saveReview,
  type CommunityReview,
} from '@/api/reviews'
import { formatDateTime } from '@/utils/format'

const props = defineProps<{
  type: 'provider' | 'template'
  typeLabel: string
  packageId: string
  title: string
}>()

const emit = defineEmits<{ closed: []; changed: [id: string] }>()

const auth = useAuthStore()
const page = ref<{ items: CommunityReview[]; summary: { count: number; averageRating?: number | null } } | null>(
  null,
)
const loading = ref(false)
const error = ref<{ code: string; message: string } | null>(null)
const actingReviewId = ref<string | null>(null)

const rating = ref<number>(5)
const comment = ref('')
const saving = ref(false)
const confirmingRemoval = ref<string | null>(null)

const ownReview = computed(
  () => page.value?.items.find((item) => item.author === auth.username) ?? null,
)

watch(
  () => props.packageId,
  () => {
    confirmingRemoval.value = null
    void load()
  },
  { immediate: true },
)

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    page.value = await listReviews(props.type, props.packageId)
    if (ownReview.value) {
      rating.value = ownReview.value.rating
      comment.value = ownReview.value.comment
    }
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'Could not load reviews.',
    }
  } finally {
    loading.value = false
  }
}

async function submit(): Promise<void> {
  saving.value = true
  error.value = null
  try {
    await saveReview(props.type, props.packageId, rating.value, comment.value.trim())
    confirmingRemoval.value = null
    await load()
    emit('changed', props.packageId)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'Saving the review failed.',
    }
  } finally {
    saving.value = false
  }
}

async function removeOwn(): Promise<void> {
  error.value = null
  try {
    await deleteOwnReview(props.type, props.packageId)
    rating.value = 5
    comment.value = ''
    await load()
    emit('changed', props.packageId)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'Removing your review failed.',
    }
  }
}

async function moderate(review: CommunityReview): Promise<void> {  if (confirmingRemoval.value !== review.id) {
    confirmingRemoval.value = review.id
    return
  }
  actingReviewId.value = review.id
  error.value = null
  try {
    await moderateReview(review.id)
    confirmingRemoval.value = null
    await load()
    emit('changed', props.packageId)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = {
      code: apiError.code ?? 'UNKNOWN',
      message: apiError.message ?? 'The review could not be removed.',
    }
  } finally {
    actingReviewId.value = null
  }
}

function editReview(review: CommunityReview): void {
  rating.value = review.rating
  comment.value = review.comment
}

function close(): void {
  confirmingRemoval.value = null
  emit('closed')
}

const summaryLine = computed(() => {
  const summary = page.value?.summary
  if (!summary || summary.count === 0) {
    return 'No reviews yet.'
  }
  const average = summary.averageRating != null ? summary.averageRating.toFixed(1) : '—'
  return `★ ${average} · ${summary.count} ${summary.count === 1 ? 'review' : 'reviews'}`
})
</script>

<template>
  <section class="reviews-panel" :aria-label="`Community reviews of ${title}`">
    <header class="panel-head">
      <div class="panel-copy">
        <p class="fx-eyebrow">Community reviews</p>
        <p class="panel-title">
          {{ title }} <span class="fx-mono package-id">{{ packageId }}</span>
        </p>
        <p class="panel-note">{{ summaryLine }} Ratings are advisory feedback only — they never
          change a package's trust level or bypass resolver and policy checks.</p>
      </div>
      <el-button plain @click="close">Close</el-button>
    </header>

    <div v-if="error" class="panel-error" role="alert">
      <StatusBadge tone="danger" :label="error.code" />
      <p>{{ error.message }}</p>
    </div>

    <div v-if="loading" class="panel-loading" role="status">Loading reviews…</div>

    <ul v-else-if="page && page.items.length" class="review-list">
      <li v-for="review in page.items" :key="review.id" class="review-row">
        <div class="review-main">
          <p class="review-head">
            <span class="review-author">{{ review.author }}</span>
            <span class="review-stars" :aria-label="`Rated ${review.rating} of 5`">
              {{ '★'.repeat(review.rating) }}{{ '☆'.repeat(5 - review.rating) }}
            </span>
            <span class="review-date">{{ formatDateTime(review.updatedAt) }}</span>
            <span v-if="review.author === auth.username" class="review-own-note">your review</span>
          </p>
          <p v-if="review.comment" class="review-comment">{{ review.comment }}</p>
        </div>
        <span class="review-actions">
          <el-button plain size="small" @click="editReview(review)">
            Edit
          </el-button>
          <el-button
            v-if="auth.isAdmin"
            :type="confirmingRemoval === review.id ? 'danger' : 'warning'"
            size="small"
            :loading="actingReviewId === review.id"
            @click="moderate(review)"
          >
            {{ confirmingRemoval === review.id ? 'Confirm remove' : 'Remove' }}
          </el-button>
        </span>
      </li>
    </ul>

    <p v-else-if="!loading && !error" class="panel-empty">No reviews yet.</p>

    <form class="review-form" @submit.prevent="submit">
      <p class="form-title">{{ ownReview ? 'Update your review' : 'Write a review' }}</p>
      <div class="form-row">
        <label class="rating-label" for="review-rating">Rating</label>
        <select id="review-rating" v-model.number="rating" class="rating-select">
          <option :value="5">5 — Excellent</option>
          <option :value="4">4 — Good</option>
          <option :value="3">3 — Fair</option>
          <option :value="2">2 — Poor</option>
          <option :value="1">1 — Bad</option>
        </select>
        <textarea
          v-model="comment"
          class="comment-input"
          rows="2"
          maxlength="1000"
          placeholder="Optional comment (max 1000 characters)"
          aria-label="Review comment"
        ></textarea>
        <el-button type="primary" native-type="submit" :loading="saving">
          {{ ownReview ? 'Update review' : 'Submit review' }}
        </el-button>
        <el-button v-if="ownReview" plain @click="removeOwn">Delete my review</el-button>
      </div>
    </form>
  </section>
</template>

<style scoped>
.reviews-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px 18px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
}

.panel-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
}

.panel-copy {
  max-width: 72ch;
}

.panel-title {
  font-size: 14px;
  font-weight: 620;
  margin-top: 2px;
}

.package-id {
  margin-left: 6px;
  font-size: 11px;
  color: var(--fx-muted);
  font-weight: 400;
}

.panel-note {
  margin-top: 5px;
  font-size: 12px;
  color: var(--fx-muted);
  line-height: 1.5;
}

.panel-error {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  border: 1px solid #f2cdc8;
  font-size: 12px;
  color: var(--fx-rust);
  flex-wrap: wrap;
}

.panel-loading,
.panel-empty {
  font-size: 12.5px;
  color: var(--fx-muted);
}

.review-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.review-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 8px 10px;
  border: 1px solid var(--fx-line);
  border-radius: 8px;
  background: var(--fx-surface-muted);
}

.review-main {
  min-width: 0;
  flex: 1;
}

.review-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  flex-wrap: wrap;
}

.review-author {
  font-size: 12px;
  font-weight: 620;
}

.review-stars {
  font-size: 11px;
  color: var(--fx-ember);
  letter-spacing: 0.1em;
}

.review-date {
  font-size: 10.5px;
  color: var(--fx-muted);
}

.review-own-note {
  font-size: 10px;
  color: var(--fx-moss);
}

.review-comment {
  margin-top: 3px;
  font-size: 12.5px;
  line-height: 1.5;
  color: var(--fx-ink-soft);
  overflow-wrap: anywhere;
}

.review-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.review-form {
  padding-top: 10px;
  border-top: 1px dashed var(--fx-line);
}

.form-title {
  font-size: 12px;
  font-weight: 620;
}

.form-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.rating-label {
  font-size: 11px;
  color: var(--fx-muted);
}

.rating-select {
  padding: 6px 8px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  color: inherit;
}

.comment-input {
  flex: 1 1 260px;
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  color: inherit;
  resize: vertical;
}

.comment-input:focus-visible,
.rating-select:focus-visible {
  outline: 2px solid var(--fx-ember);
  outline-offset: 1px;
}
</style>
