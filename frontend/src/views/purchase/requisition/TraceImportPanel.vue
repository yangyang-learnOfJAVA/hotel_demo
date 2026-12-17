<template>
  <el-button type="primary" @click="openPanel">{{ buttonLabel }}</el-button>
  <el-dialog v-model="open" :title="title" width="min(1100px, 96vw)" :before-close="beforeClose"
    :close-on-click-modal="!busy" :close-on-press-escape="!busy">
    <div class="import-guide">
      <p>下载模板，在第一张工作表填写数据，上传校验后确认导入。支持 .xlsx，每次最多 500 条、2 MB。</p>
      <p>记录类型填“期初”或“使用”；业务时间填北京时间 <b>yyyy-MM-dd HH:mm:ss</b>（Excel 请设为文本）。期初时间为当天 00:00:00，数量可为 0；实际使用量须大于 0。</p>
      <p>品名须与贵重食材目录一致。部门填写出品岗位名称，仅期初可填“全店”。经办人、来源单号和来源行号必填，同一来源行不重复导入。</p>
      <p>本次导入只会向追溯台账新增记录，不修改送货单、厨房申报或库存。新增记录会参与页面查询；如导入有误，可在下方撤销对应批次并保留审计记录。</p>
    </div>
    <div class="controls">
      <el-button :loading="downloading" @click="download">下载空白 Excel 模板</el-button>
      <label>选择填好的文件 <input ref="input" type="file" accept=".xlsx" :disabled="busy" @change="chooseFile" /></label>
      <el-button :disabled="!file || busy" :loading="checking" @click="check">校验并预览</el-button>
    </div>
    <el-alert v-if="uncertain" title="提交结果尚未确认，请先查看导入批次，再重新校验；相同来源不会重复入库" type="warning" :closable="false" />
    <section v-if="preview" class="preview">
      <p><b>{{ file?.name }}</b> · 可导入 {{ preview.validCount }} 条 · 错误 {{ preview.errorCount }} 条</p>
      <el-alert v-if="preview.errorCount" title="有错误或重复行，本批次不能导入。请在文件中修正后重新选择、校验。" type="error" :closable="false" />
      <ExportTable :data="preview.rows" max-height="360" border export-name="追溯导入校验结果">
        <el-table-column prop="rowNo" label="Excel 行" width="85" />
        <el-table-column label="类型" width="75"><template #default="{ row }">{{ row.type === 'OPENING' ? '期初' : row.type === 'USAGE' ? '使用' : '无效' }}</template></el-table-column>
        <el-table-column prop="occurredAt" label="业务时间" width="175" />
        <el-table-column prop="itemName" label="食材" min-width="120" />
        <el-table-column prop="department" label="部门" width="100" />
        <el-table-column prop="quantity" label="数量" width="85" />
        <el-table-column prop="unit" label="单位" width="65" />
        <el-table-column prop="actor" label="经办人" width="110" />
        <el-table-column prop="sourceNo" label="来源单号" min-width="130" />
        <el-table-column prop="sourceLine" label="来源行号" width="95" />
        <el-table-column prop="remark" label="备注" min-width="140" />
        <el-table-column label="校验" min-width="240"><template #default="{ row }"><span :class="{ error: row.errors.length }">{{ row.errors.join('；') || '通过' }}</span></template></el-table-column>
      </ExportTable>
      <el-checkbox v-if="hasUsage" v-model="excludesLosses" :disabled="busy">确认使用数量不包含另行登记的报损</el-checkbox>
      <el-alert v-if="preview.validCount" title="确认后数据影响" type="warning" :closable="false" show-icon>
        将新增 {{ openingCount }} 条期初结存、{{ usageCount }} 条实际使用，写入追溯台账并参与查询；不会覆盖或修改既有业务记录。管理员可按批次撤销。
      </el-alert>
      <div class="controls">
        <el-button type="primary" :disabled="preview.errorCount > 0 || (hasUsage && !excludesLosses) || busy" :loading="saving" @click="confirm">
          确认导入 {{ preview.validCount }} 条
        </el-button>
        <span>确认后整批写入；如误导入，可在下方填写原因撤销。</span>
      </div>
    </section>
    <section class="batches">
      <div class="controls"><h3>最近导入批次</h3><el-button link :loading="batchLoading" @click="loadBatches">刷新批次</el-button></div>
      <el-empty v-if="!batches.length && !batchLoading" description="暂无导入批次" />
      <ExportTable :data="batches" stripe export-name="追溯导入批次">
          <el-table-column type="expand"><template #default="{ row: batch }">
        <div class="controls"><b>{{ batch.fileName }}</b><el-tag :type="batch.status === 'ACTIVE' ? 'success' : 'info'">{{ batch.status === 'ACTIVE' ? '有效' : '已撤销' }}</el-tag>
          <el-button v-if="batch.status === 'ACTIVE'" link type="danger" :disabled="busy" @click="voidBatch(batch)">撤销整批</el-button>
        </div>
        <p>{{ batch.rowCount }} 条 · {{ batch.importedBy }} · {{ formatTime(batch.importedAt) }}</p>
        <small>批次 {{ batch.id }}</small>
        <p v-if="batch.status === 'VOID'">撤销：{{ batch.voidedBy }} · {{ formatTime(batch.voidedAt) }} · {{ batch.voidReason }}</p>
      </template></el-table-column>
          <el-table-column prop="fileName" label="文件" min-width="100" />
          <el-table-column prop="rowCount" label="行数" min-width="100" />
          <el-table-column prop="importedBy" label="导入人" min-width="100" />
          <el-table-column prop="id" label="批次" min-width="100" />
        </ExportTable>
    </section>
    <template #footer><el-button :disabled="busy" @click="open = false">关闭</el-button></template>
  </el-dialog>
