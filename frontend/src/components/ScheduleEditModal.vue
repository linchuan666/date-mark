<script setup>
import { reactive, ref } from 'vue'
import Modal from './Modal.vue'
import Icon from './Icon.vue'
import { updateDiscoverySchedule, updateMaskSchedule } from '../store'
import { esc } from '../utils'
import { toast } from '../toast'
import { confirmDialog } from '../confirm'

const props = defineProps({
  task: { type: Object, required: true },
  kind: { type: String, required: true } // 'discovery' | 'mask'
})
const emit = defineEmits(['close', 'saved'])

const w = reactive({
  schedule: props.task.schedule === 'cron' ? 'cron' : 'immediate',
  cron: props.task.cron || '0 0 2 * * ?'
})
const saving = ref(false)

const CRON_PRESETS = [
  ['每天 02:00', '0 0 2 * * ?'],
  ['每小时', '0 0 * * * ?'],
  ['每周一 03:00', '0 0 3 ? * MON']
]
const title = props.kind === 'mask' ? '重新设定脱敏任务执行计划' : '重新设定发现任务执行计划'

function setSched(s) { w.schedule = s }
function setCron(c) { w.cron = c; w.schedule = 'cron' }

function submit() {
  const newPlan = w.schedule === 'cron' ? ('定时执行（' + w.cron + '）') : '立即执行'
  confirmDialog('确认重新设定执行计划',
    '将把任务 <b>' + esc(props.task.name) + '</b> 的执行计划改为 <b>' + esc(newPlan) + '</b>，确认吗？',
    async () => {
      saving.value = true
      try {
        const payload = { schedule: w.schedule, cron: w.schedule === 'cron' ? w.cron : '' }
        const action = props.kind === 'mask' ? updateMaskSchedule : updateDiscoverySchedule
        await action(props.task.id, payload)
        toast('执行计划已更新', 'success')
        emit('saved')
      } catch (err) {
        toast(err.message, 'error')
      } finally {
        saving.value = false
      }
    }, false)
}
</script>

<template>
  <Modal @close="$emit('close')">
    <div class="modal-head">
      <div class="modal-title">{{ title }}</div>
      <button class="modal-close" @click="$emit('close')"><Icon name="close" :size="18" /></button>
    </div>

    <div class="modal-body">
      <div class="callout callout-info" style="margin-bottom:14px">
        <Icon name="clock" :size="16" />
        <div>任务 <b>{{ task.name }}</b>，当前计划：
          <template v-if="task.schedule === 'cron'"><span class="mono">{{ task.cron }}</span>（定时）</template>
          <template v-else>立即执行</template>
        </div>
      </div>

      <div class="field">
        <span class="field-label">执行方式</span>
        <div class="seg">
          <button class="seg-btn" :class="{ 'is-active': w.schedule === 'immediate' }" @click="setSched('immediate')">立即执行</button>
          <button class="seg-btn" :class="{ 'is-active': w.schedule === 'cron' }" @click="setSched('cron')">定时执行</button>
        </div>
      </div>

      <div v-if="w.schedule === 'cron'" class="field">
        <span class="field-label">Cron 表达式</span>
        <input v-model="w.cron" class="input code" />
        <div style="display:flex;gap:6px;margin-top:8px;flex-wrap:wrap">
          <span v-for="p in CRON_PRESETS" :key="p[1]" class="badge badge-tag" style="cursor:pointer" @click="setCron(p[1])">{{ p[0] }} → {{ p[1] }}</span>
        </div>
      </div>

      <div class="callout callout-warn" style="margin-top:10px">
        <Icon name="alert" :size="16" />
        <div>重新设定后{{ w.schedule === 'cron' ? '将注销旧调度并按新 Cron 重排，任务状态重置为「待执行」' : '将取消原有定时调度并立即执行一次' }}。</div>
      </div>
    </div>

    <div class="modal-foot">
      <button class="btn btn-secondary" @click="$emit('close')">取消</button>
      <button class="btn btn-primary" :disabled="saving" @click="submit"><Icon name="check" :size="16" />确认修改</button>
    </div>
  </Modal>
</template>
