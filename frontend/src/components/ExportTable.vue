<template>
<div class="exportable-list">
  <div class="list-export">
    <span v-if="data?.length">导出会读取全部匹配筛选的记录，不只本页</span>
    <el-button type="primary" :loading="busy" :disabled="!data?.length"
      title="按当前筛选导出全部匹配记录，不只当前页" @click="download">
      <svg class="export-icon" viewBox="0 0 24 24" aria-hidden="true">
        <path d="M12 3v11m0 0l-4-4m4 4l4-4M4 19h16" fill="none" stroke="currentColor"
          stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />
      </svg>
      导出当前筛选
    </el-button>
  </div>
  <el-table v-bind="$attrs" :data="data"><slot /></el-table>
  <div v-if="busy" ref="sheet" class="export-preview" aria-hidden="true" inert>
    <el-table :data="batch"><slot /></el-table>
  </div>
</div>
</template>
<script setup lang="ts">
import { nextTick, ref, shallowRef } from 'vue'
import { ElMessage } from 'element-plus'
import { exportPages, saveCsv } from '@/utils/listExport'
defineOptions({ inheritAttrs: false })
const props = defineProps<{ data?: any[]; exportName?: string; excludeLabels?: string[] }>()
const busy = ref(false)
const sheet = ref<HTMLElement>()
const batch = shallowRef<any[]>([])
const EXCLUDED_COLUMNS = ['操作', '处理', '管理', '动作']
async function download() {
  if (busy.value || !props.data?.length) return
  busy.value = true
  const output: string[][] = []
  const excluded = new Set([...EXCLUDED_COLUMNS, ...(props.excludeLabels || [])])
  let count = 0
  try {
    for await (const rows of exportPages(props.data)) {
      batch.value = rows
      await nextTick()
      await nextTick()
      count += rows.length
      const headers = Array.from(sheet.value!.querySelectorAll<HTMLElement>('.el-table__header-wrapper thead tr:last-child th'))
      const cols = headers.map((th, index) => ({ name: th.textContent?.trim() || '', index }))
        .filter(col => col.name && !excluded.has(col.name))
      if (!output.length) output.push(cols.map(col => col.name))
      for (const tr of sheet.value!.querySelectorAll<HTMLTableRowElement>('.el-table__body-wrapper tbody > tr.el-table__row')) {
        output.push(cols.map(col => {
          const cell = tr.cells[col.index]
          const explicit = cell?.querySelector('[data-export-value]')
          if (explicit) return explicit.getAttribute('data-export-value') || ''
          const toggle = cell?.querySelector('[role="switch"]')
          if (toggle) return toggle.getAttribute('aria-checked') === 'true' ? '启用' : '停用'
          const copy = cell?.cloneNode(true) as HTMLElement | undefined
          copy?.querySelectorAll('button, .el-button, .el-checkbox, .el-radio').forEach(node => node.remove())
          const text = (copy?.textContent || '').replace(/\s+/g, ' ').trim()
          return text || cell?.querySelector<HTMLInputElement>('input, textarea')?.value || ''
        }))
      }
    }
    if (count === 0) return ElMessage.info('当前筛选没有可导出的记录')
    saveCsv(props.exportName || document.title.split(' · ')[0], output)
    ElMessage.success(`已导出当前筛选的 ${count} 条记录`)
  } catch {
    ElMessage.error('列表导出未完成，请刷新后重试')
  } finally {
    busy.value = false
    batch.value = []
  }
}
</script>
<style scoped>
.list-export { display:flex; align-items:center; justify-content:flex-end; flex-wrap:wrap; gap:10px; margin:10px 0 8px; color:#667b90; font-size:12px }
.list-export .el-button { min-width: 122px; font-weight: 600; }
.export-icon { width: 15px; height: 15px; margin-right: 6px; }
.export-preview { position:fixed; left:-20000px; width:1400px; pointer-events:none; visibility:hidden }
</style>
