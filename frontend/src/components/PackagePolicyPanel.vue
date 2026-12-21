<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import SectionCard from '@/components/SectionCard.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { getPackagePolicy, getPolicyReport, updatePackagePolicy } from '@/api/system'
import type { PackagePolicy, PolicyReport } from '@/api/system'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const policy = ref<PackagePolicy | null>(null)
const report = ref<PolicyReport | null>(null)
const providers = ref('')
const templates = ref('')
const dependencies = ref('')
const licenses = ref('')
const loading = ref(false)
const saving = ref(false)
const error = ref<string | null>(null)
const saved = ref(false)

const visible = computed(() => auth.isAdmin)
const active = computed(() => policy.value?.enabled ?? false)
const summaryRows = computed(() => {
  if (!report.value) {
    return []
  }
  const row = (label: string, summary: PolicyReport['providers']) => ({
    label,
    blocked: summary.blocked,
    text: `${label} ${summary.approved}/${summary.total} approved${summary.blocked ? ` · ${summary.blocked} blocked` : ''}`,
  })
  return [
    row('Providers', report.value.providers),
    row('Templates', report.value.templates),
    row('Dependencies', report.value.dependencies),
  ]
})

function toText(entries: Record<string, string>): string {
  return Object.entries(entries)
    .map(([id, range]) => `${id} ${range}`)
    .join('\n')
}

function parseText(text: string): Record<string, string> {
  const entries: Record<string, string> = {}
  for (const line of text.split('\n')) {
    const trimmed = line.trim()
    if (!trimmed) {
      continue
    }
    const parts = trimmed.split(/\s+/)
    const id = parts[0]
    const range = parts.length > 1 ? parts.slice(1).join(' ') : '*'
    if (id) {
      entries[id] = range
    }
  }
  return entries
}

function parseList(text: string): string[] {
  return text
    .split('\n')
    .map((line) => line.trim())
    .filter((line) => line.length > 0)
}

function apply(policyValue: PackagePolicy): void {
  policy.value = policyValue
  providers.value = toText(policyValue.providers)
  templates.value = toText(policyValue.templates)
  dependencies.value = toText(policyValue.dependencies)
  licenses.value = policyValue.allowedLicenses.join('\n')
}

async function loadReport(): Promise<void> {
  try {
    report.value = await getPolicyReport()
  } catch {
    report.value = null
  }
}

async function load(): Promise<void> {
  if (!visible.value) {
    return
  }
  loading.value = true
  error.value = null
  try {
    apply(await getPackagePolicy())
    await loadReport()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Could not load the package policy.'
  } finally {
    loading.value = false
  }
}

