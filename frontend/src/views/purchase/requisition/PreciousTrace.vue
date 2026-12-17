<template>
  <section v-loading="loading" class="trace-board">
    <div class="trace-heading">
      <div>
        <p class="eyebrow">{{ date }} · 按送货日期查看到货，按登记日期查看报损</p>
        <h1>贵重食材追溯</h1>
        <p>查看已确认送货原行与报损记录，保留来源单据和原始计量单位</p>
      </div>
      <div class="trace-actions">
        <TraceImportPanel v-if="board?.lossDetailsVisible" title="贵重食材追溯数据导入" :types="['期初结存', '实际使用']" @changed="refresh" />
        <el-button :loading="loading" @click="refresh">刷新流水</el-button>
      </div>
    </div>
    <el-alert v-if="failed" title="本次读取失败，请重试；下方若有记录，为上次读取结果" type="error" :closable="false" show-icon />
    <template v-if="board">
      <p class="updated">流水读取于 {{ formatTime(board.fetchedAt) }}（北京时间）· 自动每分钟刷新</p>
      <div class="source-cards">
        <article>
          <el-tag type="success">已接入</el-tag>
          <h2>采购到货</h2>
          <p>当日 {{ board.receipts.length }} 条贵重食材送货原行，其中 {{ board.receipts.filter(item => item.mappingRequired).length }} 条待核对</p>
          <small>当日全部已确认送货明细 {{ board.confirmedLineCount }} 条；草稿 {{ board.draftCount }} 张未计入</small>
        </article>
        <article>
          <el-tag type="success">员工登记与手工导入</el-tag>
          <h2>部门正常使用</h2>
          <p>当日 {{ board.manualEvents.filter(item => item.type === 'USAGE').length + board.usageRecords.filter(item => !item.demo).length }} 条使用记录</p>
          <small>申购、分给厨房及用品申领不作为实际使用量</small>
        </article>
        <article>
          <el-tag :type="board.lossDetailsVisible ? 'success' : 'info'">{{ board.lossDetailsVisible ? '已接入' : '按权限限制' }}</el-tag>
          <h2>员工报损</h2>
          <p>{{ board.lossDetailsVisible ? `当日 ${board.losses.filter(item => !item.demo).length} 条报损记录` : '采购账号不展示员工报损明细' }}</p>
          <small>报损按登记时间筛选，独立于申报单业务日期</small>
        </article>
      </div>
      <div v-if="board.missingReasons.length || board.draftCount" class="missing">
        <b>余额计算条件</b>
        <p v-for="reason in board.missingReasons" :key="reason">{{ reason }}</p>
        <p v-if="board.draftCount">当前有 {{ board.draftCount }} 张未确认送货单，不计入已确认到货。</p>
      </div>
      <section class="records">
        <h2>已确认的贵重食材到货</h2>
        <p class="muted">同一送货行匹配多个岗位申报，也只展示一次；不重复累加申报表的实收回填值。</p>
        <el-empty v-if="!board.receipts.length" description="当日暂无已确认且能关联贵重食材的送货明细" />
        <article v-for="item in board.receipts" :key="item.eventId" class="event">
          <div class="event-heading">
            <b>{{ item.itemName }}</b>
            <el-tag v-if="item.mappingRequired" type="warning">关联或计量待核对</el-tag>
            <strong>{{ item.quantity ?? '—' }} {{ item.unit || '单位缺失' }}</strong>
          </div>
          <p>送货日期 {{ item.date }} · 供应商 {{ item.supplier || '未填写' }}</p>
          <p>来源单号 {{ item.deliveryNo || `送货单 #${item.deliveryId}` }} · 第 {{ item.lineNo ?? '—' }} 行 · 原品名 {{ item.originalName }}</p>
          <p>单价 {{ item.unitPrice ?? '—' }} 元/{{ item.unit || '—' }} · 金额 {{ item.amount ?? '—' }} 元</p>
          <p>确认人 {{ item.actor || '未记录' }} · {{ formatTime(item.confirmedAt || undefined) }}</p>
          <p :class="{ warning: item.mappingRequired }">{{ item.mappingNote }}</p>
          <details v-if="item.recognitionNote"><summary>送货识别说明</summary><p>{{ item.recognitionNote }}</p></details>
          <router-link :to="{ path: '/purchase/delivery', query: { deliveryId: item.deliveryId } }">查看来源送货单</router-link>
        </article>
        <router-link v-if="board.draftCount || board.unclassifiedLineCount" to="/purchase/delivery">前往送货单核对草稿及未关联品名</router-link>
      </section>
      <section v-if="board.lossDetailsVisible" class="records">
        <h2>员工报损流水</h2>
        <el-empty v-if="!board.losses.length" description="当日暂无报损记录" />
        <article v-for="loss in board.losses" :key="loss.eventId" class="event">
          <div class="event-heading"><b>{{ loss.itemName }}</b><strong>−{{ loss.quantity }} {{ loss.unit }}</strong></div>
          <p>{{ loss.department }} · {{ loss.person }} · {{ formatTime(loss.occurredAt) }}</p>
          <p>原因：{{ loss.reason }}</p>
          <small>报损记录 {{ loss.eventId.replace(/^loss:/, '') }}</small>
        </article>
      </section>
      <section class="records">
        <h2>员工正常使用流水</h2>
        <el-empty v-if="!board.usageRecords.length" description="当日暂无员工使用登记" />
        <article v-for="usage in board.usageRecords" :key="usage.eventId" class="event">
          <div class="event-heading"><b>{{ usage.itemName }}</b>
            <strong>−{{ usage.quantity }} {{ usage.unit }}</strong></div>
          <p>{{ usage.department }} · {{ usage.person }} · {{ formatTime(usage.occurredAt) }}</p>
          <p>用途：{{ usage.reason }}</p>
        </article>
      </section>
      <section class="records">
        <h2>手工导入的期初与实际使用</h2>
        <p class="muted">截至所选日期有 {{ board.openingCount }} 条有效期初；以下展示所选日期的导入流水，不合并不同单位。</p>
        <el-empty v-if="!board.manualEvents.length" description="当日暂无有效导入记录；管理员可使用上方导入入口补充" />
        <article v-for="item in board.manualEvents" :key="item.eventId" class="event">
          <div class="event-heading"><el-tag :type="item.type === 'OPENING' ? 'info' : 'warning'">{{ item.type === 'OPENING' ? '期初结存' : '实际使用' }}</el-tag>
            <b>{{ item.itemName }}</b><strong>{{ item.type === 'USAGE' ? '−' : '' }}{{ item.quantity }} {{ item.unit }}</strong></div>
          <p>{{ item.department }} · {{ item.actor }} · {{ formatTime(item.occurredAt) }}</p>
          <p>来源 {{ item.sourceNo }} · 第 {{ item.sourceLine }} 行 · {{ item.remark || '无备注' }}</p>
          <small>批次 {{ item.batchId }} · 导入人 {{ item.importedBy }} · {{ formatTime(item.importedAt) }}</small>
        </article>
      </section>
    </template>
  </section>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { fetchPreciousTrace, type PreciousTraceBoard } from '@/api/purchase'
