<script setup lang="ts">
import {
  ArrowRight,
  Box,
  Clock,
  Close,
  Expand,
  Files,
  Grid,
  Guide,
  HomeFilled,
  MagicStick,
  OfficeBuilding,
  Refresh,
  Setting,
  UserFilled,
  Tickets,
} from '@element-plus/icons-vue'
import type { Component as VueComponent } from 'vue'
import { computed, onMounted, ref, watch } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import ForgeMark from '@/components/ForgeMark.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { useAuthStore } from '@/stores/auth'
import { useSystemStore } from '@/stores/system'

interface NavItem {
  label: string
  to: string
  icon: VueComponent
}

const primaryNav: NavItem[] = [
  { label: 'Overview', to: '/', icon: HomeFilled },
  { label: 'Create Project', to: '/create', icon: MagicStick },
  { label: 'Templates', to: '/templates', icon: Files },
  { label: 'Providers', to: '/providers', icon: Box },
  { label: 'Capabilities', to: '/capabilities', icon: Grid },
  { label: 'Golden Paths', to: '/stacks', icon: Guide },
  { label: 'Publishers', to: '/publishers', icon: OfficeBuilding },
  { label: 'History', to: '/history', icon: Clock },
]

const route = useRoute()
const router = useRouter()
const system = useSystemStore()
const auth = useAuthStore()
const mobileOpen = ref(false)

async function signOut(): Promise<void> {
  await auth.logout()
  await router.replace({ name: 'login' })
}

const pageTitle = computed(() =>
  typeof route.meta.title === 'string' ? route.meta.title : 'ForgeX',
)
const pageDescription = computed(() =>
  typeof route.meta.description === 'string' ? route.meta.description : '',
)
const modeLabel = computed(() => {
  const mode = system.runtimeMode
  return mode ? mode.toUpperCase() : 'CONNECTING'
})
const healthLabel = computed(() => {
  if (system.error) {
    return 'Unreachable'
  }
  if (!system.health) {
    return 'Checking'
  }
  return system.health.status === 'UP' ? 'Operational' : 'Degraded'
})
const healthTone = computed<'success' | 'danger' | 'warning' | 'neutral'>(() => {
  if (system.error) {
    return 'danger'
  }
  if (!system.health) {
    return 'neutral'
  }
  return system.health.status === 'UP' ? 'success' : 'warning'
})

onMounted(() => system.ensureLoaded())

watch(
  () => route.fullPath,
  () => {
    mobileOpen.value = false
  },
)

function refresh(): void {
  void system.refresh()
}
</script>

<template>
  <a class="skip-link" href="#main-content">Skip to content</a>
  <div class="app-shell">
    <div v-if="mobileOpen" class="sidebar-scrim" aria-hidden="true" @click="mobileOpen = false" />

    <aside id="primary-navigation" class="sidebar" :class="{ open: mobileOpen }">
      <div class="brand">
        <ForgeMark :size="38" on-dark />
        <div class="brand-copy">
          <span class="wordmark">ForgeX</span>
          <span class="brand-tagline">Compose capabilities</span>
        </div>
        <button
          class="icon-button sidebar-close"
          type="button"
          aria-label="Close navigation"
          @click="mobileOpen = false"
        >
          <el-icon :size="18"><Close /></el-icon>
        </button>
      </div>

      <nav class="nav-block" aria-label="Primary">
        <p class="nav-label">Workspace</p>
        <RouterLink
          v-for="item in primaryNav"
          :key="item.to"
          :to="item.to"
          class="nav-link"
          :class="{ active: route.path === item.to }"
          :aria-current="route.path === item.to ? 'page' : undefined"
        >
          <el-icon :size="17"><component :is="item.icon" /></el-icon>
          <span>{{ item.label }}</span>
          <span v-if="item.to === '/create'" class="nav-flag">S5</span>
        </RouterLink>
      </nav>

      <nav class="nav-block" aria-label="Platform">
        <p class="nav-label">Platform</p>
        <RouterLink
          to="/settings"
          class="nav-link"
          :class="{ active: route.path === '/settings' }"
          :aria-current="route.path === '/settings' ? 'page' : undefined"
        >
          <el-icon :size="17"><Setting /></el-icon>
          <span>Settings</span>
        </RouterLink>
        <RouterLink
          v-if="auth.isAdmin"
          to="/users"
          class="nav-link"
          :class="{ active: route.path === '/users' }"
          :aria-current="route.path === '/users' ? 'page' : undefined"
        >
          <el-icon :size="17"><UserFilled /></el-icon>
          <span>Users</span>
        </RouterLink>
        <RouterLink
          v-if="auth.isAdmin"
          to="/audit"
          class="nav-link"
          :class="{ active: route.path === '/audit' }"
          :aria-current="route.path === '/audit' ? 'page' : undefined"
        >
          <el-icon :size="17"><Tickets /></el-icon>
          <span>Audit Log</span>
        </RouterLink>
      </nav>

      <div class="sidebar-footer">
        <div v-if="auth.state === 'authenticated'" class="session-card">
          <span class="session-user"
            >{{ auth.username
            }}<span v-if="auth.role" class="session-role fx-mono"> · {{ auth.role }}</span></span
          >
          <button type="button" class="session-signout" @click="signOut">Sign out</button>
        </div>
        <div class="runtime-card">
          <div class="runtime-row">
            <span class="runtime-label">Runtime</span>
            <span class="runtime-mode">{{ modeLabel }}</span>
          </div>
          <div class="runtime-status">
            <StatusBadge :tone="healthTone" :label="healthLabel" />
          </div>
          <div class="runtime-meta">
            <span>{{ system.info?.platformVersion ?? 'Version —' }}</span>
            <span aria-hidden="true">·</span>
            <span>schema {{ system.info?.manifestSchemaVersion ?? '—' }}</span>
          </div>
        </div>
        <p class="sidebar-note">
          Packages are declarative. ForgeX never executes provider scripts.
        </p>
      </div>
    </aside>

    <div class="content-shell">
      <header class="topbar">
        <div class="topbar-left">
          <button
            class="icon-button nav-toggle"
            type="button"
            aria-label="Open navigation"
            :aria-expanded="mobileOpen"
            aria-controls="primary-navigation"
            @click="mobileOpen = !mobileOpen"
          >
            <el-icon :size="20"><Expand /></el-icon>
          </button>
          <div class="page-heading">
            <p class="fx-eyebrow">ForgeX platform</p>
            <h1>{{ pageTitle }}</h1>
            <p v-if="pageDescription" class="page-description">{{ pageDescription }}</p>
          </div>
        </div>
        <div class="topbar-right">
          <span class="mode-chip">{{ modeLabel }}</span>
          <el-button
            plain
            :loading="system.loading"
            aria-label="Refresh diagnostics"
            @click="refresh"
          >
            <el-icon v-if="!system.loading" :size="15"><Refresh /></el-icon>
            <span class="refresh-label">Refresh</span>
          </el-button>
        </div>
      </header>

      <main id="main-content" class="main-content" tabindex="-1">
        <RouterView v-slot="{ Component }">
          <Transition name="page" mode="out-in">
            <component :is="Component" :key="route.path" />
          </Transition>
        </RouterView>
        <footer class="app-footer">
          <span>ForgeX V1 preview · wizard, resolver and generation</span>
          <RouterLink to="/settings" class="footer-link">
            Storage diagnostics
            <el-icon :size="13"><ArrowRight /></el-icon>
          </RouterLink>
        </footer>
      </main>
    </div>
  </div>
