<script setup lang="ts">
import { computed } from 'vue'
import type { GenerationPreview } from '@/api/generation-types'

const props = defineProps<{ preview: GenerationPreview }>()

function fileContent(path: string): string {
  const entry = props.preview.tree.find((item) => item.path === path)
  if (!entry?.content) {
    return ''
  }
  return entry.truncated ? `${entry.content}\n… (truncated)` : entry.content
}

const paths = computed(() => props.preview.tree.map((item) => item.path))
</script>

<template>
  <div>
    <h4 class="preview-heading">Preview · {{ preview.files.length }} files</h4>
    <ul class="file-list">
      <li
        v-for="path in paths"
        :key="path"
        class="file-item"
        :class="{ 'has-content': fileContent(path) }"
      >
        <details v-if="fileContent(path)">
          <summary class="fx-mono">{{ path }}</summary>
          <pre class="file-preview">{{ fileContent(path) }}</pre>
        </details>
        <span v-else class="fx-mono">{{ path }}</span>
      </li>
    </ul>
    <p class="build-command fx-mono">$ {{ preview.buildCommand.join(' ') }}</p>
  </div>
</template>

<style scoped>
.preview-heading {
  margin-top: 4px;
  font-size: 12px;
  text-transform: uppercase;
  letter-spacing: 0.06em;
  color: var(--fx-faint);
}

.file-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 11.5px;
}

.file-item span,
.file-item summary {
  padding: 4px 6px;
  border-radius: 5px;
}

.file-item.has-content summary {
  cursor: pointer;
  color: var(--fx-sky);
  background: var(--fx-sky-soft);
}

.file-item span {
  color: var(--fx-ink-soft);
}

.file-preview {
  margin: 6px 0 6px 10px;
  padding: 10px;
  border-radius: 8px;
  background: var(--fx-surface-muted);
  border: 1px solid var(--fx-line);
  font-size: 10.5px;
  line-height: 1.5;
  max-height: 260px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-word;
}

.build-command {
  margin-top: 8px;
  font-size: 11px;
  color: var(--fx-muted);
}
</style>
