<template>
  <el-card class="panel" shadow="never">
    <div class="page-head">
      <div>
        <h2>申领备案</h2>
        <p>所有登录员工都可以发起用品申领。提交后走本地模拟飞书审批：管理员初审 → 采购复核 → 抄送仓管，终审通过后才扣减库存。</p>
      </div>
      <el-button type="primary" @click="openCreate">发起申领</el-button>
    </div>

    <el-form class="filter" :inline="true" @submit.prevent="search">
      <el-form-item label="申领人">
        <el-input v-model="query.applicantName" clearable placeholder="姓名" style="width: 160px" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </el-form-item>
    </el-form>

    <ExportTable v-loading="loading" :data="rows" stripe export-name="申领备案">
      <el-table-column prop="applyNo" label="单号" min-width="180" />
      <el-table-column label="申领人" min-width="110">
        <template #default="{ row }">{{ row.applicantName || '—' }}</template>
      </el-table-column>
      <el-table-column prop="purpose" label="用途" min-width="180" show-overflow-tooltip>
        <template #default="{ row }">{{ row.purpose || '—' }}</template>
      </el-table-column>
      <el-table-column label="审批状态" min-width="190">
        <template #default="{ row }">
          <div class="status-cell">
            <el-tag :type="statusTag(row)" effect="plain" size="small">{{ statusLabel(row) }}</el-tag>
            <small v-if="row.approvalStatus === 'PENDING' && row.flow">
              {{ row.flow.currentStepName }} · 第 {{ row.flow.currentStep }}/{{ row.flow.totalSteps }} 步
            </small>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="时间" min-width="170">
        <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="230" fixed="right">
        <template #default="{ row }">
          <el-button
            v-if="row.approvalStatus === 'PENDING' && row.flow?.actionable"
            link
            type="success"
            @click="review(row, 'APPROVED')"
          >通过</el-button>
          <el-button
            v-if="row.approvalStatus === 'PENDING' && row.flow?.actionable"
            link
            type="danger"
            @click="review(row, 'REJECTED')"
          >退回</el-button>
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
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

  <el-dialog v-model="createVisible" title="发起申领" width="720px" destroy-on-close>
    <el-alert
      class="flow-alert"
      type="info"
      :closable="false"
      show-icon
      title="提交后进入本地模拟飞书审批"
      description="管理员初审 → 采购复核；最后一个节点通过后才扣减库存并抄送仓管，退回不会扣库存。"
    />
    <el-form label-width="72px">
      <el-form-item label="用途">
        <el-input v-model="purpose" maxlength="255" placeholder="例如：冷菜间日常领用" />
      </el-form-item>
    </el-form>
    <ExportTable :data="lines" border>
      <el-table-column label="用品" min-width="260">
        <template #default="{ row, $index }">
          <el-select v-model="row.itemId" filterable placeholder="选择用品" style="width: 100%">
            <el-option
              v-for="item in optionsFor($index)"
              :key="item.id"
              :label="itemLabel(item)"
              :value="item.id"
            />
          </el-select>
        </template>
      </el-table-column>
      <el-table-column label="数量" width="180">
        <template #default="{ row }">
          <el-input-number v-model="row.applyQty" :min="0.001" :precision="3" :step="1" controls-position="right" />
        </template>
      </el-table-column>
      <el-table-column label="" width="80">
        <template #default="{ $index }">
          <el-button link type="danger" :disabled="lines.length === 1" @click="lines.splice($index, 1)">移除</el-button>
        </template>
      </el-table-column>
    </ExportTable>
    <el-button class="add-line" @click="lines.push({ itemId: null, applyQty: 1 })">添加一行</el-button>
    <template #footer>
      <el-button @click="createVisible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">提交审批</el-button>
    </template>
  </el-dialog>

  <el-drawer v-model="detailVisible" title="申领详情" size="620px">
    <template v-if="detail">
      <dl class="meta">
        <div><dt>单号</dt><dd>{{ detail.applyNo }}</dd></div>
        <div><dt>申领人</dt><dd>{{ detail.applicantName || '—' }}</dd></div>
        <div><dt>提交时间</dt><dd>{{ formatTime(detail.createTime) }}</dd></div>
        <div><dt>审批状态</dt><dd>{{ statusLabel(detail) }}</dd></div>
        <div><dt>用途</dt><dd>{{ detail.purpose || '—' }}</dd></div>
        <div><dt>最近处理人</dt><dd>{{ detail.approvedBy || '—' }}</dd></div>
        <div><dt>最近处理时间</dt><dd>{{ detail.approvedAt ? formatTime(detail.approvedAt) : '—' }}</dd></div>
        <div><dt>最近意见</dt><dd>{{ detail.reviewRemark || '—' }}</dd></div>
      </dl>

      <section v-if="detail.flow" class="flow-section">
        <div class="flow-head">
          <h4>本地模拟飞书审批</h4>
          <span>流程号 {{ detail.flow.id.slice(-8) }}</span>
        </div>
        <ApprovalSteps
          :flow="detail.flow"
          :my-account-id="myAccountId"
          @read-cc="markCcRead"
        />
      </section>
      <el-alert
        v-else-if="detail.approvalStatus === 'PENDING'"
        type="warning"
        :closable="false"
        show-icon
        title="这张历史申领单没有审批流程记录，请重新发起申领。"
      />

      <h4 class="lines-title">申领明细</h4>
    <ExportTable :data="detail.lines || []" stripe :export-name="`申领明细-${detail.applyNo || ''}`">
        <el-table-column prop="itemName" label="用品" min-width="160" />
        <el-table-column prop="unit" label="单位" width="80" />
        <el-table-column label="数量" width="100" align="right">
          <template #default="{ row }"><span class="num">{{ formatQty(row.applyQty) }}</span></template>
        </el-table-column>
      </ExportTable>
    </template>
  </el-drawer>
