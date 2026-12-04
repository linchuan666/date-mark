import { createRouter, createWebHashHistory } from 'vue-router'

const routes = [
  { path: '/', redirect: '/dashboard' },
  { path: '/dashboard', component: () => import('./views/DashboardView.vue') },
  { path: '/datasources', component: () => import('./views/DataSourcesView.vue') },
  { path: '/discovery-rules', component: () => import('./views/DiscoveryRulesView.vue') },
  { path: '/discovery-tasks', component: () => import('./views/DiscoveryTasksView.vue') },
  { path: '/discovery-task/:id', component: () => import('./views/DiscoveryTaskDetailView.vue') },
  { path: '/mask-rules', component: () => import('./views/MaskRulesView.vue') },
  { path: '/mask-tasks', component: () => import('./views/MaskTasksView.vue') },
  { path: '/mask-task/:id', component: () => import('./views/MaskTaskDetailView.vue') },
  { path: '/tasks', component: () => import('./views/TaskCenterView.vue') },
  { path: '/sync-tasks', component: () => import('./views/SyncTasksView.vue') },
  { path: '/users', component: () => import('./views/UsersView.vue') },
  { path: '/roles', component: () => import('./views/RolesView.vue') },
  { path: '/settings', component: () => import('./views/SettingsView.vue') }
]

export default createRouter({
  history: createWebHashHistory(),
  routes
})
