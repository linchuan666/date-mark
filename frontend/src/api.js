// 数据访问层：封装对后端 Spring Boot API 的 fetch 调用。
// 开发期 Vite 会把 /api 代理到 http://localhost:8081（见 vite.config.js）。

let token = ''
let refreshToken = ''
let onUnauthorized = null
let refreshPromise = null   // 并发去重：同一时刻只允许一个刷新请求

export function setToken(t) { token = t || '' }
export function setRefreshToken(t) { refreshToken = t || '' }
export function clearToken() { token = ''; refreshToken = '' }
export function setUnauthorizedHandler(fn) { onUnauthorized = fn }

// 带鉴权头发请求（不含 401 处理）
async function rawFetch(path, options = {}) {
  const headers = { ...(options.headers || {}) }
  if (token) headers.Authorization = 'Bearer ' + token
  return fetch(path, { ...options, headers })
}

// 处理响应：403 与统一 code 校验
async function handle(res) {
  if (res.status === 403) throw new Error('无权限执行此操作')
  const body = await res.json().catch(() => ({}))
  if (body.code !== 0) throw new Error(body.message || '请求失败')
  return body.data
}

// 无感刷新：拿 refresh token 换新 access token，成功返回 true
function refreshAccessToken() {
  if (!refreshToken) return Promise.resolve(false)
  if (!refreshPromise) {
    refreshPromise = (async () => {
      try {
        const res = await fetch('/api/auth/refresh', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ refreshToken })
        })
        const body = await res.json().catch(() => ({}))
        if (body.code === 0 && body.data && body.data.token) {
          setToken(body.data.token)
          if (body.data.refreshToken) {
            setRefreshToken(body.data.refreshToken)                       // refresh token 轮换
            localStorage.setItem('dm_refresh_token', body.data.refreshToken)  // 同步落盘，避免 F5 时拿到旧 token
          }
          return true
        }
        return false
      } catch (e) {
        return false
      }
    })().finally(() => { refreshPromise = null })
  }
  return refreshPromise
}

async function request(path, options = {}) {
  let res = await rawFetch(path, options)
  if (res.status === 401) {
    // access token 过期：尝试无感刷新一次，成功后用新 token 重放原请求
    const ok = await refreshAccessToken()
    if (ok) {
      res = await rawFetch(path, options)
      if (res.status !== 401) return handle(res)
    }
    clearToken()
    if (onUnauthorized) onUnauthorized()
    throw new Error('登录已过期，请重新登录')
  }
  return handle(res)
}

const jsonHeaders = () => ({ 'Content-Type': 'application/json' })

