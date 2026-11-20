<script setup>
import { reactive, ref } from 'vue'
import Modal from './Modal.vue'
import Icon from './Icon.vue'
import { saveDataSource, state } from '../store'
import { api } from '../api'
import { toast } from '../toast'

const props = defineProps({ ds: { type: Object, default: null } })
const emit = defineEmits(['close', 'saved'])

const form = reactive({
  name: props.ds ? props.ds.name : '',
  type: props.ds ? props.ds.type : 'MySQL',
  host: props.ds ? props.ds.host : '',
  port: props.ds ? props.ds.port : 3306,
  database: props.ds ? props.ds.database : '',
  username: props.ds ? props.ds.username : '',
  password: '',
  description: props.ds ? (props.ds.description || '') : ''
})
const testState = ref(props.ds ? props.ds.status : 'unknown')
const testing = ref(false)
const saving = ref(false)

const TYPES = ['MySQL', 'Oracle', 'StarRocks', 'Hive']

async function testConn() {
  if (!form.host || !form.port || !form.database) { toast('请先填写主机、端口、数据库名', 'warning'); return }
  toast('正在测试连接 ' + form.host + ':' + form.port + ' ...', 'info')
  testing.value = true
  try {
    const res = await api.testDataSourceConfig({
      type: form.type, host: form.host, port: form.port,
      database: form.database, username: form.username, password: form.password
    })
    testState.value = res.success ? 'connected' : 'error'
    toast(res.message || (res.success ? '连接成功' : '连接失败'), res.success ? 'success' : 'error')
  } catch (e) {
    testState.value = 'error'
    toast(e.message, 'error')
  } finally {
    testing.value = false
  }
}

async function save() {
  if (!form.name) { toast('请填写数据源名称', 'warning'); return }
  const payload = {
    tenantId: state.currentTenantId,
    name: form.name,
    type: form.type,
    host: form.host,
    port: form.port || 3306,
    database: form.database,
    username: form.username,
    password: form.password,
    description: form.description || ''
  }
  saving.value = true
  try {
    await saveDataSource(payload, props.ds ? props.ds.id : null)
    emit('saved')
    toast(props.ds ? '数据源已更新' : '数据源已创建', 'success')
  } catch (err) {
    toast(err.message, 'error')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Modal :size="'wide'" @close="$emit('close')">
    <div class="modal-head">
      <div class="modal-title">{{ ds ? '编辑数据源' : '新增数据源' }}</div>
      <button class="modal-close" @click="$emit('close')"><Icon name="close" :size="18" /></button>
    </div>
    <div class="modal-body">
      <div class="form-grid">
        <label class="field"><span class="field-label">名称 <span class="req">*</span></span><input v-model="form.name" class="input" type="text" placeholder="生产订单库" /></label>
        <label class="field">
          <span class="field-label">类型 <span class="req">*</span></span>
          <div class="select-wrap">
            <select v-model="form.type" class="input">
              <option v-for="t in TYPES" :key="t" :value="t">{{ t }}</option>
            </select>
            <span class="select-chevron"></span>
          </div>
        </label>
        <label class="field"><span class="field-label">主机地址 <span class="req">*</span></span><input v-model="form.host" class="input" type="text" placeholder="如 10.20.1.12" /></label>
        <label class="field"><span class="field-label">端口 <span class="req">*</span></span><input v-model.number="form.port" class="input" type="number" placeholder="3306" /></label>
        <label class="field"><span class="field-label">数据库名 <span class="req">*</span></span><input v-model="form.database" class="input" type="text" placeholder="crm_order" /></label>
        <label class="field"><span class="field-label">用户名 <span class="req">*</span></span><input v-model="form.username" class="input" type="text" placeholder="mask_reader" /></label>
        <label class="field span-2"><span class="field-label">密码{{ ds ? '（留空保持不变）' : '' }}</span><input v-model="form.password" class="input" type="password" placeholder="数据库密码" /></label>
        <label class="field span-2"><span class="field-label">备注</span><input v-model="form.description" class="input" type="text" placeholder="数据源描述（可选）" /></label>
      </div>
      <div class="callout callout-info" style="margin-top:6px">
        <Icon name="info" :size="16" />
        <div><span class="callout-title">说明：</span>「测试连接」会真实访问数据库，请确保后端能访问该主机。</div>
      </div>
    </div>
    <div class="modal-foot" style="justify-content:space-between">
      <button class="btn btn-secondary" :disabled="testing" @click="testConn"><Icon name="link" :size="16" />{{ testing ? '测试中…' : '测试连接' }}</button>
      <div style="display:flex;gap:10px">
        <button class="btn btn-secondary" @click="$emit('close')">取消</button>
        <button class="btn btn-primary" :disabled="saving" @click="save">{{ saving ? '保存中…' : '保存' }}</button>
      </div>
    </div>
  </Modal>
</template>
