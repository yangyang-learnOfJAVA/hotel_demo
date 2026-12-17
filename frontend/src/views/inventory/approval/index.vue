<template>
  <div v-loading="loading && !board" class="approval-page">
    <div class="heading">
      <div>
        <p class="eyebrow">库存申领 · 本地模拟飞书审批</p>
        <h1>用品审批</h1>
        <p>{{ description }}</p>
      </div>
      <div class="heading-actions">
        <el-radio-group v-model="typeFilter">
          <el-radio-button value="ALL">全部</el-radio-button>
          <el-radio-button value="APPLY">用品申领</el-radio-button>
          <el-radio-button value="STOCK_EDIT">库存修改</el-radio-button>
        </el-radio-group>
        <el-button :loading="loading" @click="refresh()">刷新</el-button>
      </div>
    </div>

    <div v-if="board" class="summary">
      <div class="summary-item">
        <span>当前节点待你处理</span>
        <strong>{{ actionableCount }}<small>条</small></strong>
      </div>
      <div class="summary-item">
        <span>进行中</span>
        <strong>{{ pendingCount }}<small>条</small></strong>
      </div>
      <div class="summary-note">
        <b>审批规则</b>
        <span>管理员初审 → 采购复核 → 抄送仓管。终审通过后，申领才扣减库存，贵重用品修改才生效；退回不改变库存。当前登录：{{ board.accountName }}（{{ board.accountRoleName || board.role }}）。</span>
      </div>
    </div>

    <el-empty v-if="!loading && !filteredFlows.length"
      :description="visibleFlows.length ? '当前筛选条件没有匹配的用品审批' : emptyText" />

    <div class="toolbar">
      <el-input v-model="searchText" clearable placeholder="搜索申请人、单号、事项或原因" style="max-width:320px" />
      <el-select v-model="searchStatus" clearable placeholder="全部状态" style="width:160px">
        <el-option label="审批中" value="pending" /><el-option label="审批通过" value="approved" /><el-option label="已退回" value="rejected" />
      </el-select>
      <el-checkbox v-model="onlyActionable">只看待我处理</el-checkbox>
      <el-button link @click="resetApprovalFilters">清空筛选</el-button>
      <span class="result-count">筛选出 {{ filteredFlows.length }} 条</span>
    </div>
    <ExportTable :data="filteredFlows" stripe export-name="用品审批列表">
      <el-table-column label="业务类型" width="110">
        <template #default="{ row }">{{ businessTypeText(row) }}</template>
      </el-table-column>
      <el-table-column prop="bizNo" label="单号" min-width="150" />
      <el-table-column prop="title" label="事项" min-width="140" show-overflow-tooltip />
      <el-table-column prop="reason" label="原因 / 用途" min-width="160" show-overflow-tooltip>
        <template #default="{ row }">{{ row.reason || '—' }}</template>
      </el-table-column>
      <el-table-column prop="applicantName" label="申请人" width="110" />
      <el-table-column label="提交时间" width="150">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="当前节点" width="130">
        <template #default="{ row }">{{ row.currentStepName || '—' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">{{ flowStatusText(row.status) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="120" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">{{ row.actionable ? '处理审批' : '查看详情' }}</el-button>
        </template>
      </el-table-column>
    </ExportTable>
    <el-dialog v-model="detailOpen" title="审批详情" width="min(900px, 96vw)" destroy-on-close>
    <section v-for="flow in visibleFlows.filter(item => item.id === detailId)" :key="flow.id" class="flow-card">
      <header class="flow-head">
        <div class="flow-title">
          <span class="biz-tag" :class="flow.businessType === 'APPLY' ? 'apply' : 'edit'">
            {{ flow.businessTypeName }}
          </span>
          <b>{{ flow.title }}</b>
          <span class="pill" :class="flow.status">{{ flowStatusText(flow.status) }}</span>
        </div>
        <div class="meta">
          <span>{{ flow.applicantName }} 提交</span>
          <span>单号 {{ flow.bizNo }}</span>
          <span>提交 {{ formatTime(flow.createdAt) }}</span>
          <span>流程号 {{ flow.id.slice(-8) }}</span>
        </div>
      </header>

      <div v-if="flow.reason" class="reason">
        <b>{{ reasonLabel(flow) }}</b>
        <span>{{ flow.reason }}</span>
      </div>

      <ul v-if="flow.details?.length" class="detail-list">
        <li v-for="(line, index) in flow.details" :key="index">{{ line }}</li>
      </ul>

      <ApprovalSteps
        :flow="flow"
        show-actions
        :my-account-id="board?.accountId || 0"
        @approve="openAction($event, 'approve')"
        @reject="openAction($event, 'reject')"
        @read-cc="markRead"
      />
    </section>
    </el-dialog>

    <el-dialog
      v-model="actionOpen"
      :title="actionType === 'approve' ? '通过当前审批节点' : '退回用品审批'"
      width="min(480px, 94vw)"
    >
      <p v-if="actionFlow" class="dialog-context">
        {{ actionFlow.businessTypeName }} · {{ actionFlow.applicantName }} · {{ actionFlow.title }}
      </p>
      <p class="dialog-hint">{{ actionHint }}</p>
      <el-input
        v-model="actionComment"
        type="textarea"
        :rows="4"
        maxlength="500"
        show-word-limit
        :placeholder="actionType === 'approve' ? '审批意见（选填）' : '退回原因（必填）'"
      />
      <template #footer>
        <el-button @click="actionOpen = false">取消</el-button>
        <el-button
          :type="actionType === 'approve' ? 'primary' : 'danger'"
          :loading="actionBusy"
          :disabled="actionType === 'reject' && !actionComment.trim()"
          @click="confirmAction"
        >
          {{ actionType === 'approve' ? '确认通过' : '确认退回' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import ExportTable from '@/components/ExportTable.vue'
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import ApprovalSteps from '../components/ApprovalSteps.vue'
import {
  approveInventoryFlow,
  fetchInventoryApprovalBoard,
  readInventoryApprovalCc,
  rejectInventoryFlow,
} from '@/api/inventory'
import type { ApprovalBoard, ApprovalCc, ApprovalFlow } from '@/types/api'
import { formatTime } from '@/utils/format'

const board = ref<ApprovalBoard | null>(null)
const loading = ref(false)
const typeFilter = ref<'ALL' | 'APPLY' | 'STOCK_EDIT'>('ALL')
const actionOpen = ref(false)
const actionType = ref<'approve' | 'reject'>('approve')
const actionFlow = ref<ApprovalFlow | null>(null)
const actionComment = ref('')
const actionBusy = ref(false)

const visibleFlows = computed(() => (board.value?.flows ?? []).filter(
  flow => typeFilter.value === 'ALL' || flow.businessType === typeFilter.value,
))
const detailOpen = ref(false)
const detailId = ref('')
const searchText = ref('')
const searchStatus = ref('')
const onlyActionable = ref(false)
const filteredFlows = computed(() => visibleFlows.value.filter(flow =>
  (!searchStatus.value || flow.status === searchStatus.value) &&
  (!onlyActionable.value || flow.actionable) &&
  [flow.applicantName, flow.bizNo, flow.title, flow.reason, flow.businessTypeName]
    .join(' ').toLowerCase().includes(searchText.value.trim().toLowerCase())
))
const actionableCount = computed(() => filteredFlows.value.filter(flow => flow.actionable).length)
const pendingCount = computed(() => filteredFlows.value.filter(flow => flow.status === 'pending').length)

const description = computed(() => {
  if (board.value?.role === 'ADMIN') {
    return '处理管理员初审节点。通过后转采购复核；终审通过后才扣减库存或应用用品修改，并抄送仓管。'
  }
  if (board.value?.role === 'BUYER') {
    return '处理采购复核节点。管理员初审通过的流程会在这里等待终审；终审通过后才会生效并抄送仓管。'
  }
  if (board.value?.role === 'WAREHOUSE') {
    return '查看终审通过后抄送给你的用品审批，并标记抄送已读；退回或未完成的流程不会改变库存。'
  }
  return '这里显示你发起的用品申领、库存修改和当前审批进度。'
})

const emptyText = computed(() => {
  if (typeFilter.value === 'APPLY') return '没有可查看的用品申领审批'
  if (typeFilter.value === 'STOCK_EDIT') return '没有可查看的库存修改审批'
  return board.value?.role === 'ADMIN' || board.value?.role === 'BUYER'
    ? '当前没有需要查看的用品审批' : '暂无用品审批记录'
})

const actionHint = computed(() => {
  if (actionType.value === 'reject') return '退回后流程结束，本次申领或修改不会生效；库存不变，申请人可重新发起。'
  if (actionFlow.value?.businessType === 'STOCK_EDIT') {
    return '通过后转到下一节点；最后一个节点通过后才会应用这次贵重用品修改并抄送仓管。'
  }
  return '通过后转到下一节点；最后一个节点通过后才会扣减库存并抄送仓管。'
})

function flowStatusText(status: string) {
  if (status === 'approved') return '审批通过'
  if (status === 'rejected') return '已退回'
  return '审批中'
}

function businessTypeText(flow: ApprovalFlow) {
  return flow.businessTypeName || (flow.businessType === 'APPLY' ? '用品申领' : '库存修改')
}

function openDetail(flow: ApprovalFlow) {
  detailId.value = flow.id
  detailOpen.value = true
}

function resetApprovalFilters() {
  searchText.value = ''
  searchStatus.value = ''
  onlyActionable.value = false
}

function reasonLabel(flow: ApprovalFlow) {
  return flow.businessType === 'STOCK_EDIT' ? '修改原因' : '申领用途'
}

async function refresh() {
  loading.value = true
  try {
    board.value = await fetchInventoryApprovalBoard()
  } finally {
    loading.value = false
  }
}

function openAction(flow: ApprovalFlow, type: 'approve' | 'reject') {
  actionFlow.value = flow
  actionType.value = type
  actionComment.value = ''
  actionOpen.value = true
}

async function confirmAction() {
  if (!actionFlow.value) return
  if (actionType.value === 'reject' && !actionComment.value.trim()) {
    ElMessage.warning('退回必须填写原因')
    return
  }
  actionBusy.value = true
  try {
    const result = actionType.value === 'approve'
      ? await approveInventoryFlow(actionFlow.value.id, actionComment.value.trim())
      : await rejectInventoryFlow(actionFlow.value.id, actionComment.value.trim())
    board.value = result
    ElMessage.success(actionType.value === 'approve' ? '当前节点已通过' : '已退回，本次未生效')
    actionOpen.value = false
    actionFlow.value = null
    actionComment.value = ''
  } catch {
    /* 请求拦截器已提示 */
  } finally {
    actionBusy.value = false
  }
}

async function markRead(cc: ApprovalCc) {
  try {
    board.value = await readInventoryApprovalCc(cc.id)
    ElMessage.success('已标记为已读')
  } catch {
    /* 请求拦截器已提示 */
  }
}

onMounted(refresh)
</script>

<style scoped>
.approval-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-height: 240px;
}
.heading, .heading-actions, .flow-title, .flow-head, .meta {
  display: flex;
  gap: 12px;
}
.heading {
  justify-content: space-between;
  align-items: flex-end;
}
.heading h1 {
  margin: 4px 0 0;
  font-size: 26px;
  color: #1d2b3a;
}
.heading p {
  margin: 8px 0 0;
  color: #516579;
  line-height: 1.7;
}
.eyebrow {
  margin: 0 !important;
  color: #667b90 !important;
  font-size: 13px;
}
.heading-actions {
  align-items: flex-end;
  flex-direction: column;
  flex-shrink: 0;
}
.toolbar { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
.result-count { margin-left: auto; color: #667b90; font-size: 13px; }
.summary {
  display: grid;
  grid-template-columns: 170px 170px minmax(0, 1fr);
  gap: 12px;
  align-items: stretch;
}
.summary-item, .summary-note, .flow-card {
  background: #fff;
  border: 1px solid #dde4eb;
  border-radius: 12px;
}
.summary-item {
  display: flex;
  flex-direction: column;
  padding: 14px 16px;
}
.summary-item span {
  color: #667b90;
  font-size: 12px;
}
.summary-item strong {
  margin-top: 4px;
  color: #243e58;
  font-size: 26px;
}
.summary-item small {
  margin-left: 4px;
  font-size: 12px;
  font-weight: 400;
  color: #667b90;
}
.summary-note {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 14px 16px;
  background: #fff8ee;
  border-color: #efd4af;
}
.summary-note b {
  color: #8d4e15;
}
.summary-note span {
  color: #6e5a43;
  font-size: 12px;
  line-height: 1.6;
}
.flow-card {
  padding: 18px;
}
.flow-head {
  display: block;
}
.flow-title {
  align-items: center;
  flex-wrap: wrap;
}
.flow-title b {
  color: #1d2b3a;
  font-size: 17px;
}
.meta {
  margin-top: 8px;
  flex-wrap: wrap;
  color: #667b90;
  font-size: 12px;
  column-gap: 16px;
  row-gap: 4px;
}
.biz-tag {
  padding: 3px 8px;
  border-radius: 5px;
  font-size: 12px;
  font-weight: 700;
}
.biz-tag.apply {
  background: #edf2ff;
  color: #4d5ca8;
}
.biz-tag.edit {
  background: #fdf1e3;
  color: #985824;
}
.pill {
  padding: 3px 8px;
  border-radius: 99px;
  font-size: 12px;
  white-space: nowrap;
}
.pill.pending {
  background: #edf0ff;
  color: #4d5ca8;
}
.pill.approved {
  background: #edf5ed;
  color: #2f7d4a;
}
.pill.rejected {
  background: #fbefec;
  color: #b75f4b;
}
.reason {
  display: flex;
  gap: 10px;
  margin: 14px 0 0;
  padding: 10px 12px;
  border-radius: 8px;
  background: #fff8ee;
  color: #6e5a43;
  line-height: 1.6;
}
.reason b {
  flex-shrink: 0;
  color: #8d4e15;
}
.detail-list {
  margin: 12px 0 0;
  padding: 12px 16px 12px 32px;
  border: 1px solid #e6edf4;
  border-radius: 8px;
  color: #243e58;
  line-height: 1.8;
  background: #fbfdff;
}
.dialog-context {
  margin: 0;
  color: #516579;
  line-height: 1.7;
}
.dialog-hint {
  color: #667b90;
  font-size: 13px;
  line-height: 1.6;
}
@media (max-width: 900px) {
  .heading {
    align-items: flex-start;
    flex-direction: column;
  }
  .heading-actions {
    align-items: flex-start;
  }
  .summary {
    grid-template-columns: 1fr 1fr;
  }
  .summary-note {
    grid-column: 1 / -1;
  }
}
@media (max-width: 600px) {
  .summary {
    grid-template-columns: 1fr;
  }
  .summary-note {
    grid-column: auto;
  }
  .flow-head {
    display: block;
  }
}
</style>
