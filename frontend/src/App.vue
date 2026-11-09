<script setup>
import { onMounted, onUnmounted } from 'vue'
import LoginView from './views/LoginView.vue'
import AppShell from './components/AppShell.vue'
import ToastHost from './components/ToastHost.vue'
import ConfirmDialog from './components/ConfirmDialog.vue'
import { state, getDiscoveryResult, getMaskSamples, restoreSession } from './store'
import { nowStr } from './utils'

let timer = null
onMounted(() => {
  // 启动恢复登录态（F5 刷新后自动续期，不跳登录页）
  restoreSession()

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
  <div v-if="!state.booted" style="height:100vh;display:flex;align-items:center;justify-content:center;color:#999;font-size:14px">正在恢复登录状态…</div>
  <LoginView v-else-if="!state.user" />
  <AppShell v-else />
  <ToastHost />
  <ConfirmDialog />
</template>
