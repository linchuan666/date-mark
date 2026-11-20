<script setup>
import { computed, reactive, ref } from 'vue'
import Modal from './Modal.vue'
import Icon from './Icon.vue'
import { dsList, findSource, createMaskTask, typeName, state } from '../store'
import { api } from '../api'
import { connMeta, sensitiveCount, recommendRule } from '../utils'
import { toast } from '../toast'

const emit = defineEmits(['close', 'saved'])

const w = reactive({
  step: 1, sourceId: null, sourceTable: null, fieldRules: {},
  targetDb: '', targetTable: '', schedule: 'immediate', cron: '0 1 * * *'
})
const saving = ref(false)
const tables = ref([])          // 源表元数据（listDataSourceTables 返回，含列）
const loadingTables = ref(false)

const src = computed(() => findSource(w.sourceId))
const table = computed(() => tables.value.find((t) => t.tableName === w.sourceTable))
const steps = [
  { n: 1, label: '选择源表' }, { n: 2, label: '配置字段规则' }, { n: 3, label: '目标与执行' }
]

function stepClass(n) { return n < w.step ? 'is-done' : n === w.step ? 'is-active' : '' }
function staticMaskRulesFor(sensitiveType) {
  return state.maskRules.filter((r) => r.category === 'static' && r.applicableTypes.indexOf(sensitiveType) >= 0)
}
async function pickSource(id) {
  w.sourceId = id
  w.sourceTable = null
  w.fieldRules = {}
  w.targetDb = ''
  w.targetTable = ''
  tables.value = []
  await loadTables()
}
async function loadTables() {
  loadingTables.value = true
  try { tables.value = await api.listDataSourceTables(w.sourceId) }
  catch (e) { toast(e.message, 'error') }
  finally { loadingTables.value = false }
}
function pickTable(name) { w.sourceTable = name; w.fieldRules = {} }
function setFieldRule(column, ruleId) { w.fieldRules[column] = ruleId || null }
function setSched(s) { w.schedule = s }

function applyAutoRecommend() {
  const t = table.value
  if (!t) return
  t.columns.forEach((c) => {
    if (c.sensitive) { const rid = recommendRule(c.sensitiveType); if (rid) w.fieldRules[c.columnName] = rid }
  })
}
function autoRecommend() { applyAutoRecommend(); toast('已根据敏感类型自动推荐脱敏规则', 'success') }

function next() {
  if (w.step === 1 && !w.sourceTable) { toast('请选择源表', 'warning'); return }
  if (w.step === 2) {
    const applied = Object.keys(w.fieldRules).filter((k) => w.fieldRules[k]).length
    if (applied === 0) { toast('请至少为一个字段配置脱敏规则', 'warning'); return }
  }
  w.step++
  if (w.step === 2 && Object.keys(w.fieldRules).length === 0) applyAutoRecommend()
  if (w.step === 3) {
    const s = src.value
    if (!w.targetDb && s) w.targetDb = s.database + '_test'
    if (!w.targetTable && w.sourceTable) w.targetTable = w.sourceTable + '_masked'
  }
}
function back() { w.step-- }

