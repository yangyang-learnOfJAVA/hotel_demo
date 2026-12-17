<template>
  <section class="cost" v-loading="loading">
    <header class="toolbar">
      <div><h1>日成本</h1><p>按送货日期核对全店采购金额和各厨房分配成本。</p></div>
      <div class="actions">
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD" :clearable="false" aria-label="送货日期" />
        <el-button @click="load">刷新</el-button>
        <el-button type="primary" :disabled="!report || loading" :loading="exporting" @click="download">导出全日成本 Excel</el-button>
        <router-link :to="{ path: '/purchase/allocation', query: { date } }">分给厨房</router-link>
      </div>
    </header>
    <el-alert v-if="failed" title="读取日成本失败，请刷新重试" type="error" :closable="false" />
    <template v-if="report">
      <div class="totals">
        <article><span>{{ report.missingAmounts ? '全店已知采购金额' : '全店采购金额' }}</span><strong>{{ money(report.storeTotal) }} 元</strong></article>
        <article><span>已分配厨房成本</span><strong>{{ money(report.assignedTotal) }} 元</strong></article>
        <article><span>送货金额与分配成本差额</span><strong>{{ money(report.difference) }} 元</strong></article>
      </div>
      <p>差额可能来自未分配余量、原单调价或金额舍入。到货和分配数量按原单位逐行核对。</p>
      <p v-if="report.draftCount || report.missingAmounts" class="hint">
        {{ report.draftCount ? report.draftCount + ' 张送货草稿未计入。' : '' }}
        {{ report.missingAmounts ? report.missingAmounts + ' 条已确认明细缺少金额，差额暂不可用。' : '' }}
      </p>

      <section class="panel">
        <h2>厨房成本汇总</h2>
        <el-empty v-if="!report.kitchens.length" description="当日暂无已登记的厨房分配" />
        <ExportTable :data="report.kitchens" :export-name="`厨房成本汇总-${date}`"><el-table-column prop="kitchen" label="厨房" min-width="105" /><el-table-column label="成本（元）" min-width="115"><template #default="{ row }">{{ money(row.amount) }}</template></el-table-column></ExportTable>
      </section>
      <section class="panel">
        <div class="toolbar">
          <h2>送货与分配对账</h2>
          <el-select v-model="kitchenFilter" placeholder="全部厨房" clearable class="filter" aria-label="筛选厨房">
            <el-option v-for="kitchen in report.kitchens" :key="kitchen.stationId" :label="kitchen.kitchen" :value="kitchen.stationId" />
          </el-select>
        </div>
        <p v-if="kitchenFilter">
          厨房筛选用于核对明细（筛选出 {{ lines.length }} / {{ report.lines.length }} 条）；
          「导出当前筛选」仅导出筛选后的送货行，上方汇总和「导出全日成本 Excel」仍保留当日全部数据。
        </p>
        <el-empty v-if="!lines.length" description="没有符合条件的已确认送货明细" />
        <ExportTable :data="lines" stripe :export-name="`日成本对账-${date}${kitchenFilter ? '-已筛选' : ''}`"><el-table-column type="expand"><template #default="{ row: line }">
          <p>
            <router-link :to="{ path: '/purchase/delivery', query: { deliveryId: line.deliveryId } }">
              {{ line.supplier || '供应商未填' }} · {{ line.deliveryNo || '#' + line.deliveryId }} · 第 {{ line.lineNo ?? '—' }} 行
            </router-link>
          </p>
          <p>单价 {{ money(line.unitPrice) }} 元/{{ line.unit }} · 已分 {{ formatQty(allocated(line)) }} {{ line.unit }} · 剩余 {{ formatQty(remaining(line)) }} {{ line.unit }}</p>
          <p v-if="!line.splits.length">尚未分配</p>
          <ul v-else>
            <li v-for="split in visibleSplits(line)" :key="split.id">
              {{ split.station || '岗位 #' + split.stationId }} · {{ formatQty(split.quantity) }} {{ line.unit }} · {{ money(split.amount) }} 元
              <small v-if="split.remark">{{ split.remark }}</small>
            </li>
          </ul>
        </template></el-table-column><el-table-column prop="itemName" label="食材" min-width="105" />
<el-table-column prop="supplier" label="供应商" min-width="105" />
<el-table-column prop="deliveryNo" label="送货单号" min-width="105" />
<el-table-column prop="quantity" label="实收数量" min-width="105" />
<el-table-column prop="unit" label="单位" min-width="105" /><el-table-column label="单价" min-width="115"><template #default="{ row }">{{ money(row.unitPrice) }}</template></el-table-column><el-table-column label="金额" min-width="115"><template #default="{ row }">{{ money(row.amount) }}</template></el-table-column></ExportTable>
      </section>
    </template>
  </section>
</template>

<script setup lang="ts">
import ExportTable from '@/components/ExportTable.vue'
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { exportDailyCost, fetchDailyCost, type DailyCost } from '@/api/purchase'
import { formatQty } from '@/utils/format'
import { allocated, money, purchaseDate, remaining } from '../dailyDisplay'

const route = useRoute()
const date = ref(purchaseDate(route.query.date))
const report = ref<DailyCost | null>(null)
const kitchenFilter = ref<number | ''>('')
const loading = ref(false), failed = ref(false), exporting = ref(false)
let requestId = 0
const lines = computed(() => (report.value?.lines ?? []).filter(line =>
  !kitchenFilter.value || line.splits.some(split => split.stationId === kitchenFilter.value)))

function visibleSplits(line: DailyCost['lines'][number]) {
  return line.splits.filter(row => !kitchenFilter.value || row.stationId === kitchenFilter.value)
}

async function load() {
  const id = ++requestId
  loading.value = true
  failed.value = false
  try {
    const next = await fetchDailyCost(date.value)
    if (id === requestId) report.value = next
  } catch {
    if (id === requestId) failed.value = true
  } finally {
    if (id === requestId) loading.value = false
  }
}
async function download() {
  exporting.value = true
  const day = date.value
  try {
    const blob = await exportDailyCost(day)
    if (!blob.type.includes('spreadsheetml')) return ElMessage.error('日成本导出失败，请重试')
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `日成本-${day}.xlsx`
    link.click()
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch {
    // The request interceptor reports the failure.
  } finally {
    exporting.value = false
  }
}
watch(date, () => { kitchenFilter.value = ''; report.value = null; void load() }, { immediate: true })
</script>

<style scoped>
.cost { color: #203449; min-height: 240px; }
h1, h2 { margin: 0; }
h2 { font-size: 18px; }
p, small { color: #586e83; }
.toolbar, .actions { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; }
.toolbar, .kitchen { justify-content: space-between; }
a { color: #285b85; }
.totals { display: grid; grid-template-columns: repeat(auto-fit, minmax(205px, 1fr)); gap: 12px; }
.totals article, .panel { padding: 16px; background: white; border: 1px solid #dce4ec; border-radius: 12px; min-width: 0; }
.totals strong { display: block; margin-top: 8px; font-size: 23px; }
.panel { margin-top: 14px; overflow-wrap: anywhere; }
.kitchen { display: flex; gap: 12px; padding: 12px 0; border-bottom: 1px solid #e8edf2; }
.detail { border-top: 1px solid #e8edf2; margin-top: 10px; padding-top: 12px; }
summary { cursor: pointer; }
small { display: block; }
.filter { width: 180px; max-width: 100%; }
.hint { color: #806632; }
</style>
