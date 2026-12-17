<template>
  <div v-loading="loading && !data" class="emergency-page">
    <div class="heading">
      <div>
        <p class="eyebrow">采购请配 · 紧急审批</p>
        <h1>{{ heading }}</h1>
        <p>{{ description }}</p>
      </div>
      <div class="heading-actions">
        <span class="live">{{ live ? '实时同步' : '定时刷新' }} · {{ updatedText }}</span>
        <el-date-picker v-model="dateFilter" type="date" value-format="YYYY-MM-DD" placeholder="全部业务日期" aria-label="业务日期" />
        <el-button @click="refresh()">刷新</el-button>
      </div>
    </div>

    <div class="summary">
      <div class="summary-item">
        <span>当前节点待你处理</span>
        <strong>{{ actionableCount }}<small>条</small></strong>
      </div>
      <div class="summary-item">
        <span>{{ role === 'warehouse' ? '已抄送给我' : '正在进行' }}</span>
        <strong>{{ role === 'warehouse' ? filteredFlows.length : pendingCount }}<small>条</small></strong>
      </div>
    </div>

    <el-empty v-if="!loading && !filteredFlows.length"
      :description="visibleFlows.length ? '当前筛选条件没有匹配的紧急审批' : emptyText" />

    <div class="toolbar">
      <el-input v-model="searchText" clearable placeholder="搜索申请人、单号、食材、部门或原因" style="max-width:320px" />
      <el-select v-model="searchStatus" clearable placeholder="全部状态" style="width:160px">
        <el-option label="审批中" value="pending" /><el-option label="审批通过" value="approved" /><el-option label="已退回" value="rejected" />
      </el-select>
      <el-select v-model="searchNode" clearable placeholder="全部当前节点" style="width:160px">
        <el-option v-for="node in nodeOptions" :key="node" :label="node" :value="node" />
      </el-select>
      <el-checkbox v-model="onlyActionable">只看待我处理</el-checkbox>
      <el-button link @click="resetFlowFilters">清空筛选</el-button>
      <span class="result-count">筛选出 {{ filteredFlows.length }} 条</span>
    </div>
    <ExportTable :data="filteredFlows" stripe :export-name="`紧急审批-${dateFilter || '全部日期'}`">
      <el-table-column label="申报食材" min-width="150"><template #default="{ row }">{{ flowTitle(row) }}</template></el-table-column>
      <el-table-column prop="reason" label="紧急原因" min-width="180" show-overflow-tooltip>
        <template #default="{ row }">{{ row.reason || '—' }}</template>
      </el-table-column>
      <el-table-column prop="date" label="业务日期" width="110" />
      <el-table-column prop="department" label="部门" width="110" />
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
          <span class="urgent-tag">紧急</span>
          <b>{{ flowTitle(flow) }}</b>
          <span class="pill" :class="flow.status">{{ flowStatusText(flow.status) }}</span>
        </div>
        <div class="meta">
          <span>{{ flow.date }} · {{ flow.department }} · {{ flow.applicantName }}</span>
          <span>提交 {{ formatTime(flow.createdAt) }}</span>
          <span>流程号 {{ flow.id.slice(-8) }}</span>
        </div>
      </header>

      <div class="reason"><b>紧急原因</b><span>{{ flow.reason }}</span></div>

      <ExportTable :data="flow.items" size="small" class="items" export-name="紧急审批食材明细">
        <el-table-column type="index" label="序号" width="64" />
        <el-table-column prop="category" label="类别" width="100" />
        <el-table-column prop="itemName" label="食材" min-width="150" />
        <el-table-column prop="quantity" label="数量" width="90" />
        <el-table-column prop="unit" label="单位" width="80" />
        <el-table-column label="备注" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.note || '—' }}</template>
        </el-table-column>
      </ExportTable>

      <div class="steps">
        <div class="step-line">
          <span class="dot done">✓</span>
          <div class="step-copy">
            <b>申请人提交 <span class="role">发起节点</span></b>
            <small>{{ flow.applicantName }} · {{ formatTime(flow.createdAt) }}</small>
            <p v-if="flow.status === 'rejected'" class="reject-hint">流程已退回，申请人可在申报记录中修改后重新提交。</p>
          </div>
        </div>
        <div v-for="step in flow.steps" :key="step.id" class="step-line">
          <span class="dot" :class="step.status">{{ step.status === 'pending' ? step.stepNo : step.status === 'approved' ? '✓' : '×' }}</span>
          <div class="step-copy">
            <b>{{ step.nodeName }} <span class="role">{{ step.approverRoleName }}节点</span></b>
            <small v-if="step.status === 'pending'">等待 {{ step.approverRoleName }}审批</small>
            <small v-else>{{ step.approverName || step.approverRoleName }} · {{ formatTime(step.actedAt) }} · {{ stepStatusText(step.status) }}</small>
            <p v-if="step.comment">{{ step.comment }}</p>
          </div>
          <div v-if="step.actionable" class="step-actions">
            <el-button type="primary" @click="openAction(flow, 'approve')">通过</el-button>
            <el-button type="danger" plain @click="openAction(flow, 'reject')">退回</el-button>
          </div>
        </div>
        <div v-if="flow.status === 'approved'" class="step-line">
          <span class="dot approved">✓</span>
          <div class="step-copy">
            <b>抄送仓管 <span class="role">抄送节点</span></b>
            <small v-if="flow.ccs.length">已抄送 {{ flow.ccs.map(cc => cc.recipientName).join('、') }}</small>
            <small v-else>当前没有可接收抄送的启用仓管账号</small>
          </div>
        </div>
      </div>

      <div v-if="flow.ccs.length" class="cc-row">
        <span>抄送：</span>
        <span v-for="cc in flow.ccs" :key="cc.id" class="cc-name" :class="{ mine: isMine(cc) }">
          {{ cc.recipientName }} <em>{{ cc.readAt ? '已读' : '未读' }}</em>
        </span>
        <el-button v-if="myUnreadCc(flow)" link type="primary" :loading="ccBusyId === myUnreadCc(flow)?.id"
          @click="markRead(flow)">标记已读</el-button>
      </div>
    </section>
    </el-dialog>

    <el-dialog v-model="actionOpen" :title="actionType === 'approve' ? '通过当前审批节点' : '退回紧急申报'"
      width="min(480px, 94vw)">
      <p v-if="actionFlow" class="dialog-context">
        {{ actionFlow.department }} · {{ actionFlow.applicantName }} · {{ flowTitle(actionFlow) }}
      </p>
      <p class="dialog-hint">
        {{ actionType === 'approve'
          ? '通过后流转到下一节点；最后一个节点通过后，紧急食材会进入采购总表并抄送仓管。'
          : '退回后流程结束，原申报人可修改并重新提交；退还原因会保留在审批记录中。' }}
      </p>
      <el-input v-model="actionComment" type="textarea" :rows="4" maxlength="500" show-word-limit
        :placeholder="actionType === 'approve' ? '审批意见（选填）' : '退回原因（必填）'" />
      <template #footer>
        <el-button @click="actionOpen = false">取消</el-button>
        <el-button :type="actionType === 'approve' ? 'primary' : 'danger'" :loading="actionBusy"
          :disabled="actionType === 'reject' && !actionComment.trim()" @click="confirmAction">
          {{ actionType === 'approve' ? '确认通过' : '确认退回' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import ExportTable from '@/components/ExportTable.vue'
import { subscribeKitchen } from '@/api/kitchenEvents'
import {
  approveEmergency,
  fetchEmergencyBoard,
  readEmergencyCc,
  rejectEmergency,
  type EmergencyBoard,
  type EmergencyCc,
  type EmergencyFlow,
} from '@/api/purchase'
import { useRoute } from 'vue-router'
import { formatTime } from '@/utils/format'
import { ElMessage } from 'element-plus'
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'

const route = useRoute()
const dateFilter = ref(typeof route.query.date === 'string' ? route.query.date : '')
const data = ref<EmergencyBoard | null>(null)
const visibleFlows = computed(() => (data.value?.flows ?? []).filter(flow => !dateFilter.value || flow.date === dateFilter.value))
const loading = ref(false)
const live = ref(false)
const actionOpen = ref(false)
const actionType = ref<'approve' | 'reject'>('approve')
const actionFlow = ref<EmergencyFlow | null>(null)
const actionComment = ref('')
const actionBusy = ref(false)
const ccBusyId = ref<number | null>(null)
let unsubscribe: (() => void) | undefined
let polling = false
let queued = false

const role = computed(() => data.value?.role ?? '')
const accountId = computed(() => Number(data.value?.currentAccount.id || 0))
const detailOpen = ref(false)
const detailId = ref('')
const searchText = ref('')
const searchStatus = ref('')
const searchNode = ref('')
const onlyActionable = ref(false)
const nodeOptions = computed(() => [...new Set((visibleFlows.value ?? [])
  .map(flow => flow.currentStepName).filter((value): value is string => !!value))])
const filteredFlows = computed(() => visibleFlows.value.filter(flow =>
  (!searchStatus.value || flow.status === searchStatus.value) &&
  (!searchNode.value || flow.currentStepName === searchNode.value) &&
  (!onlyActionable.value || flow.actionable) &&
  [flow.applicantName, flow.id, flow.department, flow.reason, flow.currentStepName,
    ...flow.items.map(item => [item.itemName, item.category, item.note].filter(Boolean).join(' '))]
    .join(' ').toLowerCase().includes(searchText.value.trim().toLowerCase())
))
const actionableCount = computed(() => filteredFlows.value.filter(flow => flow.actionable).length)
const pendingCount = computed(() => filteredFlows.value.filter(flow => flow.status === 'pending').length)
const heading = computed(() => {
  if (role.value === 'warehouse') return '紧急审批抄送'
  if (role.value === 'employee') return '我的紧急审批'
  return '紧急食材审批'
})
const description = computed(() => {
  if (role.value === 'admin') return '处理管理员初审节点；通过后流转至采购复核，终审完成自动抄送仓管。'
  if (role.value === 'buyer') return '这里只显示管理员初审已通过的紧急申报；采购复核通过后完成终审并抄送仓管。'
  if (role.value === 'employee') return '这里显示你在常规收集截止后提交的紧急食材及当前审批进度。'
  if (role.value === 'warehouse') return '这里显示终审通过后抄送给你的紧急食材，可查看节点并标记已读。'
  return ''
})
const emptyText = computed(() => {
  if (dateFilter.value) return '该业务日期没有可查看的紧急审批'
  if (role.value === 'buyer') return '管理员初审通过后，紧急申报会出现在这里'
  if (role.value === 'employee') return '你还没有提交过紧急申报'
  if (role.value === 'warehouse') return '暂无抄送给你的紧急审批'
  if (role.value === 'admin') return '当前没有需要查看的紧急审批'
  return '暂无紧急审批'
})
const updatedText = computed(() => data.value ? `数据时间 ${formatTime(data.value.serverNow)}` : '正在连接')

function flowTitle(flow: EmergencyFlow) {
  const first = flow.items[0]
  if (!first) return '紧急食材'
  return flow.items.length > 1 ? `${first.itemName} 等 ${flow.items.length} 项` : first.itemName
}

function flowStatusText(status: EmergencyFlow['status']) {
  if (status === 'approved') return '审批通过'
  if (status === 'rejected') return '已退回'
  return '审批中'
}

function openDetail(flow: EmergencyFlow) {
  detailId.value = flow.id
  detailOpen.value = true
}

function resetFlowFilters() {
  searchText.value = ''
  searchStatus.value = ''
  searchNode.value = ''
  onlyActionable.value = false
}

function stepStatusText(status: string) {
  if (status === 'approved') return '已通过'
  if (status === 'rejected') return '已退回'
  return '待处理'
}

function isMine(cc: EmergencyCc) {
  return role.value === 'warehouse' && cc.recipientId === accountId.value
}

function myUnreadCc(flow: EmergencyFlow) {
  return flow.ccs.find(cc => isMine(cc) && !cc.readAt)
}

async function refresh(silent = false) {
  if (polling) {
    queued = true
    return
  }
  polling = true
  if (!silent) loading.value = true
  try {
    data.value = await fetchEmergencyBoard()
  } catch {
    /* 拦截器已提示 */
  } finally {
    polling = false
    if (queued) {
      queued = false
      void refresh(true)
    }
    loading.value = false
  }
}

function openAction(flow: EmergencyFlow, type: 'approve' | 'reject') {
  actionFlow.value = flow
  actionType.value = type
  actionComment.value = ''
  actionOpen.value = true
}

async function confirmAction() {
  if (!actionFlow.value) return
  if (actionType.value === 'reject' && !actionComment.value.trim()) {
    return ElMessage.warning('退回必须填写原因')
  }
  actionBusy.value = true
  try {
    if (actionType.value === 'approve') {
      data.value = await approveEmergency(actionFlow.value.id, actionComment.value.trim())
      ElMessage.success('当前节点已通过')
    } else {
      data.value = await rejectEmergency(actionFlow.value.id, actionComment.value.trim())
      ElMessage.success('已退回，原申报人可修改后重新提交')
    }
    actionOpen.value = false
    actionFlow.value = null
    actionComment.value = ''
  } catch {
    /* 拦截器已提示 */
  } finally {
    actionBusy.value = false
  }
}

async function markRead(flow: EmergencyFlow) {
  const cc = myUnreadCc(flow)
  if (!cc) return
  ccBusyId.value = cc.id
  try {
    data.value = await readEmergencyCc(cc.id)
    ElMessage.success('已标记为已读')
  } catch {
    /* 拦截器已提示 */
  } finally {
    ccBusyId.value = null
  }
}

onMounted(async () => {
  unsubscribe = subscribeKitchen(() => void refresh(true), value => { live.value = value })
  await refresh()
})
onBeforeUnmount(() => unsubscribe?.())
</script>

<style scoped>
.emergency-page { display: flex; flex-direction: column; gap: 16px; min-height: 240px; }
.heading, .heading-actions, .flow-title, .flow-head, .meta, .cc-row, .step-line { display: flex; gap: 12px; align-items: center; }
.heading { justify-content: space-between; align-items: flex-end; }
.heading h1 { margin: 4px 0 0; font-size: 26px; color: #1d2b3a; }
.heading p { margin: 8px 0 0; color: #516579; line-height: 1.7; }
.eyebrow { margin: 0 !important; color: #667b90 !important; font-size: 13px; }
.heading-actions { align-items: flex-end; flex-direction: column; flex-shrink: 0; }
.live { color: #516579; font-size: 13px; }
.toolbar { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
.result-count { margin-left: auto; color: #667b90; font-size: 13px; }
.summary { display: grid; grid-template-columns: 170px 170px minmax(0, 1fr); gap: 12px; align-items: stretch; }
.summary-item, .simulation-note, .flow-card { background: #fff; border: 1px solid #dde4eb; border-radius: 12px; }
.summary-item { display: flex; flex-direction: column; padding: 14px 16px; }
.summary-item span { color: #667b90; font-size: 12px; }
.summary-item strong { margin-top: 4px; color: #243e58; font-size: 26px; }
.summary-item small { margin-left: 4px; font-size: 12px; font-weight: 400; color: #667b90; }
.simulation-note { display: flex; flex-direction: column; gap: 4px; padding: 14px 16px; background: #fff8ee; border-color: #efd4af; }
.simulation-note b { color: #8d4e15; }
.simulation-note span { color: #6e5a43; font-size: 12px; line-height: 1.6; }
.flow-card { padding: 18px; }
.flow-head { display: block; }
.flow-title b { color: #1d2b3a; font-size: 17px; }
.meta { margin-top: 8px; flex-wrap: wrap; color: #667b90; font-size: 12px; column-gap: 16px; row-gap: 4px; }
.urgent-tag { padding: 3px 8px; border-radius: 5px; background: #fff0dd; color: #a65718; font-size: 12px; font-weight: 700; }
.pill { padding: 3px 8px; border-radius: 99px; font-size: 12px; white-space: nowrap; }
.pill.pending { background: #edf0ff; color: #4d5ca8; }
.pill.approved { background: #edf5ed; color: #2f7d4a; }
.pill.rejected { background: #fbefec; color: #b75f4b; }
.reason { display: flex; gap: 10px; margin: 14px 0; padding: 10px 12px; border-radius: 8px; background: #fff8ee; color: #6e5a43; line-height: 1.6; }
.reason b { flex-shrink: 0; color: #8d4e15; }
.items { border: 1px solid #e6edf4; border-radius: 8px; }
.steps { margin-top: 16px; padding-left: 4px; }
.step-line { align-items: flex-start; position: relative; padding: 0 0 14px 0; border-left: 1px solid #dde5ed; margin-left: 15px; padding-left: 26px; }
.step-line:last-child { border-left-color: transparent; padding-bottom: 0; }
.dot { position: absolute; left: -15px; top: -2px; width: 29px; height: 29px; display: grid; place-items: center; border-radius: 50%; border: 1px solid #cbd8e5; background: #f5f8fb; color: #62788e; font-size: 13px; font-weight: 700; }
.dot.done { border-color: #bcdcc6; background: #eaf5ed; color: #2f7d4a; }
.dot.approved { border-color: #bcdcc6; background: #eaf5ed; color: #2f7d4a; }
.dot.rejected { border-color: #efc8bf; background: #fbefec; color: #b75f4b; }
.step-copy { flex: 1; min-width: 0; }
.step-copy b { color: #243e58; }
.step-copy small { display: block; margin-top: 4px; color: #667b90; }
.step-copy p { margin: 6px 0 0; color: #516579; line-height: 1.6; white-space: pre-wrap; overflow-wrap: anywhere; }
.step-copy .reject-hint { color: #b75f4b; }
.role { margin-left: 6px; padding: 1px 6px; border-radius: 4px; background: #edf2f8; color: #62788e; font-size: 11px; font-weight: 400; }
.step-actions { display: flex; gap: 4px; flex-shrink: 0; }
.cc-row { flex-wrap: wrap; padding-top: 12px; border-top: 1px solid #e6edf4; color: #667b90; font-size: 12px; }
.cc-name { padding: 2px 8px; border-radius: 99px; background: #f1f5f9; color: #516579; }
.cc-name.mine { background: #edf5ed; color: #2f7d4a; }
.cc-name em { margin-left: 4px; font-style: normal; }
.dialog-context { margin: 0; color: #516579; line-height: 1.7; }
.dialog-hint { color: #667b90; font-size: 13px; line-height: 1.6; }
@media (max-width: 900px) {
  .heading { align-items: flex-start; flex-direction: column; }
  .heading-actions { align-items: flex-start; }
  .summary { grid-template-columns: 1fr 1fr; }
  .simulation-note { grid-column: 1 / -1; }
}
@media (max-width: 600px) {
  .summary { grid-template-columns: 1fr; }
  .simulation-note { grid-column: auto; }
  .flow-head { display: block; }
  .flow-title { flex-wrap: wrap; }
  .step-line { padding-left: 21px; }
  .step-line { flex-wrap: wrap; }
  .step-actions { width: 100%; }
  .cc-row { align-items: flex-start; }
}
</style>
