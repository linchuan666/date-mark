<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Icon from '../components/Icon.vue'
import { findDiscTask, findSource, discRuleById, getDiscoveryResult, triggerDiscovery, retryDiscovery } from '../store'
import { api } from '../api'
import { statusMeta } from '../utils'
import { toast } from '../toast'

const route = useRoute()
const router = useRouter()

const t = computed(() => findDiscTask(route.params.id))
const src = computed(() => (t.value ? findSource(t.value.sourceId) : null))
const res = computed(() => (t.value && t.value.status === 'success' ? getDiscoveryResult(t.value) : null))
const ruleNames = computed(() => (t.value ? t.value.ruleIds.map((id) => { const r = discRuleById(id); return r ? r.name : id }) : []))

// ---- 精确行数统计（异步，每表最多 3 秒，超时回退估算） ----
const exact = ref(null)
const exactLoading = ref(false)
let exactTimer = null

function clearExactTimer() {
  if (exactTimer) { clearInterval(exactTimer); exactTimer = null }
}

async function pollExact() {
  if (!t.value) { clearExactTimer(); exactLoading.value = false; return }
  try {
    const r = await api.getDiscoveryExactCount(t.value.id)
    exact.value = r
    if (r.status !== 'running') {
      clearExactTimer()
      exactLoading.value = false
    }
  } catch (err) {
    clearExactTimer()
    exactLoading.value = false
    toast(err.message, 'error')
  }
}

async function exactCount() {
  if (exactLoading.value) return
  exactLoading.value = true
  try {
    const r = await api.startDiscoveryExactCount(t.value.id)
    exact.value = r
    if (r.status === 'running') {
      clearExactTimer()
      exactTimer = setInterval(pollExact, 1000)
    } else {
      exactLoading.value = false
    }
  } catch (err) {
    exactLoading.value = false
    toast(err.message, 'error')
  }
}

watch(() => route.params.id, () => {
  clearExactTimer()
  exact.value = null
  exactLoading.value = false
})
onUnmounted(clearExactTimer)

async function trigger() {
  clearExactTimer()
  exact.value = null
  exactLoading.value = false
  try {
    const saved = await triggerDiscovery(t.value.id)
    toast(saved.status === 'success' ? '任务执行完成' : ('任务执行失败：' + (saved.error || '')), saved.status === 'success' ? 'success' : 'warning')
  } catch (err) { toast(err.message, 'error') }
}
async function retry() {
  clearExactTimer()
  exact.value = null
  exactLoading.value = false
  try {
    const saved = await retryDiscovery(t.value.id)
    toast(saved.status === 'success' ? '任务执行完成' : ('任务执行失败：' + (saved.error || '')), saved.status === 'success' ? 'success' : 'warning')
  } catch (err) { toast(err.message, 'error') }
}
</script>

