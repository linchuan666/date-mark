<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Icon from './Icon.vue'
import { state, tenant, switchTenant, logout as doLogout } from '../store'

const route = useRoute()
const router = useRouter()

// 菜单路径 -> 图标（sys_menu 表没有 icon 列，图标由前端按 path 映射）
const MENU_ICONS = {
  '/dashboard': 'grid',
  '/datasources': 'database',
  '/discovery-rules': 'sliders',
  '/discovery-tasks': 'search',
  '/mask-rules': 'shield',
  '/mask-tasks': 'key',
  '/tasks': 'list',
  '/sync-tasks': 'zap',
  '/users': 'user',
  '/roles': 'shield',
  '/settings': 'sliders'
}
const PAGE_TITLE = {
  dashboard: '控制台', datasources: '数据源管理', 'discovery-rules': '敏感数据发现 · 规则',
  'discovery-tasks': '敏感数据发现 · 任务', 'discovery-task': '发现任务详情',
  'mask-rules': '脱敏管理 · 规则', 'mask-tasks': '脱敏管理 · 任务', 'mask-task': '脱敏任务详情',
  tasks: '任务中心', 'sync-tasks': '运维中心 · 实时同步', users: '系统管理 · 用户', roles: '系统管理 · 角色', settings: '系统管理 · 性能配置'
}

const viewKey = computed(() => route.path.split('/')[1] || 'dashboard')
const title = computed(() => PAGE_TITLE[viewKey.value] || '控制台')
const activeNav = computed(() => {
  if (viewKey.value === 'discovery-task') return 'discovery-tasks'
  if (viewKey.value === 'mask-task') return 'mask-tasks'
  return viewKey.value
})
// 由后端返回的菜单树动态生成侧边栏：M 目录名 = 分组标题，C 菜单 = 分组内的菜单项
const groups = computed(() => {
  const g = {}
  for (const dir of state.menus || []) {
    const items = (dir.children || []).map((c) => ({
      key: (c.path || '').replace(/^\//, ''),
      label: c.name,
      icon: MENU_ICONS[c.path] || 'grid'
    }))
    g[dir.name] = items
  }
  return g
})
const currentTenant = computed(() => tenant())

const openDD = ref('')
function toggleDD(key) { openDD.value = openDD.value === key ? '' : key }
function go(key) { openDD.value = ''; router.push('/' + key) }
function doSwitchTenant(id) { openDD.value = ''; switchTenant(id) }
function logout() { openDD.value = ''; doLogout(); router.push('/dashboard') }

function onDocClick(e) {
  if (!e.target.closest('.dropdown')) openDD.value = ''
}
onMounted(() => document.addEventListener('click', onDocClick))
onUnmounted(() => document.removeEventListener('click', onDocClick))
</script>

<template>
  <div class="app">
    <aside class="sidebar">
      <div class="sidebar-brand">
        <div class="brand-logo"><Icon name="shield" :size="18" /></div>
        <div class="brand-name">DataMask<span>数据脱敏平台</span></div>
      </div>
      <nav class="sidebar-nav">
        <div v-for="(items, g) in groups" :key="g" class="nav-group">
          <div class="nav-group-title">{{ g }}</div>
          <div
            v-for="n in items"
            :key="n.key"
            class="nav-item"
            :class="{ 'is-active': activeNav === n.key }"
            @click="go(n.key)"
          >
            <Icon :name="n.icon" :size="18" />
            <span>{{ n.label }}</span>
          </div>
        </div>
      </nav>
      <div class="sidebar-foot">
        <span class="env-tag"><span class="dot"></span>测试环境 · 已连接后端</span>
      </div>
    </aside>

    <div class="main">
      <header class="topbar">
        <div class="topbar-title">{{ title }}</div>
        <div class="topbar-spacer"></div>

        <div class="dropdown">
          <div class="topbar-tenant" @click.stop="toggleDD('tenant')">
            <span class="t-ico">{{ currentTenant ? currentTenant.name.charAt(0) : '—' }}</span>
            <span class="t-name">{{ currentTenant ? currentTenant.name : '' }}</span>
            <span class="t-caret"><Icon name="chevronDown" :size="16" /></span>
          </div>
          <div v-show="openDD === 'tenant'" class="dropdown-menu">
            <div class="dropdown-head">切换租户</div>
            <div
              v-for="t in state.tenants"
              :key="t.id"
              class="dropdown-item"
              :class="{ 'is-active': t.id === currentTenant?.id }"
              @click="doSwitchTenant(t.id)"
            >
              <Icon name="building" :size="16" />
              <span>{{ t.name }}</span>
              <span v-if="t.id === currentTenant?.id" style="margin-left:auto"><Icon name="check" :size="14" /></span>
            </div>
          </div>
        </div>

        <div class="topbar-divider"></div>

        <div class="dropdown">
          <div class="topbar-user" @click.stop="toggleDD('user')">
            <span class="avatar">{{ state.user ? state.user.displayName.charAt(0) : '管' }}</span>
            <span>
              <div class="u-name">{{ state.user.displayName }}</div>
              <div class="u-role">{{ state.user.role }}</div>
            </span>
          </div>
          <div v-show="openDD === 'user'" class="dropdown-menu">
            <div class="dropdown-head">{{ state.user.username }}</div>
            <div class="dropdown-item"><Icon name="user" :size="16" /><span>个人中心</span></div>
            <div class="dropdown-item"><Icon name="sliders" :size="16" /><span>偏好设置</span></div>
            <div class="dropdown-sep"></div>
            <div class="dropdown-item danger" @click="logout"><Icon name="logout" :size="16" /><span>退出登录</span></div>
          </div>
        </div>
      </header>

      <main class="content"><router-view /></main>
    </div>
  </div>
</template>
