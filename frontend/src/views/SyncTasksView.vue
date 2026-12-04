<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import Icon from '../components/Icon.vue'
import Modal from '../components/Modal.vue'
import { api } from '../api'
import { state, dsList } from '../store'
import { toast } from '../toast'
import { confirmDialog } from '../confirm'
import { esc, statusMeta } from '../utils'

const tasks = ref([])
const loading = ref(false)
const modalOpen = ref(false)
const saving = ref(false)
const tables = ref([])
const selectedTable = ref(null)

const form = reactive({
  name: '',
  sourceId: '',
  sourceTable: '',
  targetDb: '',
  targetTable: '',
  rules: {}
})

const rules = computed(() => state.maskRules.filter((r) => r.category === 'static'))
const currentSource = computed(() => dsList().find((s) => s.id === form.sourceId))
const visibleTasks = computed(() => tasks.value.filter((t) => t.tenantId === state.currentTenantId))

async function load() {
  loading.value = true
  try { tasks.value = await api.listSyncTasks() }
  catch (e) { toast(e.message, 'error') }
  finally { loading.value = false }
}

function openCreate() {
  form.name = ''
  form.sourceId = ''
  form.sourceTable = ''
  form.targetDb = ''
  form.targetTable = ''
  form.rules = {}
  tables.value = []
  selectedTable.value = null
  modalOpen.value = true
}

async function onSourceChange() {
  form.sourceTable = ''
  form.targetTable = ''
  form.targetDb = currentSource.value ? (currentSource.value.database || '') : ''
  form.rules = {}
  selectedTable.value = null
  tables.value = []
  if (!form.sourceId) return
  try { tables.value = await api.listDataSourceTables(form.sourceId) }
  catch (e) { toast(e.message, 'error') }
}

function onTableChange() {
  const t = tables.value.find((x) => x.tableName === form.sourceTable)
  selectedTable.value = t || null
  form.rules = {}
  if (t) {
    form.targetTable = t.tableName + '_masked'
    form.targetDb = currentSource.value ? (currentSource.value.database || '') : ''
  } else {
    form.targetTable = ''
  }
}

function setRule(column, ruleId) {
  if (ruleId) form.rules[column] = ruleId
  else delete form.rules[column]
}

async function save() {
  if (!form.name.trim()) { toast('请填写任务名称', 'warning'); return }
  if (!form.sourceId || !form.sourceTable) { toast('请选择数据源和源表', 'warning'); return }
  if (!form.targetTable.trim()) { toast('请填写目标表', 'warning'); return }
  if (!selectedTable.value) { toast('请先选择源表', 'warning'); return }

  const fieldRules = selectedTable.value.columns
    .filter((c) => form.rules[c.columnName])
    .map((c) => ({
      column: c.columnName,
      columnType: c.columnType,
      sensitiveType: c.sensitiveType,
      ruleId: form.rules[c.columnName]
    }))
  if (!fieldRules.length) { toast('请至少为一个字段选择脱敏规则', 'warning'); return }

  saving.value = true
  try {
    await api.createSyncTask({
      tenantId: state.currentTenantId,
      name: form.name.trim(),
      sourceId: form.sourceId,
      sourceTable: form.sourceTable,
      targetDb: form.targetDb.trim(),
      targetTable: form.targetTable.trim(),
      fieldRules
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
        <p class="page-desc">基于源库 binlog 的增量同步：INSERT / UPDATE / DELETE 经过脱敏后实时写入目标表。</p>
      </div>
      <div class="page-actions">
        <button class="btn btn-primary" @click="openCreate"><Icon name="plus" :size="16" />新建同步任务</button>
      </div>
    </div>

    <div class="callout callout-info" style="margin-bottom:16px">
      <Icon name="info" :size="18" />
      <div>
        <span class="callout-title">需要开启嵌入式 binlog 客户端。</span>
        后端默认 <code>datamask.binlog.enabled=false</code>；在 <code>application-local.yml</code> 中配置 cdc 账号并开启后，运行中的同步任务才会消费 binlog。
        目标表必须与源表字段一致，且源表必须有主键；DDL 变更会自动暂停任务并记录错误。
      </div>
    </div>

    <div class="card">
      <div class="table-wrap">
        <table class="table">
          <thead>
            <tr><th>任务名称</th><th>源表 → 目标表</th><th>状态</th><th>最近事件</th><th>Binlog 位点</th><th style="text-align:right">操作</th></tr>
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
              <td class="mono cell-sub">{{ t.binlogFile ? t.binlogFile + ':' + t.binlogPos : '—' }}</td>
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
            <span class="field-label">数据源 <span class="req">*</span></span>
            <select v-model="form.sourceId" class="input" @change="onSourceChange">
              <option value="">请选择数据源</option>
              <option v-for="s in dsList()" :key="s.id" :value="s.id">{{ s.name }}（{{ s.type }} · {{ s.database }}）</option>
            </select>
          </label>
          <label class="field">
            <span class="field-label">源表 <span class="req">*</span></span>
            <select v-model="form.sourceTable" class="input" :disabled="!form.sourceId" @change="onTableChange">
              <option value="">请选择源表</option>
              <option v-for="t in tables" :key="t.tableName" :value="t.tableName">{{ t.tableName }}<template v-if="t.tableComment">（{{ t.tableComment }}）</template></option>
            </select>
          </label>
          <label class="field">
            <span class="field-label">目标库</span>
            <input v-model="form.targetDb" class="input" type="text" placeholder="默认与源库相同" />
          </label>
          <label class="field">
            <span class="field-label">目标表 <span class="req">*</span></span>
            <input v-model="form.targetTable" class="input" type="text" placeholder="如：personal_info_masked" />
          </label>
        </div>

        <div v-if="selectedTable" class="field" style="margin-top:16px">
          <span class="field-label">字段脱敏规则（至少选择一个）</span>
          <div class="table-wrap" style="max-height:320px;overflow:auto;border:1px solid var(--border);border-radius:8px">
            <table class="table">
              <thead><tr><th>字段</th><th>类型</th><th>敏感类型</th><th>脱敏规则</th></tr></thead>
              <tbody>
                <tr v-for="c in selectedTable.columns" :key="c.columnName">
                  <td class="mono">{{ c.columnName }}</td>
                  <td class="mono cell-sub">{{ c.columnType }}</td>
                  <td><span class="match-chip">{{ c.sensitiveType || '未识别' }}</span></td>
                  <td>
                    <span v-if="c.primaryKey" class="cell-sub">主键不可脱敏</span>
                    <select v-else class="input" :value="form.rules[c.columnName] || ''" @change="setRule(c.columnName, $event.target.value)">
                      <option value="">不脱敏</option>
                      <option v-for="r in rules" :key="r.id" :value="r.id">{{ r.name }}（{{ r.algorithm }}）</option>
                    </select>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <span class="cell-sub">binlog 客户端会把源表的 INSERT / UPDATE / DELETE 事件按这些规则脱敏后写入目标表。</span>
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