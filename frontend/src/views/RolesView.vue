<script setup>
import { ref, onMounted } from 'vue'
import Icon from '../components/Icon.vue'
import RoleForm from '../components/RoleForm.vue'
import { api } from '../api'
import { toast } from '../toast'
import { confirmDialog } from '../confirm'
import { esc } from '../utils'

const roles = ref([])
const loading = ref(false)
const modal = ref(null)

async function load() {
  loading.value = true
  try { roles.value = await api.listRoles() }
  catch (e) { toast(e.message, 'error') }
  finally { loading.value = false }
}

function openCreate() { modal.value = { role: null } }
function openEdit(r) { modal.value = { role: r } }
function onSaved() { modal.value = null; load() }

function remove(r) {
  confirmDialog('删除角色', '确认删除角色 <b>' + esc(r.roleName) + '</b> 吗？', async () => {
    try { await api.deleteRole(r.roleId); toast('角色已删除', 'success'); load() }
    catch (e) { toast(e.message, 'error') }
  }, true)
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">角色管理</h1>
        <p class="page-desc">管理角色及其可访问的菜单 / 按钮权限</p>
      </div>
      <div class="page-actions">
        <button class="btn btn-primary" v-permission="'system:role:add'" @click="openCreate"><Icon name="plus" :size="16" />新增角色</button>
      </div>
    </div>

    <div class="card">
      <div class="table-wrap">
        <table class="table">
          <thead>
            <tr><th>角色名称</th><th>角色标识</th><th>状态</th><th style="text-align:right">操作</th></tr>
          </thead>
          <tbody>
            <tr v-for="r in roles" :key="r.roleId">
              <td><div class="cell-main">{{ r.roleName }}</div></td>
              <td class="mono">{{ r.roleKey }}</td>
              <td>
                <span class="badge" :class="r.status === '0' ? 'badge-green' : 'badge-gray'">
                  <span class="dot"></span>{{ r.status === '0' ? '正常' : '停用' }}
                </span>
              </td>
              <td>
                <div class="actions">
                  <button class="icon-btn" v-permission="'system:role:edit'" title="编辑 / 分配权限" @click="openEdit(r)"><Icon name="edit" :size="16" /></button>
                  <button class="icon-btn danger" v-permission="'system:role:delete'" title="删除" @click="remove(r)"><Icon name="trash" :size="16" /></button>
                </div>
              </td>
            </tr>
            <tr v-if="!loading && !roles.length">
              <td colspan="4" class="table-empty"><Icon name="shield" :size="36" /><div>暂无角色，点击右上角「新增角色」创建</div></td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <RoleForm v-if="modal" :role="modal.role" @close="modal = null" @saved="onSaved" />
  </div>
</template>
