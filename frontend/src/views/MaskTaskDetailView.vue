<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Icon from '../components/Icon.vue'
import { findMaskTask, findSource, maskRuleById, typeName, getMaskSamples, triggerMask } from '../store'
import { statusMeta, algoMeta, revMeta, durationText } from '../utils'
import { toast } from '../toast'

const route = useRoute()
const router = useRouter()

const t = computed(() => findMaskTask(route.params.id))
const src = computed(() => (t.value ? findSource(t.value.sourceId) : null))
const samples = computed(() => (t.value && t.value.status === 'success' ? getMaskSamples(t.value) : []))
const resultInfo = computed(() => {
  if (!t.value || !t.value.result) return null
  try { return typeof t.value.result === 'string' ? JSON.parse(t.value.result) : t.value.result } catch (e) { return null }
})

function ruleOf(fr) { return maskRuleById(fr.ruleId) }
async function trigger() {
  try { await triggerMask(t.value.id) } catch (err) { toast(err.message, 'error'); return }
  toast('任务已触发：' + t.value.name, 'info')
}
</script>

<template>
  <div v-if="!t" class="card card-pad">
    <div class="empty-state"><div class="e-title">任务不存在</div></div>
  </div>

  <div v-else>
    <div class="page-head">
      <div>
        <h1 class="page-title" style="display:flex;align-items:center;gap:10px">{{ t.name }} <span class="badge" :class="statusMeta(t.status)[0]"><span class="dot"></span>{{ statusMeta(t.status)[1] }}</span></h1>
        <p class="page-desc">创建于 {{ t.createdAt }}<template v-if="t.finishedAt"> · 完成于 {{ t.finishedAt }}</template></p>
      </div>
      <div class="page-actions">
        <button class="btn btn-secondary" @click="router.push('/mask-tasks')"><Icon name="arrowRight" :size="16" />返回</button>
        <button v-if="t.status === 'pending'" class="btn btn-primary" @click="trigger"><Icon name="play" :size="16" />立即触发</button>
      </div>
    </div>

    <div class="card card-pad" style="margin-bottom:16px">
      <div class="kv-grid">
        <div class="kv-item"><div class="kv-k">数据源</div><div class="kv-v">{{ src ? src.name + '（' + src.type + '）' : '已删除' }}</div></div>
        <div class="kv-item"><div class="kv-k">执行模式</div><div class="kv-v">{{ t.maskMode === 'inplace' ? '原地脱敏（回写源表）' : '复制到目标表' }}</div></div>
        <div class="kv-item"><div class="kv-k">表映射</div><div class="kv-v">{{ t.maskMode === 'inplace' ? t.sourceTable + '（原地替换）' : t.sourceTable + ' → ' + t.targetTable }}</div></div>
        <div class="kv-item"><div class="kv-k">目标库</div><div class="kv-v">{{ t.maskMode === 'inplace' ? '—（原地）' : (t.targetDb || '源库') }}</div></div>
        <div v-if="t.maskMode === 'inplace'" class="kv-item"><div class="kv-k">备份表</div><div class="kv-v mono">{{ resultInfo && resultInfo.backup ? resultInfo.backup : ('__mask_bak_' + t.sourceTable) }}</div></div>
        <div class="kv-item"><div class="kv-k">脱敏字段</div><div class="kv-v">{{ t.fieldRules.length }} 个</div></div>
        <div class="kv-item"><div class="kv-k">执行方式</div><div class="kv-v">{{ t.schedule === 'cron' ? '定时 · ' + t.cron : '立即执行' }}</div></div>
        <div class="kv-item"><div class="kv-k">开始时间</div><div class="kv-v">{{ t.startedAt || '—' }}</div></div>
        <div class="kv-item"><div class="kv-k">完成时间</div><div class="kv-v">{{ t.finishedAt || '—' }}</div></div>
        <div class="kv-item"><div class="kv-k">耗时</div><div class="kv-v">{{ durationText(t.elapsedMs) }}</div></div>
        <div class="kv-item"><div class="kv-k">实际处理行数</div><div class="kv-v">{{ t.processedRows != null ? Number(t.processedRows).toLocaleString() : '—' }} 行</div></div>
        <div v-if="resultInfo && resultInfo.parallelism" class="kv-item"><div class="kv-k">并发</div><div class="kv-v">{{ resultInfo.parallelism }} 个 worker</div></div>
        <div v-if="resultInfo && resultInfo.rowsPerSec" class="kv-item"><div class="kv-k">吞吐</div><div class="kv-v">{{ Number(resultInfo.rowsPerSec).toLocaleString() }} 行/秒</div></div>
        <div v-if="resultInfo && resultInfo.indexMode" class="kv-item"><div class="kv-k">索引策略</div><div class="kv-v">{{ resultInfo.indexMode }}</div></div>
        <div v-if="resultInfo && resultInfo.droppedIndexes" class="kv-item"><div class="kv-k">删除二级索引</div><div class="kv-v">{{ resultInfo.droppedIndexes }} 个</div></div>
        <div v-if="resultInfo && resultInfo.indexRebuildMs" class="kv-item"><div class="kv-k">索引重建耗时</div><div class="kv-v">{{ durationText(resultInfo.indexRebuildMs) }}</div></div>
        <div class="kv-item">
          <div class="kv-k">当前进度</div>
          <div class="kv-v">
            <div class="progress">
              <div class="progress-track"><div class="progress-fill" :class="{ 'is-done': t.status === 'success' }" :style="{ width: t.progress + '%' }"></div></div>
              <span class="progress-pct">{{ t.progress }}%</span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <div class="card">
      <div class="card-head"><div class="card-title">字段脱敏规则配置</div></div>
      <div class="table-wrap">
        <table class="table">
          <thead><tr><th>字段</th><th>类型</th><th>敏感类型</th><th>脱敏规则</th><th>还原性</th></tr></thead>
          <tbody>
            <tr v-for="fr in t.fieldRules" :key="fr.column">
              <td class="mono">{{ fr.column }}</td>
              <td class="mono" style="color:var(--text-3)">{{ fr.columnType }}</td>
              <td><span class="match-chip">{{ fr.sensitiveType ? typeName(fr.sensitiveType) : '未识别敏感' }}</span></td>
              <td>
                <template v-if="ruleOf(fr)"><span class="algo-tag" :class="algoMeta(ruleOf(fr).algorithm)[0]">{{ algoMeta(ruleOf(fr).algorithm)[1] }}</span> <b style="margin-left:4px">{{ ruleOf(fr).name }}</b></template>
                <template v-else>—</template>
              </td>
              <td><template v-if="ruleOf(fr)"><span class="badge" :class="revMeta(ruleOf(fr).reversible)[0]">{{ revMeta(ruleOf(fr).reversible)[1] }}</span></template><template v-else>—</template></td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <div v-if="t.status === 'success'" class="card" style="margin-top:16px">
      <div class="card-head"><div><div class="card-title">脱敏结果示例（{{ t.maskMode === 'inplace' ? t.sourceTable + ' 原地脱敏' : t.sourceTable + ' → ' + t.targetTable }}）</div><div class="card-sub">字段脱敏前后对比</div></div></div>
      <div class="table-wrap">
        <table class="table">
          <thead><tr><th>字段</th><th>脱敏规则</th><th>脱敏前</th><th>脱敏后</th></tr></thead>
          <tbody>
            <tr v-for="s in samples" :key="s.column">
              <td class="mono cell-main">{{ s.column }}</td>
              <td>{{ s.ruleName }}</td>
              <td><span class="sample-box">{{ s.before }}</span></td>
              <td><span class="sample-box after">{{ s.after }}</span></td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
    <div v-else-if="t.status === 'running'" class="callout callout-info"><Icon name="activity" :size="18" /><div><span class="callout-title">任务执行中…</span> 完成后将展示字段脱敏前后的示例对比。</div></div>
    <div v-else-if="t.status === 'pending'" class="callout callout-info"><Icon name="clock" :size="18" /><div><span class="callout-title">任务待执行。</span> 可点击右上角「立即触发」开始。</div></div>
  </div>
</template>
