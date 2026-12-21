<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import SectionCard from '@/components/SectionCard.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  deletePublisherKey,
  getSigningPolicy,
  listPublisherKeys,
  registerPublisherKey,
  updateSigningPolicy,
  type RegisteredPublisherKey,
  type SigningPolicy,
} from '@/api/signing'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/format'

const auth = useAuthStore()

const policy = ref<SigningPolicy | null>(null)
const keys = ref<RegisteredPublisherKey[]>([])
const required = ref(false)
const allowedText = ref('')
const publisherId = ref('')
const publicKey = ref('')
const loading = ref(false)
const savingPolicy = ref(false)
const registering = ref(false)
const confirmingId = ref<string | null>(null)
const deletingId = ref<string | null>(null)
const error = ref<string | null>(null)
const message = ref<string | null>(null)

const visible = computed(() => auth.isAdmin)
const active = computed(
  () => (policy.value?.required ?? false) || (policy.value?.allowedPublishers.length ?? 0) > 0,
)

function applyPolicy(value: SigningPolicy): void {
  policy.value = value
  required.value = value.required
  allowedText.value = value.allowedPublishers.join('\n')
}

function parsePublishers(text: string): string[] {
  return text
    .split('\n')
    .map((line) => line.trim())
    .filter((line) => line.length > 0)
}

async function load(): Promise<void> {
  if (!visible.value) {
    return
  }
  loading.value = true
  error.value = null
  try {
    const [policyValue, keyList] = await Promise.all([getSigningPolicy(), listPublisherKeys()])
    applyPolicy(policyValue)
    keys.value = keyList
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Could not load the package signing settings.'
  } finally {
    loading.value = false
  }
}

async function savePolicy(): Promise<void> {
  savingPolicy.value = true
  error.value = null
  message.value = null
  try {
    applyPolicy(
      await updateSigningPolicy({
        required: required.value,
        allowedPublishers: parsePublishers(allowedText.value),
      }),
    )
    message.value = 'Package signing policy updated.'
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'The package signing policy could not be saved.'
  } finally {
    savingPolicy.value = false
  }
}

async function register(): Promise<void> {
  if (!publisherId.value.trim() || !publicKey.value.trim()) {
    error.value = 'A publisher id and a public key are required.'
    return
  }
  registering.value = true
  error.value = null
  message.value = null
  try {
    const registered = await registerPublisherKey(publisherId.value.trim(), publicKey.value.trim())
    publisherId.value = ''
    publicKey.value = ''
    message.value = `Publisher key "${registered.publisherId}" registered.`
    keys.value = await listPublisherKeys()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'The publisher key could not be registered.'
  } finally {
    registering.value = false
  }
}

function onDelete(key: RegisteredPublisherKey): void {
  if (confirmingId.value !== key.publisherId) {
    confirmingId.value = key.publisherId
    return
  }
  confirmingId.value = null
  void remove(key)
}

async function remove(key: RegisteredPublisherKey): Promise<void> {
  deletingId.value = key.publisherId
  error.value = null
  message.value = null
  try {
    await deletePublisherKey(key.publisherId)
    message.value = `Publisher key "${key.publisherId}" removed.`
    keys.value = await listPublisherKeys()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'The publisher key could not be removed.'
  } finally {
    deletingId.value = null
  }
}

onMounted(load)
</script>

