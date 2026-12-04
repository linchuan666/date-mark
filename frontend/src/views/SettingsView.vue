<script setup>
import { onMounted, reactive, ref } from 'vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { toast } from '../toast'

const loading = ref(false)
const saving = ref(false)
const form = reactive({
  worker: 6,
  batchSize: 5000,
  indexMode: 'rebuild'
})

const workerRef = [
  { worker: 1, elapsed: '189.9s', rowsPerSec: '5,265' },
  { worker: 2, elapsed: '161.3s', rowsPerSec: '6,200' },
  { worker: 4, elapsed: '115.0s', rowsPerSec: '8,697' },
  { worker: 6, elapsed: '94.2s', rowsPerSec: '10,619' },
  { worker: 8, elapsed: '90.2s', rowsPerSec: '11,083' },
  { worker: 10, elapsed: '89.5s', rowsPerSec: '11,177' }
]

const batchRef = [
  { batch: 500, elapsed: '132.6s', rowsPerSec: '7,543' },
  { batch: 1000, elapsed: '101.4s', rowsPerSec: '9,864' },
  { batch: 2000, elapsed: '94.2s', rowsPerSec: '10,619' },
  { batch: 5000, elapsed: '87.9s', rowsPerSec: '11,382' },
  { batch: 10000, elapsed: '91.1s', rowsPerSec: '10,977' }
]

const indexRef = [
  { mode: 'keep', elapsed: '87.9s', note: '边写边维护 5 个二级索引' },
  { mode: 'rebuild', elapsed: '76.0s', note: '写入 38.5s + 重建 5 个索引 37.5s' },
  { mode: 'drop', elapsed: '39.0s', note: '写入后不保留二级索引，查询会全表扫描' }
]

async function load() {
  loading.value = true
  try {
    const data = await api.getPerformanceSettings()
    form.worker = data.worker
    form.batchSize = data.batchSize
    form.indexMode = data.indexMode
  } catch (e) {
    toast(e.message, 'error')
  } finally {
    loading.value = false
  }
}

function resetDefault() {
  form.worker = 6
  form.batchSize = 5000
  form.indexMode = 'rebuild'
  toast('已恢复参考默认值，点击保存后生效', 'info')
}

