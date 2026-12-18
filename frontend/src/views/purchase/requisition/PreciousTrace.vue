<template>
  <section v-loading="loading" class="trace-board">
    <div class="trace-heading">
      <div>
        <p class="eyebrow">{{ date }} · 按送货日期查看到货，按登记日期查看报损</p>
        <h1>贵重食材追溯</h1>
        <p>查看已确认的贵重食材到货，以及员工登记、管理员导入的正常使用和报损流水；保留原单和原单位。</p>
      </div>
      <div class="trace-actions">
        <DataSourceHint label="数据来源" :items="sourceItems" :note="sourceNote" />
        <TraceImportPanel v-if="board?.lossDetailsVisible" title="贵重食材追溯数据导入" :types="['期初结存', '实际使用']" @changed="refresh" />
        <el-button :loading="loading" @click="refresh">刷新流水</el-button>
      </div>
    </div>
    <el-alert v-if="failed" :title="failureMessage" type="error" :closable="false" show-icon />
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
      <section v-if="board.lossDetailsVisible" class="records">
        <div class="event-heading">
          <h2>贵重食材总量与消耗（全店）</h2>
          <DataSourceHint label="计算说明" title="总量与剩余如何计算" :items="balanceFormula" note="按最近一次全店期初累计至所选日期；未登记的使用和报损无法自动计入。账面剩余不是实盘库存。" />
        </div>
        <p class="muted">截至 {{ date }} · 重量统一为公斤，其他单位分别统计；缺少全店期初时显示所选日流水，剩余留空。</p>
        <ExportTable :data="board.balances ?? []" stripe :export-name="`贵重食材总量与消耗-${date}`" empty-text="暂无贵重食材流水；请登记使用、确认到货或导入全店期初">
          <el-table-column type="expand"><template #default="{ row }">
            <div class="balance-detail">
              <b>{{ row.itemName }} · {{ row.startDate }} 至 {{ date }} · 同期计入汇总的明细</b>
              <PreciousBalanceDetails :rows="row.details" :export-name="`${row.itemName}-同期明细-${date}`" />
            </div>
          </template></el-table-column>
          <el-table-column prop="itemName" label="食材" min-width="120" />
          <el-table-column prop="unit" label="单位" width="75" />
          <el-table-column prop="startDate" label="统计起点" width="115" />
          <el-table-column label="期初数量" min-width="100"><template #default="{ row }"><el-button v-if="row.opening != null" link type="primary" @click="openBalanceDetails(row, 'OPENING')" :data-export-value="row.opening">{{ row.opening }}</el-button><span v-else>—</span></template></el-table-column>
          <el-table-column label="累计到货" min-width="100"><template #default="{ row }"><el-button link type="primary" @click="openBalanceDetails(row, 'RECEIPT')" :data-export-value="row.receipts">{{ row.receipts }}</el-button></template></el-table-column>
          <el-table-column label="可用总量" min-width="100"><template #default="{ row }">{{ row.total ?? '—' }}</template></el-table-column>
          <el-table-column label="正常使用" min-width="100"><template #default="{ row }"><el-button link type="primary" @click="openBalanceDetails(row, 'USAGE')" :data-export-value="row.usage">{{ row.usage }}</el-button></template></el-table-column>
          <el-table-column label="报损" min-width="100"><template #default="{ row }"><el-button link type="primary" @click="openBalanceDetails(row, 'LOSS')" :data-export-value="row.losses">{{ row.losses }}</el-button></template></el-table-column>
          <el-table-column label="账面剩余" min-width="110"><template #default="{ row }"><strong :class="{ warning: row.remaining != null && row.remaining < 0 }">{{ row.remaining ?? '—' }}</strong></template></el-table-column>
          <el-table-column prop="note" label="数据说明" min-width="200" show-overflow-tooltip />
        </ExportTable>
      </section>
      <details v-if="board.missingReasons.length || board.draftCount" class="missing">
        <summary>数据完整性提示</summary>
        <p v-for="reason in board.missingReasons" :key="reason">{{ reason }}</p>
      </details>
      <template v-if="!board.lossDetailsVisible">
      <section class="records">
        <h2>已确认的贵重食材到货</h2>
        <p class="muted">同一送货行匹配多个岗位申报，也只展示一次；不重复累加申报表的实收回填值。</p>
        <el-empty v-if="!board.receipts.length" description="当日暂无已确认且能关联贵重食材的送货明细" />
        <ExportTable :data="board.receipts" stripe>
          <el-table-column type="expand"><template #default="{ row: item }">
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
        </template></el-table-column>
          <el-table-column prop="itemName" label="食材" min-width="100" />
          <el-table-column prop="supplier" label="供应商" min-width="100" />
          <el-table-column prop="deliveryNo" label="送货单号" min-width="100" />
          <el-table-column prop="quantity" label="数量" min-width="100" />
          <el-table-column prop="unit" label="单位" min-width="100" />
          <el-table-column prop="amount" label="金额" min-width="100" />
          <el-table-column prop="mappingNote" label="匹配说明" min-width="100" />
        </ExportTable>
        <router-link v-if="board.draftCount || board.unclassifiedLineCount" to="/purchase/delivery">前往送货单核对草稿及未关联品名</router-link>
      </section>
      <section v-if="board.lossDetailsVisible" class="records">
        <h2>员工报损流水</h2>
        <div class="record-filters">
          <el-select v-model="lossDepartment" clearable placeholder="全部部门">
            <el-option v-for="department in lossDepartments" :key="department" :label="department" :value="department" />
          </el-select>
          <el-select v-model="lossSource" clearable placeholder="全部来源">
            <el-option label="员工登记" value="staff" />
            <el-option label="演示登记" value="demo" />
          </el-select>
          <el-input v-model="lossSearch" clearable placeholder="搜索食材、经办人或原因" />
          <el-button link @click="resetLossFilters">清空筛选</el-button>
          <span class="muted">筛选出 {{ filteredLosses.length }} / {{ board.losses.length }} 条</span>
        </div>
        <ExportTable :data="filteredLosses" stripe :export-name="`员工报损流水-${date}`" empty-text="当前筛选下暂无报损记录"><el-table-column prop="itemName" label="食材" min-width="105" />
