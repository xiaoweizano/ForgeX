<script setup lang="ts">
import { onMounted, ref } from 'vue'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  createUser,
  listUsers,
  resetUserPassword,
  updateUser,
  type UserAccount,
} from '@/api/users'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/format'

const auth = useAuthStore()
const users = ref<UserAccount[]>([])
const loading = ref(false)
const error = ref<string | null>(null)
const message = ref<string | null>(null)
const busyId = ref<string | null>(null)

const username = ref('')
const password = ref('')
const displayName = ref('')
const role = ref<'ADMIN' | 'MEMBER'>('MEMBER')
const creating = ref(false)

async function load(): Promise<void> {
  if (!auth.isAdmin) {
    return
  }
  loading.value = true
  error.value = null
  try {
    users.value = await listUsers()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Could not load accounts.'
  } finally {
    loading.value = false
  }
}

async function create(): Promise<void> {
  if (!username.value.trim() || !password.value) {
    return
  }
  creating.value = true
  error.value = null
  message.value = null
  try {
    const created = await createUser({
      username: username.value.trim(),
      password: password.value,
      displayName: displayName.value.trim() || undefined,
      role: role.value,
    })
    message.value = `Account "${created.username}" created.`
    username.value = ''
    password.value = ''
    displayName.value = ''
    await load()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Creating the account failed.'
  } finally {
    creating.value = false
  }
}

async function toggleStatus(user: UserAccount): Promise<void> {
  busyId.value = user.id
  error.value = null
  message.value = null
  try {
    const next = user.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
    await updateUser(user.id, { status: next })
    message.value = `Account "${user.username}" is now ${next}.`
    await load()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Updating the account failed.'
  } finally {
    busyId.value = null
  }
}

async function toggleRole(user: UserAccount): Promise<void> {
  busyId.value = user.id
  error.value = null
  message.value = null
  try {
    const next = user.role === 'ADMIN' ? 'MEMBER' : 'ADMIN'
    await updateUser(user.id, { role: next })
    message.value = `Account "${user.username}" is now ${next}.`
    await load()
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Updating the account failed.'
  } finally {
    busyId.value = null
  }
}

async function resetPassword(user: UserAccount): Promise<void> {
  const next = window.prompt(`New password for "${user.username}" (at least 10 characters)`)
  if (!next) {
    return
  }
  busyId.value = user.id
  error.value = null
  message.value = null
  try {
    await resetUserPassword(user.id, next)
    message.value = `Password for "${user.username}" was reset; their sessions were ended.`
  } catch (cause) {
    const apiError = cause as { code?: string; message?: string }
    error.value = apiError.message ?? 'Resetting the password failed.'
  } finally {
    busyId.value = null
  }
}

onMounted(load)
</script>

<template>
  <div class="users-page" :aria-busy="loading">
    <div v-if="!auth.isAdmin" class="notice" role="alert">
      <p>Account management is available to administrators only.</p>
    </div>
    <template v-else>
      <section class="create-card">
        <p class="fx-eyebrow">Create account</p>
        <div class="create-row">
          <input v-model="username" type="text" placeholder="username" aria-label="New username" />
          <input v-model="displayName" type="text" placeholder="display name (optional)" aria-label="Display name" />
          <input
            v-model="password"
            type="password"
            placeholder="password (min 10 characters)"
            aria-label="New password"
          />
          <select v-model="role" aria-label="Role">
            <option value="MEMBER">MEMBER</option>
            <option value="ADMIN">ADMIN</option>
          </select>
          <el-button
            type="primary"
            plain
            :loading="creating"
            :disabled="!username.trim() || !password"
            @click="create"
          >
            Create
          </el-button>
        </div>
        <p v-if="message" class="note ok" role="status">{{ message }}</p>
        <p v-if="error" class="note error" role="alert">{{ error }}</p>
      </section>

      <table class="users-table">
        <thead>
          <tr>
            <th>Username</th>
            <th>Display name</th>
            <th>Role</th>
            <th>Status</th>
            <th>Created</th>
            <th>Actions</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="user in users" :key="user.id">
            <td class="fx-mono">{{ user.username }}</td>
            <td>{{ user.displayName ?? '—' }}</td>
            <td>
              <StatusBadge :tone="user.role === 'ADMIN' ? 'info' : 'neutral'" :label="user.role" />
            </td>
            <td>
              <StatusBadge :tone="user.status === 'ACTIVE' ? 'success' : 'neutral'" :label="user.status" />
            </td>
            <td>{{ formatDateTime(user.createdAt) }}</td>
            <td class="actions">
              <button
                type="button"
                class="row-action"
                :disabled="busyId === user.id"
                @click="toggleRole(user)"
              >
                {{ user.role === 'ADMIN' ? 'Make member' : 'Make admin' }}
              </button>
              <button
                type="button"
                class="row-action"
                :disabled="busyId === user.id"
                @click="toggleStatus(user)"
              >
                {{ user.status === 'ACTIVE' ? 'Disable' : 'Enable' }}
              </button>
              <button
                type="button"
                class="row-action"
                :disabled="busyId === user.id"
                @click="resetPassword(user)"
              >
                Reset password
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <p v-if="!loading && !users.length && !error" class="note">No accounts.</p>
    </template>
  </div>
</template>

<style scoped>
.users-page {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.notice,
.create-card {
  padding: 16px 18px;
  border-radius: var(--fx-radius);
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
}

.create-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
}

.create-row input,
.create-row select {
  flex: 1 1 160px;
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface-muted);
  font: inherit;
  color: inherit;
}

.note {
  margin-top: 8px;
  font-size: 12px;
  color: var(--fx-muted);
}

.note.ok {
  color: var(--fx-moss);
}

.note.error {
  color: var(--fx-rust);
}

.users-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12.5px;
}

.users-table th,
.users-table td {
  padding: 9px 10px;
  border-bottom: 1px solid var(--fx-line);
  text-align: left;
  vertical-align: middle;
}

.users-table th {
  font-size: 11px;
  color: var(--fx-muted);
  font-weight: 600;
}

.actions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.row-action {
  border: 1px solid var(--fx-line);
  border-radius: 999px;
  background: var(--fx-surface-muted);
  color: var(--fx-ink-soft);
  font: inherit;
  font-size: 11px;
  padding: 3px 10px;
  cursor: pointer;
}

.row-action:hover {
  border-color: var(--fx-ember);
}
</style>