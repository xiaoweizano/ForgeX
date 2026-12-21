import type { RouteRecordRaw } from 'vue-router'
import { createRouter, createWebHistory } from 'vue-router'
import AppLayout from '@/layouts/AppLayout.vue'
import { useAuthStore } from '@/stores/auth'

export const routes: RouteRecordRaw[] = [
  {
    path: '/',
    component: AppLayout,
    children: [
      {
        path: '',
        name: 'overview',
        component: () => import('@/features/dashboard/DashboardView.vue'),
        meta: {
          title: 'Overview',
          description: 'Platform health, storage and runtime diagnostics.',
        },
      },
      {
        path: 'create',
        name: 'create-project',
        component: () => import('@/features/project-wizard/ProjectWizardView.vue'),
        meta: { title: 'Create Project', description: 'Capability-driven project composition.' },
      },
      {
        path: 'templates',
        name: 'templates',
        component: () => import('@/features/templates/TemplatesView.vue'),
        meta: { title: 'Templates', description: 'Project shapes and extension slots.' },
      },
      {
        path: 'providers',
        name: 'providers',
        component: () => import('@/features/providers/ProvidersView.vue'),
        meta: { title: 'Providers', description: 'Concrete capability implementations.' },
      },
      {
        path: 'capabilities',
        name: 'capabilities',
        component: () => import('@/features/capabilities/CapabilitiesView.vue'),
        meta: { title: 'Capabilities', description: 'What a generated project can do.' },
      },
      {
        path: 'stacks',
        name: 'stacks',
        component: () => import('@/features/stacks/StacksView.vue'),
        meta: {
          title: 'Golden Paths',
          description: 'Approved technology stacks curated by administrators.',
        },
      },
      {
        path: 'publishers',
        name: 'publishers',
        component: () => import('@/features/publishers/PublishersView.vue'),
        meta: {
          title: 'Publishers',
          description: 'Publisher directory: profiles, signing keys and packages.',
        },
      },
      {
        path: 'history',
        name: 'generation-history',
        component: () => import('@/features/generation-history/GenerationHistoryView.vue'),
        meta: { title: 'Generation History', description: 'Reproducible plans and artifacts.' },
      },
      {
        path: 'settings',
        name: 'settings',
        component: () => import('@/features/settings/SettingsView.vue'),
        meta: { title: 'Settings', description: 'Safe platform configuration and storage.' },
      },
      {
        path: 'users',
        name: 'users',
        component: () => import('@/features/users/UsersView.vue'),
        meta: { title: 'Users', description: 'Platform accounts and roles.' },
      },
      {
        path: 'audit',
        name: 'audit',
        component: () => import('@/features/audit/AuditView.vue'),
        meta: { title: 'Audit Log', description: 'Administrative and security events.' },
      },
      {
        path: ':pathMatch(.*)*',
        name: 'not-found',
        component: () => import('@/features/not-found/NotFoundView.vue'),
        meta: { title: 'Not Found' },
      },
    ],
  },
  {
    path: '/login',
    name: 'login',
    component: () => import('@/features/login/LoginView.vue'),
    meta: { title: 'Sign in' },
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  const state = await auth.ensureChecked()
  if (to.name === 'login') {
    return state === 'authenticated' ? { path: '/' } : true
  }
  if (state === 'unauthenticated') {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  return true
})

router.afterEach((to) => {
  const title = typeof to.meta.title === 'string' ? to.meta.title : null
  document.title = title ? `${title} · ForgeX` : 'ForgeX'
})

export default router
