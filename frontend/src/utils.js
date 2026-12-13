// 纯工具函数与展示映射（不含任何状态）

export function esc(s) {
  if (s === null || s === undefined) return ''
  return String(s).replace(/[&<>"']/g, (c) => (
    { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]
  ))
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

const RECOMMEND = {
  id_card: 'mr_id_card_hide', phone: 'mr_phone_hide', name: 'mr_name_mask',
  contact_name: 'mr_name_mask', email: 'mr_email_mask', address: 'mr_char_replace',
  bank_card: 'mr_bank_card_tail', plate_no: 'mr_char_replace', birthday: 'mr_char_replace',
  amount: 'mr_fpe', salary: 'mr_ope'
}
export function recommendRule(sensitiveType) {
  return RECOMMEND[sensitiveType] || null
}
