<script setup>
import { ref } from 'vue'
import Icon from '../components/Icon.vue'
import RuleForm from '../components/RuleForm.vue'
import { discRules, discRuleById, deleteRule, toggleRule } from '../store'
import { esc } from '../utils'
import { toast } from '../toast'
import { confirmDialog } from '../confirm'

const modal = ref(null)
function openCreate() { modal.value = { rule: null } }
function openEdit(id) { modal.value = { rule: discRuleById(id) } }
function onSaved() { modal.value = null }

async function toggle(id, checked) {
  const r = discRuleById(id)
  try { await toggleRule(id, checked); toast((checked ? '已启用规则：' : '已停用规则：') + r.name, 'info') }
  catch (err) { toast(err.message, 'error') }
}

function remove(id) {
  const r = discRuleById(id)
  confirmDialog('删除规则', '确认删除自定义规则 <b>' + esc(r.name) + '</b> 吗？', async () => {
    try { await deleteRule(id); toast('规则已删除', 'success') }
    catch (err) { toast(err.message, 'error') }
  }, true)
}
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">敏感数据发现规则</h1>
        <p class="page-desc">内置 8 类常见敏感数据识别规则，支持正则自定义扩展</p>
      </div>
      <div class="page-actions">
        <button class="btn btn-primary" @click="openCreate"><Icon name="plus" :size="16" />新增自定义规则</button>
      </div>
    </div>

    <div class="card">
      <div class="table-wrap">
        <table class="table">
          <thead>
            <tr><th style="width:280px">规则名称 / 描述</th><th>来源</th><th>正则表达式</th><th>启用</th><th style="text-align:right">操作</th></tr>
          </thead>
          <tbody>
            <tr v-for="r in discRules()" :key="r.id">
              <td><div class="cell-main">{{ r.name }}</div><div class="cell-sub">{{ r.description }}</div></td>
              <td><span class="badge" :class="r.builtin ? 'badge-builtin' : 'badge-custom'">{{ r.builtin ? '内置' : '自定义' }}</span></td>
              <td class="mono"><span class="code-block" style="padding:4px 8px;font-size:11.5px">{{ r.regex }}</span></td>
              <td>
                <label class="switch">
                  <input type="checkbox" :checked="r.enabled" @change="toggle(r.id, $event.target.checked)" />
                  <span class="switch-slider"></span>
                </label>
              </td>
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

    <RuleForm v-if="modal" :rule="modal.rule" @close="modal = null" @saved="onSaved" />
  </div>
</template>