<template>
  <SectionCard
    v-if="visible"
    title="Package signing"
    eyebrow="Governance"
    description="Require signed package imports and/or restrict them to approved publishers. Administrator-registered publisher public keys (Base64 X.509 SubjectPublicKeyInfo) are used to verify manifest signatures; built-in official packages are exempt."
  >
    <template #actions>
      <StatusBadge
        :tone="active ? 'success' : 'neutral'"
        :label="active ? 'Signing policy active' : 'Optional signatures'"
      />
    </template>

    <div v-if="loading" class="signing-loading" role="status">
      Loading the package signing settings…
    </div>

    <template v-else>
      <div v-if="error" class="signing-error" role="alert">{{ error }}</div>
      <p v-if="message" class="signing-message" role="status">{{ message }}</p>

      <div class="policy-row">
        <label class="policy-check">
          <input v-model="required" type="checkbox" aria-label="Require signed packages" />
          <span>Require signed packages</span>
        </label>
        <label class="policy-field">
          <span class="signing-label"
            >Allowed publishers (one per line, blank = any registered)</span
          >
          <textarea
            v-model="allowedText"
            class="signing-input fx-mono"
            rows="3"
            spellcheck="false"
            placeholder="com.acme.publishing"
            aria-label="Allowed publishers"
          />
        </label>
        <div class="policy-actions">
          <el-button type="primary" plain :loading="savingPolicy" @click="savePolicy">
            Save signing policy
          </el-button>
        </div>
      </div>

      <div class="publisher-block">
        <p class="signing-label">Register a publisher key</p>
        <div class="publisher-form">
          <input
            v-model="publisherId"
            class="signing-input fx-mono"
            placeholder="com.acme.publishing"
            aria-label="Publisher id"
          />
          <textarea
            v-model="publicKey"
            class="signing-input fx-mono"
            rows="2"
            spellcheck="false"
            placeholder="Base64 X.509 SubjectPublicKeyInfo"
            aria-label="Publisher public key"
          />
          <el-button type="primary" plain :loading="registering" @click="register">
            Register key
          </el-button>
        </div>
      </div>

      <ul v-if="keys.length" class="key-list">
        <li v-for="key in keys" :key="key.publisherId" class="key-row">
          <span class="fx-mono key-id">{{ key.publisherId }}</span>
          <span class="key-meta"
            >registered {{ formatDateTime(key.registeredAt) }} by {{ key.registeredBy }}</span
          >
          <span class="key-actions">
            <el-button
              v-if="confirmingId === key.publisherId"
              type="warning"
              size="small"
              :loading="deletingId === key.publisherId"
              @click="onDelete(key)"
            >
              Confirm remove
            </el-button>
            <el-button v-else plain size="small" @click="onDelete(key)">Remove</el-button>
            <el-button
              v-if="confirmingId === key.publisherId"
              plain
              size="small"
              @click="confirmingId = null"
            >
              Cancel
            </el-button>
          </span>
        </li>
      </ul>
      <p v-else class="signing-note">No publisher keys registered.</p>
    </template>
  </SectionCard>
</template>

<style scoped>
.signing-loading,
.signing-note {
  font-size: 13px;
  color: var(--fx-muted);
}

.signing-error {
  margin-bottom: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  border: 1px solid #f2cdc8;
  font-size: 12.5px;
  color: var(--fx-rust);
}

.signing-message {
  margin: 0 0 10px;
  font-size: 12.5px;
  color: var(--fx-moss);
}

.signing-label {
  font-size: 11px;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--fx-faint);
  font-weight: 600;
}

.policy-row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 16px;
}

.policy-check {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  padding-bottom: 8px;
}

.policy-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  flex: 1 1 320px;
}

.policy-actions {
  padding-bottom: 2px;
}

.signing-input {
  width: 100%;
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  font-size: 12px;
  color: inherit;
}

.publisher-block {
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px solid var(--fx-line);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.publisher-form {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: flex-start;
}

.publisher-form input {
  flex: 1 1 220px;
}

.publisher-form textarea {
  flex: 2 1 360px;
}

.key-list {
  margin: 14px 0 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
}

.key-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 0;
  border-top: 1px solid var(--fx-line);
  font-size: 12.5px;
  flex-wrap: wrap;
}

.key-id {
  font-weight: 580;
}

.key-meta {
  font-size: 11px;
  color: var(--fx-muted);
}

.key-actions {
  margin-left: auto;
  display: inline-flex;
  gap: 8px;
  align-items: center;
}
</style>
