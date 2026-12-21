<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import SectionCard from '@/components/SectionCard.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { getOidcConfig, updateOidcConfig, type OidcConfig } from '@/api/auth'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const loading = ref(false)
const saving = ref(false)
const error = ref<string | null>(null)
const message = ref<string | null>(null)
const secretConfigured = ref(false)

const form = reactive<OidcConfig>({
  enabled: false,
  issuer: '',
  clientId: '',
  authorizationEndpoint: '',
  tokenEndpoint: '',
  jwksUri: '',
  usernameClaim: 'preferred_username',
  defaultRole: 'MEMBER',
  autoProvision: true,
  redirectUri: '',
})

const visible = computed(() => auth.isAdmin)

function apply(config: OidcConfig): void {
  form.enabled = config.enabled
  form.issuer = config.issuer
  form.clientId = config.clientId
  form.authorizationEndpoint = config.authorizationEndpoint
  form.tokenEndpoint = config.tokenEndpoint
  form.jwksUri = config.jwksUri
  form.usernameClaim = config.usernameClaim || 'preferred_username'
  form.defaultRole = config.defaultRole
  form.autoProvision = config.autoProvision
  form.redirectUri = config.redirectUri
  secretConfigured.value = Boolean(config.clientSecretConfigured)
}

async function load(): Promise<void> {
  if (!visible.value) {
    return
  }
  loading.value = true
  error.value = null
  try {
    apply(await getOidcConfig())
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Could not load the OIDC configuration.'
  } finally {
    loading.value = false
  }
}

async function save(): Promise<void> {
  saving.value = true
  error.value = null
  message.value = null
  try {
    apply(
      await updateOidcConfig({
        enabled: form.enabled,
        issuer: form.issuer.trim(),
        clientId: form.clientId.trim(),
        authorizationEndpoint: form.authorizationEndpoint.trim(),
        tokenEndpoint: form.tokenEndpoint.trim(),
        jwksUri: form.jwksUri.trim(),
        usernameClaim: form.usernameClaim.trim(),
        defaultRole: form.defaultRole,
        autoProvision: form.autoProvision,
        redirectUri: form.redirectUri.trim(),
      }),
    )
    message.value = 'OIDC single sign-on updated.'
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'The OIDC configuration could not be saved.'
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <SectionCard
    v-if="visible"
    title="Single sign-on (OIDC)"
    eyebrow="Governance"
    description="Let users sign in through an OpenID Connect identity provider (authorization-code flow). The client secret is never stored here — configure it with the forgex.security.oidc-client-secret environment variable."
  >
    <template #actions>
      <StatusBadge
        :tone="form.enabled ? 'success' : 'neutral'"
        :label="form.enabled ? 'OIDC enabled' : 'OIDC disabled'"
      />
    </template>

    <div v-if="loading" class="oidc-loading" role="status">Loading the OIDC configuration…</div>

    <template v-else>
      <div v-if="error" class="oidc-error" role="alert">{{ error }}</div>
      <p v-if="message" class="oidc-message" role="status">{{ message }}</p>

      <div class="oidc-grid">
        <label class="oidc-check">
          <input v-model="form.enabled" type="checkbox" aria-label="Enable OIDC" />
          <span>Enable OIDC single sign-on</span>
        </label>
        <label class="oidc-check">
          <input
            v-model="form.autoProvision"
            type="checkbox"
            aria-label="Auto-provision accounts"
          />
          <span>Auto-provision accounts on first sign-in</span>
        </label>
        <label class="oidc-field">
          <span class="oidc-label">Issuer</span>
          <input v-model="form.issuer" class="oidc-input fx-mono" aria-label="OIDC issuer" />
        </label>
        <label class="oidc-field">
          <span class="oidc-label">Client id</span>
          <input v-model="form.clientId" class="oidc-input fx-mono" aria-label="OIDC client id" />
        </label>
        <label class="oidc-field oidc-wide">
          <span class="oidc-label">Authorization endpoint</span>
          <input
            v-model="form.authorizationEndpoint"
            class="oidc-input fx-mono"
            aria-label="OIDC authorization endpoint"
          />
        </label>
        <label class="oidc-field oidc-wide">
          <span class="oidc-label">Token endpoint</span>
          <input
            v-model="form.tokenEndpoint"
            class="oidc-input fx-mono"
            aria-label="OIDC token endpoint"
          />
        </label>
        <label class="oidc-field oidc-wide">
          <span class="oidc-label">JWKS URI</span>
          <input v-model="form.jwksUri" class="oidc-input fx-mono" aria-label="OIDC JWKS URI" />
        </label>
        <label class="oidc-field">
          <span class="oidc-label">Username claim</span>
          <input
            v-model="form.usernameClaim"
            class="oidc-input fx-mono"
            aria-label="OIDC username claim"
          />
        </label>
        <label class="oidc-field">
          <span class="oidc-label">Default role (new accounts)</span>
          <select v-model="form.defaultRole" class="oidc-input" aria-label="OIDC default role">
            <option value="MEMBER">MEMBER</option>
            <option value="ADMIN">ADMIN</option>
          </select>
        </label>
        <label class="oidc-field oidc-wide">
          <span class="oidc-label">Redirect URI (blank = derived from the request)</span>
          <input
            v-model="form.redirectUri"
            class="oidc-input fx-mono"
            aria-label="OIDC redirect URI"
          />
        </label>
      </div>

      <footer class="oidc-footer">
        <p class="oidc-note">
          Client secret:
          <span class="fx-mono">{{ secretConfigured ? 'configured' : 'not configured' }}</span>
          · endpoints must be https (http is accepted for localhost only).
        </p>
        <el-button type="primary" plain :loading="saving" @click="save"
          >Save OIDC settings</el-button
        >
      </footer>
    </template>
  </SectionCard>
</template>

<style scoped>
.oidc-loading {
  font-size: 13px;
  color: var(--fx-muted);
}

.oidc-error {
  margin-bottom: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--fx-rust-soft);
  border: 1px solid #f2cdc8;
  font-size: 12.5px;
  color: var(--fx-rust);
}

.oidc-message {
  margin: 0 0 10px;
  font-size: 12.5px;
  color: var(--fx-moss);
}

.oidc-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px 16px;
}

.oidc-check {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.oidc-wide {
  grid-column: 1 / -1;
}

.oidc-field {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.oidc-label {
  font-size: 11px;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--fx-faint);
  font-weight: 600;
}

.oidc-input {
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font-size: 12px;
  color: inherit;
}

.oidc-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-top: 14px;
  flex-wrap: wrap;
}

.oidc-note {
  margin: 0;
  max-width: 78ch;
  font-size: 12px;
  color: var(--fx-muted);
  line-height: 1.5;
}

@media (max-width: 800px) {
  .oidc-grid {
    grid-template-columns: 1fr;
  }
}
</style>
