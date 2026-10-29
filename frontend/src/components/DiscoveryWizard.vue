<script setup>
import { computed, reactive, ref } from 'vue'
import Modal from './Modal.vue'
import Icon from './Icon.vue'
import { dsList, discRules, findSource, createDiscoveryTask, state } from '../store'
import { connMeta, sensitiveCount, nowStr } from '../utils'
import { toast } from '../toast'

const emit = defineEmits(['close', 'saved'])

const w = reactive({ step: 1, sourceId: null, tableIds: [], ruleIds: [], schedule: 'immediate', cron: '0 2 * * *' })
const saving = ref(false)

const src = computed(() => findSource(w.sourceId))
const steps = [
  { n: 1, label: '选择数据源' }, { n: 2, label: '选择扫描表' }, { n: 3, label: '配置规则' }, { n: 4, label: '执行方式' }
]
const CRON_PRESETS = [['每天 02:00', '0 2 * * *'], ['每小时', '0 * * * *'], ['每周一 03:00', '0 3 * * 1']]

function stepClass(n) { return n < w.step ? 'is-done' : n === w.step ? 'is-active' : '' }
function pickSource(id) { w.sourceId = id; w.tableIds = [] }
function toggleTable(id) { const i = w.tableIds.indexOf(id); if (i >= 0) w.tableIds.splice(i, 1); else w.tableIds.push(id) }
function toggleRule(id) { const i = w.ruleIds.indexOf(id); if (i >= 0) w.ruleIds.splice(i, 1); else w.ruleIds.push(id) }
function selectAll() { w.ruleIds = discRules().filter((r) => r.enabled).map((r) => r.id) }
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
    cron: w.schedule === 'cron' ? w.cron : '',
    status: w.schedule === 'cron' ? 'pending' : 'running',
    progress: 0,
    createdAt: nowStr(),
    finishedAt: null
  }
  saving.value = true
  try {
    await createDiscoveryTask(payload)
    emit('saved')
    toast(w.schedule === 'cron' ? '定时任务已创建，状态：待执行' : '任务已创建并开始执行', 'success')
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
        <div class="field-label" style="margin-bottom:10px">选择 {{ src.name }} 下需要扫描的表</div>
        <div class="pick-list">
          <div v-for="t in src.tables" :key="t.id" class="pick-item" @click="toggleTable(t.id)">
            <label class="checkbox"><input type="checkbox" :checked="w.tableIds.indexOf(t.id) >= 0" /><span class="checkbox-box"></span></label>
            <div><div class="p-name mono">{{ t.name }}</div><div class="p-desc">{{ t.comment }} · {{ t.rows.toLocaleString() }} 行 · {{ t.columns.length }} 列</div></div>
            <span class="p-meta badge badge-tag">{{ sensitiveCount(t) }} 敏感列</span>
          </div>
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
            <label class="checkbox"><input type="checkbox" :checked="w.ruleIds.indexOf(r.id) >= 0 && r.enabled" :disabled="!r.enabled" /><span class="checkbox-box"></span></label>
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
          <div>任务创建后将{{ w.schedule === 'cron' ? '按 Cron 表达式周期执行，初始状态为「待执行」，可手动触发' : '立即异步执行，页面实时展示进度百分比' }}。</div>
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