<el-table-column prop="department" label="部门" min-width="105" />
<el-table-column prop="quantity" label="数量" min-width="105" />
<el-table-column prop="unit" label="单位" min-width="105" />
<el-table-column prop="person" label="经办人" min-width="105" />
<el-table-column prop="reason" label="用途或原因" min-width="105" /><el-table-column label="登记时间" min-width="115"><template #default="{ row }">{{ formatTime(row.occurredAt) }}</template></el-table-column><el-table-column label="来源" min-width="115"><template #default="{ row }">{{ row.demo ? '演示登记' : '员工登记' }}</template></el-table-column></ExportTable>
      </section>
      <section class="records">
        <h2>员工正常使用流水</h2>
        <div class="record-filters">
          <el-select v-model="usageDepartment" clearable placeholder="全部部门">
            <el-option v-for="department in usageDepartments" :key="department" :label="department" :value="department" />
          </el-select>
          <el-select v-model="usageSource" clearable placeholder="全部来源">
            <el-option label="员工登记" value="staff" />
            <el-option label="演示登记" value="demo" />
          </el-select>
          <el-input v-model="usageSearch" clearable placeholder="搜索食材、经办人或原因" />
          <el-button link @click="resetUsageFilters">清空筛选</el-button>
          <span class="muted">筛选出 {{ filteredUsageRecords.length }} / {{ board.usageRecords.length }} 条</span>
        </div>
        <ExportTable :data="filteredUsageRecords" stripe :export-name="`员工正常使用流水-${date}`" empty-text="当前筛选下暂无使用记录"><el-table-column prop="itemName" label="食材" min-width="105" />