</template>

<style scoped>
.app-shell {
  display: grid;
  grid-template-columns: var(--fx-sidebar-width) minmax(0, 1fr);
  min-height: 100vh;
}

.sidebar {
  position: sticky;
  top: 0;
  display: flex;
  flex-direction: column;
  gap: 26px;
  height: 100vh;
  padding: 22px 16px 18px;
  background:
    radial-gradient(circle at 0% 0%, rgba(232, 89, 12, 0.14), transparent 36%), var(--fx-sidebar);
  color: var(--fx-sidebar-ink);
  border-right: 1px solid #0e1014;
  z-index: 40;
}

.brand {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 2px 8px 18px;
  border-bottom: 1px solid var(--fx-sidebar-line);
}

.brand-copy {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.wordmark {
  font-size: 21px;
  font-weight: 700;
  letter-spacing: 0.02em;
  line-height: 1.05;
}

.brand-tagline {
  font-family: var(--fx-mono);
  font-size: 10px;
  letter-spacing: 0.08em;
  text-transform: uppercase;
  color: var(--fx-sidebar-muted);
  margin-top: 3px;
}

.sidebar-close {
  margin-left: auto;
  color: var(--fx-sidebar-muted);
}

.nav-block {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.nav-label {
  padding: 0 10px 8px;
  font-family: var(--fx-mono);
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.13em;
  text-transform: uppercase;
  color: var(--fx-sidebar-muted);
}

.nav-link {
  position: relative;
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 9px 11px;
  border-radius: 9px;
  color: var(--fx-sidebar-muted);
  font-size: 14px;
  font-weight: 540;
  transition:
    background 120ms ease,
    color 120ms ease;
}

.nav-link:hover {
  background: rgba(255, 255, 255, 0.04);
  color: var(--fx-sidebar-ink);
}

.nav-link.active {
  background: var(--fx-sidebar-raised);
  color: var(--fx-sidebar-ink);
  box-shadow: inset 0 0 0 1px var(--fx-sidebar-line);
}

.nav-link.active::before {
  content: '';
  position: absolute;
  left: -16px;
  top: 9px;
  bottom: 9px;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background: var(--fx-ember);
}

.nav-flag {
  margin-left: auto;
  font-family: var(--fx-mono);
  font-size: 9px;
  letter-spacing: 0.06em;
  padding: 2px 5px;
  border-radius: 4px;
  color: #f4b183;
  background: rgba(232, 89, 12, 0.14);
}

.sidebar-footer {
  margin-top: auto;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.session-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 10px;
  border: 1px solid var(--fx-sidebar-line);
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.035);
}

.session-user {
  font-size: 12px;
  font-weight: 600;
  overflow-wrap: anywhere;
}

.session-role {
  font-weight: 400;
  font-size: 10px;
  color: rgba(255, 255, 255, 0.55);
}

.session-signout {
  border: 1px solid var(--fx-sidebar-line);
  border-radius: 999px;
  background: transparent;
  color: rgba(255, 255, 255, 0.6);
  font: inherit;
  font-size: 11px;
  padding: 3px 10px;
  cursor: pointer;
}

.session-signout:hover {
  color: #fff;
}

.runtime-card {
  display: flex;
  flex-direction: column;
  gap: 9px;
  padding: 13px;
  border-radius: 11px;
  background: rgba(255, 255, 255, 0.035);
  border: 1px solid var(--fx-sidebar-line);
}

.runtime-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.runtime-label {
  font-family: var(--fx-mono);
  font-size: 10px;
  letter-spacing: 0.1em;
  text-transform: uppercase;
  color: var(--fx-sidebar-muted);
}

.runtime-mode {
  font-family: var(--fx-mono);
  font-size: 10px;
  letter-spacing: 0.08em;
  color: #f4b183;
}

.runtime-status :deep(.status-badge) {
  background: rgba(255, 255, 255, 0.05);
  border-color: rgba(255, 255, 255, 0.1);
  color: #b9c7bb;
}

.runtime-status :deep(.tone-danger) {
  color: #f0b4ad;
}

.runtime-status :deep(.tone-warning) {
  color: #f2d29b;
}

.runtime-meta {
  display: flex;
  gap: 6px;
  font-family: var(--fx-mono);
  font-size: 10px;
  color: var(--fx-sidebar-muted);
}

.sidebar-note {
  padding: 0 4px;
  font-size: 11px;
  line-height: 1.5;
  color: #747b86;
}

.content-shell {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.topbar {
  position: sticky;
  top: 0;
  z-index: 30;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  min-height: var(--fx-topbar-height);
  padding: 12px 34px;
  background: rgba(243, 241, 235, 0.88);
  backdrop-filter: blur(14px);
  border-bottom: 1px solid var(--fx-line);
}

.topbar-left {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
}

.page-heading {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}

.page-heading .fx-eyebrow {
  font-size: 9.5px;
}

h1 {
  font-size: 21px;
}

.page-description {
  color: var(--fx-muted);
  font-size: 12.5px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.topbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.mode-chip {
  font-family: var(--fx-mono);
  font-size: 10px;
  letter-spacing: 0.1em;
  padding: 5px 7px;
  border-radius: 6px;
  color: var(--fx-ink-soft);
  background: var(--fx-surface);
  border: 1px solid var(--fx-line);
}

.nav-toggle {
  flex: 0 0 auto;
}

.icon-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  padding: 0;
  border-radius: 8px;
  border: 1px solid var(--fx-line);
  background: var(--fx-surface);
  color: var(--fx-ink-soft);
  cursor: pointer;
}

.icon-button:hover {
  border-color: var(--fx-line-strong);
}

.sidebar .sidebar-close,
.topbar .nav-toggle {
  display: none;
}

.main-content {
  width: 100%;
  max-width: 1380px;
  margin: 0 auto;
  padding: 30px 34px 22px;
  outline: none;
}

.app-footer {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  padding: 26px 2px 4px;
  color: var(--fx-faint);
  font-family: var(--fx-mono);
  font-size: 10.5px;
  letter-spacing: 0.03em;
}

.footer-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--fx-muted);
}