async function save(): Promise<void> {
  saving.value = true
  error.value = null
  saved.value = false
  try {
    apply(
      await updatePackagePolicy({
        providers: parseText(providers.value),
        templates: parseText(templates.value),
        dependencies: parseText(dependencies.value),
        allowedLicenses: parseList(licenses.value),
      }),
    )
    await loadReport()
    saved.value = true
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'The package policy could not be saved.'
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <SectionCard
    v-if="visible"
    title="Approved package policy"
    eyebrow="Organization"
    description="Allowlist the providers, templates and catalogued dependencies (with version ranges) that resolutions may use, and the licenses you accept. An empty list leaves that dimension unrestricted; the resolver blocks unapproved selections with TEMPLATE_NOT_APPROVED / PROVIDER_NOT_APPROVED / DEPENDENCY_NOT_APPROVED / LICENSE_NOT_APPROVED diagnostics."
  >
    <template #actions>
      <StatusBadge
        :tone="active ? 'success' : 'neutral'"
        :label="active ? 'Policy active' : 'No policy'"
      />
    </template>

    <div v-if="loading" class="policy-loading" role="status">Loading the package policy…</div>

    <template v-else>
      <div v-if="error" class="policy-error" role="alert">{{ error }}</div>

      <div class="policy-columns">
        <label class="policy-field">
          <span class="policy-label">Providers</span>
          <textarea
            v-model="providers"
            class="policy-input"
            rows="5"
            spellcheck="false"
            placeholder="org.forgex.auth.sa-token ^1.0.0"
            aria-label="Approved provider packages, one per line"
          />
        </label>
        <label class="policy-field">
          <span class="policy-label">Templates</span>
          <textarea
            v-model="templates"
            class="policy-input"
            rows="5"
            spellcheck="false"
            placeholder="org.forgex.template.spring-boot-web 1.x"
            aria-label="Approved template packages, one per line"
          />
        </label>
        <label class="policy-field">
          <span class="policy-label">Dependencies (catalog keys)</span>
          <textarea
            v-model="dependencies"
            class="policy-input"
            rows="5"
            spellcheck="false"
            placeholder="spring-boot-starter-web 3.5.x"
            aria-label="Approved catalog dependencies, one per line"
          />
        </label>
        <label class="policy-field">
          <span class="policy-label">Allowed licenses</span>
          <textarea
            v-model="licenses"
            class="policy-input"
            rows="5"
            spellcheck="false"
            placeholder="Apache-2.0"
            aria-label="Allowed licenses, one per line"
          />
        </label>
      </div>

      <footer class="policy-footer">
        <p class="policy-note">
          One entry per line: <code class="fx-mono">&lt;package-id&gt; &lt;version-range&gt;</code>.
          Ranges accept <code class="fx-mono">*</code>, exact versions, wildcards,
          <code class="fx-mono">^</code>, <code class="fx-mono">~</code> and comparator sets; a bare
          package id means <code class="fx-mono">*</code>. Licenses are SPDX identifiers, one per
          line; dependencies use their compatibility-catalog key.
        </p>
        <div class="policy-actions">
          <span v-if="saved" class="policy-saved" role="status">Saved.</span>
          <el-button type="primary" plain :loading="saving" @click="save">Save policy</el-button>
        </div>
      </footer>

      <section v-if="report" class="policy-report" aria-label="Policy compliance report">
        <div class="report-head">
          <span class="policy-label">Compliance report</span>
          <span class="fx-mono report-meta">
            catalog {{ report.catalogVersion }} · {{ report.violations.length }} violations
          </span>
        </div>
        <div class="report-summaries">
          <StatusBadge
            v-for="row in summaryRows"
            :key="row.label"
            :tone="row.blocked ? 'warning' : 'success'"
            :label="row.text"
          />
        </div>
        <ul v-if="report.violations.length" class="report-violations">
          <li
            v-for="item in report.violations"
            :key="item.kind + ':' + item.id + ':' + item.version"
            class="violation-row"
          >
            <span class="fx-mono violation-kind">{{ item.kind }}</span>
            <span class="violation-id">{{ item.id }}@{{ item.version }}</span>
            <span v-if="item.license" class="fx-mono violation-license">{{ item.license }}</span>
            <StatusBadge tone="warning" :label="item.code ?? 'BLOCKED'" />
            <span class="violation-reason">{{ item.reason }}</span>
          </li>
        </ul>
        <p v-else class="policy-note">
          No policy violations among enabled packages and catalog dependencies.
        </p>
      </section>
    </template>
  </SectionCard>
</template>

<style scoped>
.policy-loading {
  font-size: 13px;
  color: var(--fx-muted);
}

.policy-error {
  margin-bottom: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  border: 1px solid #f2cdc8;
  font-size: 12.5px;
  color: var(--fx-rust);
}

.policy-columns {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.policy-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.policy-label {
  font-size: 11px;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--fx-faint);
  font-weight: 600;
}

.policy-input {
  min-height: 110px;
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font-family: var(--fx-mono);
  font-size: 12px;
  color: inherit;
  resize: vertical;
}

.policy-input:focus-visible {
  outline: 2px solid var(--fx-ember);
  outline-offset: 1px;
}

.policy-footer {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  margin-top: 14px;
  flex-wrap: wrap;
}

.policy-note {
  max-width: 72ch;
  margin: 0;
  font-size: 12px;
  color: var(--fx-muted);
  line-height: 1.5;
}

.policy-actions {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.policy-saved {
  font-size: 12px;
  color: var(--fx-moss);
}

.policy-report {
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px solid var(--fx-line);
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.report-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.report-meta {
  font-size: 11px;
  color: var(--fx-muted);
}

.report-summaries {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.report-violations {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  max-height: 260px;
  overflow-y: auto;
}

.violation-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 0;
  border-top: 1px solid var(--fx-line);
  font-size: 12px;
  flex-wrap: wrap;
}

.violation-kind {
  font-size: 10px;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--fx-faint);
  min-width: 72px;
}

.violation-id {
  font-weight: 560;
}

.violation-license {
  font-size: 11px;
  color: var(--fx-muted);
}

.violation-reason {
  color: var(--fx-muted);
  flex: 1 1 260px;
}

@media (max-width: 800px) {
  .policy-columns {
    grid-template-columns: 1fr;
  }
}
</style>