async function create() {
  const s = src.value
  const t = table.value
  const targetTable = w.targetTable || (w.sourceTable + '_masked')
  const targetDb = w.targetDb || (s.database + '_test')
  const fieldRules = t.columns
    .filter((c) => c.sensitive && w.fieldRules[c.columnName])
    .map((c) => ({ column: c.columnName, columnType: c.columnType, sensitiveType: c.sensitiveType, ruleId: w.fieldRules[c.columnName] }))
  const payload = {
    tenantId: state.currentTenantId,
    name: w.sourceTable + ' → ' + targetTable + ' 脱敏',
    sourceId: w.sourceId, sourceTable: w.sourceTable, targetTable, targetDb,
    fieldRules,
    schedule: w.schedule, cron: w.schedule === 'cron' ? w.cron : ''
  }
  saving.value = true
  try {
    await createMaskTask(payload)
    emit('saved')
    toast(w.schedule === 'cron' ? '定时脱敏任务已创建' : '脱敏任务已创建并开始执行', 'success')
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
      <div class="modal-title">新建静态脱敏任务</div>
      <button class="modal-close" @click="$emit('close')"><Icon name="close" :size="18" /></button>
    </div>

    <div class="modal-body">
      <div class="steps">
        <div v-for="s in steps" :key="s.n" class="step" :class="stepClass(s.n)">
          <div class="step-num"><Icon v-if="s.n < w.step" name="check" :size="14" /><template v-else>{{ s.n }}</template></div>
          <span class="step-label">{{ s.label }}</span>
        </div>
      </div>

      <!-- 步骤 1：选择源表 -->
      <template v-if="w.step === 1">
        <div class="field-label" style="margin-bottom:10px">选择源数据源</div>
        <div class="pick-list" style="max-height:190px">
          <div v-for="d in dsList()" :key="d.id" class="pick-item" @click="pickSource(d.id)">
            <label class="checkbox"><input type="radio" :checked="w.sourceId === d.id" /><span class="checkbox-box"></span></label>
            <div><div class="p-name">{{ d.name }}</div><div class="p-desc">{{ d.type }} · {{ d.database }}</div></div>
            <span class="badge" :class="connMeta(d.status)[0]"><span class="dot"></span>{{ connMeta(d.status)[1] }}</span>
          </div>
          <div v-if="!dsList().length" class="table-empty">当前租户暂无数据源</div>
        </div>

        <div class="field-label" style="margin:16px 0 10px">选择源表（A 表）</div>
        <div class="pick-list" style="max-height:190px">
          <template v-if="src">
            <div v-if="loadingTables" class="table-empty">正在读取元数据…</div>
            <div v-else-if="!tables.length" class="table-empty">该数据源暂无缓存元数据，请先在「数据源管理」中点击「读取元数据」</div>
            <div v-for="t in tables" :key="t.tableName" class="pick-item" @click="pickTable(t.tableName)">
              <label class="checkbox"><input type="radio" :checked="w.sourceTable === t.tableName" /><span class="checkbox-box"></span></label>
              <div><div class="p-name mono">{{ t.tableName }}</div><div class="p-desc">{{ t.tableComment || '—' }} · {{ (t.estimatedRows || 0).toLocaleString() }} 行</div></div>
              <span class="p-meta badge badge-tag">{{ sensitiveCount(t) }} 敏感列</span>
            </div>
          </template>
          <div v-else class="table-empty">请先选择数据源</div>
        </div>
      </template>

      <!-- 步骤 2：配置字段规则 -->
      <template v-else-if="w.step === 2">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:12px">
          <div class="field-label" style="margin:0">为 {{ table.tableName }} 的字段配置脱敏规则</div>
          <button class="btn btn-secondary btn-sm" @click="autoRecommend"><Icon name="zap" :size="14" />自动推荐</button>
        </div>
        <div class="pick-list" style="max-height:340px">
          <div v-for="c in table.columns" :key="c.columnName" class="pick-item" style="cursor:default" :style="c.sensitive ? '' : 'opacity:.6'">
            <template v-if="!c.sensitive">
              <label class="checkbox"><input type="checkbox" disabled /><span class="checkbox-box"></span></label>
              <div><div class="p-name mono">{{ c.columnName }}</div><div class="p-desc">{{ c.columnType }}</div></div>
              <span class="badge badge-gray">非敏感 · 不脱敏</span>
            </template>
            <template v-else>
              <div style="flex:1;display:flex;align-items:center;gap:10px">
                <div style="min-width:150px"><div class="p-name mono">{{ c.columnName }}</div><div class="p-desc">{{ c.columnType }}</div></div>
                <span class="match-chip">{{ typeName(c.sensitiveType) }}</span>
                <div class="select-wrap" style="flex:1;max-width:280px;margin-left:auto">
                  <select class="input" style="padding:6px 30px 6px 10px;font-size:12.5px" :value="w.fieldRules[c.columnName] || ''" @change="setFieldRule(c.columnName, $event.target.value)">
                    <option value="">— 不脱敏 —</option>
                    <option v-for="r in staticMaskRulesFor(c.sensitiveType)" :key="r.id" :value="r.id">{{ r.name }}</option>
                  </select>
                  <span class="select-chevron"></span>
                </div>
              </div>
            </template>
          </div>
        </div>
        <div class="callout callout-info" style="margin-top:10px">
          <Icon name="info" :size="16" />
          <div>「自动推荐」会根据字段命中的敏感类型匹配最合适的脱敏规则；可手动切换为其他算法。</div>
        </div>
      </template>

      <!-- 步骤 3：目标与执行 -->
      <template v-else>
        <div class="form-grid">
          <label class="field"><span class="field-label">源表（A 表）</span><input class="input" readonly :value="w.sourceTable" /></label>
          <label class="field"><span class="field-label">目标库</span><input v-model="w.targetDb" class="input" placeholder="目标库名" /></label>
          <label class="field span-2"><span class="field-label">目标表（B 表）</span><input v-model="w.targetTable" class="input" placeholder="目标表名" /></label>
        </div>
        <div class="field" style="margin-top:6px">
          <span class="field-label">执行方式</span>
          <div class="seg">
            <button class="seg-btn" :class="{ 'is-active': w.schedule === 'immediate' }" @click="setSched('immediate')">立即执行</button>
            <button class="seg-btn" :class="{ 'is-active': w.schedule === 'cron' }" @click="setSched('cron')">定时执行</button>
          </div>
        </div>
        <div v-if="w.schedule === 'cron'" class="field">
          <span class="field-label">Cron 表达式</span>
          <input v-model="w.cron" class="input code" />
        </div>
        <div class="callout callout-warn" style="margin-top:8px">
          <Icon name="alert" :size="16" />
          <div>已配置 <b>{{ Object.keys(w.fieldRules).filter((k) => w.fieldRules[k]).length }}</b> 个字段的脱敏规则，共 {{ table.columns.length }} 列（其中敏感列 {{ sensitiveCount(table) }} 列）。</div>
        </div>
      </template>
    </div>

    <div class="modal-foot">
      <button class="btn btn-secondary" @click="w.step > 1 ? back() : $emit('close')">{{ w.step > 1 ? '上一步' : '取消' }}</button>
      <button v-if="w.step < 3" class="btn btn-primary" @click="next">下一步</button>
      <button v-else class="btn btn-primary" :disabled="saving" @click="create"><Icon name="check" :size="16" />{{ saving ? '创建中…' : '创建任务' }}</button>
    </div>
  </Modal>
</template>
