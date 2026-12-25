<script setup lang="ts">
import type { TemplateMigration } from '@/api/generation-types'

/** Advisory migration recipes surfaced by regenerate and upgrade previews; never executed. */
defineProps<{ migrations: TemplateMigration[] }>()
</script>

<template>
  <div v-if="migrations.length" class="regenerate-note">
    <p><strong>Template migration notes</strong> (advisory, never applied automatically):</p>
    <ul>
      <li v-for="migration in migrations" :key="migration.fromRange + '->' + migration.toRange">
        <span class="fx-mono">{{ migration.fromRange }} → {{ migration.toRange }}</span
        >:
        {{ migration.notes }}
        <span v-if="migration.renamedFiles.length">
          · renamed:
          {{ migration.renamedFiles.map((item) => item.from + ' → ' + item.to).join(', ') }}
        </span>
        <span v-if="migration.removedFiles.length">
          · removed: {{ migration.removedFiles.join(', ') }}
        </span>
        <span v-if="migration.newParameters.length">
          · new parameters: {{ migration.newParameters.map((item) => item.name).join(', ') }}
        </span>
      </li>
    </ul>
  </div>
</template>