</template>

<script setup lang="ts">
import ExportTable from '@/components/ExportTable.vue'
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { downloadTraceImportTemplate, previewTraceImport, confirmTraceImport, fetchTraceImportBatches,
  voidTraceImportBatch, type TraceImportPreview, type TraceImportBatch } from '@/api/purchase'
import { formatTime } from '@/utils/format'

const emit = defineEmits<{ changed: [] }>()
const props = withDefaults(defineProps<{ title?: string; types?: string[] }>(), {
  title: '追溯数据导入',
  types: () => ['期初结存', '实际使用'],
})
const buttonLabel = computed(() => `导入${props.types.join(' / ')}`)
const open = ref(false)
const input = ref<HTMLInputElement | null>(null)
const file = ref<File | null>(null)
const preview = ref<TraceImportPreview | null>(null)
const batches = ref<TraceImportBatch[]>([])
const checking = ref(false), saving = ref(false), voiding = ref(false), downloading = ref(false), batchLoading = ref(false)
const excludesLosses = ref(false), uncertain = ref(false)
const busy = computed(() => checking.value || saving.value || voiding.value)
const hasUsage = computed(() => preview.value?.rows.some(row => row.type === 'USAGE') ?? false)
const openingCount = computed(() => preview.value?.rows.filter(row => row.type === 'OPENING' && !row.errors.length).length ?? 0)
const usageCount = computed(() => preview.value?.rows.filter(row => row.type === 'USAGE' && !row.errors.length).length ?? 0)
function beforeClose(done: () => void) { if (!busy.value) done() }
function openPanel() { open.value = true; void loadBatches() }
function chooseFile(event: Event) {
  preview.value = null; excludesLosses.value = false; uncertain.value = false
  const selected = (event.target as HTMLInputElement).files?.[0] ?? null
  file.value = selected
  if (selected && (!selected.name.toLowerCase().endsWith('.xlsx') || selected.size > 2 * 1024 * 1024)) {
    file.value = null; ElMessage.warning('请选择不超过 2 MB 的 .xlsx 文件')
  }
}
async function download() {
  downloading.value = true
  try {
    const blob = await downloadTraceImportTemplate()
    if (!blob.type.includes('spreadsheetml')) return ElMessage.error('模板下载失败，请重新登录后重试')
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a'); a.href = url; a.download = '贵重食材期初与使用导入模板.xlsx'; a.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch { /* 统一请求提示 */ } finally { downloading.value = false }
}
async function check() {
  if (!file.value || busy.value) return
  checking.value = true; preview.value = null; excludesLosses.value = false
  try { preview.value = await previewTraceImport(file.value); uncertain.value = false }
  catch { /* 统一请求提示 */ } finally { checking.value = false }
}
async function confirm() {
  if (!file.value || !preview.value || preview.value.errorCount || busy.value || (hasUsage.value && !excludesLosses.value)) return
  saving.value = true
  try {
    const result = await confirmTraceImport(file.value, preview.value.fileHash, excludesLosses.value)
    ElMessage.success(`已导入 ${result.rowCount} 条，批次可在下方查看`)
    preview.value = null; file.value = null; excludesLosses.value = false; uncertain.value = false
    if (input.value) input.value.value = ''
    emit('changed')
  } catch { preview.value = null; uncertain.value = true }
  finally { saving.value = false; await loadBatches() }
}
async function loadBatches() {
  batchLoading.value = true
  try { batches.value = await fetchTraceImportBatches() }
  catch { /* 统一请求提示 */ } finally { batchLoading.value = false }
}
async function voidBatch(batch: TraceImportBatch) {
  if (busy.value) return
  const answer = await ElMessageBox.prompt(`撤销“${batch.fileName}”的全部 ${batch.rowCount} 条记录，保留原记录与审计。请填写原因：`, '撤销导入批次', {
    inputType: 'textarea', confirmButtonText: '确认撤销整批', cancelButtonText: '取消',
    inputValidator: value => !!value?.trim() && value.trim().length <= 500 || '请填写 1 至 500 字的原因',
  }).catch(() => null)
  if (!answer) return
  voiding.value = true
  try { await voidTraceImportBatch(batch.id, answer.value.trim()); preview.value = null; emit('changed'); ElMessage.success('已撤销，记录和原因已保留') }
  catch { /* 统一请求提示 */ } finally { voiding.value = false; await loadBatches() }
}
</script>

<style scoped>
.import-guide { padding: 12px 16px; background: #f3f7fb; border-radius: 8px; line-height: 1.7; }
.import-guide p { margin: 6px 0; }
.controls { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; margin: 14px 0; }
.controls label { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
input { max-width: 100%; }
.preview { margin: 18px 0; }
.preview .el-checkbox { height: auto; margin-top: 14px; white-space: normal; }
.preview :deep(.el-checkbox__label) { white-space: normal; }
.error { color: #b74141; }
.batches article { border-top: 1px solid #e0e7ef; padding: 10px 0; overflow-wrap: anywhere; }
.batches article p { margin: 6px 0; }
small { color: #61768a; }
</style>
