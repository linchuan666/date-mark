<script setup>
import { ref, computed, onMounted } from 'vue'
import Modal from './Modal.vue'
import Icon from './Icon.vue'
import { api } from '../api'
import { toast } from '../toast'

const props = defineProps({ ds: { type: Object, required: true } })
const emit = defineEmits(['close', 'synced'])

const tables = ref([])
const loading = ref(false)
const expanded = ref(null)
const sample = ref(null)
const sampling = ref(false)
const sampleTable = ref(null)   // 当前抽样的表
const sampleKeyword = ref('')   // 抽样内容过滤关键字

async function load() {
  loading.value = true
  try { tables.value = await api.listDataSourceTables(props.ds.id) }
  catch (e) { toast(e.message, 'error') }
  finally { loading.value = false }
}

async function sync() {
  loading.value = true
  try {
    await api.syncDataSourceMetadata(props.ds.id)   // 立即返回，后台线程池异步读取
    await pollUntilSynced()
    tables.value = await api.listDataSourceTables(props.ds.id)
    toast('元数据读取完成，共 ' + tables.value.length + ' 张表', 'success')
    emit('synced')
  } catch (e) { toast(e.message, 'error') }
  finally { loading.value = false }
}

// 轮询数据源 syncStatus，直到 success / failed（最长 60s）
async function pollUntilSynced() {
  for (let i = 0; i < 60; i++) {
    await new Promise((r) => setTimeout(r, 1000))
    const list = await api.listDataSources()
    const ds = (list || []).find((d) => d.id === props.ds.id)
    if (ds && ds.syncStatus === 'success') return
    if (ds && ds.syncStatus === 'failed') throw new Error('元数据读取失败，请检查数据源连接')
  }
  throw new Error('元数据读取超时，请稍后重试')
}

function toggle(name) { expanded.value = expanded.value === name ? null : name }

async function doSample(t) {
  sampleTable.value = t
  sampleKeyword.value = ''
  sampling.value = true
  sample.value = null
  try {
    // 一次取满 100 行，之后在前端即时过滤，不再打后端
    sample.value = await api.sampleDataSourceTable(props.ds.id, t.tableName, 100)
  } catch (e) { toast(e.message, 'error') }
  finally { sampling.value = false }
}
// 抽样内容只在前端过滤：对已取回的行做即时筛选
const filteredRows = computed(() => {
  const s = sample.value
  const kw = sampleKeyword.value.trim().toLowerCase()
  if (!s || !kw) return s ? s.rows : []
  return s.rows.filter((row) => s.columns.some((c) => {
    const v = row[c]
    return v != null && String(v).toLowerCase().includes(kw)
  }))
})

onMounted(load)
</script>

<template>
  <Modal size="lg" @close="$emit('close')">
    <div class="modal-head">
      <div class="modal-title">元数据 · {{ ds.name }}</div>
      <button class="modal-close" @click="$emit('close')"><Icon name="close" :size="18" /></button>
    </div>
    <div class="modal-body">
      <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:12px">
        <div style="color:var(--text-2);font-size:13px" class="mono">{{ ds.host }}:{{ ds.port }}/{{ ds.database }} · {{ tables.length }} 张表</div>
        <button class="btn btn-secondary" :disabled="loading" @click="sync"><Icon name="refresh" :size="15" />{{ loading ? '读取中…' : '重新读取元数据' }}</button>
      </div>

      <div v-if="!tables.length && !loading" style="padding:40px 0;text-align:center;color:var(--text-3)">
        <Icon name="list" :size="36" /><div style="margin-top:8px">暂无缓存元数据，点击「重新读取元数据」从数据库读取表结构</div>
      </div>

      <div v-else class="table-wrap" style="max-height:400px;overflow:auto">
        <table class="table">
          <thead><tr><th style="width:40px"></th><th>表名</th><th>注释</th><th>行数(估算)</th><th>列数</th><th style="text-align:right">操作</th></tr></thead>
          <tbody>
            <template v-for="t in tables" :key="t.tableName">
              <tr style="cursor:pointer" @click="toggle(t.tableName)">
                <td><Icon :name="expanded === t.tableName ? 'chevronDown' : 'chevronRight'" :size="16" /></td>
                <td class="mono">{{ t.tableName }}</td>
                <td>{{ t.tableComment || '—' }}</td>
                <td class="num">{{ t.estimatedRows }}</td>
                <td class="num">{{ t.columns.length }}</td>
                <td style="text-align:right">
                  <button class="icon-btn" title="抽样" @click.stop="doSample(t)"><Icon name="eye" :size="16" /></button>
                </td>
              </tr>
              <tr v-if="expanded === t.tableName">
                <td colspan="6" style="padding:0">
                  <div style="padding:4px 0 12px 40px">
                    <table class="table">
                      <thead><tr><th>列名</th><th>类型</th><th>完整类型</th><th>主键</th><th>可空</th><th>注释</th></tr></thead>
                      <tbody>
                        <tr v-for="c in t.columns" :key="c.columnName">
                          <td class="mono">{{ c.columnName }}</td>
                          <td class="mono">{{ c.dataType }}</td>
                          <td class="mono">{{ c.columnType }}</td>
                          <td><span v-if="c.primaryKey" class="badge badge-blue">PK</span></td>
                          <td>{{ c.nullable ? '是' : '否' }}</td>
                          <td>{{ c.columnComment || '—' }}</td>
                        </tr>
                      </tbody>
                    </table>
                  </div>
                </td>
              </tr>
            </template>
          </tbody>
        </table>
      </div>

      <div v-if="sample || sampling" class="card" style="margin-top:16px;padding:12px">
        <div class="field-label" style="margin-bottom:8px">抽样数据 · {{ sample ? sample.tableName : '' }}</div>
        <div v-if="sampleTable" style="display:flex;align-items:center;gap:8px;padding:6px 10px;border:1px solid var(--border-strong);border-radius:8px;background:var(--surface);margin-bottom:10px">
          <Icon name="search" :size="15" style="color:var(--text-3)" />
          <input v-model="sampleKeyword" class="input" style="border:none;background:transparent;flex:1;padding:0;box-shadow:none" placeholder="在当前抽样数据中过滤（任一列包含关键字）…" />
        </div>
        <div v-if="sampling" style="color:var(--text-3)">读取中…</div>
        <div v-else-if="sample" style="overflow-x:auto">
          <table class="table">
            <thead><tr><th v-for="c in sample.columns" :key="c" class="mono">{{ c }}</th></tr></thead>
            <tbody>
              <tr v-for="(row, i) in filteredRows" :key="i"><td v-for="c in sample.columns" :key="c" class="mono">{{ row[c] }}</td></tr>
              <tr v-if="!filteredRows.length"><td :colspan="sample.columns.length" style="color:var(--text-3);text-align:center">无匹配数据</td></tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>
    <div class="modal-foot">
      <button class="btn btn-secondary" @click="$emit('close')">关闭</button>
    </div>
  </Modal>
</template>
