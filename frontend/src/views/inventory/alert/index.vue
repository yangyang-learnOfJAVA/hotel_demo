<template>
  <el-card class="panel" shadow="never">
    <el-form class="filter" :inline="true" @submit.prevent="search">
      <el-form-item label="用品">
        <el-input v-model="query.itemName" clearable placeholder="名称" style="width: 180px" />
      </el-form-item>
      <el-form-item label="发送">
        <el-select v-model="query.sendStatus" clearable placeholder="全部" style="width: 120px">
          <el-option label="成功" value="SUCCESS" />
          <el-option label="失败" value="FAIL" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </el-form-item>
    </el-form>
    <ExportTable v-loading="loading" :data="rows" stripe export-name="安全库存告警">
      <el-table-column label="时间" min-width="170">
        <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
      </el-table-column>
      <el-table-column prop="itemName" label="用品" min-width="140" show-overflow-tooltip />
      <el-table-column label="当时库存" width="110" align="right">
        <template #default="{ row }"><span class="num">{{ formatQty(row.quantity) }}</span></template>
      </el-table-column>
      <el-table-column label="安全库存" width="110" align="right">
        <template #default="{ row }"><span class="num">{{ formatQty(row.safetyQty) }}</span></template>
      </el-table-column>
      <el-table-column prop="mobile" label="手机" min-width="130">
        <template #default="{ row }">{{ row.mobile || '—' }}</template>
      </el-table-column>
      <el-table-column label="结果" width="90">
        <template #default="{ row }">
          <el-tag :type="row.sendStatus === 'SUCCESS' ? 'success' : 'danger'" effect="plain" size="small">
            {{ row.sendStatus === 'SUCCESS' ? '成功' : row.sendStatus === 'FAIL' ? '失败' : row.sendStatus || '—' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="content" label="内容" min-width="220" show-overflow-tooltip>
        <template #default="{ row }">{{ row.content || '—' }}</template>
      </el-table-column>
      <el-table-column prop="errorMsg" label="失败原因" min-width="160" show-overflow-tooltip>
        <template #default="{ row }">{{ row.errorMsg || '—' }}</template>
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
</template>

<script setup lang="ts">
import { exportablePage } from '@/utils/listExport'
import ExportTable from '@/components/ExportTable.vue'
import { onMounted, reactive, ref } from 'vue'
import { pageAlerts } from '@/api/inventory'
import type { AlertLog } from '@/types/api'
import { formatQty, formatTime } from '@/utils/format'

const loading = ref(false)
const rows = ref<AlertLog[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, itemName: '', sendStatus: '' })

async function load() {
  loading.value = true
  try {
    const page = await exportablePage(pageAlerts, {
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      itemName: query.itemName.trim() || undefined,
      sendStatus: query.sendStatus || undefined,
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
  query.sendStatus = ''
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

onMounted(load)
</script>
