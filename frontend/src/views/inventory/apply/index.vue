<template>
  <el-card class="panel" shadow="never">
    <el-form class="filter" :inline="true" @submit.prevent="search">
      <el-form-item label="申领人">
        <el-input v-model="query.applicantName" clearable placeholder="姓名" style="width: 160px" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </el-form-item>
    </el-form>
    <div class="toolbar">
      <el-button v-if="currentUser.userInfo?.roles?.includes('APPLICANT')" type="primary" @click="openCreate">发起申领</el-button>
    </div>
    <el-table v-loading="loading" :data="rows" stripe>
      <el-table-column prop="applyNo" label="单号" min-width="160" />
      <el-table-column label="申领人" min-width="110">
        <template #default="{ row }">{{ row.applicantName || '—' }}</template>
      </el-table-column>
      <el-table-column prop="purpose" label="用途" min-width="180" show-overflow-tooltip>
        <template #default="{ row }">{{ row.purpose || '—' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="row.approvalStatus === 'APPROVED' ? 'success' : row.approvalStatus === 'REJECTED' ? 'danger' : 'warning'" effect="plain" size="small">
            {{ row.approvalStatus === 'APPROVED' ? '审批通过' : row.approvalStatus === 'REJECTED' ? '已退回' : '待审批' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="时间" min-width="170">
        <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="210" fixed="right">
        <template #default="{ row }">
          <el-button v-if="canReview && row.approvalStatus === 'PENDING'" link type="success" @click="review(row, 'APPROVED')">通过</el-button>
          <el-button v-if="canReview && row.approvalStatus === 'PENDING'" link type="danger" @click="review(row, 'REJECTED')">退回</el-button>
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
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

  <el-dialog v-model="createVisible" title="发起申领" width="720px" destroy-on-close>
    <el-form label-width="72px">
      <el-form-item label="用途">
        <el-input v-model="purpose" maxlength="255" placeholder="例如：冷菜间日常领用" />
      </el-form-item>
    </el-form>
    <el-table :data="lines" border>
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
    </el-table>
    <el-button class="add-line" @click="lines.push({ itemId: null, applyQty: 1 })">添加一行</el-button>
    <template #footer>
      <el-button @click="createVisible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">提交审批</el-button>
    </template>
  </el-dialog>

  <el-drawer v-model="detailVisible" title="申领详情" size="560px">
    <template v-if="detail">
      <dl class="meta">
        <div><dt>单号</dt><dd>{{ detail.applyNo }}</dd></div>
        <div><dt>申领人</dt><dd>{{ detail.applicantName || '—' }}</dd></div>
        <div><dt>时间</dt><dd>{{ formatTime(detail.createTime) }}</dd></div>
        <div><dt>用途</dt><dd>{{ detail.purpose || '—' }}</dd></div>
        <div><dt>审批状态</dt><dd>{{ statusText(detail.approvalStatus) }}</dd></div>
        <div><dt>审批人</dt><dd>{{ detail.approvedBy || '—' }}</dd></div>
        <div><dt>审批时间</dt><dd>{{ detail.approvedAt ? formatTime(detail.approvedAt) : '—' }}</dd></div>
        <div><dt>审批意见</dt><dd>{{ detail.reviewRemark || '—' }}</dd></div>
      </dl>
      <el-table :data="detail.lines || []" stripe>
        <el-table-column prop="itemName" label="用品" min-width="140" />
        <el-table-column prop="unit" label="单位" width="80" />
        <el-table-column label="数量" width="100" align="right">
          <template #default="{ row }"><span class="num">{{ formatQty(row.applyQty) }}</span></template>
        </el-table-column>
      </el-table>
    </template>
  </el-drawer>
</template>

<script setup lang="ts">
import { useUserStore } from '@/stores/user'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
const currentUser = useUserStore()
import { createApply, getApply, pageApplies, pageStocks, reviewApply } from '@/api/inventory'
import type { ApplyOrder, InvItem } from '@/types/api'
import { formatQty, formatTime } from '@/utils/format'

interface DraftLine {
  itemId: number | null
  applyQty: number
}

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
const canReview = computed(() => currentUser.userInfo?.roles?.some(role => ['ADMIN', 'WAREHOUSE'].includes(role)) ?? false)

function statusText(status?: string) { return status === 'APPROVED' ? '审批通过' : status === 'REJECTED' ? '已退回' : '待审批' }

function itemLabel(item: InvItem) {
  return `${item.itemName}（库存 ${formatQty(item.quantity)} ${item.unit || ''}）`
}

function optionsFor(index: number) {
  const used = new Set(lines.value.map((line, i) => (i === index ? null : line.itemId)))
  return items.value.filter((item) => !used.has(item.id))
}

async function loadItems() {
  const page = await pageStocks({ pageNum: 1, pageSize: 500 })
  items.value = (page.rows || []).filter((item) => item.status !== 0)
}

async function load() {
  loading.value = true
  try {
    const page = await pageApplies({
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
  if (!items.value.length) {
    try {
      await loadItems()
    } catch {
      items.value = []
    }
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
    ElMessage.success('申领已提交，等待审批')
    createVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function review(row: ApplyOrder, decision: 'APPROVED' | 'REJECTED') {
  const remark = decision === 'REJECTED'
    ? (await ElMessageBox.prompt('请填写退回原因', '退回用品申领', { inputType: 'textarea', inputValidator: value => !!value?.trim() || '请填写退回原因' }).catch(() => null))?.value.trim()
    : (await ElMessageBox.prompt('可填写审批意见', '通过用品申领', { inputType: 'textarea' }).catch(() => null))?.value.trim() ?? ''
  if (decision === 'REJECTED' && !remark) return
  await reviewApply(row.id, decision, remark)
  ElMessage.success(decision === 'APPROVED' ? '已通过并扣减库存' : '已退回，库存未变动')
  await load()
}

async function openDetail(row: ApplyOrder) {
  detail.value = await getApply(row.id)
  detailVisible.value = true
}

onMounted(load)
</script>

<style scoped>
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
}
</style>
