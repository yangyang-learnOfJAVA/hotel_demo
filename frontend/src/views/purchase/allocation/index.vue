<template>
  <section class="allocation" v-loading="loading">
    <header class="toolbar">
      <div><h1>分给厨房</h1><p>按送货日期登记各厨房实际分到的数量，沿用送货单的计量单位。</p></div>
      <div class="actions">
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD" :clearable="false" aria-label="送货日期" />
        <el-button @click="load">刷新</el-button>
        <router-link :to="{ path: '/purchase/cost', query: { date } }">查看日成本</router-link>
      </div>
    </header>
    <el-alert v-if="failed" title="读取送货明细失败，请刷新重试" type="error" :closable="false" />
    <template v-if="board">
      <el-alert v-if="board.draftCount" type="warning" :closable="false" show-icon class="hint">
        当天有 {{ board.draftCount }} 张送货单尚未确认实收。<router-link to="/purchase/delivery">前往送货单</router-link>，打开“待确认”草稿，核对明细后点击“确认实收”；确认后本页刷新即可分配。
      </el-alert>

      <div class="summary">
        <div class="summary-card">
          <span>当前筛选送货行</span>
          <strong>{{ board.total }}<small>条</small></strong>
        </div>
        <div class="summary-card">
          <span>送货金额</span>
          <strong>{{ money(board.receiptAmount) }}<small>元</small></strong>
        </div>
        <div class="summary-card">
          <span>已分配厨房成本</span>
          <strong>{{ money(board.allocatedAmount) }}<small>元</small></strong>
        </div>
        <div class="summary-card">
          <span>未分配金额</span>
          <strong>{{ money(unallocatedAmount) }}<small>元</small></strong>
        </div>
      </div>
      <p v-if="board.missingAmounts" class="hint">有 {{ board.missingAmounts }} 行缺少送货金额，未分配金额无法计算。</p>

      <div class="filter-panel">
        <el-input v-model="query.keyword" clearable placeholder="搜索食材、供应商或单号" @keyup.enter="search" />
        <el-select v-model="query.stationId" clearable placeholder="已分配给厨房" @change="search">
          <el-option v-for="station in board.stations" :key="station.id" :label="station.name" :value="station.id" />
        </el-select>
        <el-select v-model="query.supplier" clearable filterable placeholder="供应商" @change="search">
          <el-option v-for="supplier in board.suppliers" :key="supplier" :label="supplier" :value="supplier" />
        </el-select>
        <el-select v-model="query.allocationStatus" @change="search">
          <el-option label="全部状态" value="ALL" />
          <el-option label="未分配" value="UNASSIGNED" />
          <el-option label="部分分配" value="PARTIAL" />
          <el-option label="已分完" value="FULL" />
        </el-select>
        <el-checkbox v-model="query.remainingOnly" @change="search">只看还有余量</el-checkbox>
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
      </div>
      <p class="hint">表格列较多时可左右滑动查看；点「查看 / 分配」可下钻查看各厨房明细并编辑，点「送货单」可跳转来源送货单。</p>

      <el-empty v-if="!board.total" :description="hasFilters ? '没有符合筛选条件的已确认送货明细' : '当日暂无已确认送货明细'" />
      <template v-else>
        <ExportTable :data="board.lines" stripe :export-name="`分给厨房-${date}`">
          <el-table-column prop="itemName" label="食材" min-width="120" fixed="left" />
          <el-table-column prop="supplier" label="供应商" min-width="180" show-overflow-tooltip>
            <template #default="{ row }">{{ row.supplier || '—' }}</template>
          </el-table-column>
          <el-table-column label="送货单号" min-width="185" show-overflow-tooltip>
            <template #default="{ row }">{{ row.deliveryNo || '#' + row.deliveryId }}</template>
          </el-table-column>
          <el-table-column label="行号" width="70" align="right">
            <template #default="{ row }">{{ row.lineNo ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="实收数量" width="100" align="right">
            <template #default="{ row }">{{ formatQty(row.quantity) }}</template>
          </el-table-column>
          <el-table-column prop="unit" label="单位" width="70" />
          <el-table-column label="已分配" width="100" align="right">
            <template #default="{ row }">{{ formatQty(allocated(row)) }}</template>
          </el-table-column>
          <el-table-column label="剩余" width="100" align="right">
            <template #default="{ row }">{{ formatQty(remaining(row)) }}</template>
          </el-table-column>
          <el-table-column label="单价（元）" width="105" align="right">
            <template #default="{ row }">{{ money(row.unitPrice) }}</template>
          </el-table-column>
          <el-table-column label="送货金额" width="115" align="right">
            <template #default="{ row }">{{ yuan(row.amount) }}</template>
          </el-table-column>
          <el-table-column label="已分配成本" width="120" align="right">
            <template #default="{ row }">{{ yuan(splitTotal(row)) }}</template>
          </el-table-column>
          <el-table-column label="未分金额" width="115" align="right">
            <template #default="{ row }">{{ yuan(unallocatedFor(row)) }}</template>
          </el-table-column>
          <el-table-column label="分配状态" width="105">
            <template #default="{ row }">{{ allocationStatusText(row) }}</template>
          </el-table-column>
          <el-table-column label="分配厨房" min-width="210" show-overflow-tooltip>
            <template #default="{ row }">{{ splitSummary(row) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="190" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="edit(row)">查看 / 分配</el-button>
              <router-link :to="{ path: '/purchase/delivery', query: { deliveryId: row.deliveryId } }">送货单</router-link>
            </template>
          </el-table-column>
        </ExportTable>

        <div class="pager">
          <el-pagination
            background
            layout="total, sizes, prev, pager, next, jumper"
            :total="board.total"
            :current-page="board.pageNum"
            :page-size="board.pageSize"
            :page-sizes="[10, 20, 50]"
            @current-change="onPage"
            @size-change="onSize"
          />
        </div>
      </template>
    </template>

    <el-dialog v-model="open" title="登记厨房分配" width="min(640px, 94vw)" :show-close="!saving"
      :close-on-click-modal="false" :close-on-press-escape="!saving">
      <template v-if="selected">
        <p><strong>{{ selected.itemName }}</strong> · 实收 {{ formatQty(selected.quantity) }} {{ selected.unit }}</p>
        <p>本次保存整条送货明细的分配。合计 {{ formatQty(editTotal) }} {{ selected.unit }}，剩余 {{ formatQty(editRemaining) }} {{ selected.unit }}。</p>
        <el-alert v-if="editRemaining < 0" title="分配合计超过实收数量" type="warning" :closable="false" />
        <fieldset v-for="(row, index) in rows" :key="row.key" :disabled="saving" class="editor">
          <legend>分配 {{ index + 1 }}</legend>
          <label>厨房
            <el-select v-model="row.stationId" placeholder="请选择厨房" :disabled="saving">
              <el-option v-for="station in stations" :key="station.id" :label="station.name" :value="station.id"
                :disabled="rows.some(other => other !== row && other.stationId === station.id)" />
            </el-select>
          </label>
          <label>数量（{{ selected.unit }}）
            <el-input-number v-model="row.quantity" :min="0.001" :precision="3" :controls="false" :disabled="saving" />
          </label>
          <label>备注 <el-input v-model="row.remark" maxlength="255" :disabled="saving" /></label>
          <el-button link type="danger" :disabled="saving" @click="rows.splice(index, 1)">移除</el-button>
        </fieldset>
        <el-button :disabled="saving || rows.length >= stations.length" @click="addRow">添加厨房</el-button>
        <p v-if="!rows.length && selected.splits.length" class="hint">保存后将清除该送货行的全部分配。</p>
      </template>
      <template #footer>
        <el-button :disabled="saving" @click="open = false">取消</el-button>
        <el-button type="primary" :loading="saving" :disabled="!canSave" @click="save">保存分配</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import ExportTable from '@/components/ExportTable.vue'