<el-table-column prop="department" label="部门" min-width="105" />
<el-table-column prop="quantity" label="数量" min-width="105" />
<el-table-column prop="unit" label="单位" min-width="105" />
<el-table-column prop="person" label="经办人" min-width="105" />
<el-table-column prop="reason" label="用途或原因" min-width="105" /><el-table-column label="登记时间" min-width="115"><template #default="{ row }">{{ formatTime(row.occurredAt) }}</template></el-table-column><el-table-column label="来源" min-width="115"><template #default="{ row }">{{ row.demo ? '演示登记' : '员工登记' }}</template></el-table-column></ExportTable>
      </section>
      <section class="records">
        <h2>手工导入的期初与实际使用</h2>
        <p class="muted">截至所选日期有 {{ board.openingCount }} 条有效期初；以下展示所选日期的导入流水，不合并不同单位。</p>
        <div class="record-filters">
          <el-select v-model="manualType" clearable placeholder="全部类型">
            <el-option label="期初结存" value="OPENING" />
            <el-option label="实际使用" value="USAGE" />
          </el-select>
          <el-input v-model="manualSearch" clearable placeholder="搜索食材、部门、经办人、来源单号或批次" />
          <el-button link @click="resetManualFilters">清空筛选</el-button>
          <span class="muted">筛选出 {{ filteredManualEvents.length }} / {{ board.manualEvents.length }} 条</span>
        </div>
        <el-empty v-if="!board.manualEvents.length" description="当日暂无有效导入记录；管理员可使用上方导入入口补充" />
        <ExportTable :data="filteredManualEvents" stripe :export-name="`期初与实际使用导入流水-${date}`" empty-text="当前筛选下暂无导入流水">
          <el-table-column type="expand"><template #default="{ row: item }">
          <div class="event-heading"><el-tag :type="item.type === 'OPENING' ? 'info' : 'warning'">{{ item.type === 'OPENING' ? '期初结存' : '实际使用' }}</el-tag>
            <b>{{ item.itemName }}</b><strong>{{ item.type === 'USAGE' ? '−' : '' }}{{ item.quantity }} {{ item.unit }}</strong></div>
          <p>{{ item.department }} · {{ item.actor }} · {{ formatTime(item.occurredAt) }}</p>
          <p>来源 {{ item.sourceNo }} · 第 {{ item.sourceLine }} 行 · {{ item.remark || '无备注' }}</p>
          <small>批次 {{ item.batchId }} · 导入人 {{ item.importedBy }} · {{ formatTime(item.importedAt) }}</small>
        </template></el-table-column>
          <el-table-column prop="itemName" label="食材" min-width="100" />
          <el-table-column prop="department" label="部门" min-width="100" />
          <el-table-column prop="quantity" label="数量" min-width="100" />
          <el-table-column prop="unit" label="单位" min-width="100" />
          <el-table-column prop="actor" label="经办人" min-width="100" />
          <el-table-column prop="sourceNo" label="来源单号" min-width="100" />
          <el-table-column prop="remark" label="备注" min-width="100" />
        </ExportTable>
      </section>
      </template>
      <el-dialog v-model="detailOpen" :title="detailTitle" width="90%" destroy-on-close>
        <p class="muted">{{ detailPeriod }} · 本明细与汇总使用相同统计期间、原始记录和单位换算，演示登记不计入。</p>
        <PreciousBalanceDetails :rows="detailRows" :export-name="`${detailTitle}-${date}`" />
      </el-dialog>
    </template>
  </section>
</template>

<script setup lang="ts">
import ExportTable from '@/components/ExportTable.vue'
import PreciousBalanceDetails from './PreciousBalanceDetails.vue'
import DataSourceHint from '@/components/DataSourceHint.vue'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { fetchPreciousTrace, type PreciousRegistrationEvent, type PreciousTraceBoard, type PreciousBalanceRow, type PreciousBalanceDetail } from '@/api/purchase'
import { formatTime } from '@/utils/format'
import TraceImportPanel from './TraceImportPanel.vue'