export const api = {
  // 登录
  login(username, password) {
    return request('/api/auth/login', {
      method: 'POST', headers: jsonHeaders(),
      body: JSON.stringify({ username, password })
    })
  },

  // 刷新令牌（无感续期 / 启动恢复会话）
  refresh(refreshToken) {
    return request('/api/auth/refresh', {
      method: 'POST', headers: jsonHeaders(),
      body: JSON.stringify({ refreshToken })
    })
  },

  // 二次密码确认（高危操作前校验当前登录用户密码）
  verifyPassword(password) {
    return request('/api/auth/verify-password', {
      method: 'POST', headers: jsonHeaders(),
      body: JSON.stringify({ password })
    })
  },

  // 列表（不传 tenantId 即返回全部租户数据，前端按 currentTenantId 过滤）
  getTenants() { return request('/api/tenants') },
  listDataSources() { return request('/api/datasources') },
  listDiscoveryRules() { return request('/api/discovery-rules') },
  listMaskRules() { return request('/api/mask-rules') },
  listDiscoveryTasks() { return request('/api/discovery-tasks') },
  listMaskTasks() { return request('/api/mask-tasks') },

  // 数据源
  createDataSource(body) { return request('/api/datasources', { method: 'POST', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  updateDataSource(id, body) { return request('/api/datasources/' + id, { method: 'PUT', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  deleteDataSource(id) { return request('/api/datasources/' + id, { method: 'DELETE' }) },
  testDataSource(id) { return request('/api/datasources/' + id + '/test', { method: 'POST' }) },
  testDataSourceConfig(body) { return request('/api/datasources/test', { method: 'POST', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  syncDataSourceMetadata(id) { return request('/api/datasources/' + id + '/sync', { method: 'POST' }) },
  listDataSourceTables(id, { keyword, sortBy, sortOrder } = {}) {
    const p = new URLSearchParams()
    if (keyword) p.set('keyword', keyword)
    if (sortBy) p.set('sortBy', sortBy)
    if (sortOrder) p.set('sortOrder', sortOrder)
    const qs = p.toString()
    return request('/api/datasources/' + id + '/tables' + (qs ? '?' + qs : ''))
  },
  sampleDataSourceTable(id, table, limit) { return request('/api/datasources/' + id + '/tables/' + encodeURIComponent(table) + '/sample?limit=' + (limit || 20)) },

  // 发现规则
  createDiscoveryRule(body) { return request('/api/discovery-rules', { method: 'POST', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  updateDiscoveryRule(id, body) { return request('/api/discovery-rules/' + id, { method: 'PUT', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  deleteDiscoveryRule(id) { return request('/api/discovery-rules/' + id, { method: 'DELETE' }) },

  // 发现任务
  createDiscoveryTask(body) { return request('/api/discovery-tasks', { method: 'POST', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  deleteDiscoveryTask(id) { return request('/api/discovery-tasks/' + id, { method: 'DELETE' }) },
  triggerDiscoveryTask(id) { return request('/api/discovery-tasks/' + id + '/trigger', { method: 'POST' }) },
  updateDiscoverySchedule(id, body) { return request('/api/discovery-tasks/' + id + '/schedule', { method: 'PUT', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  startDiscoveryExactCount(id) { return request('/api/discovery-tasks/' + id + '/exact-count', { method: 'POST' }) },
  getDiscoveryExactCount(id) { return request('/api/discovery-tasks/' + id + '/exact-count') },

  // 脱敏任务
  createMaskTask(body) { return request('/api/mask-tasks', { method: 'POST', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  getMaskTask(id) { return request('/api/mask-tasks/' + id) },
  triggerMaskTask(id) { return request('/api/mask-tasks/' + id + '/trigger', { method: 'POST' }) },
  deleteMaskTask(id) { return request('/api/mask-tasks/' + id, { method: 'DELETE' }) },
  // 定时调度预留接口（供外部调度框架：拉取待调度 cron 任务 → 到期后执行一次）
  listDueMaskTasks() { return request('/api/mask-tasks/due') },
  runMaskTask(id) { return request('/api/mask-tasks/' + id + '/run', { method: 'POST' }) },
  updateMaskSchedule(id, body) { return request('/api/mask-tasks/' + id + '/schedule', { method: 'PUT', headers: jsonHeaders(), body: JSON.stringify(body) }) },

  // 脱敏规则
  createMaskRule(body) { return request('/api/mask-rules', { method: 'POST', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  updateMaskRule(id, body) { return request('/api/mask-rules/' + id, { method: 'PUT', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  deleteMaskRule(id) { return request('/api/mask-rules/' + id, { method: 'DELETE' }) },

  // 用户管理
  listUsers() { return request('/api/users') },
  createUser(body) { return request('/api/users', { method: 'POST', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  updateUser(id, body) { return request('/api/users/' + id, { method: 'PUT', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  deleteUser(id) { return request('/api/users/' + id, { method: 'DELETE' }) },
  resetUserPassword(id, password) { return request('/api/users/' + id + '/password', { method: 'PUT', headers: jsonHeaders(), body: JSON.stringify({ password }) }) },

  // 角色管理
  listRoles() { return request('/api/roles') },
  createRole(body) { return request('/api/roles', { method: 'POST', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  updateRole(id, body) { return request('/api/roles/' + id, { method: 'PUT', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  deleteRole(id) { return request('/api/roles/' + id, { method: 'DELETE' }) },
  getRoleMenus(id) { return request('/api/roles/' + id + '/menus') },
  assignRoleMenus(id, menuIds) { return request('/api/roles/' + id + '/menus', { method: 'PUT', headers: jsonHeaders(), body: JSON.stringify(menuIds) }) },

  // 菜单树（角色授权）
  getMenuTree() { return request('/api/menus/tree') },

  // 性能配置
  getPerformanceSettings() { return request('/api/settings/performance') },
  updatePerformanceSettings(body) {
    return request('/api/settings/performance', {
      method: 'PUT', headers: jsonHeaders(), body: JSON.stringify(body)
    })
  },

  // 实时同步
  listSyncTasks() { return request('/api/sync-tasks') },
  createSyncTask(body) { return request('/api/sync-tasks', { method: 'POST', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  updateSyncTask(id, body) { return request('/api/sync-tasks/' + id, { method: 'PUT', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  deleteSyncTask(id) { return request('/api/sync-tasks/' + id, { method: 'DELETE' }) },
  startSyncTask(id) { return request('/api/sync-tasks/' + id + '/start', { method: 'POST' }) },
  stopSyncTask(id) { return request('/api/sync-tasks/' + id + '/stop', { method: 'POST' }) }
}
