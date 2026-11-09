import { reactive } from 'vue'
import { api, setToken, setRefreshToken, clearToken, setUnauthorizedHandler } from './api'
import { SAMPLE_VALUES, maskValue, nowStr } from './utils'

// 全局状态（本地缓存 + 登录态），登录后由 loadAll() 从后端填充
export const state = reactive({
  tenants: [],
  dataSources: [],
  discoveryRules: [],
  discoveryTasks: [],
  maskRules: [],
  maskTasks: [],
  currentTenantId: 't1',
  user: null,
  permissions: [],   // 当前用户权限串集合（登录时从后端带回）
  menus: [],         // 当前用户可访问的菜单树（用于侧边栏动态渲染）
  loaded: false,
  booted: false      // 启动恢复是否完成（F5 刷新时用于避免登录页闪现）
})

// 令牌失效（401 且刷新失败）时由 api 层触发：清空登录态与本地持久化，回到登录页
setUnauthorizedHandler(() => {
  state.user = null
  state.permissions = []
  state.menus = []
  localStorage.removeItem('dm_refresh_token')
  localStorage.removeItem('dm_tenant')
})

// ---- 访问器（按当前租户过滤） ----
export function tenant() { return state.tenants.find((t) => t.id === state.currentTenantId) }
export function dsList() { return state.dataSources.filter((d) => d.tenantId === state.currentTenantId) }
export function discTasks() { return state.discoveryTasks.filter((t) => t.tenantId === state.currentTenantId) }
export function maskTasks() { return state.maskTasks.filter((t) => t.tenantId === state.currentTenantId) }
export function discRules() { return state.discoveryRules.filter((r) => !r.tenantId || r.tenantId === state.currentTenantId) }
export function findSource(id) { return state.dataSources.find((d) => d.id === id) }
export function findDiscTask(id) { return state.discoveryTasks.find((t) => t.id === id) }
export function findMaskTask(id) { return state.maskTasks.find((t) => t.id === id) }
export function maskRuleById(id) { return state.maskRules.find((r) => r.id === id) }
export function discRuleById(id) { return state.discoveryRules.find((r) => r.id === id) }
export function sourceTable(source, tid) { return source && source.tables.find((t) => t.id === tid) }
export function typeName(type) {
  const r = state.discoveryRules.find((x) => x.type === type)
  return r ? r.name : type
}

// ---- 结果计算（懒计算 + 缓存到任务对象上） ----
export function getDiscoveryResult(task) {
  if (task.result) return task.result
  const src = findSource(task.sourceId)
  const items = []
  let tables = 0, rows = 0
  if (src) {
    task.tableIds.forEach((tid) => {
      const t = sourceTable(src, tid)
      if (!t) return
      tables++; rows += t.rows
      t.columns.forEach((col) => {
        if (!col.sensitive) return
        const r = state.discoveryRules.find((x) => x.type === col.sensitive)
        const rName = r ? r.name : col.sensitive
        if (r && task.ruleIds.indexOf(r.id) >= 0) {
          items.push({ table: t.name, tableComment: t.comment, column: col.name, columnType: col.type, sensitiveType: col.sensitive, ruleName: rName })
        }
      })
    })
  }
  task.result = { items, summary: { tables, rows, hits: items.length } }
  return task.result
}

export function getMaskSamples(task) {
  if (task.samples) return task.samples
  const samples = []
  task.fieldRules.forEach((fr) => {
    const rule = maskRuleById(fr.ruleId)
    const before = SAMPLE_VALUES[fr.sensitiveType] || '示例数据'
    samples.push({ column: fr.column, before, after: rule ? maskValue(rule, before) : before, ruleName: rule ? rule.name : '—' })
  })
  task.samples = samples
  return samples
}

// ---- 动作（写操作调用后端并同步更新本地缓存；出错抛出，由视图捕获 toast） ----
export async function login(username, password, tenantId) {
  const data = await api.login(username, password)
  setToken(data.token)
  setRefreshToken(data.refreshToken)
  localStorage.setItem('dm_refresh_token', data.refreshToken)   // 持久化，F5 刷新不丢登录态
  state.user = data.user
  state.permissions = (data.user && data.user.permissions) || []
  state.menus = (data.user && data.user.menus) || []
  state.currentTenantId = tenantId || 't1'
  localStorage.setItem('dm_tenant', state.currentTenantId)
  await loadAll()
  return data
}

export function logout() {
  clearToken()
  localStorage.removeItem('dm_refresh_token')
  localStorage.removeItem('dm_tenant')
  state.user = null
  state.permissions = []
  state.menus = []
}

