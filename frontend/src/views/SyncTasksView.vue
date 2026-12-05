<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import Icon from '../components/Icon.vue'
import Modal from '../components/Modal.vue'
import { api } from '../api'
import { state, maskTasks } from '../store'
import { toast } from '../toast'
import { confirmDialog } from '../confirm'
import { esc, statusMeta } from '../utils'

const tasks = ref([])
const loading = ref(false)
const modalOpen = ref(false)
const saving = ref(false)

const form = reactive({
  name: '',
  maskTaskId: ''
})

// 只有 target 模式、已成功完成的全量脱敏任务才能作为基线
const baselineTasks = computed(() =>
  maskTasks().filter((t) => t.maskMode === 'target' && t.status === 'success')
)
const selected = computed(() =>
  baselineTasks.value.find((t) => t.id === form.maskTaskId) || null
)
const visibleTasks = computed(() =>
  tasks.value.filter((t) => t.tenantId === state.currentTenantId)
)

async function load() {
  loading.value = true
  try { tasks.value = await api.listSyncTasks() }
  catch (e) { toast(e.message, 'error') }
  finally { loading.value = false }
}

function openCreate() {
  form.name = ''
  form.maskTaskId = ''
  modalOpen.value = true
}

function onMaskChange() {
  if (selected.value && !form.name.trim()) {
    form.name = selected.value.name + ' 实时同步'
  }
}

async function save() {
  if (!form.name.trim()) { toast('请填写任务名称', 'warning'); return }
  if (!selected.value) { toast('请选择基线全量脱敏任务', 'warning'); return }
  if (!selected.value.binlogFile || !selected.value.binlogPos) {
    toast('该全量任务没有记录基线 binlog 位点，请重新执行一次全量脱敏', 'warning')
    return
  }
  saving.value = true
  try {
    await api.createSyncTask({
      tenantId: state.currentTenantId,
      name: form.name.trim(),
      maskTaskId: form.maskTaskId
    })
    toast('同步任务已创建，请点击启动', 'success')
    modalOpen.value = false
    load()
  } catch (e) {
    toast(e.message, 'error')
  } finally {
    saving.value = false
  }
}

async function start(t) {
  try { await api.startSyncTask(t.id); toast('已启动：' + t.name, 'success'); load() }
  catch (e) { toast(e.message, 'error') }
}

async function stop(t) {
  try { await api.stopSyncTask(t.id); toast('已停止：' + t.name, 'info'); load() }
  catch (e) { toast(e.message, 'error') }
}

function remove(t) {
  confirmDialog('删除同步任务', '确认删除 <b>' + esc(t.name) + '</b> 吗？', async () => {
    try { await api.deleteSyncTask(t.id); toast('已删除', 'success'); load() }
    catch (e) { toast(e.message, 'error') }
  }, true)
}

function statusClass(status) {
  if (status === 'paused') return 'badge-tag'
  return statusMeta(status)[0]
}

