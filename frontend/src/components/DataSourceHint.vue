<template>
  <el-popover placement="bottom-end" :width="380" trigger="click" popper-class="source-hint-popper">
    <template #reference>
      <el-button class="source-trigger" link type="primary" :aria-label="ariaLabel">
        <span class="source-dot" aria-hidden="true">i</span>{{ label }}
      </el-button>
    </template>
    <div class="source-content">
      <h4>{{ title }}</h4>
      <ul>
        <li v-for="item in items" :key="item.label">
          <b>{{ item.label }}</b>
          <span>{{ item.text }}</span>
        </li>
      </ul>
      <p v-if="note" class="source-note">{{ note }}</p>
    </div>
  </el-popover>
</template>

<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(defineProps<{
  label?: string
  title?: string
  items: { label: string; text: string }[]
  note?: string
}>(), {
  label: '数据来源',
  title: '这些数据从哪里来',
  note: '',
})

const ariaLabel = computed(() => `查看${props.title}`)
</script>

<style scoped>
.source-trigger {
  padding: 0 6px;
  font-size: 13px;
  font-weight: 500;
}
.source-dot {
  display: inline-grid;
  place-items: center;
  width: 17px;
  height: 17px;
  margin-right: 5px;
  border-radius: 50%;
  background: #e8f1fa;
  color: #2e5d85;
  font-size: 12px;
  font-weight: 700;
  font-style: italic;
}
.source-content {
  padding: 2px 2px 0;
  color: #40556a;
}
.source-content h4 {
  margin: 0 0 10px;
  color: #243e58;
  font-size: 15px;
}
.source-content ul {
  display: grid;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.source-content li {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  line-height: 1.65;
  font-size: 13px;
}
.source-content li::before {
  content: '•';
  flex-shrink: 0;
  color: #2d5b82;
}
.source-content li b {
  flex-shrink: 0;
  color: #243e58;
}
.source-note {
  margin: 12px 0 0;
  padding-top: 10px;
  border-top: 1px solid #e5edf4;
  color: #667b90;
  font-size: 12px;
  line-height: 1.65;
}
</style>

<style>
.source-hint-popper {
  max-width: calc(100vw - 24px);
}
</style>
