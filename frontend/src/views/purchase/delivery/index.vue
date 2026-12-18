<template>
  <div v-loading="loading && !board" class="delivery-page">
    <div class="heading">
      <div>
        <p class="eyebrow">采购请配 · 送货单识别</p>
        <h1>送货单识别与实收</h1>
        <p>上传送货单照片，识别后逐行校对并匹配已通过申报。确认实收后才回填申报明细；不会自动增加用品库存。</p>
      </div>
      <div class="heading-actions">
        <el-button :disabled="busy" @click="refresh()">刷新</el-button>
      </div>
    </div>

    <div class="upload-row">
      <input ref="fileInput" class="file-input" type="file"
        accept=".jpg,.jpeg,.png,.webp,image/jpeg,image/png,image/webp" @change="onFileSelected" />
      <el-button type="primary" :loading="uploading" :disabled="busy" @click="chooseFile">
        上传送货单并识别
      </el-button>
      <el-button :loading="creatingBlank" :disabled="busy" @click="createBlank">
        手工新建空白单
      </el-button>
      <span class="muted">支持 JPG / PNG / WebP，单张 ≤ 20MB；识别结果是草稿，必须人工校对并确认。</span>
    </div>
    <div class="summary">
      <div class="summary-card">
        <span>待校对草稿</span>
        <strong>{{ draftCount }}<small>张</small></strong>
      </div>
      <div class="summary-card">
        <span>已确认实收</span>
        <strong>{{ confirmedCount }}<small>张</small></strong>
      </div>
      <div class="summary-card">
        <span>已确认金额</span>
        <strong>¥ {{ formatMoney(confirmedAmount) }}</strong>
      </div>
    </div>

    <section class="panel">
      <div class="panel-head">
        <div>
          <h2>送货单列表</h2>
          <p>草稿可继续编辑；确认实收后锁定。原图、识别结果和人工修订值分别保留。</p>
        </div>
        <span class="muted">共 {{ board?.deliveries.length ?? 0 }} 张</span>
      </div>
      <ExportTable v-if="board?.deliveries.length" :data="board.deliveries" row-key="id" export-name="送货单列表"
        class="delivery-table" :row-class-name="deliveryRowClass" @row-click="selectDelivery">
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <span class="status-pill" :class="row.status === 'DRAFT' ? 'draft' : 'confirmed'">
              {{ row.status === 'DRAFT' ? '待确认' : '已实收' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="供应商 / 单号" min-width="240">
          <template #default="{ row }">
            <b>{{ row.supplierName || '未填写供应商' }}</b>
            <small>{{ row.deliveryNo || '未填写送货单号' }}</small>
          </template>
        </el-table-column>
        <el-table-column prop="deliveryDate" label="送货日期" width="120" />
        <el-table-column label="明细" width="80">
          <template #default="{ row }">{{ row.lines.length }} 行</template>
        </el-table-column>
        <el-table-column label="金额" width="120">
          <template #default="{ row }">{{ formatMoney(row.totalAmount) }}</template>
        </el-table-column>
        <el-table-column label="处理记录" min-width="170">
          <template #default="{ row }">
            <template v-if="row.status === 'CONFIRMED'">
              {{ row.confirmedBy || '—' }}<small>{{ formatTime(row.confirmedAt) }}</small>
            </template>
            <template v-else>
              {{ row.createBy || '—' }}<small>{{ formatTime(row.createTime) }}</small>
            </template>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="120">
          <template #default="{ row }">
            <el-button link type="primary" @click.stop="selectDelivery(row)">
              {{ row.id === selectedId ? '当前打开' : '查看 / 编辑' }}
            </el-button>
          </template>
        </el-table-column>
      </ExportTable>
      <el-empty v-else description="还没有送货单，点击上方上传图片或手工新建" />
    </section>

    <section v-if="selected" class="panel detail-panel" :inert="!!action">
      <div class="detail-head">
        <div>
          <div class="detail-title">
            <span class="status-pill" :class="selected.status === 'DRAFT' ? 'draft' : 'confirmed'">
              {{ selected.status === 'DRAFT' ? '待校对草稿' : '已实收' }}
            </span>
            <h2>{{ selected.supplierName || '未填写供应商' }} · {{ selected.deliveryNo || '未填单号' }}</h2>
          </div>
          <p v-if="selected.status === 'DRAFT'">
            编辑完字段和匹配关系后先保存草稿；确认实收后会回填匹配申报的实收数量、单价和金额，之后不能再修改。
          </p>
          <p v-else>
            {{ selected.confirmedBy || '—' }} 于 {{ formatTime(selected.confirmedAt) }} 确认实收，本单已锁定。
          </p>
        </div>
        <div class="detail-actions">
          <a v-if="selected.attachUrl" :href="selected.attachUrl" target="_blank" rel="noopener" class="attach-link">
            查看原图
          </a>
          <span v-if="selected.confidence != null" class="confidence">
            识别置信度 {{ confidencePercent }}
          </span>
        </div>
      </div>

      <div v-if="selected.recognitionNote && board?.recognitionMode !== 'mock'" class="recognition-note">
        <b>识别提示</b>
        <span>{{ selected.recognitionNote }}</span>
      </div>

      <div class="form-grid">
        <label>供应商
          <el-select v-model="selected.supplierName" filterable allow-create default-first-option
            placeholder="选择或输入供应商" :disabled="locked" style="width: 100%">
            <el-option v-for="supplier in board?.suppliers ?? []" :key="supplier" :label="supplier" :value="supplier" />
          </el-select>
        </label>
        <label>送货日期
          <el-date-picker v-model="selected.deliveryDate" type="date" value-format="YYYY-MM-DD"
            :clearable="false" :disabled="locked" style="width: 100%" />
        </label>
        <label>送货单号
          <el-input v-model="selected.deliveryNo" maxlength="64" :disabled="locked" placeholder="例如 W012288990280371" />
        </label>
        <label>客户
          <el-input v-model="selected.customerName" maxlength="128" :disabled="locked" placeholder="客户名称" />
        </label>
        <label class="wide">备注
          <el-input v-model="selected.remark" maxlength="255" :disabled="locked" placeholder="送货单备注（选填）" />
        </label>
      </div>

      <details v-if="selected.rawText" class="raw-box">
        <summary>查看识别原文 / 原始 JSON 保留情况</summary>
        <pre>{{ selected.rawText }}</pre>
      </details>

      <div class="line-head">
        <div>
          <h2>送货明细</h2>
          <p>数量、单价和金额以人工校对后的送货单为准。一条送货行可同时匹配多条已通过申报，在匹配弹窗里分别填写本次计收数量。</p>
        </div>
        <el-button v-if="!locked" @click="addLine">添加明细行</el-button>
      </div>

      <ExportTable :data="selected.lines" class="line-table" border export-name="送货单明细" empty-text="暂无明细，点击“添加明细行”手工录入">
        <el-table-column label="#" width="50">
          <template #default="{ $index }">{{ $index + 1 }}</template>
        </el-table-column>
        <el-table-column label="原料名称" min-width="150">
          <template #default="{ row }">
            <el-input v-model="row.productName" maxlength="128" :disabled="locked" placeholder="商品名称" />
          </template>
        </el-table-column>
        <el-table-column label="单位" width="86">
          <template #default="{ row }">
            <el-input v-model="row.unit" maxlength="32" :disabled="locked" placeholder="单位" />
          </template>
        </el-table-column>
        <el-table-column label="数量" width="112">
          <template #default="{ row }">
            <el-input-number v-model="row.qty" :controls="false" :min="0.001" :precision="3" :disabled="locked"
              style="width: 100%" @change="syncAmount(row)" />
          </template>
        </el-table-column>
        <el-table-column label="单价" width="112">
          <template #default="{ row }">
            <el-input-number v-model="row.unitPrice" :controls="false" :min="0" :precision="2" :disabled="locked"
              style="width: 100%" @change="syncAmount(row)" />
          </template>
        </el-table-column>
        <el-table-column label="金额" width="112">
          <template #default="{ row }">
            <el-input-number v-model="row.amount" :controls="false" :min="0" :precision="2" :disabled="locked"
              style="width: 100%" />
          </template>
        </el-table-column>
        <el-table-column label="备注" min-width="120">
          <template #default="{ row }">
            <el-input v-model="row.remark" maxlength="255" :disabled="locked" placeholder="备注" />
          </template>
        </el-table-column>
        <el-table-column label="匹配申报" min-width="250">
          <template #default="{ row }">
            <div v-if="row.matches.length" class="match-cell">
              <div v-for="match in row.matches" :key="match.entryId" class="match-row">
                <b>{{ match.entry?.itemName || '已匹配申报' }} · {{ match.receivedQty }} {{ match.receivedUnit }}</b>
                <small>{{ match.entry?.date }} · {{ match.entry?.department }} · 申购 {{ match.entry?.quantity }} {{ match.entry?.unit }}</small>
              </div>
              <el-button v-if="!locked" link type="primary" @click="openMatch(row)">编辑匹配（{{ row.matches.length }} 条申报）</el-button>
            </div>
            <div v-else-if="row.matchType === 'EXTRA'" class="match-cell">
              <b>额外到货</b>
              <small>不匹配申报，不修改申报明细</small>
              <el-button v-if="!locked" link type="primary" @click="openMatch(row)">修改</el-button>
            </div>
            <div v-else class="match-cell">
              <span class="muted">未匹配</span>
              <el-button v-if="!locked" link type="primary" @click="openMatch(row)">匹配申报 / 设为额外</el-button>
            </div>
          </template>
        </el-table-column>
        <el-table-column v-if="!locked" label="操作" width="64">
          <template #default="{ $index }">
            <el-button link type="danger" @click="removeLine($index)">移除</el-button>
          </template>
        </el-table-column>
      </ExportTable>

      <div class="detail-footer">
        <div class="total">合计金额：<b>{{ formatMoney(liveTotal) }}</b>
          <small v-if="liveTotal === null && selected.lines.length">（部分行缺少金额）</small>
        </div>
        <div class="detail-buttons">
          <el-button v-if="!locked" type="danger" plain :loading="action === 'delete'" :disabled="busy" @click="deleteCurrent">删除草稿</el-button>
          <el-button v-if="!locked" :loading="action === 'save'" :disabled="busy" @click="saveDraft">保存草稿</el-button>
          <el-button v-if="!locked" type="primary" :loading="action === 'confirm'" :disabled="busy" @click="confirmCurrent">确认实收</el-button>
        </div>
      </div>
    </section>

    <el-dialog v-model="matchOpen" title="匹配申报明细" width="min(1150px, 96vw)">
      <p v-if="matchLine" class="dialog-context">
        当前送货行：{{ matchLine.productName }} · {{ matchLine.qty }} {{ matchLine.unit }}。
        可以同时勾选多条已通过申报，并分别填写本次计收数量；整行不需要匹配时标为额外到货。
      </p>
      <div class="candidate-filters">
        <el-input v-model="candidateQuery" clearable placeholder="按品名搜索（支持去掉 SJP/LS 后缀）"
          @keyup.enter="loadCandidates" />
        <el-checkbox v-model="sameDateOnly">只看送货日 {{ selected?.deliveryDate || '—' }}</el-checkbox>
        <el-button :loading="candidateLoading" @click="loadCandidates">查询</el-button>
      </div>
      <p class="candidate-summary">找到 {{ candidateRows.length }} 条候选 · 已选择 {{ selectedMatchCount }} 条申报</p>
      <div v-if="selectedMatchDrafts.length" class="selected-summary">
        <span v-for="item in selectedMatchDrafts" :key="item.candidate.id">
          {{ item.candidate.department }} · {{ item.candidate.itemName }} ·
          {{ item.receivedQty ?? '未填' }} {{ item.candidate.unit }}
        </span>
      </div>
      <ExportTable v-loading="candidateLoading" :data="candidateRows" max-height="330" export-name="申报匹配候选"
        :exclude-labels="['选择']" empty-text="没有匹配候选，可清空关键字或取消“只看送货日”后重查">
        <el-table-column label="选择" width="52" align="center">
          <template #default="{ row }">
            <el-checkbox v-model="matchDraft[row.id].selected" @change="onMatchSelection(row)" />
          </template>
        </el-table-column>
        <el-table-column prop="date" label="业务日" width="110" />
        <el-table-column prop="department" label="岗位" width="105" />
        <el-table-column prop="itemName" label="原料" min-width="130" />
        <el-table-column label="申购" width="110">
          <template #default="{ row }">{{ row.quantity }} {{ row.unit }}</template>
        </el-table-column>
        <el-table-column label="已收 / 余量" width="125">
          <template #default="{ row }">
            {{ row.receivedQty }} / {{ row.remainingQty }} {{ row.unit }}
          </template>
        </el-table-column>
        <el-table-column prop="person" label="申报人" min-width="130" show-overflow-tooltip />
        <el-table-column label="本次计收" width="180">
          <template #default="{ row }">
            <div class="inline-qty">
              <el-input-number v-model="matchDraft[row.id].receivedQty" :controls="false" :min="0.001"
                :precision="3" :disabled="!matchDraft[row.id].selected" style="width: 104px" />
              <span>{{ row.unit }}</span>
            </div>
            <small class="muted">{{ matchConversionText(row) }}</small>
          </template>
        </el-table-column>
      </ExportTable>
      <template #footer>
        <el-button v-if="matchLine && matchLine.matches.length" @click="clearMatch">清除匹配</el-button>
        <el-button @click="matchOpen = false">取消</el-button>
        <el-button type="warning" plain @click="makeExtra">设为额外到货</el-button>
        <el-button type="primary" :disabled="!selectedMatchDrafts.length" @click="applyMatchSelection">
          确认匹配{{ selectedMatchDrafts.length ? `（${selectedMatchDrafts.length} 条）` : '' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import ExportTable from '@/components/ExportTable.vue'
import {
  confirmDelivery,
  createBlankDelivery,
  deleteDeliveryDraft,
  fetchDeliveryBoard,
  fetchDeliveryCandidates,
  saveDelivery,
  uploadDelivery,
  type DeliveryBoard,
  type DeliveryLine,
  type DeliveryLineSave,
  type DeliveryMatchInfo,
  type DeliverySaveRequest,
  type DeliveryView,
} from '@/api/purchase'
import { formatTime } from '@/utils/format'
import { ElMessage, ElMessageBox } from 'element-plus'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()
const board = ref<DeliveryBoard | null>(null)
const loading = ref(false)
const uploading = ref(false)
const creatingBlank = ref(false)
const action = ref<'save' | 'confirm' | 'delete' | null>(null)
const busy = computed(() => !!action.value || loading.value || uploading.value || creatingBlank.value)
const selectedId = ref<number | null>(null)
const fileInput = ref<HTMLInputElement | null>(null)
const matchOpen = ref(false)
const matchLine = ref<DeliveryLine | null>(null)
const candidateRows = ref<DeliveryMatchInfo[]>([])
const candidateQuery = ref('')
const sameDateOnly = ref(true)
const candidateLoading = ref(false)
type MatchDraft = { candidate: DeliveryMatchInfo; selected: boolean; receivedQty: number | null }
const matchDraft = ref<Record<string, MatchDraft>>({})

const selected = computed(() => board.value?.deliveries.find(item => item.id === selectedId.value) ?? null)
const selectedMatchDrafts = computed(() => Object.values(matchDraft.value).filter(item => item.selected))
const selectedMatchCount = computed(() => selectedMatchDrafts.value.length)
const locked = computed(() => selected.value?.status === 'CONFIRMED')
const draftCount = computed(() => (board.value?.deliveries ?? []).filter(item => item.status === 'DRAFT').length)
const confirmedCount = computed(() => (board.value?.deliveries ?? []).filter(item => item.status === 'CONFIRMED').length)
const confirmedAmount = computed(() => (board.value?.deliveries ?? [])
  .filter(item => item.status === 'CONFIRMED')
  .reduce((sum, item) => sum + Number(item.totalAmount ?? 0), 0))
const liveTotal = computed(() => {
  const delivery = selected.value
  if (!delivery || !delivery.lines.length) return null
  let total = 0
  for (const line of delivery.lines) {
    if (line.amount === null || line.amount === undefined) return null
    total += Number(line.amount)
  }
  return Math.round(total * 100) / 100
})
const confidencePercent = computed(() => {
  const value = selected.value?.confidence
  return value == null ? '—' : `${Math.round(Number(value) * 100)}%`
})

function applyBoard(next: DeliveryBoard) {
  board.value = next
  if (next.selectedId !== null && next.selectedId !== undefined) {
    selectedId.value = next.selectedId
  } else if (!next.deliveries.some(item => item.id === selectedId.value)) {
    selectedId.value = next.deliveries[0]?.id ?? null
  }
}

function selectDelivery(row: DeliveryView) {
  if (busy.value) return
  selectedId.value = row.id
}

function deliveryRowClass({ row }: { row: DeliveryView }) {
  return row.id === selectedId.value ? 'delivery-selected' : ''
}

async function refresh() {
  if (busy.value) return
  loading.value = true
  try {
    applyBoard(await fetchDeliveryBoard())
  } catch {
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

function chooseFile() {
  if (busy.value) return
  fileInput.value?.click()
}

async function onFileSelected(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (!/image\/(jpeg|png|webp)/.test(file.type) && !/\.(jpe?g|png|webp)$/i.test(file.name)) {
    return ElMessage.warning('仅支持 JPG、PNG、WebP 图片')
  }
  if (file.size > 20 * 1024 * 1024) return ElMessage.warning('送货单图片不能超过 20MB')
  uploading.value = true
  try {
    const next = await uploadDelivery(file)
    applyBoard(next)
    ElMessage.success(next.selectedId ? '已识别并生成草稿，请逐行校对后确认' : '已生成送货单草稿，请核对')
  } catch {
    /* 拦截器已提示 */
  } finally {
    uploading.value = false
  }
}

async function createBlank() {
  creatingBlank.value = true
  try {
    applyBoard(await createBlankDelivery())
    ElMessage.success('已新建空白草稿，请填写供应商和明细')
  } catch {
    /* 拦截器已提示 */
  } finally {
    creatingBlank.value = false
  }
}

function toSaveRequest(delivery: DeliveryView): DeliverySaveRequest {
  return {
    deliveryNo: (delivery.deliveryNo ?? '').trim(),
    deliveryDate: delivery.deliveryDate,
    supplierName: (delivery.supplierName ?? '').trim(),
    customerName: (delivery.customerName ?? '').trim(),
    remark: (delivery.remark ?? '').trim(),
    lines: delivery.lines.map((line, index): DeliveryLineSave => ({
      lineNo: line.lineNo ?? index + 1,
      productName: line.productName.trim(),
      unit: line.unit.trim(),
      qty: line.qty,
      unitPrice: line.unitPrice,
      amount: line.amount,
      remark: (line.remark ?? '').trim(),
      matchType: line.matchType,
      matches: line.matchType === 'REQ'
        ? line.matches.map(match => ({ entryId: match.entryId, receivedQty: Number(match.receivedQty) }))
        : [],
    })),
  }
}

async function saveCurrent(): Promise<DeliveryBoard | null> {
  if (!selected.value) return null
  const id = selected.value.id
  const next = await saveDelivery(id, toSaveRequest(selected.value))
  applyBoard(next)
  return next
}

async function saveDraft() {
  action.value = 'save'
  try {
    await saveCurrent()
    ElMessage.success('草稿已保存')
  } catch {
    /* 拦截器已提示 */
  } finally {
    action.value = null
  }
}

async function confirmCurrent() {
  const delivery = selected.value
  if (!delivery) return
  if (!delivery.lines.length) return ElMessage.warning('请至少添加一条明细')
  if (!(delivery.supplierName ?? '').trim()) return ElMessage.warning('确认实收前请填写供应商')
  const matched = delivery.lines.reduce((total, line) => total + line.matches.length, 0)
  const extra = delivery.lines.filter(line => line.matchType === 'EXTRA').length
  try {
    await ElMessageBox.confirm(
      `确认后将回填 ${matched} 条已匹配申报的实收数量、单价和金额；另有 ${extra} 行额外到货只留在送货单。确认后本单锁定，不能修改。`,
      '确认实收',
      { type: 'warning', confirmButtonText: '确认实收', cancelButtonText: '再检查一下' },
    )
  } catch {
    return
  }
  action.value = 'confirm'
  try {
    await saveCurrent()
    const next = await confirmDelivery(delivery.id)
    applyBoard(next)
    ElMessage.success('实收已确认，已回填匹配的申报明细')
  } catch {
    /* 拦截器已提示 */
  } finally {
    action.value = null
  }
}

async function deleteCurrent() {
  const delivery = selected.value
  if (!delivery) return
  try {
    await ElMessageBox.confirm('确认删除这张待确认草稿？删除后不能恢复。', '删除草稿', {
      type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消',
    })
  } catch {
    return
  }
  if (busy.value || selected.value !== delivery || locked.value) return
  action.value = 'delete'
  try {
    await deleteDeliveryDraft(delivery.id)
    const current = board.value
    if (current) {
      current.deliveries = current.deliveries.filter(item => item.id !== delivery.id)
      current.selectedId = null
      if (selectedId.value === delivery.id) selectedId.value = current.deliveries[0]?.id ?? null
    }
    ElMessage.success('草稿已删除')
  } catch {
    /* 拦截器已提示 */
  } finally {
    action.value = null
  }
}

function addLine() {
  const delivery = selected.value
  if (!delivery || locked.value) return
  delivery.lines.push({
    id: null,
    lineNo: delivery.lines.length + 1,
    productName: '',
    unit: '斤',
    qty: 1,
    unitPrice: null,
    amount: null,
    remark: '',
    matchType: 'UNMATCHED',
    matches: [],
  })
}

function removeLine(index: number) {
  const delivery = selected.value
  if (!delivery || locked.value) return
  delivery.lines.splice(index, 1)
}

function syncAmount(line: DeliveryLine) {
  if (line.qty !== null && line.unitPrice !== null) {
    line.amount = Math.round(Number(line.qty) * Number(line.unitPrice) * 100) / 100
  }
}

function ratio(fromUnit: string, toUnit: string): number | null {
  const from = fromUnit.trim()
  const to = toUnit.trim()
  if (!from || !to) return null
  if (from.toLowerCase() === to.toLowerCase()) return 1
  for (const unit of board.value?.unitConversions ?? []) {
    if (unit.fromUnit.toLowerCase() === from.toLowerCase() && unit.toUnit.toLowerCase() === to.toLowerCase()) return Number(unit.factor)
    if (unit.toUnit.toLowerCase() === from.toLowerCase() && unit.fromUnit.toLowerCase() === to.toLowerCase()) return 1 / Number(unit.factor)
  }
  return null
}

function convertQuantity(qty: number | null, fromUnit: string, toUnit: string): number | null {
  if (qty === null || qty === undefined) return null
  const factor = ratio(fromUnit, toUnit)
  return factor === null ? null : Math.round(Number(qty) * factor * 1000) / 1000
}

async function openMatch(line: DeliveryLine) {
  if (locked.value) return
  matchLine.value = line
  candidateQuery.value = line.productName === '未识别品名' ? '' : line.productName
  sameDateOnly.value = true
  candidateRows.value = []
  const existing: Record<string, MatchDraft> = {}
  for (const match of line.matches) {
    if (!match.entry) continue
    existing[match.entryId] = {
      candidate: match.entry,
      selected: true,
      receivedQty: Number(match.receivedQty),
    }
  }
  matchDraft.value = existing
  matchOpen.value = true
  await loadCandidates()
}

async function loadCandidates() {
  candidateLoading.value = true
  try {
    const rows = await fetchDeliveryCandidates({
      keyword: candidateQuery.value.trim() || undefined,
      date: sameDateOnly.value ? selected.value?.deliveryDate : undefined,
    })
    const next = { ...matchDraft.value }
    for (const row of rows) {
      if (next[row.id]) {
        next[row.id].candidate = row
      } else {
        next[row.id] = { candidate: row, selected: false, receivedQty: null }
      }
    }
    matchDraft.value = next
    candidateRows.value = rows
  } catch {
    /* 拦截器已提示 */
  } finally {
    candidateLoading.value = false
  }
}

function onMatchSelection(candidate: DeliveryMatchInfo) {
  const draft = matchDraft.value[candidate.id]
  if (!draft || !draft.selected) return
  if (draft.receivedQty === null) {
    const selected = selectedMatchDrafts.value
    if (selected.length === 1 && matchLine.value) {
      draft.receivedQty = convertQuantity(matchLine.value.qty, matchLine.value.unit, candidate.unit)
      if (draft.receivedQty === null) {
        ElMessage.warning('该单位无法自动换算，请手工填写本次计收数量')
      }
    } else if (selected.length > 1) {
      ElMessage.info('已选多条申报，请分别填写本次计收数量，合计不要超过送货数量')
    }
  }
}

function matchConversionText(candidate: DeliveryMatchInfo) {
  const line = matchLine.value
  if (!line) return ''
  const factor = ratio(line.unit, candidate.unit)
  if (factor === null) return '未配置换算，请手工填写'
  if (line.unit.toLowerCase() === candidate.unit.toLowerCase()) return '同一单位，无需换算'
  return `1 ${line.unit} = ${Number(factor.toFixed(4))} ${candidate.unit}`
}

function applyMatchSelection() {
  const line = matchLine.value
  if (!line) return
  const chosen = selectedMatchDrafts.value
  if (!chosen.length) return ElMessage.warning('请至少勾选一条申报')
  if (chosen.some(item => item.receivedQty === null || Number(item.receivedQty) <= 0)) {
    return ElMessage.warning('请为每条勾选的申报填写大于 0 的本次计收数量')
  }
  line.matches = chosen.map(item => ({
    id: null,
    entryId: item.candidate.id,
    receivedQty: Number(item.receivedQty),
    receivedUnit: item.candidate.unit,
    amount: null,
    entry: item.candidate,
  }))
  line.matchType = 'REQ'
  matchOpen.value = false
  matchLine.value = null
}

function clearMatch() {
  const line = matchLine.value
  if (!line) return
  line.matchType = 'UNMATCHED'
  line.matches = []
  matchOpen.value = false
  matchLine.value = null
}

function makeExtra() {
  const line = matchLine.value
  if (!line) return
  line.matchType = 'EXTRA'
  line.matches = []
  matchOpen.value = false
  matchLine.value = null
}

function formatMoney(value: number | null | string | undefined) {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return '—'
  return Number(value).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

onMounted(async () => {
  await refresh()
  openSourceDelivery()
})
function openSourceDelivery() {
  const value = route.query.deliveryId
  if (typeof value !== 'string' || !/^\d+$/.test(value)) return
  const id = Number(value)
  if (board.value?.deliveries.some(item => item.id === id)) selectedId.value = id
  else ElMessage.warning('来源送货单当前不可用，请核对单号')
}
watch(() => route.query.deliveryId, openSourceDelivery)
</script>

<style scoped>
.delivery-page { display: flex; flex-direction: column; gap: 16px; min-height: 240px; }
.heading, .heading-actions, .upload-row, .panel-head, .detail-head, .line-head, .detail-footer, .detail-actions { display: flex; align-items: center; gap: 12px; }
.heading { justify-content: space-between; align-items: flex-end; }
.heading h1 { margin: 4px 0 0; font-size: 26px; color: #1d2b3a; }
.heading p, .panel-head p, .detail-head p, .line-head p { margin: 8px 0 0; color: #516579; line-height: 1.7; }
.eyebrow { margin: 0 !important; color: #667b90 !important; font-size: 13px; }
.heading-actions { flex-shrink: 0; flex-direction: column; align-items: flex-end; }
.upload-row { flex-wrap: wrap; }
.file-input { display: none; }
.muted { color: #667b90; font-size: 12px; }
.summary { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 12px; }
.summary-card { padding: 14px 18px; border: 1px solid #dde4eb; border-radius: 12px; background: #fff; }
.summary-card span { color: #667b90; font-size: 12px; }
.summary-card strong { display: block; margin-top: 5px; color: #243e58; font-size: 25px; }
.summary-card small { margin-left: 4px; color: #667b90; font-size: 12px; font-weight: 400; }
.panel { border: 1px solid #dde4eb; border-radius: 12px; background: #fff; overflow: hidden; }
.panel-head { justify-content: space-between; padding: 16px 18px; }
.panel h2 { margin: 0; color: #1d2b3a; font-size: 16px; }
.delivery-table { border-top: 1px solid #e6edf4; }
.delivery-table :deep(.delivery-selected) { background: #f1f6fb !important; }
.delivery-table :deep(.delivery-selected td.el-table__cell) { background: #f1f6fb !important; }
.delivery-table :deep(.el-table__row) { cursor: pointer; }
.delivery-table small, .detail-title small { display: block; margin-top: 3px; color: #667b90; font-size: 12px; }
.status-pill { display: inline-block; padding: 3px 8px; border-radius: 99px; font-size: 12px; white-space: nowrap; }
.status-pill.draft { background: #fff2dd; color: #a36c1c; }
.status-pill.confirmed { background: #edf5ed; color: #2f7d4a; }
.detail-panel { padding: 18px; overflow: visible; }
.detail-head { justify-content: space-between; align-items: flex-start; }
.detail-title { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.detail-title h2 { font-size: 19px; }
.detail-actions { align-items: flex-end; flex-direction: column; flex-shrink: 0; }
.attach-link { color: #17695e; font-size: 13px; text-decoration: none; }
.attach-link:hover { text-decoration: underline; }
.confidence { color: #667b90; font-size: 12px; }
.recognition-note { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 12px; padding: 10px 12px; border: 1px solid #efd4af; border-radius: 8px; background: #fff8ee; color: #7b5a2c; font-size: 13px; line-height: 1.6; }
.form-grid { display: grid; grid-template-columns: 1.35fr 1fr 1.2fr 1fr; gap: 12px 14px; margin-top: 16px; }
.form-grid label { display: flex; flex-direction: column; gap: 6px; color: #34495e; font-size: 13px; font-weight: 600; }
.form-grid .wide { grid-column: 1 / -1; }
.raw-box { margin-top: 12px; color: #667b90; font-size: 12px; }
.raw-box summary { cursor: pointer; }
.raw-box pre { margin: 8px 0 0; padding: 10px 12px; border-radius: 8px; background: #f5f8fb; color: #42596f; white-space: pre-wrap; overflow-wrap: anywhere; line-height: 1.6; }
.line-head { align-items: flex-end; justify-content: space-between; margin-top: 20px; }
.line-table { margin-top: 12px; }
.line-table :deep(.el-input-number .el-input__wrapper) { padding-left: 7px; padding-right: 7px; }
.match-cell { display: flex; flex-direction: column; align-items: flex-start; gap: 5px; line-height: 1.45; }
.match-row { display: flex; flex-direction: column; gap: 2px; }
.match-cell b { color: #243e58; font-size: 13px; }
.match-cell small { color: #667b90; font-size: 12px; }
.detail-footer { justify-content: space-between; margin-top: 14px; padding-top: 14px; border-top: 1px solid #e6edf4; }
.detail-buttons { display: flex; gap: 8px; flex-wrap: wrap; }
.total { color: #516579; }
.total b { color: #243e58; font-size: 20px; }
.total small { margin-left: 4px; color: #b75f4b; font-size: 12px; }
.dialog-context { margin: 0 0 12px; color: #516579; line-height: 1.7; }
.candidate-filters { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.candidate-filters .el-input { width: 300px; }
.candidate-summary { margin: 10px 0; color: #667b90; font-size: 12px; }
.selected-summary { display: flex; flex-wrap: wrap; gap: 6px; margin-bottom: 10px; }
.selected-summary span { padding: 3px 8px; border-radius: 99px; background: #edf5ed; color: #2f7d4a; font-size: 12px; }
.inline-qty { display: flex; align-items: center; gap: 5px; }
.inline-qty .el-input-number { flex: 1; }
@media (max-width: 1100px) {
  .form-grid { grid-template-columns: 1fr 1fr; }
  .form-grid .wide { grid-column: 1 / -1; }
}
@media (max-width: 800px) {
  .heading { align-items: flex-start; flex-direction: column; }
  .heading-actions { align-items: flex-start; }
  .summary { grid-template-columns: 1fr; }
  .form-grid { grid-template-columns: 1fr; }
  .detail-head, .detail-footer, .line-head { align-items: flex-start; flex-direction: column; }
  .detail-actions { align-items: flex-start; }
  .detail-buttons { width: 100%; }
}
</style>
