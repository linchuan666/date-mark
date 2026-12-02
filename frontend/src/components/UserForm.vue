<script setup>
import { reactive, ref, onMounted } from 'vue'
import Modal from './Modal.vue'
import Icon from './Icon.vue'
import { api } from '../api'
import { toast } from '../toast'

const props = defineProps({ user: { type: Object, default: null } })
const emit = defineEmits(['close', 'saved'])

const roles = ref([])
const checkedRoleIds = ref([])
const saving = ref(false)

const form = reactive({
  username: props.user ? props.user.username : '',
  displayName: props.user ? (props.user.displayName || '') : '',
  password: ''
})

onMounted(async () => {
  try {
    roles.value = await api.listRoles()
    checkedRoleIds.value = props.user ? (props.user.roleIds || []).slice() : []
  } catch (e) {
    toast(e.message, 'error')
  }
})

function toggleRole(id) {
  const i = checkedRoleIds.value.indexOf(id)
  if (i >= 0) checkedRoleIds.value.splice(i, 1)
  else checkedRoleIds.value.push(id)
}

async function save() {
  if (!form.username.trim()) { toast('请填写用户名', 'warning'); return }
  if (!props.user && !form.password) { toast('请填写初始密码', 'warning'); return }
  const payload = {
    username: form.username.trim(),
    displayName: form.displayName.trim(),
    roleIds: checkedRoleIds.value
  }
  if (!props.user) payload.password = form.password
  saving.value = true
  try {
    if (props.user) await api.updateUser(props.user.id, payload)
    else await api.createUser(payload)
    emit('saved')
    toast(props.user ? '用户已更新' : '用户已创建', 'success')
  } catch (e) {
    toast(e.message, 'error')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Modal size="wide" @close="$emit('close')">
    <div class="modal-head">
      <div class="modal-title">{{ user ? '编辑用户' : '新增用户' }}</div>
      <button class="modal-close" @click="$emit('close')"><Icon name="close" :size="18" /></button>
    </div>
    <div class="modal-body">
      <div class="form-grid">
        <label class="field"><span class="field-label">用户名 <span class="req">*</span></span><input v-model="form.username" class="input" type="text" placeholder="登录账号" :readonly="!!user" /></label>
        <label class="field"><span class="field-label">显示名称</span><input v-model="form.displayName" class="input" type="text" placeholder="如：张三" /></label>
        <label v-if="!user" class="field"><span class="field-label">初始密码 <span class="req">*</span></span><input v-model="form.password" class="input" type="password" placeholder="登录密码" /></label>
      </div>
      <div class="field" style="margin-top:4px">
        <span class="field-label">分配角色</span>
        <div style="display:flex;gap:18px;flex-wrap:wrap">
          <label v-for="r in roles" :key="r.roleId" class="checkbox">
            <input type="checkbox" :checked="checkedRoleIds.indexOf(r.roleId) >= 0" @change="toggleRole(r.roleId)" />
            <span class="checkbox-box"></span>
            <span>{{ r.roleName }}</span>
          </label>
          <span v-if="!roles.length" style="font-size:12.5px;color:var(--text-3)">暂无角色</span>
        </div>
      </div>
      <div v-if="!user" class="callout callout-info" style="margin-top:6px">
        <Icon name="info" :size="16" />
        <div>新用户初始密码即上方填写内容，登录后可自行修改。</div>
      </div>
    </div>
    <div class="modal-foot">
      <button class="btn btn-secondary" @click="$emit('close')">取消</button>
      <button class="btn btn-primary" :disabled="saving" @click="save">{{ saving ? '保存中…' : '保存' }}</button>
    </div>
  </Modal>
</template>