// 启动时恢复登录态：用持久化的 refresh token 换新 token + 用户信息（F5 刷新后不丢失）
export async function restoreSession() {
  const saved = localStorage.getItem('dm_refresh_token')
  if (saved) {
    try {
      const data = await api.refresh(saved)
      setToken(data.token)
      setRefreshToken(data.refreshToken)
      localStorage.setItem('dm_refresh_token', data.refreshToken)   // refresh token 轮换后回写
      state.user = data.user
      state.permissions = (data.user && data.user.permissions) || []
      state.menus = (data.user && data.user.menus) || []
      state.currentTenantId = localStorage.getItem('dm_tenant') || 't1'
      await loadAll()
    } catch (e) {
      // refresh token 过期/失效：清空本地状态，回登录页
      logout()
    }
  }
  state.booted = true
}

export function switchTenant(id) {
  state.currentTenantId = id
  localStorage.setItem('dm_tenant', id)
}

// 判断当前用户是否拥有某权限串（按钮级鉴权用）
export function hasPerm(perm) {
  return !!perm && state.permissions.includes(perm)
}

export async function loadAll() {
  const [tenants, dataSources, discoveryRules, maskRules, discoveryTasks, maskTasks] = await Promise.all([
    api.getTenants(),
    api.listDataSources(),
    api.listDiscoveryRules(),
    api.listMaskRules(),
    api.listDiscoveryTasks(),
    api.listMaskTasks()
  ])
  state.tenants = tenants
  state.dataSources = dataSources
  state.discoveryRules = discoveryRules
  state.maskRules = maskRules
  state.discoveryTasks = discoveryTasks
  state.maskTasks = maskTasks
  state.loaded = true
}

// 数据源
export async function saveDataSource(payload, editingId) {
  if (editingId) {
    const saved = await api.updateDataSource(editingId, payload)
    const i = state.dataSources.findIndex((d) => d.id === editingId)
    if (i >= 0) state.dataSources[i] = saved
    return saved
  }
  const saved = await api.createDataSource(payload)
  state.dataSources.push(saved)
  return saved
}
export async function deleteDataSource(id) {
  await api.deleteDataSource(id)
  state.dataSources = state.dataSources.filter((x) => x.id !== id)
}

// 发现规则
export async function createRule(payload) {
  const saved = await api.createDiscoveryRule(payload)
  state.discoveryRules.push(saved)
  return saved
}
export async function updateRule(rule) {
  await api.updateDiscoveryRule(rule.id, rule)
  return rule
}
export async function deleteRule(id) {
  await api.deleteDiscoveryRule(id)
  state.discoveryRules = state.discoveryRules.filter((x) => x.id !== id)
}
export async function toggleRule(id, checked) {
  const r = discRuleById(id)
  r.enabled = checked
  try {
    await api.updateDiscoveryRule(id, r)
  } catch (err) {
    r.enabled = !checked
    throw err
  }
}

// 发现任务
export async function createDiscoveryTask(payload) {
  const saved = await api.createDiscoveryTask(payload)
  state.discoveryTasks.unshift(saved)
  return saved
}
export async function deleteDiscoveryTask(id) {
  await api.deleteDiscoveryTask(id)
  state.discoveryTasks = state.discoveryTasks.filter((x) => x.id !== id)
}

// 脱敏任务
export async function createMaskTask(payload) {
  const saved = await api.createMaskTask(payload)
  state.maskTasks.unshift(saved)
  return saved
}
export async function deleteMaskTask(id) {
  await api.deleteMaskTask(id)
  state.maskTasks = state.maskTasks.filter((x) => x.id !== id)
}

// 本地模拟动作（不持久化到后端）
export function triggerDiscovery(id) {
  const t = findDiscTask(id)
  t.status = 'running'; t.progress = 0; t.createdAt = nowStr()
}
export function retryDiscovery(id) {
  const t = findDiscTask(id)
  t.status = 'running'; t.progress = 0; t.result = null; t.finishedAt = null
}
export function triggerMask(id) {
  const t = findMaskTask(id)
  t.status = 'running'; t.progress = 0; t.createdAt = nowStr()
}
export function testConnection(id) {
  const d = findSource(id)
  return new Promise((resolve) => {
    setTimeout(() => {
      const ok = d.type !== 'Hive' && Math.random() > 0.2
      d.status = ok ? 'connected' : 'error'
      resolve(ok)
    }, 700)
  })
}
