<script setup>
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import Icon from '../components/Icon.vue'
import { discTasks, maskTasks, findSource } from '../store'
import { statusMeta } from '../utils'

const router = useRouter()
const filter = ref('all')

const all = computed(() => {
  return discTasks().map((t) => ({ ...t, _kind: 'discovery' }))
    .concat(maskTasks().map((t) => ({ ...t, _kind: 'mask' })))
})

const filtered = computed(() => all.value
  .filter((t) => filter.value === 'all' || t._kind === filter.value)
  .sort((a, b) => (b.createdAt || '').localeCompare(a.createdAt || '')))

const stats = computed(() => ({
  all: all.value.length,
  running: all.value.filter((t) => t.status === 'running').length,
  success: all.value.filter((t) => t.status === 'success').length,
  failed: all.value.filter((t) => t.status === 'failed').length
}))

const discCount = computed(() => discTasks().length)
const maskCount = computed(() => maskTasks().length)

function detailRoute(t) { return t._kind === 'discovery' ? '/discovery-task/' + t.id : '/mask-task/' + t.id }
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">任务中心</h1>
        <p class="page-desc">统一查看发现任务与脱敏任务的执行情况</p>
      </div>
    </div>

    <div class="stats-row">
      <div class="stat-card">
        <div class="stat-label">全部任务</div>
        <div class="stat-value">{{ stats.all }}</div>
        <div class="stat-foot">发现 {{ discCount }} · 脱敏 {{ maskCount }}</div>
        <div class="stat-ico indigo"><Icon name="list" :size="20" /></div>
      </div>
      <div class="stat-card">
        <div class="stat-label">执行中</div>
        <div class="stat-value">{{ stats.running }}</div>
        <div class="stat-foot">实时更新</div>
        <div class="stat-ico amber"><Icon name="activity" :size="20" /></div>
      </div>
      <div class="stat-card">
        <div class="stat-label">已成功</div>
        <div class="stat-value">{{ stats.success }}</div>
        <div class="stat-foot">累计完成</div>
        <div class="stat-ico green"><Icon name="check" :size="20" /></div>
      </div>
      <div class="stat-card">
        <div class="stat-label">失败</div>
        <div class="stat-value">{{ stats.failed }}</div>
        <div class="stat-foot">需关注</div>
        <div class="stat-ico red"><Icon name="alert" :size="20" /></div>
      </div>
    </div>

    <div class="tabs" style="margin-bottom:16px;background:var(--surface);border-radius:10px 10px 0 0;padding:0 12px">
      <div class="tab" :class="{ 'is-active': filter === 'all' }" @click="filter = 'all'">全部 <span class="tab-count">{{ stats.all }}</span></div>
      <div class="tab" :class="{ 'is-active': filter === 'discovery' }" @click="filter = 'discovery'">发现任务 <span class="tab-count">{{ discCount }}</span></div>
      <div class="tab" :class="{ 'is-active': filter === 'mask' }" @click="filter = 'mask'">脱敏任务 <span class="tab-count">{{ maskCount }}</span></div>
    </div>

    <div class="card">
      <div class="table-wrap">
        <table class="table">
          <thead><tr><th>任务名称</th><th>类型</th><th>范围 / 映射</th><th>状态</th><th style="width:150px">进度</th><th>创建时间</th><th></th></tr></thead>
          <tbody>
            <tr v-for="t in filtered" :key="t._kind + t.id">
              <td><div class="cell-main">{{ t.name }}</div><div class="cell-sub">{{ findSource(t.sourceId)?.name || '已删除' }}</div></td>
              <td><span v-if="t._kind === 'discovery'" class="badge badge-blue">发现</span><span v-else class="badge badge-violet">脱敏</span></td>
              <td v-if="t._kind === 'discovery'" class="num">{{ t.tableIds.length }} 张表</td>
              <td v-else class="mono">{{ t.sourceTable }} → {{ t.targetTable }}</td>
              <td><span class="badge" :class="statusMeta(t.status)[0]"><span class="dot"></span>{{ statusMeta(t.status)[1] }}</span></td>
              <td>
                <div class="progress">
                  <div class="progress-track"><div class="progress-fill" :class="{ 'is-done': t.status === 'success', 'is-fail': t.status === 'failed' }" :style="{ width: t.progress + '%' }"></div></div>
                  <span class="progress-pct">{{ t.progress }}%</span>
                </div>
              </td>
              <td class="num" style="color:var(--text-3)">{{ t.createdAt }}</td>
              <td style="text-align:right"><button class="btn btn-ghost btn-sm" @click="router.push(detailRoute(t))">详情 <Icon name="chevronRight" :size="14" /></button></td>
            </tr>
            <tr v-if="!filtered.length">
              <td colspan="7" class="table-empty"><Icon name="list" :size="36" /><div>暂无任务</div></td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>
