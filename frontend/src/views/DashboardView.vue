<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import Icon from '../components/Icon.vue'
import { tenant, dsList, discTasks, maskTasks, findSource, getDiscoveryResult } from '../store'
import { statusMeta } from '../utils'

const router = useRouter()

const ds = computed(() => dsList())
const dt = computed(() => discTasks())
const mt = computed(() => maskTasks())

const running = computed(() => dt.value.concat(mt.value).filter((t) => t.status === 'running').length)

const dist = computed(() => {
  const d = {}
  dt.value.forEach((t) => {
    if (t.status !== 'success') return
    getDiscoveryResult(t).items.forEach((it) => { d[it.ruleName] = (d[it.ruleName] || 0) + 1 })
  })
  return Object.keys(d).map((k) => ({ k, v: d[k] })).sort((a, b) => b.v - a.v)
})
const maxV = computed(() => (dist.value.length ? dist.value[0].v : 1))
const SERIES = ['var(--series-1)', 'var(--series-2)', 'var(--series-3)', 'var(--series-4)', 'var(--series-5)', 'var(--series-6)', 'var(--series-7)', 'var(--series-8)']

const recent = computed(() =>
  dt.value.concat(mt.value)
    .map((t) => ({ ...t, kind: t.tableIds ? 'discovery' : 'mask' }))
    .sort((a, b) => (b.createdAt || '').localeCompare(a.createdAt || ''))
    .slice(0, 5)
)

const foundFields = computed(() =>
  dt.value.reduce((s, t) => (t.status === 'success' ? s + getDiscoveryResult(t).summary.hits : s), 0)
)

const stats = computed(() => [
  { label: '数据源', value: ds.value.length, foot: '其中已连接 ' + ds.value.filter((d) => d.status === 'connected').length + ' 个', color: 'indigo', icon: 'database' },
  { label: '发现任务', value: dt.value.length, foot: '执行中 ' + dt.value.filter((t) => t.status === 'running').length + ' 个', color: 'blue', icon: 'search' },
  { label: '脱敏任务', value: mt.value.length, foot: '定时任务 ' + mt.value.filter((t) => t.schedule === 'cron').length + ' 个', color: 'violet', icon: 'key' },
  { label: '已发现敏感字段', value: foundFields.value, foot: '本租户累计命中', color: 'amber', icon: 'zap' }
])

function srcName(t) { const s = findSource(t.sourceId); return s ? s.name : '-' }
function barWidth(v) { return Math.max(4, Math.round((v / maxV.value) * 100)) }
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">数据脱敏控制台</h1>
        <p class="page-desc">{{ tenant().name }} · {{ tenant().desc }}</p>
      </div>
      <div class="page-actions">
        <button class="btn btn-secondary" @click="router.push('/discovery-tasks')"><Icon name="search" :size="16" />发起发现扫描</button>
        <button class="btn btn-primary" @click="router.push('/mask-tasks')"><Icon name="key" :size="16" />新建脱敏任务</button>
      </div>
    </div>

    <div class="stats-row">
      <div v-for="s in stats" :key="s.label" class="stat-card">
        <div class="stat-label">{{ s.label }}</div>
        <div class="stat-value">{{ s.value }}</div>
        <div class="stat-foot">{{ s.foot }}</div>
        <div class="stat-ico" :class="s.color"><Icon :name="s.icon" :size="20" /></div>
      </div>
    </div>

    <div style="display:grid;grid-template-columns:1fr 1.35fr;gap:16px">
      <div class="card viz-root">
        <div class="card-head">
          <div>
            <div class="card-title">敏感字段类型分布</div>
            <div class="card-sub">基于已完成的发现任务</div>
          </div>
        </div>
        <div class="card-pad">
          <div v-if="dist.length">
            <div v-for="(d, i) in dist" :key="d.k" class="hbar-row">
              <div class="hbar-label">{{ d.k }}</div>
              <div class="hbar-track">
                <div class="hbar-fill" :style="{ width: barWidth(d.v) + '%', background: SERIES[i % SERIES.length] }"></div>
              </div>
              <div class="hbar-val">{{ d.v }}</div>
            </div>
          </div>
          <div v-else class="table-empty">暂无已完成的发现任务数据</div>
        </div>
      </div>

      <div class="card">
        <div class="card-head">
          <div>
            <div class="card-title">最近任务</div>
            <div class="card-sub">发现与脱敏任务</div>
          </div>
          <button class="btn btn-ghost btn-sm" @click="router.push('/tasks')">查看全部 <Icon name="chevronRight" :size="14" /></button>
        </div>
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>任务名称</th><th>类型</th><th>状态</th><th style="width:170px">进度</th><th>创建时间</th></tr></thead>
            <tbody>
              <tr v-for="t in recent" :key="t.id">
                <td><div class="cell-main">{{ t.name }}</div><div class="cell-sub">{{ srcName(t) }}</div></td>
                <td><span class="badge" :class="t.kind === 'discovery' ? 'badge-blue' : 'badge-violet'">{{ t.kind === 'discovery' ? '发现' : '脱敏' }}</span></td>
                <td><span class="badge" :class="statusMeta(t.status)[0]"><span class="dot"></span>{{ statusMeta(t.status)[1] }}</span></td>
                <td>
                  <div class="progress">
                    <div class="progress-track"><div class="progress-fill" :class="{ 'is-done': t.status === 'success', 'is-fail': t.status === 'failed' }" :style="{ width: t.progress + '%' }"></div></div>
                    <span class="progress-pct">{{ t.progress }}%</span>
                  </div>
                </td>
                <td class="num" style="color:var(--text-3)">{{ t.createdAt }}</td>
              </tr>
              <tr v-if="!recent.length"><td colspan="5" class="table-empty">暂无任务</td></tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>
  </div>
</template>