const detailOpen = ref(false)
const detailTitle = ref('')
const detailPeriod = ref('')
const detailRows = ref<PreciousBalanceDetail[]>([])
const typeLabels = { OPENING: '期初', RECEIPT: '到货', USAGE: '正常使用', LOSS: '报损' }
function openBalanceDetails(row: PreciousBalanceRow, type: PreciousBalanceDetail['type']) {
  detailTitle.value = `${row.itemName} · ${typeLabels[type]}`
  detailPeriod.value = `${row.startDate} 至 ${props.date}`
  detailRows.value = row.details.filter(item => item.type === type)
  detailOpen.value = true
}
const failureMessage = ref('本次读取失败，请重试；下方若有记录，为上次读取结果')
const lossSearch = ref('')
const usageSearch = ref('')
const lossDepartment = ref('')
const usageDepartment = ref('')
const lossSource = ref('')
const usageSource = ref('')
const manualSearch = ref('')
const manualType = ref('')
const balanceFormula = [
  { label: '可用总量', text: '最近全店期初数量 ＋ 从期初当天到所选日期（含）的已确认到货数量。' },
  { label: '账面剩余', text: '可用总量 − 同期正常使用 − 同期报损。正常使用合并员工登记与有效手工导入，演示登记不计入；同一笔使用不能重复登记或导入。' },
  { label: '单位换算', text: '1 公斤 = 2 斤 = 1000 克，kg/千克视为公斤；个、只、包等分别统计，不跨单位相减。' },
  { label: '缺口处理', text: '缺少对应食材及单位的全店期初时不推算总量或剩余；目录内已明确的普通食材不阻断贵重食材计算；关联或计量疑义只阻断相关食材。真正未知品名仍需核对，数据说明会列出来源单号。负数保留并提示核查。草稿不计入。' },
]
const sourceItems = [
  { label: '采购到货', text: '「送货单」中已确认实收、且匹配到贵重食材的送货原行；草稿和未确认单据不计入。' },
  { label: '部门正常使用', text: '厨房员工在「贵重食材登记」提交的正常使用，以及管理员通过上方入口导入的实际使用；申购、分给厨房和用品申领不算实际使用。' },
  { label: '员工报损', text: '厨房员工在「贵重食材登记」提交的报损；采购账号看不到报损明细。' },
  { label: '期初结存与补录', text: '管理员导入的期初和实际使用，保留来源单号、批次和导入人；导入按来源行去重。' },
]
const sourceNote = '到货按送货日期查询；使用、报损和导入流水按登记或业务时间显示。本页只汇总已接入记录，数据不完整时不推算余额。'
function filterEvents(rows: PreciousRegistrationEvent[], search: string, department: string, source: string) {
  const keyword = search.trim().toLowerCase()
  return rows.filter(row =>
    (!department || row.department === department) &&
    (!source || (source === 'demo' ? row.demo : !row.demo)) &&
    (!keyword || [row.itemName, row.department, row.person, row.reason]
      .join(' ').toLowerCase().includes(keyword)))
}
const props = defineProps<{ date: string; revision?: string }>()
const board = ref<PreciousTraceBoard | null>(null)
const lossDepartments = computed(() => [...new Set((board.value?.losses ?? [])
  .map(row => row.department).filter(Boolean))].sort((a, b) => a.localeCompare(b, 'zh-CN')))
const usageDepartments = computed(() => [...new Set((board.value?.usageRecords ?? [])
  .map(row => row.department).filter(Boolean))].sort((a, b) => a.localeCompare(b, 'zh-CN')))
const filteredLosses = computed(() => filterEvents(board.value?.losses ?? [], lossSearch.value,
  lossDepartment.value, lossSource.value))
const filteredUsageRecords = computed(() => filterEvents(board.value?.usageRecords ?? [], usageSearch.value,
  usageDepartment.value, usageSource.value))
const filteredManualEvents = computed(() => {
  const keyword = manualSearch.value.trim().toLowerCase()
  return (board.value?.manualEvents ?? []).filter(row =>
    (!manualType.value || row.type === manualType.value) &&
    (!keyword || [row.itemName, row.department, row.actor, row.sourceNo, row.sourceLine,
      row.remark, row.batchId, row.importedBy].join(' ').toLowerCase().includes(keyword)))
})
function resetLossFilters() {
  lossSearch.value = ''
  lossDepartment.value = ''
  lossSource.value = ''
}
function resetUsageFilters() {
  usageSearch.value = ''
  usageDepartment.value = ''
  usageSource.value = ''
}
function resetManualFilters() {
  manualSearch.value = ''
  manualType.value = ''
}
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
    if (next.lossDetailsVisible && (!Array.isArray(next.balances) || next.balances.some(row => !Array.isArray(row.details)))) {
      failureMessage.value = '当前后端尚未提供完整的汇总及明细，请更新并重启后端；不能将接口缺失当作没有流水。'
      failed.value = true
      return
    }
    board.value = { ...next, usageRecords: next.usageRecords ?? [], manualEvents: next.manualEvents ?? [], openingCount: next.openingCount ?? 0 }
    failed.value = false
  } catch {
    if (!disposed && ticket === sequence) {
      failureMessage.value = '本次读取失败，请重试；下方若有记录，为上次读取结果'
      failed.value = true
    }
  } finally {
    if (!disposed && ticket === sequence) loading.value = false
  }
}
watch(() => props.date, () => { detailOpen.value = false; board.value = null; void refresh() })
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
.record-filters { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; margin: 8px 0 12px; }
.record-filters .el-select { width: 170px; }
.record-filters .el-input { width: 310px; max-width: 100%; }
.record-filters .muted { margin-left: auto; white-space: nowrap; }
.source-cards { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px; }
.source-cards article, .records { padding: 20px; background: white; border: 1px solid #dce4ec; border-radius: 12px; min-width: 0; overflow-wrap: anywhere; }
.source-cards small { line-height: 1.6; }
.records { margin-top: 18px; }
.balance-detail { padding: 12px 20px; background: #f7f9fc; }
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
