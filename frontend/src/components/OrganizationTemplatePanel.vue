<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import SectionCard from '@/components/SectionCard.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  getOrganizationTemplate,
  updateOrganizationTemplate,
  type OrganizationTemplateFile,
} from '@/api/system'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const files = ref<OrganizationTemplateFile[]>([])
const loading = ref(false)
const saving = ref(false)
const error = ref<string | null>(null)
const message = ref<string | null>(null)

const visible = computed(() => auth.isAdmin)
const active = computed(() => (files.value ?? []).length > 0)

async function load(): Promise<void> {
  if (!visible.value) {
    return
  }
  loading.value = true
  error.value = null
  try {
    files.value = (await getOrganizationTemplate()) ?? []
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Could not load the organization template.'
  } finally {
    loading.value = false
  }
}

function addFile(): void {
  files.value.push({ path: '', content: '' })
}

function removeFile(index: number): void {
  files.value.splice(index, 1)
}

async function save(): Promise<void> {
  saving.value = true
  error.value = null
  message.value = null
  try {
    files.value =
      (await updateOrganizationTemplate(
        files.value.map((file) => ({ path: file.path.trim(), content: file.content })),
      )) ?? []
    message.value = 'Organization template updated.'
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'The organization template could not be saved.'
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <SectionCard
    v-if="visible"
    title="Organization template files"
    eyebrow="Governance"
    description="Custom files every generated project receives (standard CODEOWNERS, license notes, org README fragments…). Content is a restricted FreeMarker template with the project model (${project.artifactId}, ${project.groupId}, …) and must not collide with template/provider outputs — collisions block the plan."
  >
    <template #actions>
      <StatusBadge
        :tone="active ? 'success' : 'neutral'"
        :label="active ? `${files.length} file(s)` : 'No files'"
      />
    </template>

    <div v-if="loading" class="orgtpl-loading" role="status">
      Loading the organization template…
    </div>

    <template v-else>
      <div v-if="error" class="orgtpl-error" role="alert">{{ error }}</div>
      <p v-if="message" class="orgtpl-message" role="status">{{ message }}</p>

      <ul class="file-list">
        <li v-for="(file, index) in files" :key="index" class="file-row">
          <input
            v-model="file.path"
            class="orgtpl-input fx-mono file-path"
            placeholder="docs/CODEOWNERS"
            :aria-label="`Organization file ${index + 1} path`"
          />
          <textarea
            v-model="file.content"
            class="orgtpl-input file-content"
            rows="3"
            spellcheck="false"
            :aria-label="`Organization file ${index + 1} content`"
          />
          <el-button plain size="small" type="warning" @click="removeFile(index)">
            Remove
          </el-button>
        </li>
      </ul>
      <el-button plain size="small" @click="addFile">Add file</el-button>

      <footer class="orgtpl-footer">
        <p class="orgtpl-note">
          Paths are project-relative and safe (no <code class="fx-mono">..</code>, no leading
          slash). Each file is limited to 32 768 characters; 20 files total. Empty list removes the
          template.
        </p>
        <el-button type="primary" plain :loading="saving" @click="save">
          Save organization template
        </el-button>
      </footer>
    </template>
  </SectionCard>
</template>

<style scoped>
.orgtpl-loading {
  font-size: 13px;
  color: var(--fx-muted);
}

.orgtpl-error {
  margin-bottom: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  border: 1px solid #f2cdc8;
  font-size: 12.5px;
  color: var(--fx-rust);
}

.orgtpl-message {
  margin: 0 0 10px;
  font-size: 12.5px;
  color: var(--fx-moss);
}

.file-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.file-row {
  display: grid;
  grid-template-columns: minmax(200px, 1fr) 2fr auto;
  gap: 10px;
  align-items: start;
  border-bottom: 1px solid var(--fx-line);
  padding-bottom: 12px;
}

.orgtpl-input {
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font-size: 12px;
  color: inherit;
  resize: vertical;
  width: 100%;
}

.file-content {
  font-size: 12px;
}

.orgtpl-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-top: 14px;
  flex-wrap: wrap;
}

.orgtpl-note {
  margin: 0;
  max-width: 78ch;
  font-size: 12px;
  color: var(--fx-muted);
  line-height: 1.5;
}

@media (max-width: 800px) {
  .file-row {
    grid-template-columns: 1fr;
  }
}
</style>
