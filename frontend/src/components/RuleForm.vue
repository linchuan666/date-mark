<script setup>
import { reactive, ref } from 'vue'
import Modal from './Modal.vue'
import Icon from './Icon.vue'
import { createRule, updateRule, state } from '../store'
import { toast } from '../toast'

const props = defineProps({ rule: { type: Object, default: null } })
const emit = defineEmits(['close', 'saved'])

const form = reactive({
  name: props.rule ? props.rule.name : '',
  regex: props.rule ? props.rule.regex : '',
  description: props.rule ? props.rule.description : '',
  enabled: props.rule ? props.rule.enabled : true
})
const saving = ref(false)

async function save() {
  if (!form.name || !form.regex) { toast('请填写规则名称与正则表达式', 'warning'); return }
  try { new RegExp(form.regex) } catch (err) { toast('正则表达式不合法：' + err.message, 'error'); return }
  saving.value = true
  try {
    if (props.rule) {
      const r = props.rule
      r.name = form.name; r.regex = form.regex; r.description = form.description; r.enabled = form.enabled
      await updateRule(r)
    } else {
      await createRule({
        tenantId: state.currentTenantId, name: form.name, type: 'custom',
        regex: form.regex, description: form.description, builtin: false, enabled: form.enabled
      })
    }
    emit('saved')
    toast(props.rule ? '规则已更新' : '规则已创建', 'success')
  } catch (err) {
    toast(err.message, 'error')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Modal @close="$emit('close')">
    <div class="modal-head">
      <div class="modal-title">{{ rule ? '编辑自定义规则' : '新增自定义规则' }}</div>
      <button class="modal-close" @click="$emit('close')"><Icon name="close" :size="18" /></button>
    </div>
    <div class="modal-body">
      <label class="field"><span class="field-label">规则名称 <span class="req">*</span></span><input v-model="form.name" class="input" type="text" placeholder="如：IP 地址" /></label>
      <label class="field"><span class="field-label">正则表达式 <span class="req">*</span></span><input v-model="form.regex" class="input" type="text" placeholder="^\d{1,3}(\.\d{1,3}){3}$" /></label>
      <label class="field"><span class="field-label">描述</span><input v-model="form.description" class="input" type="text" placeholder="规则用途说明（可选）" /></label>
      <label class="checkbox" style="margin-top:4px">
        <input v-model="form.enabled" type="checkbox" />
        <span class="checkbox-box"></span>
        <span>立即启用该规则</span>
      </label>
    </div>
    <div class="modal-foot">
      <button class="btn btn-secondary" @click="$emit('close')">取消</button>
      <button class="btn btn-primary" :disabled="saving" @click="save">{{ saving ? '保存中…' : '保存' }}</button>
    </div>
  </Modal>
</template>
