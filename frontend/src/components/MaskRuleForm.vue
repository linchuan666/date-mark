<script setup>
import { reactive, ref, computed, watch } from 'vue'
import Modal from './Modal.vue'
import Icon from './Icon.vue'
import { createMaskRule, updateMaskRule, state, typeName } from '../store'
import { toast } from '../toast'

const props = defineProps({ rule: { type: Object, default: null } })
const emit = defineEmits(['close', 'saved'])

const ALL_ALGOS = [
  { v: 'char', label: '字符掩码' },
  { v: 'fpe', label: '保型加密（FPE）' },
  { v: 'ope', label: '保序加密（OPE）' },
  { v: 'token', label: '保留映射（Tokenization）' },
  { v: 'rand', label: '数值随机化' }
]

const form = reactive({
  name: props.rule ? props.rule.name : '',
  description: props.rule ? props.rule.description : '',
  category: props.rule ? props.rule.category : 'static',
  reversible: props.rule ? !!props.rule.reversible : false,
  algorithm: props.rule ? props.rule.algorithm : 'char',
  targetType: props.rule ? props.rule.targetType : 'char',
  applicableTypes: props.rule ? [...(props.rule.applicableTypes || [])] : [],
  before: props.rule && props.rule.sample ? props.rule.sample.before : '',
  after: props.rule && props.rule.sample ? props.rule.sample.after : ''
})
const saving = ref(false)

// 适用敏感类型候选：取发现规则里的 type 去重
const typeOptions = computed(() => {
  const seen = new Set()
  return state.discoveryRules.filter((r) => {
    if (!r.type || seen.has(r.type)) return false
    seen.add(r.type)
    return true
  })
})
const algoOptions = computed(() => form.targetType === 'number'
  ? ALL_ALGOS.filter((a) => ['fpe', 'ope', 'rand'].includes(a.v))
  : ALL_ALGOS.filter((a) => ['char', 'token'].includes(a.v)))

watch(() => form.targetType, (t) => {
  const legal = t === 'number' ? ['fpe', 'ope', 'rand'] : ['char', 'token']
  if (!legal.includes(form.algorithm)) form.algorithm = legal[0]
})

function toggleType(t) {
  const i = form.applicableTypes.indexOf(t)
  if (i >= 0) form.applicableTypes.splice(i, 1)
  else form.applicableTypes.push(t)
}

async function save() {
  if (!form.name.trim()) { toast('请填写规则名称', 'warning'); return }
  saving.value = true
  try {
    const payload = {
      tenantId: state.currentTenantId,
      name: form.name.trim(),
      description: form.description,
      category: form.category,
      reversible: form.reversible,
      algorithm: form.algorithm,
      targetType: form.targetType,
      applicableTypes: form.applicableTypes,
      sample: { before: form.before || '—', after: form.after || '—' },
      builtin: false
    }
    if (props.rule) {
      await updateMaskRule({ ...props.rule, ...payload })
    } else {
      await createMaskRule(payload)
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
  <Modal size="wide" @close="$emit('close')">
    <div class="modal-head">
      <div class="modal-title">{{ rule ? '编辑自定义规则' : '新增自定义规则' }}</div>
      <button class="modal-close" @click="$emit('close')"><Icon name="close" :size="18" /></button>
    </div>
    <div class="modal-body">
      <div class="form-grid">
        <label class="field"><span class="field-label">规则名称 <span class="req">*</span></span><input v-model="form.name" class="input" placeholder="如：IP 地址脱敏" /></label>
        <label class="field"><span class="field-label">描述</span><input v-model="form.description" class="input" placeholder="规则用途说明（可选）" /></label>
      </div>

      <div class="field" style="margin-top:14px">
        <span class="field-label">脱敏分类</span>
        <div class="seg">
          <button class="seg-btn" :class="{ 'is-active': form.category === 'static' }" @click="form.category = 'static'">静态脱敏</button>
          <button class="seg-btn" :class="{ 'is-active': form.category === 'dynamic' }" @click="form.category = 'dynamic'">动态脱敏</button>
        </div>
      </div>

      <div class="form-grid" style="margin-top:14px">
        <div class="field">
          <span class="field-label">字段类型</span>
          <div class="seg">
            <button class="seg-btn" :class="{ 'is-active': form.targetType === 'char' }" @click="form.targetType = 'char'">字符</button>
            <button class="seg-btn" :class="{ 'is-active': form.targetType === 'number' }" @click="form.targetType = 'number'">数值</button>
          </div>
        </div>
        <label class="field">
          <span class="field-label">脱敏算法</span>
          <div class="select-wrap">
            <select class="input" v-model="form.algorithm">
              <option v-for="a in algoOptions" :key="a.v" :value="a.v">{{ a.label }}</option>
            </select>
            <span class="select-chevron"></span>
          </div>
        </label>
      </div>

      <label class="checkbox" style="margin-top:12px">
        <input v-model="form.reversible" type="checkbox" />
        <span class="checkbox-box"></span>
        <span>可还原（密文可解密回明文）</span>
      </label>

      <div class="field" style="margin-top:12px">
        <span class="field-label">适用敏感类型</span>
        <div v-if="typeOptions.length" style="display:flex;flex-wrap:wrap;gap:8px">
          <span v-for="opt in typeOptions" :key="opt.type" class="match-chip" style="cursor:pointer;user-select:none"
            :style="form.applicableTypes.includes(opt.type) ? 'background:var(--brand);color:#fff;border-color:var(--brand)' : ''"
            @click="toggleType(opt.type)">{{ typeName(opt.type) }}</span>
        </div>
        <div v-else style="color:var(--text-3);font-size:12.5px">暂无可选敏感类型</div>
      </div>

      <div class="form-grid" style="margin-top:12px">
        <label class="field"><span class="field-label">示例 · 脱敏前</span><input v-model="form.before" class="input" placeholder="13812345678" /></label>
        <label class="field"><span class="field-label">示例 · 脱敏后</span><input v-model="form.after" class="input" placeholder="138****5678" /></label>
      </div>
    </div>
    <div class="modal-foot">
      <button class="btn btn-secondary" @click="$emit('close')">取消</button>
      <button class="btn btn-primary" :disabled="saving" @click="save">{{ saving ? '保存中…' : '保存' }}</button>
    </div>
  </Modal>
</template>