function statusText(status) {
  if (status === 'paused') return '已暂停'
  return statusMeta(status)[1]
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">实时同步</h1>
        <p class="page-desc">基于全量脱敏任务建立基线，从全量开始前的 binlog 位点持续同步 INSERT / UPDATE / DELETE。</p>
      </div>
      <div class="page-actions">
        <button class="btn btn-primary" @click="openCreate"><Icon name="plus" :size="16" />新建同步任务</button>
      </div>
    </div>

    <div class="callout callout-info" style="margin-bottom:16px">
      <Icon name="info" :size="18" />
      <div>
        <span class="callout-title">先有一条成功的 target 全量脱敏任务。</span>
        同步任务复用它的源表、目标表、字段规则，并从该任务<strong>开始执行前</strong>记录的 binlog 位点开始消费。
        这样全量期间发生的变更也会被重放，按主键幂等修正目标表。
        目标表必须与源表字段一致，源表必须有主键；DDL 变更会自动暂停任务。
      </div>
    </div>

    <div class="card">
      <div class="table-wrap">
        <table class="table">
          <thead>
            <tr><th>任务名称</th><th>源表 → 目标表</th><th>状态</th><th>最近事件</th><th>位点</th><th style="text-align:right">操作</th></tr>
          </thead>
          <tbody>
            <tr v-for="t in visibleTasks" :key="t.id">
              <td>
                <div class="cell-main">{{ t.name }}</div>
                <div class="cell-sub">{{ t.fieldRules.length }} 个字段规则</div>
              </td>
              <td class="mono">
                {{ t.sourceTable }} → {{ t.targetDb }}.{{ t.targetTable }}
                <div v-if="t.lastError" class="cell-sub" style="color:var(--danger)">{{ t.lastError }}</div>
              </td>
              <td><span class="badge" :class="statusClass(t.status)"><span class="dot"></span>{{ statusText(t.status) }}</span></td>
              <td class="cell-sub">{{ t.lastEventAt || '—' }}</td>
              <td class="mono cell-sub">
                <div>当前：{{ t.binlogFile ? t.binlogFile + ':' + t.binlogPos : '—' }}</div>
                <div>基线：{{ t.baselineBinlogFile ? t.baselineBinlogFile + ':' + t.baselineBinlogPos : '—' }}</div>
              </td>
              <td>
                <div class="actions">
                  <button v-if="t.status !== 'running'" class="icon-btn" title="启动" @click="start(t)"><Icon name="play" :size="16" /></button>
                  <button v-if="t.status === 'running'" class="icon-btn" title="停止" @click="stop(t)"><Icon name="close" :size="16" /></button>
                  <button class="icon-btn danger" title="删除" @click="remove(t)"><Icon name="trash" :size="16" /></button>
                </div>
              </td>
            </tr>
            <tr v-if="!visibleTasks.length">
              <td colspan="6" class="table-empty">
                <Icon name="zap" :size="36" />
                <div>暂无实时同步任务，点击「新建同步任务」开始</div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <Modal v-if="modalOpen" size="wide" @close="modalOpen = false">
      <div class="modal-head">
        <div class="modal-title">新建实时同步任务</div>
        <button class="modal-close" @click="modalOpen = false"><Icon name="close" :size="18" /></button>
      </div>
      <div class="modal-body">
        <div class="form-grid">
          <label class="field">
            <span class="field-label">任务名称 <span class="req">*</span></span>
            <input v-model="form.name" class="input" type="text" placeholder="如：个人信息实时同步" />
          </label>
          <label class="field">
            <span class="field-label">基线全量脱敏任务 <span class="req">*</span></span>
            <select v-model="form.maskTaskId" class="input" @change="onMaskChange">
              <option value="">请选择已成功的 target 脱敏任务</option>
              <option v-for="m in baselineTasks" :key="m.id" :value="m.id">
                {{ m.name }}（{{ m.sourceTable }} → {{ m.targetTable }}）
              </option>
            </select>
            <span class="cell-sub">只列出 target 模式且已成功的全量任务。</span>
          </label>
        </div>

        <div v-if="selected" class="card card-pad" style="margin-top:14px">
          <div class="kv-grid">
            <div class="kv-item"><div class="kv-k">源表</div><div class="kv-v mono">{{ selected.sourceTable }}</div></div>
            <div class="kv-item"><div class="kv-k">目标表</div><div class="kv-v mono">{{ selected.targetDb }}.{{ selected.targetTable }}</div></div>
            <div class="kv-item"><div class="kv-k">字段规则</div><div class="kv-v">{{ selected.fieldRules.length }} 个</div></div>
            <div class="kv-item">
              <div class="kv-k">基线位点</div>
              <div class="kv-v mono">
                {{ selected.binlogFile ? selected.binlogFile + ':' + selected.binlogPos : '未记录（需要重新执行全量脱敏）' }}
              </div>
            </div>
          </div>
          <div v-if="!selected.binlogFile || !selected.binlogPos" class="callout callout-warn" style="margin-top:12px">
            <Icon name="alert" :size="18" />
            <div>该全量任务没有基线位点。请先重新执行一次 target 全量脱敏（需要配置 cdc 复制账号），再创建同步任务。</div>
          </div>
        </div>
      </div>
      <div class="modal-foot">
        <button class="btn btn-secondary" @click="modalOpen = false">取消</button>
        <button class="btn btn-primary" :disabled="saving" @click="save">
          <Icon name="check" :size="16" />{{ saving ? '保存中…' : '创建任务' }}
        </button>
      </div>
    </Modal>
  </div>
</template>