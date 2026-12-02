// 纯工具函数与展示映射（不含任何状态）

export function esc(s) {
  if (s === null || s === undefined) return ''
  return String(s).replace(/[&<>"']/g, (c) => (
    { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]
  ))
}

export function hashStr(str) {
  let h = 5381
  for (let i = 0; i < str.length; i++) h = ((h << 5) + h + str.charCodeAt(i)) >>> 0
  return h
}

export function randFrom(str, n) {
  let seed = hashStr(str)
  let out = ''
  const chars = '0123456789abcdef'
  for (let i = 0; i < n; i++) { seed = (seed * 1103515245 + 12345) >>> 0; out += chars[seed % 16] }
  return out
}

export function nowStr() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate()) + ' ' + p(d.getHours()) + ':' + p(d.getMinutes())
}

// ---- 数据类型 / 状态映射 ----
// 把毫秒数格式化成「xx ms / x.x s / x min y s」，用于展示任务耗时
export function durationText(ms) {
  if (ms == null || ms === '') return '—'
  const n = Number(ms)
  if (Number.isNaN(n) || n < 0) return '—'
  if (n < 1000) return n + ' ms'
  if (n < 60000) return (n / 1000).toFixed(1) + ' s'
  const m = Math.floor(n / 60000)
  const s = Math.round((n % 60000) / 1000)
  return m + ' min ' + s + ' s'
}

export const DS_TYPES = {
  MySQL: 'badge-blue', Oracle: 'badge-red', StarRocks: 'badge-violet', Hive: 'badge-amber'
}
export const DS_TYPE_ICON = { MySQL: 'database', Oracle: 'database', StarRocks: 'database', Hive: 'file' }

export function statusMeta(status) {
  const map = {
    success: ['badge-green', '成功'], running: ['badge-amber', '执行中'],
    pending: ['badge-gray', '待执行'], failed: ['badge-red', '失败']
  }
  return map[status] || map.pending
}
export function connMeta(status) {
  const map = {
    connected: ['badge-green', '已连接'], error: ['badge-red', '连接失败'], unknown: ['badge-gray', '未测试']
  }
  return map[status] || map.unknown
}
export function algoMeta(algo) {
  const map = {
    char: ['algo-char', '字符掩码'], fpe: ['algo-fpe', '保型加密'],
    ope: ['algo-ope', '保序加密'], token: ['algo-token', '保留映射'], rand: ['algo-rand', '随机化']
  }
  return map[algo] || ['algo-char', algo]
}
export function catMeta(cat) {
  return cat === 'dynamic' ? ['badge-violet', '动态脱敏'] : ['badge-blue', '静态脱敏']
}
export function revMeta(reversible) {
  return reversible ? ['badge-green', '可还原'] : ['badge-gray', '不可还原']
}

export function sensitiveCount(t) {
  return t.columns.filter((c) => c.sensitive).length
}

// ---- 样例值 & 脱敏模拟 ----
export const SAMPLE_VALUES = {
  id_card: '110101199003071234', phone: '13812345678', name: '张三丰',
  email: 'zhangsan@example.com', bank_card: '6222021234567890123',
  address: '北京市朝阳区建国路88号', plate_no: '京A12345', birthday: '1990-03-07',
  contact_name: '李四', amount: '3580.00', salary: '23500.00', ip: '192.168.10.25', wechat: 'zhangsan_wx'
}

export function maskValue(rule, valStr) {
  const algo = rule.algorithm
  const v = valStr == null ? '' : String(valStr)
  if (algo === 'char') {
    if (rule.id === 'mr_phone_hide' || rule.id === 'mr_dyn_phone') return v.slice(0, 3) + '****' + v.slice(7)
    if (rule.id === 'mr_id_card_hide' || rule.id === 'mr_dyn_id_card') return v.slice(0, 6) + '********' + v.slice(-4)
    if (rule.id === 'mr_name_mask') return v.slice(0, 1) + '*'.repeat(Math.max(1, v.length - 1))
    if (rule.id === 'mr_email_mask') { const i = v.indexOf('@'); return i < 0 ? v : v.slice(0, 1) + '*****' + v.slice(i) }
    if (rule.id === 'mr_bank_card_tail') return '*'.repeat(Math.max(0, v.length - 4)) + v.slice(-4)
    return '*'.repeat(v.length || 8)
  }
  if (algo === 'token') return 'P-' + randFrom(v, 10)
  if (algo === 'fpe' || algo === 'ope' || algo === 'rand') {
    const n = parseFloat(v)
    if (isNaN(n)) return v
    let out
    if (algo === 'rand') out = (n * (0.7 + (randFrom(v, 2) / 255) * 0.6)).toFixed(2)
    else if (algo === 'ope') out = (n * 1.37 + 235.12).toFixed(2)
    else out = ((n + 0.5) * 1.79 + 6.31).toFixed(2)
    return out
  }
  return v
}

const RECOMMEND = {
  id_card: 'mr_id_card_hide', phone: 'mr_phone_hide', name: 'mr_name_mask',
  contact_name: 'mr_name_mask', email: 'mr_email_mask', address: 'mr_char_replace',
  bank_card: 'mr_bank_card_tail', plate_no: 'mr_char_replace', birthday: 'mr_char_replace',
  amount: 'mr_fpe', salary: 'mr_ope'
}
export function recommendRule(sensitiveType) {
  return RECOMMEND[sensitiveType] || null
}
