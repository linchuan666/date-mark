<script setup>
import { computed, ref } from 'vue'
import Icon from '../components/Icon.vue'
import MaskRuleForm from '../components/MaskRuleForm.vue'
import { state, typeName, deleteMaskRule } from '../store'
import { catMeta, revMeta, algoMeta, esc } from '../utils'
import { toast } from '../toast'
import { confirmDialog } from '../confirm'

const filter = ref('all')
const rules = computed(() => state.maskRules.filter((r) => filter.value === 'all' || r.category === filter.value))
const counts = computed(() => ({
  all: state.maskRules.length,
  static: state.maskRules.filter((r) => r.category === 'static').length,
  dynamic: state.maskRules.filter((r) => r.category === 'dynamic').length
}))

const modal = ref(null)
function openCreate() { modal.value = { rule: null } }
function openEdit(id) { modal.value = { rule: state.maskRules.find((r) => r.id === id) } }
function onSaved() { modal.value = null }

function remove(id) {
  const r = state.maskRules.find((x) => x.id === id)
  confirmDialog('删除规则', '确认删除自定义规则 <b>' + esc(r.name) + '</b> 吗？', async () => {
    try { await deleteMaskRule(id); toast('规则已删除', 'success') }
    catch (err) { toast(err.message, 'error') }
  }, true)
}
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">脱敏规则</h1>
        <p class="page-desc">内置静态 / 动态脱敏规则，覆盖字符与数值字段，支持可还原高级算法</p>
      </div>
      <div class="page-actions">
        <span class="badge badge-builtin">内置规则 · {{ counts.all }} 条</span>
        <button class="btn btn-primary" @click="openCreate"><Icon name="plus" :size="16" />新增自定义规则</button>
      </div>
    </div>

    <div class="card card-pad" style="margin-bottom:16px">
      <div class="callout callout-info" style="padding:0;background:none;color:inherit">
        <Icon name="zap" :size="18" />
        <div>
          <div class="card-title" style="margin-bottom:6px">数字字段脱敏 · 高级算法</div>
          <div style="display:grid;grid-template-columns:repeat(auto-fill,minmax(220px,1fr));gap:12px;font-size:12.5px;color:var(--text-2)">
            <div><b style="color:var(--text)">保型加密（FPE）</b><br>密文与原值格式、长度完全一致（数字仍是数字、长度不变），可还原，适合保持业务可读性。</div>
            <div><b style="color:var(--text)">保序加密（OPE）</b><br>密文保持原值的大小顺序，可还原，支持脱敏后的范围查询与排序，数学顺序特性不丢失。</div>
            <div><b style="color:var(--text)">保留映射（Tokenization）</b><br>原值映射为伪标识并保留映射表，可还原，常用于跨系统关联。</div>
            <div><b style="color:var(--text)">数值随机化</b><br>区间随机，破坏原值数学关系，不可还原，用于纯统计/测试场景。</div>
          </div>
        </div>
      </div>
    </div>

    <div class="tabs" style="margin-bottom:16px;background:var(--surface);border-radius:10px 10px 0 0;padding:0 12px">
      <div class="tab" :class="{ 'is-active': filter === 'all' }" @click="filter = 'all'">全部 <span class="tab-count">{{ counts.all }}</span></div>
      <div class="tab" :class="{ 'is-active': filter === 'static' }" @click="filter = 'static'">静态脱敏 <span class="tab-count">{{ counts.static }}</span></div>
      <div class="tab" :class="{ 'is-active': filter === 'dynamic' }" @click="filter = 'dynamic'">动态脱敏 <span class="tab-count">{{ counts.dynamic }}</span></div>
    </div>

    <div class="card">
      <div class="table-wrap">
        <table class="table">
          <thead>
            <tr><th>规则名称 / 描述</th><th>分类</th><th>还原性</th><th>算法</th><th>字段类型</th><th>适用敏感类型</th><th>脱敏效果示例</th><th style="text-align:right">操作</th></tr>
          </thead>
          <tbody>
            <tr v-for="r in rules" :key="r.id">
              <td><div class="cell-main">{{ r.name }}</div><div class="cell-sub">{{ r.description }}</div></td>
              <td><span class="badge" :class="catMeta(r.category)[0]">{{ catMeta(r.category)[1] }}</span></td>
              <td><span class="badge" :class="revMeta(r.reversible)[0]">{{ revMeta(r.reversible)[1] }}</span></td>
              <td><span class="algo-tag" :class="algoMeta(r.algorithm)[0]">{{ algoMeta(r.algorithm)[1] }}</span></td>
              <td><span class="badge badge-tag">{{ r.targetType === 'number' ? '数值' : '字符' }}</span></td>
              <td><div style="display:flex;flex-wrap:wrap;gap:4px"><span v-for="t in r.applicableTypes" :key="t" class="match-chip">{{ typeName(t) }}</span></div></td>
              <td><div class="sample-pair"><span class="sample-box">{{ r.sample ? r.sample.before : '—' }}</span><span class="sample-arrow"><Icon name="arrowRight" :size="14" /></span><span class="sample-box after">{{ r.sample ? r.sample.after : '—' }}</span></div></td>
              <td style="text-align:right">
                <span v-if="r.builtin" class="badge badge-tag" style="cursor:default">内置规则</span>
                <div v-else class="actions">
                  <button class="icon-btn" title="编辑" @click="openEdit(r.id)"><Icon name="edit" :size="16" /></button>
                  <button class="icon-btn danger" title="删除" @click="remove(r.id)"><Icon name="trash" :size="16" /></button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <MaskRuleForm v-if="modal" :rule="modal.rule" @close="modal = null" @saved="onSaved" />
  </div>
</template>