</template>

<script setup lang="ts">
import { exportablePage } from '@/utils/listExport'
import ExportTable from '@/components/ExportTable.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import ApprovalSteps from '../components/ApprovalSteps.vue'
import {
  createApply,
  getApply,
  pageApplies,
  pageStocks,
  readInventoryApprovalCc,
  reviewApply,
} from '@/api/inventory'
import type { ApprovalCc, ApplyOrder, InvItem } from '@/types/api'
import { formatQty, formatTime } from '@/utils/format'
import { useUserStore } from '@/stores/user'

interface DraftLine {
  itemId: number | null
  applyQty: number
}

const currentUser = useUserStore()
const myAccountId = computed(() => currentUser.userInfo?.id || 0)
const loading = ref(false)
const saving = ref(false)
const rows = ref<ApplyOrder[]>([])
const total = ref(0)
const items = ref<InvItem[]>([])
const query = reactive({ pageNum: 1, pageSize: 10, applicantName: '' })
const createVisible = ref(false)
const purpose = ref('')
const lines = ref<DraftLine[]>([])
const detailVisible = ref(false)
const detail = ref<ApplyOrder | null>(null)

function statusLabel(row: ApplyOrder) {
  if (row.approvalStatus === 'APPROVED') return '审批通过'
  if (row.approvalStatus === 'REJECTED') return '已退回'
  if (row.flow?.currentStepName) return row.flow.currentStepName
  return '待审批'
}

function statusTag(row: ApplyOrder): 'success' | 'danger' | 'warning' | 'info' {
  if (row.approvalStatus === 'APPROVED') return 'success'
  if (row.approvalStatus === 'REJECTED') return 'danger'
  return row.flow ? 'warning' : 'info'
}

function itemLabel(item: InvItem) {
  return `${item.itemName}（库存 ${formatQty(item.quantity)} ${item.unit || ''}）`
}

function optionsFor(index: number) {
  const used = new Set(lines.value.map((line, i) => (i === index ? null : line.itemId)))
  return items.value.filter((item) => !used.has(item.id))
}

