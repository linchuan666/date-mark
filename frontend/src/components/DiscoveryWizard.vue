<script setup>
import { computed, reactive, ref } from 'vue'
import Modal from './Modal.vue'
import Icon from './Icon.vue'
import { dsList, discRules, findSource, createDiscoveryTask, state } from '../store'
import { api } from '../api'
import { connMeta, sensitiveCount, nowStr } from '../utils'
import { toast } from '../toast'

const emit = defineEmits(['close', 'saved'])

const w = reactive({ step: 1, sourceId: null, tableIds: [], ruleIds: [], schedule: 'immediate', cron: '0 0 2 * * ?' })
const saving = ref(false)
const tables = ref([])
const loadingTables = ref(false)
const q = ref('')                                        // 搜索关键字
const sort = reactive({ by: 'tableName', order: 'asc' }) // 排序字段 + 方向
let searchTimer = null

const src = computed(() => findSource(w.sourceId))
const steps = [
  { n: 1, label: '选择数据源' }, { n: 2, label: '选择扫描表' }, { n: 3, label: '配置规则' }, { n: 4, label: '执行方式' }
]
const CRON_PRESETS = [['每天 02:00', '0 0 2 * * ?'], ['每小时', '0 0 * * * ?'], ['每周一 03:00', '0 0 3 ? * MON']]

function stepClass(n) { return n < w.step ? 'is-done' : n === w.step ? 'is-active' : '' }
async function pickSource(id) {
  w.sourceId = id
  w.tableIds = []
  q.value = ''
  sort.by = 'tableName'
  sort.order = 'asc'
  await reload()
}
async function reload() {
  loadingTables.value = true
  try {
    tables.value = await api.listDataSourceTables(w.sourceId, { keyword: q.value, sortBy: sort.by, sortOrder: sort.order })
  } catch (e) { toast(e.message, 'error') }
  finally { loadingTables.value = false }
}
// 输入防抖：停顿 300ms 后再请求，避免每敲一个字就打一次后端
function onSearch() {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(reload, 300)
}
// 点表头切换排序方向；换字段时默认升序
function sortByCol(col) {
  if (sort.by === col) sort.order = sort.order === 'asc' ? 'desc' : 'asc'
  else { sort.by = col; sort.order = 'asc' }
  reload()
}
function toggleTable(name) { const i = w.tableIds.indexOf(name); if (i >= 0) w.tableIds.splice(i, 1); else w.tableIds.push(name) }
function toggleRule(id) { const i = w.ruleIds.indexOf(id); if (i >= 0) w.ruleIds.splice(i, 1); else w.ruleIds.push(id) }
function selectAll() { w.ruleIds = discRules().filter((r) => r.enabled).map((r) => r.id) }
// 全选按「当前可见（筛选后）」的表计算：可见表全选则取消这些表，否则把可见表并入已选（保留跨搜索的已选）
const allTablesSelected = computed(() => tables.value.length > 0 && tables.value.every((t) => w.tableIds.includes(t.tableName)))
function toggleAllTables() {
  if (allTablesSelected.value) {
    w.tableIds = w.tableIds.filter((n) => !tables.value.some((t) => t.tableName === n))
  } else {
    const visible = tables.value.map((t) => t.tableName)
    w.tableIds = Array.from(new Set([...w.tableIds, ...visible]))
  }
}
function setSched(s) { w.schedule = s }
function setCron(c) { w.cron = c; w.schedule = 'cron' }

function next() {
  if (w.step === 1 && !w.sourceId) { toast('请选择数据源', 'warning'); return }
  if (w.step === 2 && w.tableIds.length === 0) { toast('请至少选择一张表', 'warning'); return }
  if (w.step === 3 && w.ruleIds.length === 0) { toast('请至少选择一条规则', 'warning'); return }
  w.step++
}
function back() { w.step-- }

