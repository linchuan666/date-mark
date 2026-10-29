<script setup>
import { onMounted, onUnmounted } from 'vue'
import LoginView from './views/LoginView.vue'
import AppShell from './components/AppShell.vue'
import ToastHost from './components/ToastHost.vue'
import ConfirmDialog from './components/ConfirmDialog.vue'
import { state, getDiscoveryResult, getMaskSamples } from './store'
import { nowStr } from './utils'

let timer = null
onMounted(() => {
  // 任务进度引擎：推进 running 任务到 success（本地模拟，未持久化）
  timer = setInterval(() => {
    const all = state.discoveryTasks.concat(state.maskTasks)
    all.forEach((t) => {
      if (t.status === 'running') {
        t.progress = Math.min(100, Math.round((t.progress || 0) + 3 + Math.random() * 12))
        if (t.progress >= 100) {
          t.progress = 100
          t.status = 'success'
          t.finishedAt = nowStr()
          if (t.tableIds) getDiscoveryResult(t)
          else getMaskSamples(t)
        }
      }
    })
  }, 600)
})
onUnmounted(() => clearInterval(timer))
</script>

<template>
  <LoginView v-if="!state.user" />
  <AppShell v-else />
  <ToastHost />
  <ConfirmDialog />
</template>
