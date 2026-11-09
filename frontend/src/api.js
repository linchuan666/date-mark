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
          if (body.data.refreshToken) setRefreshToken(body.data.refreshToken)  // refresh token 轮换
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

  // 发现规则
  createDiscoveryRule(body) { return request('/api/discovery-rules', { method: 'POST', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  updateDiscoveryRule(id, body) { return request('/api/discovery-rules/' + id, { method: 'PUT', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  deleteDiscoveryRule(id) { return request('/api/discovery-rules/' + id, { method: 'DELETE' }) },

  // 发现任务
  createDiscoveryTask(body) { return request('/api/discovery-tasks', { method: 'POST', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  deleteDiscoveryTask(id) { return request('/api/discovery-tasks/' + id, { method: 'DELETE' }) },

  // 脱敏任务
  createMaskTask(body) { return request('/api/mask-tasks', { method: 'POST', headers: jsonHeaders(), body: JSON.stringify(body) }) },
  deleteMaskTask(id) { return request('/api/mask-tasks/' + id, { method: 'DELETE' }) },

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
  getMenuTree() { return request('/api/menus/tree') }
}