async function save() {
  if (!form.worker || form.worker < 1) { toast('worker 至少为 1', 'warning'); return }
  if (!form.batchSize || form.batchSize < 1) { toast('batch size 至少为 1', 'warning'); return }
  saving.value = true
  try {
    const data = await api.updatePerformanceSettings({
      worker: Number(form.worker),
      batchSize: Number(form.batchSize),
      indexMode: form.indexMode
    })
    form.worker = data.worker
    form.batchSize = data.batchSize
    form.indexMode = data.indexMode
    toast('配置已保存，下一次任务生效', 'success')
  } catch (e) {
    toast(e.message, 'error')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">性能配置</h1>
        <p class="page-desc">配置 target 模式默认的并行 worker 数、batch size 与目标表索引策略。修改后对下一次执行的任务生效。</p>
      </div>
    </div>

    <div class="callout callout-warn" style="margin-bottom:16px">
      <Icon name="alert" :size="18" />
      <div>
        <span class="callout-title">请按你的 MySQL 实测选择。</span>
        下方参考数据来自 2 核 2G Linux 云数据库、100 万行 target 模式测试；不同 CPU、内存、磁盘、网络和索引数量差异很大。
        默认 6 worker / 5000 batch / rebuild 只是参考起点，不是所有环境的通用最优值。
        <div style="margin-top:6px">并行仅对单列整型主键生效；复合主键 / UUID 主键会自动回退单线程。多个任务同时运行时，worker × 任务数不要超过 MySQL 的承载能力。</div>
      </div>
    </div>

    <div class="card card-pad" style="margin-bottom:16px">
      <div class="card-head" style="padding:0 0 12px">
        <div>
          <div class="card-title">当前配置</div>
          <div class="card-sub">保存后写入 sys_config，下一次任务读取</div>
        </div>
        <button class="btn btn-secondary" :disabled="loading || saving" @click="resetDefault">
          <Icon name="refresh" :size="16" />恢复参考默认
        </button>
      </div>

      <div class="form-grid">
        <label class="field">
          <span class="field-label">并行 worker 数</span>
          <input v-model.number="form.worker" class="input" type="number" min="1" step="1" />
          <span class="cell-sub">没有硬上限。按数据库 vCPU 和 CPU 余量选择。</span>
        </label>
        <label class="field">
          <span class="field-label">batch size</span>
          <input v-model.number="form.batchSize" class="input" type="number" min="1" step="500" />
          <span class="cell-sub">太小 commit 多，太大单事务重、内存高。</span>
        </label>
        <label class="field">
          <span class="field-label">目标表索引策略</span>
          <select v-model="form.indexMode" class="input">
            <option value="keep">keep：边写边维护索引</option>
            <option value="drop">drop：写入后不保留二级索引</option>
            <option value="rebuild">rebuild：写入前删除，写完统一重建</option>
          </select>
          <span class="cell-sub">drop 最快，但目标表没有二级索引；rebuild 适合目标表仍需要索引。</span>
        </label>
      </div>

      <div style="margin-top:16px;display:flex;gap:10px">
        <button class="btn btn-primary" :disabled="saving || loading" @click="save">
          <Icon name="check" :size="16" />{{ saving ? '保存中…' : '保存配置' }}
        </button>
        <span v-if="loading" class="cell-sub" style="align-self:center">加载中…</span>
      </div>
    </div>

    <div class="card" style="margin-bottom:16px">
      <div class="card-head">
        <div>
          <div class="card-title">参考：100 万行 target 模式</div>
          <div class="card-sub">2 核 2G 云 MySQL / Linux / batch 2000（worker 曲线）</div>
        </div>
      </div>
      <div class="table-wrap">
        <table class="table">
          <thead><tr><th>worker</th><th>总耗时</th><th>行/秒</th><th>说明</th></tr></thead>
          <tbody>
            <tr v-for="r in workerRef" :key="r.worker">
              <td class="num">{{ r.worker }}</td>
              <td class="num">{{ r.elapsed }}</td>
              <td class="num">{{ r.rowsPerSec }}</td>
              <td class="cell-sub">{{ r.worker === 6 ? '2C2G 拐点参考' : (r.worker >= 8 ? '收益递减，CPU 已满' : '') }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <div class="card" style="margin-bottom:16px">
      <div class="card-head">
        <div>
          <div class="card-title">参考：batch size（6 worker）</div>
          <div class="card-sub">索引策略 keep；5000 左右是 2C2G 的拐点</div>
        </div>
      </div>
      <div class="table-wrap">
        <table class="table">
          <thead><tr><th>batch</th><th>总耗时</th><th>行/秒</th><th>说明</th></tr></thead>
          <tbody>
            <tr v-for="r in batchRef" :key="r.batch">
              <td class="num">{{ r.batch }}</td>
              <td class="num">{{ r.elapsed }}</td>
              <td class="num">{{ r.rowsPerSec }}</td>
              <td class="cell-sub">{{ r.batch === 5000 ? '推荐起点' : (r.batch === 10000 ? '更大但更慢，内存更低' : '') }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <div class="card">
      <div class="card-head">
        <div>
          <div class="card-title">参考：索引策略（6 worker + batch 5000）</div>
          <div class="card-sub">目标表有 5 个二级索引时的实测</div>
        </div>
      </div>
      <div class="table-wrap">
        <table class="table">
          <thead><tr><th>模式</th><th>总耗时</th><th>说明</th></tr></thead>
          <tbody>
            <tr v-for="r in indexRef" :key="r.mode">
              <td><span class="badge badge-tag">{{ r.mode }}</span></td>
              <td class="num">{{ r.elapsed }}</td>
              <td class="cell-sub">{{ r.note }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>