<script setup>
import { reactive, ref, onMounted } from 'vue'
import Modal from './Modal.vue'
import Icon from './Icon.vue'
import { api } from '../api'
import { hasPerm } from '../store'
import { toast } from '../toast'

const props = defineProps({ role: { type: Object, default: null } })
const emit = defineEmits(['close', 'saved'])

const canAuth = hasPerm('system:role:auth')
const saving = ref(false)

const form = reactive({
  roleName: props.role ? props.role.roleName : '',
  roleKey: props.role ? props.role.roleKey : '',
  status: props.role ? props.role.status : '0'
})

// 菜单树（扁平化 + 后代缓存，用于级联勾选）
const flat = ref([])
const descendants = {}
const checked = reactive(new Set())

function collectIds(node, out) {
  ;(node.children || []).forEach((c) => { out.push(c.id); collectIds(c, out) })
}
function flatten(nodes, depth = 0) {
  for (const n of nodes) {
    flat.value.push({ id: n.id, name: n.name, menuType: n.menuType, depth })
    const ds = []
    collectIds(n, ds)
    descendants[n.id] = ds
    flatten(n.children || [], depth + 1)
  }
}

onMounted(async () => {
  if (!canAuth) return
  try {
    const [tree, ids] = await Promise.all([
      api.getMenuTree(),
      props.role ? api.getRoleMenus(props.role.roleId) : Promise.resolve([])
    ])
    flat.value = []
    flatten(tree)
    checked.clear()
    ;(ids || []).forEach((id) => checked.add(id))
  } catch (e) {
    toast(e.message, 'error')
  }
})

function toggle(id) {
  const willCheck = !checked.has(id)
  const ids = [id].concat(descendants[id] || [])
  ids.forEach((x) => (willCheck ? checked.add(x) : checked.delete(x)))
}
function checkAll() { flat.value.forEach((n) => checked.add(n.id)) }
function clearAll() { checked.clear() }

async function save() {
  if (!form.roleName.trim()) { toast('请填写角色名称', 'warning'); return }
  if (!form.roleKey.trim()) { toast('请填写角色标识', 'warning'); return }
  const rolePayload = { roleName: form.roleName.trim(), roleKey: form.roleKey.trim(), status: form.status }
  saving.value = true
  try {
    let roleId
    if (props.role) {
      await api.updateRole(props.role.roleId, rolePayload)
      roleId = props.role.roleId
    } else {
      const created = await api.createRole(rolePayload)
      roleId = created.roleId
    }
    if (canAuth) await api.assignRoleMenus(roleId, Array.from(checked))
    emit('saved')
    toast(props.role ? '角色已更新' : '角色已创建', 'success')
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
      <div class="modal-title">{{ role ? '编辑角色' : '新增角色' }}</div>
      <button class="modal-close" @click="$emit('close')"><Icon name="close" :size="18" /></button>
    </div>
    <div class="modal-body">
      <div class="form-grid">
        <label class="field"><span class="field-label">角色名称 <span class="req">*</span></span><input v-model="form.roleName" class="input" type="text" placeholder="如：数据安全管理员" /></label>
        <label class="field"><span class="field-label">角色标识 <span class="req">*</span></span><input v-model="form.roleKey" class="input code" type="text" placeholder="如：data_admin（代码里判断用）" /></label>
        <label class="field">
          <span class="field-label">状态</span>
          <div class="select-wrap">
            <select v-model="form.status" class="input">
              <option value="0">正常</option>
              <option value="1">停用</option>
            </select>
            <span class="select-chevron"></span>
          </div>
        </label>
      </div>

      <div v-if="canAuth" class="field" style="margin-top:6px">
        <div class="field-label" style="justify-content:space-between">
          <span>菜单权限</span>
          <span>
            <a href="javascript:;" class="link" @click="checkAll">全选</a>
            <span style="color:var(--text-3)">·</span>
            <a href="javascript:;" class="link" @click="clearAll">清空</a>
          </span>
        </div>
        <div class="menu-tree">
          <label v-for="n in flat" :key="n.id" class="menu-tree-node" :style="{ paddingLeft: (n.depth * 22) + 'px' }">
            <input type="checkbox" :checked="checked.has(n.id)" @change="toggle(n.id)" />
            <span class="checkbox-box"></span>
            <span class="menu-tree-name">{{ n.name }}</span>
            <span v-if="n.menuType === 'F'" class="badge badge-gray">按钮</span>
          </label>
        </div>
      </div>
    </div>
    <div class="modal-foot">
      <button class="btn btn-secondary" @click="$emit('close')">取消</button>
      <button class="btn btn-primary" :disabled="saving" @click="save">{{ saving ? '保存中…' : '保存' }}</button>
    </div>
  </Modal>
</template>