import { formatTime } from '@/utils/format'
import TraceImportPanel from './TraceImportPanel.vue'

const props = defineProps<{ date: string; revision?: string }>()
const board = ref<PreciousTraceBoard | null>(null)
const loading = ref(false)
const failed = ref(false)
let sequence = 0
let timer: number | undefined
let disposed = false
async function refresh() {
  const ticket = ++sequence
  loading.value = true
  try {
    const next = await fetchPreciousTrace(props.date)
    if (disposed || ticket !== sequence) return
    board.value = { ...next, usageRecords: next.usageRecords ?? [], manualEvents: next.manualEvents ?? [], openingCount: next.openingCount ?? 0 }
    failed.value = false
  } catch {
    if (!disposed && ticket === sequence) failed.value = true
  } finally {
    if (!disposed && ticket === sequence) loading.value = false
  }
}
watch(() => props.date, () => { board.value = null; void refresh() })
watch(() => props.revision, () => { void refresh() })
onMounted(() => {
  void refresh()
  timer = window.setInterval(() => { if (!loading.value) void refresh() }, 60000)
})
onBeforeUnmount(() => { disposed = true; sequence++; if (timer) window.clearInterval(timer) })
</script>

<style scoped>
.trace-board { color: #203449; min-height: 220px; }
.trace-heading, .event-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; }
.trace-actions { display: flex; flex-wrap: wrap; gap: 10px; }
.eyebrow, .updated, .muted, small { color: #61768a; font-size: 13px; }
h1 { font-size: 28px; margin: 10px 0; }
h2 { font-size: 18px; }
p { line-height: 1.65; }
.source-cards { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px; }
.source-cards article, .records { padding: 20px; background: white; border: 1px solid #dce4ec; border-radius: 12px; min-width: 0; overflow-wrap: anywhere; }
.source-cards small { line-height: 1.6; }
.records { margin-top: 18px; }
.missing { padding: 16px; margin-top: 18px; background: #fcf7eb; border: 1px solid #eedfb7; border-radius: 12px; color: #806632; }
.missing p { margin: 8px 0 0; }
.event { padding: 18px 0; border-top: 1px solid #e4eaf0; overflow-wrap: anywhere; }
.event p { margin: 6px 0; font-size: 14px; }
.event-heading strong { margin-left: auto; }
.warning { color: #99691d; }
a { display: inline-block; margin-top: 8px; color: #285b85; }
summary { cursor: pointer; color: #61768a; font-size: 13px; }
@media (max-width: 980px) { .source-cards { grid-template-columns: 1fr; } }
@media (max-width: 760px) { h1 { font-size: 23px; } .records, .source-cards article { padding: 14px; } }
</style>
