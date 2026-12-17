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
      <el-empty v-if="!board.lines.length" description="当日暂无已确认送货明细" />
      <template v-else>
        <div class="actions filters">
          <el-input v-model="keyword" clearable placeholder="搜索食材、供应商或单号" />
          <el-checkbox v-model="remainingOnly">只看还有余量</el-checkbox>
        </div>
        <el-empty v-if="!visibleLines.length" description="没有符合筛选条件的明细" />
        <article v-for="line in visibleLines" :key="line.id" class="panel">
          <div class="toolbar">
            <div>
              <h2>{{ line.itemName }}</h2>
              <router-link :to="{ path: '/purchase/delivery', query: { deliveryId: line.deliveryId } }">
                {{ line.supplier || '供应商未填' }} · {{ line.deliveryNo || '#' + line.deliveryId }} · 第 {{ line.lineNo ?? '—' }} 行
              </router-link>
            </div>
            <el-button type="primary" plain @click="edit(line)">{{ line.splits.length ? '修改分配' : '登记分配' }}</el-button>
          </div>
          <div class="actions amounts">
            <span>实收 {{ formatQty(line.quantity) }} {{ line.unit }}</span>
            <span>已分 {{ formatQty(allocated(line)) }} {{ line.unit }}</span>
            <strong>剩余 {{ formatQty(remaining(line)) }} {{ line.unit }}</strong>
            <span>单价 {{ money(line.unitPrice) }} 元/{{ line.unit }}</span>
          </div>
          <ul v-if="line.splits.length" class="splits">
            <li v-for="split in line.splits" :key="split.id">
              {{ split.station || '岗位 #' + split.stationId }} · {{ formatQty(split.quantity) }} {{ line.unit }}
              · {{ money(split.amount) }} 元
              <small>{{ [split.remark, split.operator, formatTime(split.updatedAt)].filter(Boolean).join(' · ') }}</small>
            </li>
          </ul>
        </article>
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
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { fetchKitchenAllocations, saveKitchenAllocation, type KitchenAllocationBoard, type KitchenAllocationLine } from '@/api/purchase'
import { formatQty, formatTime } from '@/utils/format'
import { money, purchaseDate, remaining, allocated } from '../dailyDisplay'

const route = useRoute()
const date = ref(purchaseDate(route.query.date))
const board = ref<KitchenAllocationBoard | null>(null)
const loading = ref(false), failed = ref(false), open = ref(false), saving = ref(false)
const keyword = ref(''), remainingOnly = ref(false)
const selected = ref<KitchenAllocationLine | null>(null)
const selectedDate = ref('')
const rows = ref<{ key: number; stationId: number | null; quantity: number | undefined; remark: string }[]>([])
let key = 0, requestId = 0
const visibleLines = computed(() => {
  const term = keyword.value.trim().toLowerCase()
  return (board.value?.lines ?? []).filter(line =>
    (!remainingOnly.value || (remaining(line) ?? 0) > 0) &&
    [line.itemName, line.supplier, line.deliveryNo || line.deliveryId].some(value => value?.toLowerCase().includes(term)))
})
const stations = computed(() => {
  const options = new Map((board.value?.stations ?? []).map(station => [station.id, station]))
  for (const split of selected.value?.splits ?? []) {
    if (!options.has(split.stationId)) options.set(split.stationId, { id: split.stationId, name: split.station || '岗位 #' + split.stationId })
  }
  return [...options.values()]
})
const editTotal = computed(() => rows.value.reduce((sum, row) => sum + Math.round((row.quantity ?? 0) * 1000), 0) / 1000)
const editRemaining = computed(() => (Math.round((selected.value?.quantity ?? 0) * 1000) - Math.round(editTotal.value * 1000)) / 1000)
const canSave = computed(() => selected.value && !saving.value && editRemaining.value >= 0 &&
  (rows.value.length > 0 || selected.value.splits.length > 0) &&
  rows.value.every(row => row.stationId && (row.quantity ?? 0) > 0))

async function load() {
  const id = ++requestId
  loading.value = true
  failed.value = false
  try {
    const next = await fetchKitchenAllocations(date.value)
    if (id === requestId) board.value = next
  } catch {
    if (id === requestId) failed.value = true
  } finally {
    if (id === requestId) loading.value = false
  }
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
watch(date, () => { board.value = null; void load() }, { immediate: true })
</script>

<style scoped>
.allocation { color: #203449; min-height: 240px; }
h1, h2 { margin: 0; }
h2 { font-size: 18px; margin-bottom: 6px; }
p, small { color: #586e83; }
.toolbar, .actions { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; }
.toolbar { justify-content: space-between; }
.actions :deep(.el-input) { max-width: 250px; }
.filters, .amounts { margin: 14px 0; }
.panel { margin-bottom: 12px; padding: 16px; background: white; border: 1px solid #dce4ec; border-radius: 12px; overflow-wrap: anywhere; }
a { color: #285b85; }
.splits { margin-bottom: 0; padding-left: 20px; }
.splits li + li { margin-top: 6px; }
.splits small { display: block; }
.hint { color: #806632; }
.editor { display: grid; grid-template-columns: 1fr 1fr; margin: 12px 0; gap: 10px; border: 1px solid #dce4ec; border-radius: 8px; }
.editor label { display: grid; gap: 5px; }
.editor :deep(.el-input-number) { width: 100%; }
@media (max-width: 550px) { .editor { grid-template-columns: 1fr; } }
</style>
