<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import Icon from '../components/Icon.vue'
import DiscoveryWizard from '../components/DiscoveryWizard.vue'
import ScheduleEditModal from '../components/ScheduleEditModal.vue'
import { discTasks, findSource, findDiscTask, deleteDiscoveryTask, triggerDiscovery } from '../store'
import { statusMeta, esc } from '../utils'
import { toast } from '../toast'
import { confirmDialog } from '../confirm'

const router = useRouter()
const wizardOpen = ref(false)
const editTask = ref(null)

async function trigger(id) {
  const t = findDiscTask(id)
  try {
    const saved = await triggerDiscovery(id)
    toast(saved.status === 'success' ? ('任务执行完成：' + t.name) : ('任务执行失败：' + (saved.error || t.name)), saved.status === 'success' ? 'success' : 'warning')
  } catch (err) { toast(err.message, 'error') }
}

function remove(id) {
  const t = findDiscTask(id)
  confirmDialog('删除发现任务', '确认删除任务 <b>' + esc(t.name) + '</b> 吗？', async () => {
    try { await deleteDiscoveryTask(id); toast('任务已删除', 'success') }
    catch (err) { toast(err.message, 'error') }
  }, true)
}
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">敏感数据发现任务</h1>
        <p class="page-desc">扫描数据源，识别表与字段中命中的敏感数据类型</p>
      </div>
      <div class="page-actions">
        <button class="btn btn-primary" @click="wizardOpen = true"><Icon name="plus" :size="16" />新建扫描任务</button>
      </div>
    </div>

    <div class="card">
      <div class="table-wrap">
        <table class="table">
          <thead>
            <tr><th>任务名称</th><th>扫描范围</th><th>规则数</th><th>执行方式</th><th>状态</th><th style="width:150px">进度</th><th>创建时间</th><th style="text-align:right">操作</th></tr>
          </thead>
          <tbody>
            <tr v-for="t in discTasks()" :key="t.id">
              <td><div class="cell-main">{{ t.name }}</div><div class="cell-sub">{{ findSource(t.sourceId)?.name || '数据源已删除' }}</div></td>
              <td class="num">{{ t.tableIds.length }} 张表</td>
              <td class="num">{{ t.ruleIds.length }} 条规则</td>
              <td>
                <template v-if="t.schedule === 'cron'"><span class="mono" style="color:var(--primary)">{{ t.cron }}</span> <span class="badge badge-tag">定时</span></template>
                <span v-else class="badge badge-tag">立即执行</span>
              </td>
              <td><span class="badge" :class="statusMeta(t.status)[0]"><span class="dot"></span>{{ statusMeta(t.status)[1] }}</span></td>
              <td>
                <div class="progress">
                  <div class="progress-track"><div class="progress-fill" :class="{ 'is-done': t.status === 'success', 'is-fail': t.status === 'failed' }" :style="{ width: t.progress + '%' }"></div></div>
                  <span class="progress-pct">{{ t.progress }}%</span>
                </div>
              </td>
              <td class="num" style="color:var(--text-3)">{{ t.createdAt }}</td>
              <td>
                <div class="actions">
                  <button v-if="t.status === 'pending'" class="icon-btn" title="立即触发" @click="trigger(t.id)"><Icon name="play" :size="16" /></button>
                  <button v-if="t.status === 'success' || t.status === 'failed'" class="icon-btn" title="重新扫描" @click="trigger(t.id)"><Icon name="refresh" :size="16" /></button>
                  <button class="icon-btn" title="查看详情" @click="router.push('/discovery-task/' + t.id)"><Icon name="eye" :size="16" /></button>
                  <button v-if="t.schedule === 'cron'" class="icon-btn" title="重新设定定时计划" @click="editTask = t"><Icon name="edit" :size="16" /></button>
                  <button class="icon-btn danger" title="删除" @click="remove(t.id)"><Icon name="trash" :size="16" /></button>
                </div>
              </td>
            </tr>
            <tr v-if="!discTasks().length">
              <td colspan="8" class="table-empty"><Icon name="search" :size="36" /><div>暂无发现任务，点击「新建扫描任务」开始</div></td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <DiscoveryWizard v-if="wizardOpen" @close="wizardOpen = false" @saved="wizardOpen = false" />
    <ScheduleEditModal v-if="editTask" :task="editTask" kind="discovery" @close="editTask = null" @saved="editTask = null" />
  </div>
</template>
