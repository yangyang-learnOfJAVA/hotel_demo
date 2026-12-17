<template>
  <el-card class="panel" shadow="never">
    <el-form class="filter" :inline="true" @submit.prevent="search">
      <el-form-item label="盘点日期">
        <el-date-picker
          v-model="range"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="开始"
          end-placeholder="结束"
          range-separator="至"
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </el-form-item>
    </el-form>
    <div class="toolbar">
      <el-button type="primary" @click="openCreate">新建盘点</el-button>
      <DataSourceHint label="使用说明" title="贵重品账实怎么用" :items="helpItems" :note="helpNote" />
    </div>
    <ExportTable v-loading="loading" :data="rows" stripe export-name="贵重品盘点">
      <el-table-column prop="checkNo" label="单号" min-width="160" />
      <el-table-column label="盘点日期" width="130">
        <template #default="{ row }">{{ row.checkDate || '—' }}</template>
      </el-table-column>
      <el-table-column label="盘点物品" min-width="220" show-overflow-tooltip>
        <template #default="{ row }">{{ lineSummary(row) }}</template>
      </el-table-column>
      <el-table-column label="差异摘要" min-width="220" show-overflow-tooltip>
        <template #default="{ row }">{{ diffSummary(row) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.remark?.includes('功能示例') ? 'info' : 'success'" effect="plain" size="small">{{ row.remark?.includes('功能示例') ? '功能示例' : row.status === 'DONE' ? '已录入' : row.status || '—' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="remark" label="备注" min-width="180" show-overflow-tooltip>
        <template #default="{ row }">{{ row.remark || '—' }}</template>
      </el-table-column>
      <el-table-column label="创建时间" min-width="170">
        <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="100" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDiff(row)">差额</el-button>
        </template>
      </el-table-column>
    </ExportTable>
    <div class="pager">
      <el-pagination
        background
        layout="total, sizes, prev, pager, next"
        :total="total"
        :current-page="query.pageNum"
        :page-size="query.pageSize"
        :page-sizes="[10, 20, 50]"
        @current-change="onPage"
        @size-change="onSize"
      />
    </div>
  </el-card>

  <el-dialog v-model="createVisible" title="新建盘点" width="860px" destroy-on-close>
    <p class="note">只列出贵重品。实盘数量留空的行不会提交，账面以提交时库存为准；保存只记录差额，不修改库存。</p>
    <el-form :inline="true">
      <el-form-item label="盘点日期">
        <el-date-picker v-model="form.checkDate" type="date" value-format="YYYY-MM-DD" placeholder="选择日期" />
      </el-form-item>
      <el-form-item label="备注">
        <el-input v-model="form.remark" maxlength="255" style="width: 280px" />
      </el-form-item>
    </el-form>
    <ExportTable v-loading="itemLoading" :data="drafts" stripe max-height="420" export-name="盘点录入草稿">
      <el-table-column prop="itemName" label="用品" min-width="140" />
      <el-table-column prop="unit" label="单位" width="70" />
      <el-table-column label="当前账面" width="110" align="right">
        <template #default="{ row }"><span class="num">{{ formatQty(row.bookQty) }}</span></template>
      </el-table-column>
      <el-table-column label="实盘" width="170">
        <template #default="{ row }">
          <el-input-number
            v-model="row.actualQty"
            :min="0"
            :precision="3"
            :step="1"
            :value-on-clear="null"
            controls-position="right"
          />
        </template>
      </el-table-column>
      <el-table-column label="预估差额" width="110" align="right">
        <template #default="{ row }">
          <span class="num" :class="diffClass(previewDiff(row))">{{ formatPreview(row) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="备注" min-width="140">
        <template #default="{ row }">
          <el-input v-model="row.remark" maxlength="255" />
        </template>
      </el-table-column>
    </ExportTable>
    <el-empty v-if="!itemLoading && !drafts.length" description="还没有贵重品，请先在库存中标记" />
    <template #footer>
      <el-button @click="createVisible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存盘点</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="diffVisible" :title="diffTitle" width="760px">
    <p class="note">差额 = 实盘 − 账面，正数为盘盈，负数为盘亏</p>
    <ExportTable v-loading="diffLoading" :data="diffs" stripe :export-name="`${diffTitle || '盘点差额'}`">
      <el-table-column prop="itemName" label="用品" min-width="140" />
      <el-table-column prop="unit" label="单位" width="70" />
      <el-table-column label="账面" width="100" align="right">
        <template #default="{ row }"><span class="num">{{ formatQty(row.bookQty) }}</span></template>
      </el-table-column>
      <el-table-column label="实盘" width="100" align="right">
        <template #default="{ row }"><span class="num">{{ formatQty(row.actualQty) }}</span></template>
      </el-table-column>
      <el-table-column label="差额" width="100" align="right">
        <template #default="{ row }">
          <span class="num" :class="diffClass(Number(row.diffQty))">{{ formatQty(row.diffQty) }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="remark" label="备注" min-width="140" show-overflow-tooltip>
        <template #default="{ row }">{{ row.remark || '—' }}</template>
      </el-table-column>
    </ExportTable>
  </el-dialog>
</template>

<script setup lang="ts">
import { exportablePage } from '@/utils/listExport'
import ExportTable from '@/components/ExportTable.vue'
import DataSourceHint from '@/components/DataSourceHint.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { createCheck, listCheckDiffs, pageChecks, pageStocks } from '@/api/inventory'
import type { CheckLine, CheckOrder } from '@/types/api'
import { formatQty, formatTime, todayText } from '@/utils/format'

interface DraftLine {
  itemId: number
  itemName: string
  unit: string
  bookQty: number
  actualQty: number | null
  remark: string
}

const loading = ref(false)
const saving = ref(false)
const itemLoading = ref(false)
const rows = ref<CheckOrder[]>([])
const total = ref(0)
const range = ref<[string, string] | null>(null)
const query = reactive({ pageNum: 1, pageSize: 10 })
const createVisible = ref(false)
const form = reactive({ checkDate: todayText(), remark: '' })
const drafts = ref<DraftLine[]>([])

const diffVisible = ref(false)
const diffLoading = ref(false)
const diffs = ref<CheckLine[]>([])
const current = ref<CheckOrder | null>(null)
const diffTitle = computed(() => (current.value ? `${current.value.checkNo} 差额` : '差额'))
const helpItems = [
  { label: '用途', text: '核对贵重用品的账面库存与现场实盘数量；普通用品不在本页盘点。' },
  { label: '新建盘点', text: '点「新建盘点」选择日期、填写备注和实盘数量；没有填实盘数量的行不会提交。' },
  { label: '看差额', text: '保存后列表显示盘点物品和差异摘要；点「差额」查看有差异的明细。差额 = 实盘 − 账面，正数为盘盈、负数为盘亏。' },
  { label: '不会改库存', text: '盘点只记录差异，不自动增减库存，也不替代入库、申领或库存调整流程。' },
]
const helpNote = '盘点数据只反映盘点当时的账面和实盘，不替代库存流水。'

function diffClass(value: number | null) {
  if (value === null || Number.isNaN(value) || value === 0) return 'flat'
  return value > 0 ? 'up' : 'down'
}

function previewDiff(row: DraftLine) {
  if (row.actualQty === null || row.actualQty === undefined) return null
  return Number(row.actualQty) - Number(row.bookQty)
}

function formatPreview(row: DraftLine) {
  const diff = previewDiff(row)
  return diff === null ? '—' : formatQty(diff)
}

function lineSummary(row: CheckOrder) {
  const lines = row.lines ?? []
  return lines.length ? lines.map(line => line.itemName).filter(Boolean).join('、') : '—'
}

function diffSummary(row: CheckOrder) {
  const lines = row.lines ?? []
  if (!lines.length) return '—'
  const changed = lines.filter(line => Number(line.diffQty || 0) !== 0)
  if (!changed.length) return '账实相符'
  return changed.map(line => {
    const value = Number(line.diffQty)
    return `${line.itemName} ${value > 0 ? '+' : ''}${formatQty(value)} ${line.unit}`
  }).join('；')
}

async function load() {
  loading.value = true
  try {
    const page = await exportablePage(pageChecks, {
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      beginDate: range.value?.[0],
      endDate: range.value?.[1],
    })
    rows.value = page.rows || []
    total.value = Number(page.total || 0)
  } finally {
    loading.value = false
  }
}

function search() {
  query.pageNum = 1
  load()
}

function reset() {
  range.value = null
  search()
}

function onPage(page: number) {
  query.pageNum = page
  load()
}

function onSize(size: number) {
  query.pageSize = size
  query.pageNum = 1
  load()
}

async function openCreate() {
  form.checkDate = todayText()
  form.remark = ''
  drafts.value = []
  createVisible.value = true
  itemLoading.value = true
  try {
    const page = await pageStocks({ pageNum: 1, pageSize: 500, preciousFlag: 1 })
    drafts.value = (page.rows || [])
      .filter((item) => item.status !== 0)
      .map((item) => ({
        itemId: item.id,
        itemName: item.itemName,
        unit: item.unit || '',
        bookQty: Number(item.quantity || 0),
        actualQty: null,
        remark: '',
      }))
  } finally {
    itemLoading.value = false
  }
}

async function submit() {
  const filled = drafts.value.filter((row) => row.actualQty !== null && row.actualQty !== undefined)
  if (!filled.length) {
    ElMessage.warning('请至少填写一行实盘数量')
    return
  }
  saving.value = true
  try {
    const created = await createCheck({
      checkDate: form.checkDate || undefined,
      remark: form.remark.trim() || undefined,
      lines: filled.map((row) => ({
        itemId: row.itemId,
        actualQty: row.actualQty as number,
        remark: row.remark.trim() || undefined,
      })),
    })
    ElMessage.success('盘点已保存')
    createVisible.value = false
    await load()
    await openDiff(created)
  } finally {
    saving.value = false
  }
}

async function openDiff(row: CheckOrder) {
  current.value = row
  diffVisible.value = true
  diffLoading.value = true
  diffs.value = []
  try {
    diffs.value = (await listCheckDiffs(row.id)) || []
  } finally {
    diffLoading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.note {
  margin: 0 0 12px;
  color: #516579;
  font-size: 13px;
}
.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  margin: 12px 0;
}
.flat {
  color: #667b90;
}
.up {
  color: #8a6230;
}
.down {
  color: #b42318;
}
</style>