import { computed, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { fetchKitchenAllocations, saveKitchenAllocation, type KitchenAllocationBoard, type KitchenAllocationLine } from '@/api/purchase'
import { formatQty } from '@/utils/format'
import { bindExportPages } from '@/utils/listExport'
import { money, purchaseDate, remaining, allocated } from '../dailyDisplay'

const route = useRoute()
const date = ref(purchaseDate(route.query.date))
const board = ref<KitchenAllocationBoard | null>(null)
const loading = ref(false), failed = ref(false), open = ref(false), saving = ref(false)
const query = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  remainingOnly: false,
  stationId: undefined as number | undefined,
  supplier: '',
  allocationStatus: 'ALL',
})
const selected = ref<KitchenAllocationLine | null>(null)
const selectedDate = ref('')
const rows = ref<{ key: number; stationId: number | null; quantity: number | undefined; remark: string }[]>([])
let key = 0, requestId = 0
const stations = computed(() => {
  const options = new Map((board.value?.stations ?? []).map(station => [station.id, station]))
  for (const split of selected.value?.splits ?? []) {
    if (!options.has(split.stationId)) options.set(split.stationId, { id: split.stationId, name: split.station || '岗位 #' + split.stationId })
  }
  return [...options.values()]
})
const hasFilters = computed(() => !!query.keyword.trim() || query.remainingOnly || query.stationId != null ||
  !!query.supplier || query.allocationStatus !== 'ALL')
