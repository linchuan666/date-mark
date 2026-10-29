<script setup>
import { onMounted, reactive, ref } from 'vue'
import { api } from '../api'
import { state, login } from '../store'
import { toast } from '../toast'
import Icon from '../components/Icon.vue'

const form = reactive({ tenantId: '', username: 'admin', password: 'admin123', remember: true })
const backendDown = ref(false)
const loading = ref(false)

onMounted(async () => {
  const saved = localStorage.getItem('dm_username')
  if (saved) { form.username = saved; form.remember = true }
  try {
    const tenants = await api.getTenants()
    state.tenants = tenants
    form.tenantId = tenants.length ? tenants[0].id : ''
  } catch (e) {
    backendDown.value = true
  }
})

async function submit() {
  if (!form.username || !form.password) { toast('请输入用户名和密码', 'warning'); return }
  loading.value = true
  try {
    const data = await login(form.username, form.password, form.tenantId)
    if (form.remember) localStorage.setItem('dm_username', form.username)
    else localStorage.removeItem('dm_username')
    toast('欢迎回来，' + data.user.displayName, 'success')
  } catch (err) {
    toast(err.message || '登录失败', 'error')
  } finally {
    loading.value = false
  }
}

function forgot() { toast('请联系系统管理员重置密码', 'info') }
</script>

<template>
  <div class="login-screen">
    <div class="login-bg">
      <div class="login-grid"></div>
      <div class="login-orb login-orb-1"></div>
      <div class="login-orb login-orb-2"></div>
    </div>

    <div class="login-card">
      <div class="login-brand">
        <div class="brand-logo"><Icon name="shield" :size="24" /></div>
        <div class="brand-name">DataMask <span>数据脱敏平台</span></div>
      </div>
      <h1 class="login-title">欢迎登录</h1>
      <p class="login-sub">企业级数据脱敏管理控制台 · 多租户隔离</p>

      <form autocomplete="off" @submit.prevent="submit">
        <label class="field">
          <span class="field-label">租户</span>
          <div class="select-wrap">
            <select v-model="form.tenantId" class="input">
              <option v-if="backendDown" value="">后端未连接</option>
              <option v-for="t in state.tenants" :key="t.id" :value="t.id">{{ t.name }}（{{ t.industry }}）</option>
            </select>
            <span class="select-chevron"></span>
          </div>
        </label>
        <label class="field">
          <span class="field-label">用户名</span>
          <input v-model="form.username" class="input" type="text" placeholder="请输入用户名" />
        </label>
        <label class="field">
          <span class="field-label">密码</span>
          <input v-model="form.password" class="input" type="password" placeholder="请输入密码" />
        </label>
        <div class="login-row">
          <label class="checkbox">
            <input v-model="form.remember" type="checkbox" />
            <span class="checkbox-box"></span>
            <span>记住我</span>
          </label>
          <a class="link" href="javascript:;" @click="forgot">忘记密码？</a>
        </div>
        <button type="submit" class="btn btn-primary btn-block btn-lg" :disabled="loading">{{ loading ? '登录中…' : '登 录' }}</button>
        <p class="login-hint">演示账号：admin / admin123（任意租户可登录）</p>
      </form>
    </div>

    <div class="login-footer">DataMask Enterprise · 测试环境 · 已连接后端</div>
  </div>
</template>
