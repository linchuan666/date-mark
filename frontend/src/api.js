// 数据访问层：封装对后端 Spring Boot API 的 fetch 调用。
// 开发期 Vite 会把 /api 代理到 http://localhost:8081（见 vite.config.js）。

let token = ''
let onUnauthorized = null

export function setToken(t) { token = t || '' }
export function clearToken() { token = '' }
export function setUnauthorizedHandler(fn) { onUnauthorized = fn }

async function request(path, options = {}) {
  const headers = { ...(options.headers || {}) }
  if (token) headers.Authorization = 'Bearer ' + token
  const res = await fetch(path, { ...options, headers })
  if (res.status === 401) {
    clearToken()
    if (onUnauthorized) onUnauthorized()
    throw new Error('登录已过期，请重新登录')
  }
  const body = await res.json().catch(() => ({}))
  if (body.code !== 0) throw new Error(body.message || '请求失败')
  return body.data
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
  deleteMaskTask(id) { return request('/api/mask-tasks/' + id, { method: 'DELETE' }) }
}