const unallocatedAmount = computed(() => {
  if (!board.value || board.value.missingAmounts) return null
  return board.value.receiptAmount - board.value.allocatedAmount
})
const editTotal = computed(() => rows.value.reduce((sum, row) => sum + Math.round((row.quantity ?? 0) * 1000), 0) / 1000)
const editRemaining = computed(() => (Math.round((selected.value?.quantity ?? 0) * 1000) - Math.round(editTotal.value * 1000)) / 1000)
const canSave = computed(() => selected.value && !saving.value && editRemaining.value >= 0 &&
  (rows.value.length > 0 || selected.value.splits.length > 0) &&
  rows.value.every(row => row.stationId && (row.quantity ?? 0) > 0))

function yuan(value: number | null | undefined) {
  return value == null ? '—' : `${money(value)} 元`
}

function splitTotal(line: KitchenAllocationLine) {
  return line.splits.reduce((sum, split) => sum + Number(split.amount || 0), 0)
}

function unallocatedFor(line: KitchenAllocationLine) {
  return line.amount == null ? null : Math.round((line.amount - splitTotal(line)) * 100) / 100
}

function allocationStatusText(line: KitchenAllocationLine) {
  if (!line.splits.length) return '未分配'
  const rest = remaining(line)
  if (rest == null) return '—'
  return rest <= 0 ? '已分完' : '部分分配'
}

function splitSummary(line: KitchenAllocationLine) {
  if (!line.splits.length) return '—'
  return line.splits.map(split => {
    const station = split.station || `岗位 #${split.stationId}`
    const remark = split.remark ? `（${split.remark}）` : ''
    return `${station} ${formatQty(split.quantity)} ${line.unit}${remark}`
  }).join('；')
}

async function load() {
  const id = ++requestId
  loading.value = true
  failed.value = false
  try {
    const day = date.value
    const filters = {
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword.trim() || undefined,
      remainingOnly: query.remainingOnly || undefined,
      stationId: query.stationId,
      supplier: query.supplier || undefined,
      allocationStatus: query.allocationStatus === 'ALL' ? undefined : query.allocationStatus,
    }
    const next = await fetchKitchenAllocations(day, filters)
    bindExportPages(next.lines, async pageNum => {
      const page = await fetchKitchenAllocations(day, { ...filters, pageNum, pageSize: 100 })
      return { rows: page.lines, total: page.total }
    })
    if (id === requestId) {
      if (!next.total && query.pageNum > 1) {
        query.pageNum = 1
        void load()
        return
      }
      board.value = next
    }
  } catch {
    if (id === requestId) failed.value = true
  } finally {
    if (id === requestId) loading.value = false
  }
}

