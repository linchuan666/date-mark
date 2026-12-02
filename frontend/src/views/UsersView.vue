<script setup>
import { ref, onMounted } from 'vue'
import Icon from '../components/Icon.vue'
import UserForm from '../components/UserForm.vue'
import { api } from '../api'
import { toast } from '../toast'
import { confirmDialog } from '../confirm'
import { esc } from '../utils'

const users = ref([])
const loading = ref(false)
const modal = ref(null)

async function load() {
  loading.value = true
  try { users.value = await api.listUsers() }
  catch (e) { toast(e.message, 'error') }
  finally { loading.value = false }
}

function openCreate() { modal.value = { user: null } }
function openEdit(u) { modal.value = { user: u } }
function onSaved() { modal.value = null; load() }

function resetPwd(u) {
  const pwd = window.prompt('为账号「' + u.username + '」设置新密码（留空取消）')
  if (!pwd) return
  api.resetUserPassword(u.id, pwd)
    .then(() => toast('密码已重置', 'success'))
    .catch((e) => toast(e.message, 'error'))
}

function remove(u) {
  confirmDialog('删除用户', '确认删除用户 <b>' + esc(u.username) + '</b> 吗？', async () => {
    try { await api.deleteUser(u.id); toast('用户已删除', 'success'); load() }
    catch (e) { toast(e.message, 'error') }
  }, true)
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">用户管理</h1>
        <p class="page-desc">管理系统登录账号、显示名与角色分配</p>
      </div>
      <div class="page-actions">
        <button class="btn btn-primary" v-permission="'system:user:add'" @click="openCreate"><Icon name="plus" :size="16" />新增用户</button>
      </div>
    </div>

    <div class="card">
      <div class="table-wrap">
        <table class="table">
          <thead>
            <tr><th>用户名</th><th>显示名称</th><th>角色</th><th style="text-align:right">操作</th></tr>
          </thead>
          <tbody>
            <tr v-for="u in users" :key="u.id">
              <td><div class="cell-main">{{ u.username }}</div></td>
              <td>{{ u.displayName || '—' }}</td>
              <td>
                <template v-if="u.roleNames && u.roleNames.length">
                  <span v-for="n in u.roleNames" :key="n" class="badge badge-blue" style="margin-right:6px">{{ n }}</span>
                </template>
                <span v-else style="color:var(--text-3)">—</span>
              </td>
              <td>
                <div class="actions">
                  <button class="icon-btn" v-permission="'system:user:edit'" title="编辑" @click="openEdit(u)"><Icon name="edit" :size="16" /></button>
                  <button class="icon-btn" v-permission="'system:user:resetPwd'" title="重置密码" @click="resetPwd(u)"><Icon name="key" :size="16" /></button>
                  <button class="icon-btn danger" v-permission="'system:user:delete'" title="删除" @click="remove(u)"><Icon name="trash" :size="16" /></button>
                </div>
              </td>
            </tr>
            <tr v-if="!loading && !users.length">
              <td colspan="4" class="table-empty"><Icon name="user" :size="36" /><div>暂无用户，点击右上角「新增用户」创建</div></td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <UserForm v-if="modal" :user="modal.user" @close="modal = null" @saved="onSaved" />
  </div>
</template>
