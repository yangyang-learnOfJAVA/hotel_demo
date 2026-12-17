<template>
  <el-card shadow="never">
    <template #header>
      <span>{{ title }}</span>
      <el-tag class="tag" type="info" size="small">骨架页，无业务实现</el-tag>
    </template>
    <p class="hint">{{ hint }}</p>
    <p v-if="owner" class="owner">协作模块：{{ owner }}</p>
    <el-button type="primary" plain @click="onPing">探测后端 ping</el-button>
    <div v-if="result" class="result">{{ result }}</div>
  </el-card>
</template>

<script setup lang="ts">
import { ref } from 'vue'

const props = defineProps<{
  title: string
  hint: string
  owner: string
  ping?: () => Promise<{ data: { data?: unknown; msg?: string } }>
}>()

const result = ref('')

async function onPing() {
  if (!props.ping) {
    result.value = '本页未接 ping'
    return
  }
  try {
    const res = await props.ping()
    result.value = JSON.stringify(res.data)
  } catch (e) {
    result.value = String(e)
  }
}
</script>

<style scoped>
.tag {
  margin-left: 8px;
}
.hint,
.owner {
  color: #606266;
  line-height: 1.6;
}
.result {
  margin-top: 12px;
  font-family: ui-monospace, monospace;
  font-size: 12px;
  color: #303133;
}
</style>