<template>
  <div v-if="!t" class="card card-pad">
    <div class="empty-state"><div class="e-title">任务不存在</div></div>
  </div>

  <div v-else>
    <div class="page-head">
      <div>
        <h1 class="page-title" style="display:flex;align-items:center;gap:10px">{{ t.name }} <span class="badge" :class="statusMeta(t.status)[0]"><span class="dot"></span>{{ statusMeta(t.status)[1] }}</span></h1>
        <p class="page-desc">创建于 {{ t.createdAt }}<template v-if="t.finishedAt"> · 完成于 {{ t.finishedAt }}</template></p>
      </div>
      <div class="page-actions">
        <button class="btn btn-secondary" @click="router.push('/discovery-tasks')"><Icon name="arrowRight" :size="16" />返回</button>
        <button v-if="t.status === 'pending'" class="btn btn-primary" @click="trigger"><Icon name="play" :size="16" />立即触发</button>
        <button v-if="t.status === 'success'" class="btn btn-primary" @click="trigger"><Icon name="refresh" :size="16" />重新扫描</button>
        <button v-if="t.status === 'success'" class="btn btn-secondary" :disabled="exactLoading" @click="exactCount"><Icon name="zap" :size="16" />{{ exactLoading ? '统计中…' : '精确统计' }}</button>
        <button v-if="t.status === 'failed'" class="btn btn-primary" @click="retry"><Icon name="refresh" :size="16" />重试</button>
      </div>
    </div>

    <div class="card card-pad" style="margin-bottom:16px">
      <div class="kv-grid">
        <div class="kv-item"><div class="kv-k">数据源</div><div class="kv-v">{{ src ? src.name + '（' + src.type + '）' : '已删除' }}</div></div>
        <div class="kv-item"><div class="kv-k">主机地址</div><div class="kv-v">{{ src ? src.host + ':' + src.port : '—' }}</div></div>
        <div class="kv-item"><div class="kv-k">扫描范围</div><div class="kv-v">{{ t.tableIds.length }} 张表</div></div>
        <div class="kv-item"><div class="kv-k">应用规则</div><div class="kv-v">{{ ruleNames.length }} 条</div></div>
        <div class="kv-item"><div class="kv-k">执行方式</div><div class="kv-v">{{ t.schedule === 'cron' ? '定时 · ' + t.cron : '立即执行' }}</div></div>
        <div class="kv-item">
          <div class="kv-k">当前进度</div>
          <div class="kv-v">
            <div class="progress">
              <div class="progress-track"><div class="progress-fill" :class="{ 'is-done': t.status === 'success' }" :style="{ width: t.progress + '%' }"></div></div>
              <span class="progress-pct">{{ t.progress }}%</span>
            </div>
          </div>
        </div>
      </div>
      <div style="margin-top:14px">
        <span class="field-label" style="margin-bottom:8px">应用规则明细</span>
        <div><span v-for="n in ruleNames" :key="n" class="match-chip">{{ n }}</span></div>
      </div>
    </div>

    <template v-if="t.status === 'success' && res">
      <div class="result-summary">
        <div class="result-chip"><div class="r-num">{{ res.summary.tables }}</div><div class="r-label">扫描表数</div></div>
        <div class="result-chip"><div class="r-num">{{ res.summary.rows.toLocaleString() }}</div><div class="r-label" title="基于元数据估算，非实际扫描行数">估算行数</div></div>
        <div class="result-chip"><div class="r-num" style="color:var(--primary)">{{ res.summary.hits }}</div><div class="r-label">命中字段数</div></div>
        <div v-if="exact && exact.status === 'success'" class="result-chip">
          <div class="r-num">{{ exact.total.toLocaleString() }}</div>
          <div class="r-label">{{ exact.estimatedCount ? '统计行数（含估算）' : '精确行数' }}</div>
        </div>
      </div>

      <div v-if="exact" class="callout" :class="exact.status === 'failed' ? 'callout-warn' : 'callout-info'" style="margin-bottom:16px">
        <Icon :name="exact.status === 'failed' ? 'alert' : 'zap'" :size="18" />
        <div>
          <span class="callout-title">{{ exact.status === 'running' ? '正在精确统计行数…' : (exact.status === 'failed' ? '精确统计失败' : (exact.status === 'idle' ? '尚未统计' : '精确统计完成')) }}</span>
          {{ exact.message || '每表最多等待 3 秒，超时自动回退为估算值。' }}
          <div v-if="exact.tables && exact.tables.length" style="margin-top:8px;display:flex;flex-wrap:wrap;gap:8px">
            <span v-for="tc in exact.tables" :key="tc.tableName" class="match-chip" :title="tc.error || ''">
              {{ tc.tableName }}：{{ tc.count != null ? tc.count.toLocaleString() : '—' }}
              <b style="margin-left:4px">{{ tc.exact ? '精确' : '估算' }}</b>
            </span>
          </div>
        </div>
      </div>
      <div class="card">
        <div class="card-head"><div><div class="card-title">发现结果明细</div><div class="card-sub">命中敏感类型的表与字段</div></div></div>
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>表</th><th>字段</th><th>字段类型</th><th>命中的敏感类型</th></tr></thead>
            <tbody>
              <tr v-for="it in res.items" :key="it.table + it.column">
                <td class="mono">{{ it.table }}<div class="cell-sub">{{ it.tableComment }}</div></td>
                <td class="mono">{{ it.column }}</td>
                <td class="mono" style="color:var(--text-3)">{{ it.columnType }}</td>
                <td><span class="match-chip">{{ it.ruleName }}</span></td>
              </tr>
              <tr v-if="!res.items.length"><td colspan="4" class="table-empty">未发现命中的敏感字段</td></tr>
            </tbody>
          </table>
        </div>
      </div>
    </template>
    <div v-else-if="t.status === 'running'" class="callout callout-info"><Icon name="activity" :size="18" /><div><span class="callout-title">任务执行中…</span> 正在扫描数据源，进度将实时更新，完成后自动生成发现结果。</div></div>
    <div v-else-if="t.status === 'pending'" class="callout callout-info"><Icon name="clock" :size="18" /><div><span class="callout-title">任务待执行。</span> 该任务为定时任务，可点击下方「立即触发」开始执行。</div></div>
    <div v-else-if="t.status === 'failed'" class="callout callout-warn"><Icon name="alert" :size="18" /><div><span class="callout-title">任务执行失败。</span> {{ t.error || '请检查数据源连接状态后重试。' }}</div></div>
  </div>
</template>
