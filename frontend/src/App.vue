<script setup>
import { onMounted, onUnmounted } from 'vue'
import LoginView from './views/LoginView.vue'
import AppShell from './components/AppShell.vue'
import ToastHost from './components/ToastHost.vue'
import ConfirmDialog from './components/ConfirmDialog.vue'
import { state, getDiscoveryResult, restoreSession, pollMaskTasks } from './store'
import { nowStr } from './utils'

let timer = null
onMounted(() => {
  // 启动恢复登录态（F5 刷新后自动续期，不跳登录页）
  restoreSession()

  // 任务进度引擎
  timer = setInterval(() => {
    // 发现任务：本地模拟推进（保持原有行为）
    state.discoveryTasks.forEach((t) => {
      if (t.status === 'running') {
        t.progress = Math.min(100, Math.round((t.progress || 0) + 3 + Math.random() * 12))
        if (t.progress >= 100) {
          t.progress = 100
          t.status = 'success'
          t.finishedAt = nowStr()
          getDiscoveryResult(t)
        }
      }
    })
    // 脱敏任务：轮询后端真实状态（后端 MaskEngine 在线程池异步执行）
    pollMaskTasks()
  }, 1000)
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
