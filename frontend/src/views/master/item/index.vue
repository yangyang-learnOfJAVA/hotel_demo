<template>
  <ModulePlaceholder
    title="物料主数据"
    owner="hotel-masterdata / item"
    hint="品名、别名、贵重/重点、参考单价、种类，请配与库存只引用，不在单据里复制一套主数据逻辑"
    :ping="pingItems"
  />
</template>

<script setup lang="ts">
import ModulePlaceholder from '@/components/ModulePlaceholder.vue'
import { pingItems } from '@/api/master'
</script>
