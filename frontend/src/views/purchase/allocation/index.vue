<template>
  <ModulePlaceholder
    title="分给厨房"
    owner="hotel-purchase / allocation"
    hint="各厨房拿到多少由员工手填，禁止按申购比例自动拆"
    :ping="pingAllocation"
  />
</template>

<script setup lang="ts">
import ModulePlaceholder from '@/components/ModulePlaceholder.vue'
import { pingAllocation } from '@/api/purchase'
</script>