function search() {
  query.pageNum = 1
  void load()
}

function resetFilters() {
  query.keyword = ''
  query.remainingOnly = false
  query.stationId = undefined
  query.supplier = ''
  query.allocationStatus = 'ALL'
  search()
}

function onPage(page: number) {
  query.pageNum = page
  void load()
}

function onSize(size: number) {
  query.pageSize = size
  query.pageNum = 1
  void load()
}

function addRow() {
  rows.value.push({ key: ++key, stationId: null, quantity: undefined, remark: '' })
}

function edit(line: KitchenAllocationLine) {
  selected.value = line
  selectedDate.value = date.value
  rows.value = line.splits.map(split => ({
    key: ++key, stationId: split.stationId, quantity: split.quantity, remark: split.remark ?? '',
  }))
  if (!rows.value.length && stations.value.length) addRow()
  open.value = true
}

async function save() {
  const line = selected.value
  if (!line || !canSave.value) return
  saving.value = true
  try {
    await saveKitchenAllocation(line.id, selectedDate.value, line.splits.map(split => split.id).join(','),
      rows.value.map(({ stationId, quantity, remark }) => ({ stationId, quantity: quantity ?? null, remark })))
    ElMessage.success('分配已保存')
    open.value = false
    await load()
  } catch {
    // The request interceptor reports the failure. Keep the entered quantities available.
  } finally {
    saving.value = false
  }
}

watch(date, () => {
  board.value = null
  query.pageNum = 1
  void load()
}, { immediate: true })
</script>

<style scoped>
.allocation { color: #203449; min-height: 240px; }
h1, h2 { margin: 0; }
h2 { font-size: 18px; margin-bottom: 6px; }
p, small { color: #586e83; }
.toolbar, .actions { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; }
.toolbar { justify-content: space-between; }
.actions :deep(.el-input) { max-width: 250px; }
.amounts { margin: 14px 0; }
.summary { display: grid; grid-template-columns: repeat(4, minmax(150px, 1fr)); gap: 12px; margin: 14px 0 8px; }
.summary-card { padding: 14px 16px; background: #fff; border: 1px solid #dce4ec; border-radius: 12px; }
.summary-card span { display: block; color: #667b90; font-size: 12px; }
.summary-card strong { display: block; margin-top: 6px; color: #243e58; font-size: 24px; }
.summary-card small { margin-left: 4px; font-size: 12px; font-weight: 400; }
.filter-panel { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; margin: 14px 0; padding: 12px; background: #fff; border: 1px solid #dce4ec; border-radius: 12px; }
.filter-panel :deep(.el-input), .filter-panel :deep(.el-select) { width: 200px; }
.panel { margin-bottom: 12px; padding: 16px; background: white; border: 1px solid #dce4ec; border-radius: 12px; overflow-wrap: anywhere; }
a { color: #285b85; }
.splits { margin-bottom: 0; padding-left: 20px; }
.splits li + li { margin-top: 6px; }
.splits small { display: block; }
.hint { color: #806632; }
.pager { display: flex; justify-content: flex-end; margin-top: 16px; }
.editor { display: grid; grid-template-columns: 1fr 1fr; margin: 12px 0; gap: 10px; border: 1px solid #dce4ec; border-radius: 8px; }
.editor label { display: grid; gap: 5px; }
.editor :deep(.el-input-number) { width: 100%; }
@media (max-width: 900px) { .summary { grid-template-columns: 1fr 1fr; } }
@media (max-width: 550px) { .summary { grid-template-columns: 1fr; } .editor { grid-template-columns: 1fr; } .pager { justify-content: flex-start; overflow-x: auto; } }
</style>
