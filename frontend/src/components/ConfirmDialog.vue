<script setup>
import { confirmState } from '../confirm'
import Icon from './Icon.vue'

function cancel() { confirmState.open = false }
function ok() {
  confirmState.open = false
  if (confirmState.onOk) confirmState.onOk()
}
</script>

<template>
  <Teleport to="body">
    <div v-if="confirmState.open" class="modal-mask" @mousedown.self="cancel">
      <div class="modal">
        <div class="modal-head">
          <div class="modal-title">{{ confirmState.title }}</div>
          <button class="modal-close" @click="cancel"><Icon name="close" :size="18" /></button>
        </div>
        <div class="modal-body">
          <div class="callout" :class="confirmState.danger ? 'callout-warn' : 'callout-info'">
            <Icon :name="confirmState.danger ? 'alert' : 'info'" :size="18" />
            <div v-html="confirmState.msg"></div>
          </div>
        </div>
        <div class="modal-foot">
          <button class="btn btn-secondary" @click="cancel">取消</button>
          <button class="btn" :class="confirmState.danger ? 'btn-danger' : 'btn-primary'" @click="ok">确认</button>
        </div>
      </div>
    </div>
  </Teleport>
</template>
