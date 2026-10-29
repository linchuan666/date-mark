<script setup>
import { toasts } from '../toast'
import Icon from './Icon.vue'

const ICON = { success: 'check', error: 'close', info: 'info', warning: 'alert' }
const COLOR = {
  success: 'var(--success)', error: 'var(--danger)', info: 'var(--info)', warning: 'var(--warning)'
}
</script>

<template>
  <div class="toast-root">
    <div
      v-for="t in toasts"
      :key="t.id"
      class="toast-item show"
      :style="{ '--tc': COLOR[t.type] || COLOR.info }"
    >
      <span class="toast-ico"><Icon :name="ICON[t.type] || 'info'" :size="16" /></span>
      <span>{{ t.msg }}</span>
    </div>
  </div>
</template>
