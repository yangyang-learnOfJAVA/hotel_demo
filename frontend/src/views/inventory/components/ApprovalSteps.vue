<template>
  <div class="steps">
    <div class="step-line">
      <span class="dot done">✓</span>
      <div class="step-copy">
        <b>申请人提交 <span class="role">发起节点</span></b>
        <small>{{ flow.applicantName }} · {{ formatTime(flow.createdAt) }}</small>
      </div>
    </div>
    <div v-for="step in flow.steps" :key="step.id" class="step-line">
      <span class="dot" :class="step.status">
        {{ step.status === 'pending' ? step.stepNo : step.status === 'approved' ? '✓' : '×' }}
      </span>
      <div class="step-copy">
        <b>{{ step.nodeName }} <span class="role">{{ step.approverRoleName || step.approverRole }}节点</span></b>
        <small v-if="step.status === 'pending'">等待{{ step.approverRoleName || step.approverRole }}审批</small>
        <small v-else>
          {{ step.approverName || step.approverRoleName }} · {{ formatTime(step.actedAt) }} · {{ stepStatusText(step.status) }}
        </small>
        <p v-if="step.comment">{{ step.comment }}</p>
      </div>
      <div v-if="showActions && step.actionable" class="step-actions">
        <el-button type="primary" @click="emit('approve', flow)">通过</el-button>
        <el-button type="danger" plain @click="emit('reject', flow)">退回</el-button>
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
    <p v-if="flow.status === 'rejected'" class="reject-hint">流程已退回，本次未生效；可修改后重新发起。</p>
    <div v-if="flow.ccs.length" class="cc-row">
      <span>抄送：</span>
      <span
        v-for="cc in flow.ccs"
        :key="cc.id"
        class="cc-name"
        :class="{ mine: cc.recipientId === Number(myAccountId) }"
      >
        {{ cc.recipientName }} <em>{{ cc.readAt ? '已读' : '未读' }}</em>
      </span>
      <el-button v-if="unreadMine" link type="primary" @click="emit('readCc', unreadMine)">标记已读</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { ApprovalCc, ApprovalFlow } from '@/types/api'
import { formatTime } from '@/utils/format'

const props = withDefaults(defineProps<{
  flow: ApprovalFlow
  showActions?: boolean
  myAccountId?: number
}>(), {
  showActions: false,
  myAccountId: 0,
})

const emit = defineEmits<{
  (event: 'approve', flow: ApprovalFlow): void
  (event: 'reject', flow: ApprovalFlow): void
  (event: 'readCc', cc: ApprovalCc): void
}>()

const unreadMine = computed(() => props.flow.ccs?.find(
  cc => cc.recipientId === Number(props.myAccountId) && !cc.readAt,
))

function stepStatusText(status: string) {
  if (status === 'approved') return '已通过'
  if (status === 'rejected') return '已退回'
  return '待处理'
}
</script>

<style scoped>
.steps {
  margin-top: 16px;
  padding-left: 4px;
}
.step-line {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  position: relative;
  border-left: 1px solid #dde5ed;
  margin-left: 15px;
  padding: 0 0 14px 26px;
}
.step-line:last-of-type {
  padding-bottom: 0;
}
.dot {
  position: absolute;
  left: -15px;
  top: -2px;
  width: 29px;
  height: 29px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  border: 1px solid #cbd8e5;
  background: #f5f8fb;
  color: #62788e;
  font-size: 13px;
  font-weight: 700;
}
.dot.done,
.dot.approved {
  border-color: #bcdcc6;
  background: #eaf5ed;
  color: #2f7d4a;
}
.dot.rejected {
  border-color: #efc8bf;
  background: #fbefec;
  color: #b75f4b;
}
.step-copy {
  flex: 1;
  min-width: 0;
}
.step-copy b {
  color: #243e58;
}
.step-copy small {
  display: block;
  margin-top: 4px;
  color: #667b90;
}
.step-copy p {
  margin: 6px 0 0;
  color: #516579;
  line-height: 1.6;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.role {
  margin-left: 6px;
  padding: 1px 6px;
  border-radius: 4px;
  background: #edf2f8;
  color: #62788e;
  font-size: 11px;
  font-weight: 400;
}
.step-actions {
  display: flex;
  gap: 4px;
  flex-shrink: 0;
}
.cc-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  padding-top: 12px;
  border-top: 1px solid #e6edf4;
  color: #667b90;
  font-size: 12px;
}
.cc-name {
  padding: 2px 8px;
  border-radius: 99px;
  background: #f1f5f9;
  color: #516579;
}
.cc-name.mine {
  background: #edf5ed;
  color: #2f7d4a;
}
.cc-name em {
  margin-left: 4px;
  font-style: normal;
}
.reject-hint {
  margin: 10px 0 0;
  color: #b75f4b;
  font-size: 13px;
  line-height: 1.6;
}
@media (max-width: 600px) {
  .step-line {
    flex-wrap: wrap;
    padding-left: 21px;
  }
  .step-actions {
    width: 100%;
    padding-left: 2px;
  }
  .cc-row {
    align-items: flex-start;
  }
}
</style>
