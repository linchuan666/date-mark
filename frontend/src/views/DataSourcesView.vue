<script setup>
import { ref } from 'vue'
import Icon from '../components/Icon.vue'
import DataSourceForm from '../components/DataSourceForm.vue'
import DataSourceMeta from '../components/DataSourceMeta.vue'
import { dsList, findSource, deleteDataSource, testConnection, reloadDataSources } from '../store'
import { DS_TYPES, DS_TYPE_ICON, connMeta, esc } from '../utils'
import { toast } from '../toast'
import { confirmDialog } from '../confirm'

const modal = ref(null)
const metaDs = ref(null)

function openCreate() { modal.value = { ds: null } }
function openEdit(id) { modal.value = { ds: findSource(id) } }
function onSaved() { modal.value = null }

async function testConn(id) {
  const d = findSource(id)
  toast('正在测试连接 ' + d.host + ':' + d.port + ' ...', 'info')
  try {
    const res = await testConnection(id)
    toast(res.success ? ('连接成功：' + d.host + ':' + d.port + '/' + d.database) : ('连接失败：' + res.message), res.success ? 'success' : 'error')
  } catch (e) {
    toast(e.message, 'error')
  }
}

function openMeta(id) { metaDs.value = findSource(id) }
async function onSynced() { await reloadDataSources() }

function remove(id) {
  const d = findSource(id)
  confirmDialog('删除数据源', '确认删除数据源 <b>' + esc(d.name) + '</b> 吗？删除后该数据源下的发现/脱敏任务配置将失效。', async () => {
    try { await deleteDataSource(id); toast('数据源已删除', 'success') }
    catch (err) { toast(err.message, 'error') }
  }, true)
}
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">数据源管理</h1>
        <p class="page-desc">管理脱敏平台接入的数据源，支持 MySQL / Oracle / StarRocks / Hive(Spark)</p>
      </div>
      <div class="page-actions">
        <button class="btn btn-primary" v-permission="'datasource:add'" @click="openCreate"><Icon name="plus" :size="16" />新增数据源</button>
      </div>
    </div>

    <div class="card">
      <div class="table-wrap">
        <table class="table">
          <thead>
            <tr><th>数据源名称</th><th>类型</th><th>主机:端口</th><th>数据库</th><th>连接状态</th><th>表数量</th><th style="text-align:right">操作</th></tr>
          </thead>
          <tbody>
            <tr v-for="d in dsList()" :key="d.id">
              <td><div class="cell-main">{{ d.name }}</div><div class="cell-sub">{{ d.description }}</div></td>
              <td><span class="badge" :class="DS_TYPES[d.type] || 'badge-gray'"><Icon :name="DS_TYPE_ICON[d.type] || 'database'" :size="13" />{{ d.type }}</span></td>
              <td class="mono">{{ d.host }}:{{ d.port }}</td>
              <td class="mono">{{ d.database }}</td>
              <td><span class="badge" :class="connMeta(d.status)[0]"><span class="dot"></span>{{ connMeta(d.status)[1] }}</span></td>
              <td class="num" style="color:var(--text-3)">{{ d.tableCount || 0 }} 张表</td>
              <td>
                <div class="actions">
                  <button class="icon-btn" title="读取元数据" @click="openMeta(d.id)"><Icon name="search" :size="16" /></button>
                  <button class="icon-btn" title="测试连接" @click="testConn(d.id)"><Icon name="link" :size="16" /></button>
                  <button class="icon-btn" v-permission="'datasource:edit'" title="编辑" @click="openEdit(d.id)"><Icon name="edit" :size="16" /></button>
                  <button class="icon-btn danger" v-permission="'datasource:delete'" title="删除" @click="remove(d.id)"><Icon name="trash" :size="16" /></button>
                </div>
              </td>
            </tr>
            <tr v-if="!dsList().length">
              <td colspan="7" class="table-empty"><Icon name="database" :size="36" /><div>当前租户暂无数据源，点击右上角「新增数据源」接入</div></td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <DataSourceForm v-if="modal" :ds="modal.ds" @close="modal = null" @saved="onSaved" />
    <DataSourceMeta v-if="metaDs" :ds="metaDs" @close="metaDs = null" @synced="onSynced" />
  </div>
</template>
