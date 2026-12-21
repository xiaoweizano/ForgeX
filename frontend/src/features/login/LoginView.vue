<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { fetchOidcStatus, oidcErrorFromQuery, oidcStartUrl } from '@/api/auth'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const username = ref('')
const password = ref('')
const submitting = ref(false)
const error = ref<string | null>(null)
const oidcEnabled = ref(false)

const redirectTarget = computed(() => {
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
  return redirect.startsWith('/') && !redirect.startsWith('//') ? redirect : '/'
})
const oidcStart = computed(() => oidcStartUrl(redirectTarget.value))

onMounted(async () => {
  const callbackError = oidcErrorFromQuery(window.location.search)
  if (callbackError) {
    error.value = callbackError
  }
  try {
    oidcEnabled.value = (await fetchOidcStatus()).enabled
  } catch {
    oidcEnabled.value = false
  }
})

async function submit(): Promise<void> {
  if (!username.value.trim() || !password.value) {
    return
  }
  submitting.value = true
  error.value = null
  try {
    await auth.login(username.value.trim(), password.value)
    await router.replace(redirectTarget.value)
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value =
      apiError.code === 'SERVER_MODE_NOT_READY'
        ? 'This server has no administrator credentials configured yet, so authentication cannot succeed. Configure forgex.security.admin-password-hash (see forge-cli hash-password).'
        : (apiError.message ?? 'Sign-in failed.')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <main class="login-page">
    <section class="login-card" aria-labelledby="login-title">
      <p class="fx-eyebrow">ForgeX · Server mode</p>
      <h1 id="login-title">Sign in</h1>
      <p class="login-note">
        This deployment runs in server mode. Sign in with the administrator account to manage the
        catalog, generate projects and review history.
      </p>
      <form class="login-form" @submit.prevent="submit">
        <label class="login-field">
          <span>Username</span>
          <input
            v-model="username"
            type="text"
            autocomplete="username"
            aria-label="Administrator username"
            required
          />
        </label>
        <label class="login-field">
          <span>Password</span>
          <input
            v-model="password"
            type="password"
            autocomplete="current-password"
            aria-label="Administrator password"
            required
          />
        </label>
        <el-button
          type="primary"
          native-type="submit"
          :loading="submitting"
          :disabled="!username.trim() || !password"
        >
          Sign in
        </el-button>
      </form>
      <a v-if="oidcEnabled" class="oidc-link" :href="oidcStart"
        >Sign in with single sign-on (OIDC)</a
      >
      <p v-if="error" class="login-error" role="alert">{{ error }}</p>
    </section>
  </main>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 24px;
  background: var(--fx-bg);
}

.login-card {
  width: min(420px, 100%);
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 28px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
  box-shadow: var(--fx-shadow-sm);
}

h1 {
  font-size: 22px;
}

.oidc-link {
  display: block;
  text-align: center;
  padding: 9px 12px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font-size: 13px;
  font-weight: 560;
  color: var(--fx-ink);
  text-decoration: none;
}

.oidc-link:hover {
  border-color: var(--fx-ember);
  color: var(--fx-ember);
}

.login-note {
  font-size: 12.5px;
  color: var(--fx-muted);
  line-height: 1.5;
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-top: 6px;
}

.login-field {
  display: flex;
  flex-direction: column;
  gap: 5px;
  font-size: 12px;
  color: var(--fx-ink-soft);
}

.login-field input {
  padding: 9px 12px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  color: inherit;
}

.login-field input:focus-visible {
  outline: 2px solid var(--fx-ember);
  outline-offset: 1px;
}

.login-error {
  font-size: 12px;
  color: var(--fx-rust);
  line-height: 1.5;
}
</style>
