import type { RouteRecordRaw } from 'vue-router'
import { createRouter, createWebHistory } from 'vue-router'
import AppLayout from '@/layouts/AppLayout.vue'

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
        path: ':pathMatch(.*)*',
        name: 'not-found',
        component: () => import('@/features/not-found/NotFoundView.vue'),
        meta: { title: 'Not Found' },
      },
    ],
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

router.afterEach((to) => {
  const title = typeof to.meta.title === 'string' ? to.meta.title : null
  document.title = title ? `${title} · ForgeX` : 'ForgeX'
})

export default router
