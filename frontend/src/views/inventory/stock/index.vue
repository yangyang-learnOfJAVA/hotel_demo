<template>
  <el-card class="panel" shadow="never">
    <el-form class="filter" :inline="true" @submit.prevent="search">
      <el-form-item>
        <el-radio-group v-model="query.kind" @change="search">
          <el-radio-button value="">全部</el-radio-button>
          <el-radio-button value="KITCHEN">食材厨房</el-radio-button>
          <el-radio-button value="OFFICE">办公用品</el-radio-button>
          <el-radio-button value="CUSTOM">自定义分类</el-radio-button>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="名称">
        <el-input v-model="query.itemName" clearable placeholder="用品名称" style="width: 180px" />
      </el-form-item>
      <el-form-item v-if="query.kind === 'CUSTOM'" label="分类名称">
        <el-input v-model="query.kindName" clearable placeholder="输入自定义分类名" style="width: 180px" />
      </el-form-item>
      <el-form-item label="贵重">
        <el-select v-model="query.precious" clearable placeholder="全部" style="width: 110px">
          <el-option label="贵重品" value="1" />
          <el-option label="普通" value="0" />
        </el-select>
      </el-form-item>
      <el-form-item label="低库存">
        <el-switch v-model="query.lowStock" @change="search" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </el-form-item>
    </el-form>

    <div class="toolbar">
      <el-button @click="onTemplate" :loading="downloading">下载模板</el-button>
      <el-upload :show-file-list="false" accept=".xlsx,.xls" :http-request="onImport">
        <el-button :loading="importing">导入</el-button>
      </el-upload>
      <el-button type="primary" @click="openCreate">新增用品</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" stripe :row-class-name="rowClass">
      <el-table-column prop="itemName" label="用品" min-width="140" show-overflow-tooltip />
      <el-table-column label="分类" width="130">
        <template #default="{ row }">{{ kindLabel(row.kind, row.kindName) }}</template>
      </el-table-column>
      <el-table-column prop="spec" label="规格" min-width="120" show-overflow-tooltip>
        <template #default="{ row }">{{ row.spec || '—' }}</template>
      </el-table-column>
      <el-table-column label="库存" min-width="110" align="right">
        <template #default="{ row }">
          <span class="num">{{ formatQty(row.quantity) }} {{ row.unit || '' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="安全库存" width="110" align="right">
        <template #default="{ row }">
          <span class="num">{{ formatQty(row.safetyQty) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="标记" width="120">
        <template #default="{ row }">
          <el-tag v-if="row.preciousFlag === 1" class="gold" effect="plain" size="small">贵重</el-tag>
          <el-tag v-if="isLow(row)" type="warning" effect="plain" size="small">偏低</el-tag>
          <span v-if="row.preciousFlag !== 1 && !isLow(row)">—</span>
        </template>
      </el-table-column>
      <el-table-column label="告警手机" min-width="130">
        <template #default="{ row }">{{ row.alertMobile || '—' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="80">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'info' : 'success'" effect="plain" size="small">
            {{ row.status === 0 ? '停用' : '启用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="180" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="primary" @click="openInbound(row)">入库</el-button>
          <el-button link type="primary" @click="openTxns(row)">流水</el-button>
        </template>
      </el-table-column>
    </el-table>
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

  <el-dialog v-model="editVisible" :title="editingId ? '编辑用品' : '新增用品'" width="560px" destroy-on-close>
    <el-form ref="formRef" :model="form" :rules="rules" label-width="88px">
      <el-form-item label="名称" prop="itemName">
        <el-input v-model="form.itemName" maxlength="128" />
      </el-form-item>
      <el-form-item label="种类" prop="kind">
        <el-select v-model="form.kind" placeholder="请选择" style="width: 100%">
          <el-option label="食材厨房" value="KITCHEN" />
          <el-option label="办公用品" value="OFFICE" />
          <el-option label="自定义分类" value="CUSTOM" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="form.kind === 'CUSTOM'" label="分类名称" prop="kindName">
        <el-input v-model="form.kindName" maxlength="32" placeholder="例如 清洁用品、客房用品" />
      </el-form-item>
      <el-form-item label="规格">
        <el-input v-model="form.spec" maxlength="128" />
      </el-form-item>
      <el-form-item label="单位">
        <el-input v-model="form.unit" maxlength="16" placeholder="默认 个" />
      </el-form-item>
      <el-form-item v-if="!editingId" label="初始数量">
        <el-input-number v-model="form.quantity" :min="0" :precision="3" :step="1" controls-position="right" />
      </el-form-item>
      <el-form-item v-else label="当前库存">
        <span class="num">{{ formatQty(form.quantity) }} {{ form.unit }}</span>
        <span class="quiet">数量请走入库或申领</span>
      </el-form-item>
      <el-form-item label="安全库存">
        <el-input-number v-model="form.safetyQty" :min="0" :precision="3" :step="1" controls-position="right" />
      </el-form-item>
      <el-form-item label="贵重品">
        <el-switch v-model="form.precious" />
      </el-form-item>
      <el-form-item label="告警手机">
        <el-input v-model="form.alertMobile" maxlength="20" placeholder="低于安全库存时通知" />
      </el-form-item>
      <el-form-item label="状态">
        <el-switch v-model="form.enabled" active-text="启用" inactive-text="停用" />
      </el-form-item>
      <el-form-item label="备注">
        <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="editVisible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="inVisible" title="入库" width="420px" destroy-on-close>
    <p class="in-name">{{ inbound.itemName }}</p>
    <el-form label-width="72px">
      <el-form-item label="数量">
        <el-input-number v-model="inbound.qty" :min="0.001" :precision="3" :step="1" controls-position="right" />
      </el-form-item>
      <el-form-item label="备注">
        <el-input v-model="inbound.remark" maxlength="255" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="inVisible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submitInbound">确认入库</el-button>
    </template>
  </el-dialog>

  <el-drawer v-model="txnVisible" :title="`${txnItem?.itemName || ''} 流水`" size="640px">
    <el-table v-loading="txnLoading" :data="txns" stripe>
      <el-table-column label="时间" min-width="160">
        <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
      </el-table-column>
      <el-table-column label="类型" width="100">
        <template #default="{ row }">{{ txnLabel(row.txnType) }}</template>
      </el-table-column>
      <el-table-column label="数量" width="90" align="right">
        <template #default="{ row }"><span class="num">{{ formatQty(row.qty) }}</span></template>
      </el-table-column>
      <el-table-column label="变动前" width="90" align="right">
        <template #default="{ row }"><span class="num">{{ formatQty(row.qtyBefore) }}</span></template>
      </el-table-column>
      <el-table-column label="变动后" width="90" align="right">
        <template #default="{ row }"><span class="num">{{ formatQty(row.qtyAfter) }}</span></template>
      </el-table-column>
      <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip>
        <template #default="{ row }">{{ row.remark || '—' }}</template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination
        background
        layout="total, prev, pager, next"
        :total="txnTotal"
        :current-page="txnPage.pageNum"
        :page-size="txnPage.pageSize"
        @current-change="onTxnPage"
      />
    </div>
  </el-drawer>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules, type UploadRequestOptions } from 'element-plus'
import {
  createStock,
  downloadStockTemplate,
  importStocks,
  inboundStock,
  pageStockTxns,
  pageStocks,
  updateStock,
} from '@/api/inventory'
import type { InvItem, StockSave, StockTxn } from '@/types/api'
import { formatQty, formatTime, kindLabel, txnLabel } from '@/utils/format'

const loading = ref(false)
const saving = ref(false)
const importing = ref(false)
const downloading = ref(false)
const rows = ref<InvItem[]>([])
const total = ref(0)
const editVisible = ref(false)
const inVisible = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  itemName: '',
  kind: '',
  kindName: '',
  precious: '' as '' | '0' | '1',
  lowStock: false,
})

const form = reactive({
  itemName: '',
  kind: 'KITCHEN',
  kindName: '',
  spec: '',
  unit: '',
  quantity: 0,
  safetyQty: 0,
  precious: false,
  alertMobile: '',
  enabled: true,
  remark: '',
})

const rules: FormRules = {
  itemName: [{ required: true, message: '请输入名称', trigger: 'blur' }],
  kind: [{ required: true, message: '请选择种类', trigger: 'change' }],
  kindName: [{ validator: (_rule, value, done) => form.kind !== 'CUSTOM' || !!value?.trim() ? done() : done(new Error('请输入分类名称')), trigger: 'blur' }],
}

const inbound = reactive({ id: 0, itemName: '', qty: 1, remark: '' })
const txnVisible = ref(false)
const txnLoading = ref(false)
const txnItem = ref<InvItem | null>(null)
const txns = ref<StockTxn[]>([])
const txnTotal = ref(0)
const txnPage = reactive({ pageNum: 1, pageSize: 10 })

function isLow(row: InvItem) {
  return Number(row.quantity) < Number(row.safetyQty)
}

function rowClass({ row }: { row: InvItem }) {
  return isLow(row) ? 'is-low' : ''
}

async function load() {
  loading.value = true
  try {
    const page = await pageStocks({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      itemName: query.itemName.trim() || undefined,
      kind: query.kind || undefined,
      kindName: query.kind === 'CUSTOM' ? query.kindName.trim() || undefined : undefined,
      preciousFlag: query.precious === '' ? undefined : Number(query.precious),
      lowStock: query.lowStock || undefined,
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
  query.itemName = ''
  query.kind = ''
  query.kindName = ''
  query.precious = ''
  query.lowStock = false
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

function fillForm(row?: InvItem) {
  form.itemName = row?.itemName || ''
  form.kind = row?.kind || 'KITCHEN'
  form.kindName = row?.kindName || ''
  form.spec = row?.spec || ''
  form.unit = row?.unit || ''
  form.quantity = Number(row?.quantity ?? 0)
  form.safetyQty = Number(row?.safetyQty ?? 0)
  form.precious = row?.preciousFlag === 1
  form.alertMobile = row?.alertMobile || ''
  form.enabled = row ? row.status !== 0 : true
  form.remark = row?.remark || ''
}

function openCreate() {
  editingId.value = null
  fillForm()
  editVisible.value = true
}

function openEdit(row: InvItem) {
  editingId.value = row.id
  fillForm(row)
  editVisible.value = true
}

function payload(): StockSave {
  const body: StockSave = {
    itemName: form.itemName.trim(),
    kind: form.kind,
    kindName: form.kind === 'CUSTOM' ? form.kindName.trim() : undefined,
    spec: form.spec.trim(),
    unit: form.unit.trim(),
    safetyQty: form.safetyQty ?? 0,
    preciousFlag: form.precious ? 1 : 0,
    alertMobile: form.alertMobile.trim(),
    status: form.enabled ? 1 : 0,
    remark: form.remark.trim(),
  }
  if (!editingId.value) body.quantity = form.quantity ?? 0
  return body
}

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (editingId.value) await updateStock(editingId.value, payload())
    else await createStock(payload())
    ElMessage.success('已保存')
    editVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

function openInbound(row: InvItem) {
  inbound.id = row.id
  inbound.itemName = row.itemName
  inbound.qty = 1
  inbound.remark = ''
  inVisible.value = true
}

async function submitInbound() {
  if (!inbound.qty || inbound.qty <= 0) {
    ElMessage.warning('入库数量必须大于 0')
    return
  }
  saving.value = true
  try {
    await inboundStock(inbound.id, { qty: inbound.qty, remark: inbound.remark.trim() || undefined })
    ElMessage.success('已入库')
    inVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function loadTxns() {
  if (!txnItem.value) return
  txnLoading.value = true
  try {
    const page = await pageStockTxns(txnItem.value.id, txnPage)
    txns.value = page.rows || []
    txnTotal.value = Number(page.total || 0)
  } finally {
    txnLoading.value = false
  }
}

function openTxns(row: InvItem) {
  txnItem.value = row
  txnPage.pageNum = 1
  txnVisible.value = true
  loadTxns()
}

function onTxnPage(page: number) {
  txnPage.pageNum = page
  loadTxns()
}

async function onTemplate() {
  downloading.value = true
  try {
    await downloadStockTemplate()
  } finally {
    downloading.value = false
  }
}

async function onImport(options: UploadRequestOptions) {
  importing.value = true
  try {
    const count = await importStocks(options.file)
    ElMessage.success(`已导入 ${count} 条`)
    await load()
  } finally {
    importing.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.gold {
  margin-right: 6px;
  color: #8a6230;
  border-color: #e4d3b0;
  background: #fbf6ee;
}
.quiet {
  margin-left: 8px;
  color: #667b90;
  font-size: 12px;
}
.in-name {
  margin: 0 0 12px;
  font-weight: 600;
}
:deep(.is-low td) {
  background: #fbf6ee !important;
}
</style>
