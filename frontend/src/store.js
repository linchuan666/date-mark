import { reactive } from 'vue'
import { api, setToken, setRefreshToken, clearToken, setUnauthorizedHandler } from './api'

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

// ---- 结果计算（发现结果由后端执行时写入任务对象，这里直接返回） ----
export function getDiscoveryResult(task) {
  return task.result
}

export function getMaskSamples(task) {
  if (task.samples) return task.samples
  // 真实样本由后端 MaskEngine 执行成功后写入 result.samples（字段级脱敏前后对比）
  let result = task.result
  if (typeof result === 'string') {
    try { result = JSON.parse(result) } catch (e) { result = null }
  }
  const samples = (result && result.samples) || []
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

export async function reloadDataSources() {
  state.dataSources = await api.listDataSources()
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
export async function updateDiscoverySchedule(id, payload) {
  const saved = await api.updateDiscoverySchedule(id, payload)
  const i = state.discoveryTasks.findIndex((x) => x.id === id)
  if (i >= 0) state.discoveryTasks[i] = saved
  return saved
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
export async function updateMaskSchedule(id, payload) {
  const saved = await api.updateMaskSchedule(id, payload)
  const i = state.maskTasks.findIndex((x) => x.id === id)
  if (i >= 0) state.maskTasks[i] = saved
  return saved
}

// 脱敏规则（自定义规则 CRUD；内置规则不可编辑/删除，由后端校验兜底）
export async function createMaskRule(payload) {
  const saved = await api.createMaskRule(payload)
  state.maskRules.push(saved)
  return saved
}
export async function updateMaskRule(rule) {
  const saved = await api.updateMaskRule(rule.id, rule)
  const i = state.maskRules.findIndex((x) => x.id === rule.id)
  if (i >= 0) state.maskRules[i] = saved
  return saved
}
export async function deleteMaskRule(id) {
  await api.deleteMaskRule(id)
  state.maskRules = state.maskRules.filter((x) => x.id !== id)
}

// 触发 / 重试发现任务：后端同步执行并返回最终状态，用返回值覆盖本地缓存
export async function triggerDiscovery(id) {
  const t = findDiscTask(id)
  t.status = 'running'; t.progress = 0
  try {
    const saved = await api.triggerDiscoveryTask(id)
    Object.assign(t, saved)
    return saved
  } catch (err) {
    t.status = 'failed'
    throw err
  }
}
export async function retryDiscovery(id) {
  const t = findDiscTask(id)
  t.status = 'running'; t.progress = 0; t.result = null; t.finishedAt = null
  try {
    const saved = await api.triggerDiscoveryTask(id)
    Object.assign(t, saved)
    return saved
  } catch (err) {
    t.status = 'failed'
    throw err
  }
}
// 触发脱敏任务：调用后端，提交线程池由 MaskEngine 执行；真实状态由 pollMaskTasks 轮询回填
export async function triggerMask(id) {
  const saved = await api.triggerMaskTask(id)
  const t = findMaskTask(id)
  if (t) Object.assign(t, saved)
  return saved
}

// 轮询 running 的脱敏任务，用后端真实状态覆盖本地缓存（去重，避免并发重复请求）
const maskPolling = new Set()
export function pollMaskTasks() {
  state.maskTasks.forEach((t) => {
    if (t.status !== 'running' || maskPolling.has(t.id)) return
    maskPolling.add(t.id)
    api.getMaskTask(t.id)
      .then((fresh) => Object.assign(t, fresh))
      .catch(() => {})
      .finally(() => maskPolling.delete(t.id))
  })
}
export async function testConnection(id) {
  const d = findSource(id)
  const res = await api.testDataSource(id)
  d.status = res.success ? 'connected' : 'error'
  return res
}
