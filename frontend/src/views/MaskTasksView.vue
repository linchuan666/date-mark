<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import Icon from '../components/Icon.vue'
import MaskWizard from '../components/MaskWizard.vue'
import ScheduleEditModal from '../components/ScheduleEditModal.vue'
import { maskTasks, findSource, findMaskTask, deleteMaskTask, triggerMask } from '../store'
import { statusMeta, esc, durationText } from '../utils'
import { toast } from '../toast'
import { confirmDialog } from '../confirm'

const router = useRouter()
const wizardOpen = ref(false)
const editTask = ref(null)

async function trigger(id) {
  const t = findMaskTask(id)
  try { await triggerMask(id) } catch (err) { toast(err.message, 'error'); return }
  toast('任务已触发：' + t.name, 'info')
}

function remove(id) {
  const t = findMaskTask(id)
  confirmDialog('删除脱敏任务', '确认删除任务 <b>' + esc(t.name) + '</b> 吗？', async () => {
    try { await deleteMaskTask(id); toast('任务已删除', 'success') }
    catch (err) { toast(err.message, 'error') }
  }, true)
}
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">脱敏任务</h1>
        <p class="page-desc">支持复制到目标表或原地脱敏回写源表，按敏感类型自动推荐脱敏规则</p>
      </div>
      <div class="page-actions">
        <button class="btn btn-primary" @click="wizardOpen = true"><Icon name="plus" :size="16" />新建脱敏任务</button>
      </div>
    </div>

    <div class="card">
      <div class="table-wrap">
        <table class="table">
          <thead>
            <tr><th>任务名称</th><th>表映射</th><th>字段规则</th><th>执行方式</th><th>状态</th><th style="width:150px">进度</th><th>创建时间</th><th style="text-align:right">操作</th></tr>
          </thead>
          <tbody>
            <tr v-for="t in maskTasks()" :key="t.id">
              <td><div class="cell-main">{{ t.name }}</div><div class="cell-sub">{{ findSource(t.sourceId)?.name || '数据源已删除' }}</div></td>
              <td class="mono">
                <template v-if="t.maskMode === 'inplace'">{{ t.sourceTable }} <span class="badge badge-tag">原地</span></template>
                <template v-else>{{ t.sourceTable }} → {{ t.targetTable }}</template>
              </td>
              <td class="num">{{ t.fieldRules.length }} 字段</td>
              <td>
                <template v-if="t.schedule === 'cron'"><span class="mono" style="color:var(--primary)">{{ t.cron }}</span> <span class="badge badge-tag">定时</span></template>
                <span v-else class="badge badge-tag">立即执行</span>
              </td>
              <td><span class="badge" :class="statusMeta(t.status)[0]"><span class="dot"></span>{{ statusMeta(t.status)[1] }}</span></td>
              <td>
                <div class="progress">
                  <div class="progress-track"><div class="progress-fill" :class="{ 'is-done': t.status === 'success' }" :style="{ width: t.progress + '%' }"></div></div>
                  <span class="progress-pct">{{ t.progress }}%</span>
                </div>
                <div v-if="t.processedRows != null" class="cell-sub">{{ Number(t.processedRows).toLocaleString() }} 行</div>
              </td>
              <td class="num" style="color:var(--text-3)">{{ t.createdAt }}<div v-if="t.elapsedMs != null" class="cell-sub">耗时 {{ durationText(t.elapsedMs) }}</div></td>
              <td>
                <div class="actions">
                  <button v-if="t.status === 'pending'" class="icon-btn" title="立即触发" @click="trigger(t.id)"><Icon name="play" :size="16" /></button>
                  <button class="icon-btn" title="查看详情" @click="router.push('/mask-task/' + t.id)"><Icon name="eye" :size="16" /></button>
                  <button v-if="t.schedule === 'cron'" class="icon-btn" title="重新设定定时计划" @click="editTask = t"><Icon name="edit" :size="16" /></button>
                  <button class="icon-btn danger" title="删除" @click="remove(t.id)"><Icon name="trash" :size="16" /></button>
                </div>
              </td>
            </tr>
            <tr v-if="!maskTasks().length">
              <td colspan="8" class="table-empty"><Icon name="key" :size="36" /><div>暂无脱敏任务，点击「新建脱敏任务」开始</div></td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <MaskWizard v-if="wizardOpen" @close="wizardOpen = false" @saved="wizardOpen = false" />
    <ScheduleEditModal v-if="editTask" :task="editTask" kind="mask" @close="editTask = null" @saved="editTask = null" />
  </div>
</template>
