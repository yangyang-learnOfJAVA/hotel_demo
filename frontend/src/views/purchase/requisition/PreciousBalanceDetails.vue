<template>
  <ExportTable :data="rows" :export-name="exportName" stripe empty-text="本统计期间暂无该类型明细">
    <el-table-column label="类型" width="90"><template #default="{ row }">{{ labels[row.type as keyof typeof labels] || row.type }}</template></el-table-column>
    <el-table-column prop="occurredAt" label="业务时间" min-width="160" />
    <el-table-column prop="department" label="部门" min-width="90" />
    <el-table-column prop="originalQuantity" label="原始数量" min-width="95" />
    <el-table-column prop="originalUnit" label="原始单位" width="90" />
    <el-table-column prop="quantity" label="计入数量" min-width="95" />
    <el-table-column prop="unit" label="统计单位" width="90" />
    <el-table-column prop="person" label="经办人" min-width="120" />
    <el-table-column prop="reason" label="用途或原因" min-width="160" show-overflow-tooltip />
    <el-table-column prop="source" label="来源" min-width="180" show-overflow-tooltip />
    <el-table-column label="操作" width="100"><template #default="{ row }"><router-link v-if="row.deliveryId" :to="{ path: '/purchase/delivery', query: { deliveryId: row.deliveryId } }">来源送货单</router-link></template></el-table-column>
  </ExportTable>
</template>
<script setup lang="ts">
import ExportTable from '@/components/ExportTable.vue'
import type { PreciousBalanceDetail } from '@/api/purchase'
defineProps<{ rows: PreciousBalanceDetail[]; exportName: string }>()
const labels = { OPENING: '期初', RECEIPT: '到货', USAGE: '正常使用', LOSS: '报损' }
</script>
