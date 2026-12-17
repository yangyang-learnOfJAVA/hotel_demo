<template>
  <ModulePlaceholder
    title="供应商"
    owner="hotel-masterdata / supplier"
    hint="多家供应商，送货单版式差异在 integration/llm，不在本页解析票据"
    :ping="pingSuppliers"
  />
</template>

<script setup lang="ts">
import ModulePlaceholder from '@/components/ModulePlaceholder.vue'
import { pingSuppliers } from '@/api/master'
</script>