.footer-link:hover {
  color: var(--fx-ember);
}

.sidebar-scrim {
  display: none;
}

.page-enter-active,
.page-leave-active {
  transition:
    opacity 140ms ease,
    transform 140ms ease;
}

.page-enter-from {
  opacity: 0;
  transform: translateY(6px);
}

.page-leave-to {
  opacity: 0;
}

@media (max-width: 1080px) {
  .topbar {
    padding: 12px 22px;
  }

  .main-content {
    padding: 24px 22px 18px;
  }
}

@media (max-width: 900px) {
  .app-shell {
    grid-template-columns: minmax(0, 1fr);
  }

  .sidebar {
    position: fixed;
    inset: 0 auto 0 0;
    width: min(290px, 84vw);
    transform: translateX(-104%);
    transition: transform 180ms ease;
  }

  .sidebar.open {
    transform: translateX(0);
  }

  .sidebar .sidebar-close,
  .topbar .nav-toggle {
    display: inline-flex;
  }

  .sidebar-scrim {
    display: block;
    position: fixed;
    inset: 0;
    z-index: 35;
    background: rgba(15, 17, 21, 0.44);
    backdrop-filter: blur(2px);
  }

  .page-description {
    display: none;
  }
}

@media (max-width: 560px) {
  .topbar {
    padding: 10px 14px;
  }

  .main-content {
    padding: 18px 14px 16px;
  }

  .refresh-label,
  .mode-chip {
    display: none;
  }

  .app-footer {
    flex-direction: column;
    gap: 8px;
  }
}
</style>