async function loadItems() {
  const all: InvItem[] = []
  let pageNum = 1
  while (true) {
    const page = await pageStocks({ pageNum, pageSize: 200 })
    const batch = page.rows || []
    all.push(...batch)
    if (!batch.length || all.length >= Number(page.total || 0)) break
    pageNum += 1
  }
  items.value = all.filter((item) => item.status !== 0)
}

async function load() {
  loading.value = true
  try {
    const page = await exportablePage(pageApplies, {
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      applicantName: query.applicantName.trim() || undefined,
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
  query.applicantName = ''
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
  purpose.value = ''
  lines.value = [{ itemId: null, applyQty: 1 }]
  createVisible.value = true
  try {
    await loadItems()
  } catch {
    items.value = []
  }
}

async function submit() {
  const picked = lines.value.filter((line) => line.itemId)
  if (!picked.length) {
    ElMessage.warning('请至少选择一种用品')
    return
  }
  if (picked.some((line) => !line.applyQty || line.applyQty <= 0)) {
    ElMessage.warning('申领数量必须大于 0')
    return
  }
  saving.value = true
  try {
    await createApply({
      purpose: purpose.value.trim() || undefined,
      lines: picked.map((line) => ({ itemId: line.itemId as number, applyQty: line.applyQty })),
    })
    ElMessage.success('申领已提交，进入管理员初审')
    createVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function review(row: ApplyOrder, decision: 'APPROVED' | 'REJECTED') {
  let remark = ''
  if (decision === 'REJECTED') {
    const result = await ElMessageBox.prompt('请填写退回原因', '退回用品申领', {
      inputType: 'textarea',
      inputValidator: value => !!value?.trim() || '请填写退回原因',
    }).catch(() => null)
    if (!result?.value.trim()) return
    remark = result.value.trim()
  } else {
    const result = await ElMessageBox.prompt('可填写审批意见', '通过当前审批节点', {
      inputType: 'textarea',
    }).catch(() => null)
    if (!result) return
    remark = result.value.trim()
  }
  const updated = await reviewApply(row.id, decision, remark)
  if (updated.approvalStatus === 'APPROVED') {
    ElMessage.success('终审通过，库存已扣减')
  } else if (updated.approvalStatus === 'REJECTED') {
    ElMessage.success('已退回，库存未变动')
  } else {
    ElMessage.success(`当前节点已通过，进入${updated.flow?.currentStepName || '下一节点'}`)
  }
  await load()
}

async function openDetail(row: ApplyOrder) {
  detail.value = await getApply(row.id)
  detailVisible.value = true
}

async function markCcRead(cc: ApprovalCc) {
  if (!detail.value) return
  await readInventoryApprovalCc(cc.id)
  detail.value = await getApply(detail.value.id)
  ElMessage.success('已标记为已读')
}

onMounted(load)
</script>

<style scoped>
.page-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 12px;
}
.page-head h2 {
  margin: 0;
  color: #1d2b3a;
  font-size: 20px;
}
.page-head p {
  margin: 8px 0 0;
  color: #667b90;
  line-height: 1.7;
  font-size: 13px;
}
.status-cell {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}
.status-cell small {
  color: #667b90;
  font-size: 12px;
}
.flow-alert {
  margin-bottom: 16px;
}
.add-line {
  margin-top: 12px;
}
.meta {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px 20px;
  margin: 0 0 16px;
}
.meta div {
  min-width: 0;
}
.meta dt {
  color: #667b90;
  font-size: 12px;
}
.meta dd {
  margin: 4px 0 0;
  color: #1d2b3a;
  overflow-wrap: anywhere;
}
.flow-section {
  margin: 4px 0 18px;
  padding: 14px;
  border: 1px solid #e3eaf2;
  border-radius: 8px;
  background: #fbfdff;
}
.flow-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.flow-head h4,
.lines-title {
  margin: 0;
  color: #243e58;
}
.flow-head span {
  color: #667b90;
  font-size: 12px;
}
.lines-title {
  margin-bottom: 10px;
}
@media (max-width: 600px) {
  .page-head {
    align-items: flex-start;
    flex-direction: column;
  }
  .meta {
    grid-template-columns: 1fr;
  }
}
</style>