async function create() {
  const s = src.value
  const payload = {
    tenantId: state.currentTenantId,
    name: s.name + ' · 敏感扫描 ' + nowStr().slice(11, 16),
    sourceId: w.sourceId,
    tableIds: w.tableIds.slice(),
    ruleIds: w.ruleIds.slice(),
    schedule: w.schedule,
    cron: w.schedule === 'cron' ? w.cron : ''
  }
  saving.value = true
  try {
    const saved = await createDiscoveryTask(payload)
    emit('saved')
    if (saved.status === 'success') toast('任务已创建并完成扫描', 'success')
    else if (saved.status === 'failed') toast('任务已创建，但执行失败：' + (saved.error || '未知错误'), 'warning')
    else toast('定时任务已创建，状态：待执行', 'success')
  } catch (err) {
    toast(err.message, 'error')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Modal :size="'lg'" @close="$emit('close')">
    <div class="modal-head">
      <div class="modal-title">新建敏感数据发现任务</div>
      <button class="modal-close" @click="$emit('close')"><Icon name="close" :size="18" /></button>
    </div>

    <div class="modal-body">
      <div class="steps">
        <div v-for="s in steps" :key="s.n" class="step" :class="stepClass(s.n)">
          <div class="step-num"><Icon v-if="s.n < w.step" name="check" :size="14" /><template v-else>{{ s.n }}</template></div>
          <span class="step-label">{{ s.label }}</span>
        </div>
      </div>

      <!-- 步骤 1：选择数据源 -->
      <template v-if="w.step === 1">
        <div class="field-label" style="margin-bottom:10px">选择要扫描的数据源（当前租户）</div>
        <div class="pick-list">
          <div v-for="d in dsList()" :key="d.id" class="pick-item" @click="pickSource(d.id)">
            <label class="checkbox"><input type="radio" :checked="w.sourceId === d.id" /><span class="checkbox-box"></span></label>
            <div><div class="p-name">{{ d.name }}</div><div class="p-desc">{{ d.type }} · {{ d.host }}:{{ d.port }}/{{ d.database }}</div></div>
            <span class="badge" :class="connMeta(d.status)[0]"><span class="dot"></span>{{ connMeta(d.status)[1] }}</span>
          </div>
          <div v-if="!dsList().length" class="table-empty">当前租户暂无数据源</div>
        </div>
      </template>

      <!-- 步骤 2：选择扫描表 -->
      <template v-else-if="w.step === 2">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:10px">
          <div class="field-label" style="margin:0">选择 {{ src.name }} 下需要扫描的表（已选 {{ w.tableIds.length }} 张）</div>
          <button class="btn btn-ghost btn-sm" @click="toggleAllTables">{{ allTablesSelected ? '取消全选' : '全选' }}</button>
        </div>

        <div style="display:flex;align-items:center;gap:8px;padding:7px 10px;border:1px solid var(--border-strong);border-radius:8px;background:var(--surface);margin-bottom:10px">
          <Icon name="search" :size="15" style="color:var(--text-3)" />
          <input v-model="q" @input="onSearch" class="input" style="border:none;background:transparent;flex:1;padding:0;box-shadow:none" placeholder="搜索表名 / 注释 / 字段…" />
        </div>

        <div v-if="loadingTables" class="table-empty">正在读取元数据…</div>
        <div v-else-if="!tables.length" class="table-empty">没有匹配的表，请调整搜索条件</div>
        <div v-else class="table-wrap" style="max-height:340px;overflow:auto;border:1px solid var(--border);border-radius:10px">
          <table class="table">
            <thead>
              <tr>
                <th style="width:36px"></th>
                <th class="th-sort" @click="sortByCol('tableName')">表名 <span class="sort-arrow">{{ sort.by === 'tableName' ? (sort.order === 'asc' ? '↑' : '↓') : '' }}</span></th>
                <th class="th-sort" @click="sortByCol('tableComment')">注释 <span class="sort-arrow">{{ sort.by === 'tableComment' ? (sort.order === 'asc' ? '↑' : '↓') : '' }}</span></th>
                <th class="th-sort" style="text-align:right" @click="sortByCol('estimatedRows')">行数 <span class="sort-arrow">{{ sort.by === 'estimatedRows' ? (sort.order === 'asc' ? '↑' : '↓') : '' }}</span></th>
                <th class="th-sort" style="text-align:right" @click="sortByCol('columnCount')">列数 <span class="sort-arrow">{{ sort.by === 'columnCount' ? (sort.order === 'asc' ? '↑' : '↓') : '' }}</span></th>
                <th style="text-align:right">敏感列</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="t in tables" :key="t.tableName" style="cursor:pointer" @click="toggleTable(t.tableName)">
                <td><label class="checkbox" @click.prevent><input type="checkbox" :checked="w.tableIds.includes(t.tableName)" /><span class="checkbox-box"></span></label></td>
                <td class="mono cell-main">{{ t.tableName }}</td>
                <td>{{ t.tableComment || '—' }}</td>
                <td class="num" style="text-align:right">{{ (t.estimatedRows || 0).toLocaleString() }}</td>
                <td class="num" style="text-align:right">{{ t.columns.length }}</td>
                <td style="text-align:right"><span class="badge badge-tag">{{ sensitiveCount(t) }}</span></td>
              </tr>
            </tbody>
          </table>
        </div>
      </template>

      <!-- 步骤 3：配置规则 -->
      <template v-else-if="w.step === 3">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:10px">
          <div class="field-label" style="margin:0">勾选要应用的敏感数据发现规则</div>
          <button class="btn btn-ghost btn-sm" @click="selectAll">全选</button>
        </div>
        <div class="pick-list">
          <div v-for="r in discRules()" :key="r.id" class="pick-item" :style="r.enabled ? '' : 'opacity:.45;cursor:not-allowed'" @click="r.enabled && toggleRule(r.id)">
            <label class="checkbox" @click.prevent><input type="checkbox" :checked="w.ruleIds.indexOf(r.id) >= 0 && r.enabled" :disabled="!r.enabled" /><span class="checkbox-box"></span></label>
            <div>
              <div class="p-name">{{ r.name }} <span class="badge" :class="r.builtin ? 'badge-builtin' : 'badge-custom'">{{ r.builtin ? '内置' : '自定义' }}</span></div>
              <div class="p-desc mono">{{ r.regex }}</div>
            </div>
            <span v-if="!r.enabled" class="badge badge-gray">已停用</span>
          </div>
        </div>
      </template>

      <!-- 步骤 4：执行方式 -->
      <template v-else>
        <div class="field">
          <span class="field-label">执行方式</span>
          <div class="seg">
            <button class="seg-btn" :class="{ 'is-active': w.schedule === 'immediate' }" @click="setSched('immediate')">立即执行</button>
            <button class="seg-btn" :class="{ 'is-active': w.schedule === 'cron' }" @click="setSched('cron')">定时执行</button>
          </div>
        </div>
        <template v-if="w.schedule === 'cron'">
          <div class="field">
            <span class="field-label">Cron 表达式</span>
            <input v-model="w.cron" class="input code" />
            <div style="display:flex;gap:6px;margin-top:8px;flex-wrap:wrap">
              <span v-for="p in CRON_PRESETS" :key="p[1]" class="badge badge-tag" style="cursor:pointer" @click="setCron(p[1])">{{ p[0] }} → {{ p[1] }}</span>
            </div>
          </div>
        </template>
        <div class="callout callout-info" style="margin-top:8px">
          <Icon name="info" :size="16" />
          <div>任务创建后将{{ w.schedule === 'cron' ? '按 Cron 表达式周期执行，初始状态为「待执行」，可手动触发' : '立即执行扫描并回填敏感字段标记' }}。</div>
        </div>
      </template>
    </div>

    <div class="modal-foot">
      <button class="btn btn-secondary" @click="w.step > 1 ? back() : $emit('close')">{{ w.step > 1 ? '上一步' : '取消' }}</button>
      <button v-if="w.step < 4" class="btn btn-primary" @click="next">下一步</button>
      <button v-else class="btn btn-primary" :disabled="saving" @click="create"><Icon name="check" :size="16" />{{ saving ? '创建中…' : '创建任务' }}</button>
    </div>
  </Modal>
</template>
