<template>
  <ModulePlaceholder
    title="日成本"
    owner="hotel-purchase / cost"
    hint="全店进货金额认送货单；厨房成本 = 手填分发数量 × 单价，只读查询与导出"
    :ping="pingCost"
  />
</template>

<script setup lang="ts">
import ModulePlaceholder from '@/components/ModulePlaceholder.vue'
import { pingCost } from '@/api/purchase'
</script>
