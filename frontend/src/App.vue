<template>
  <router-view />
</template>

<style>
:root {
  --el-color-primary: #243e58;
  --el-color-primary-light-3: #48647e;
  --el-color-primary-light-5: #8296ab;
  --el-color-primary-light-7: #bdcbd8;
  --el-color-primary-light-8: #d7e1eb;
  --el-color-primary-light-9: #edf3f8;
  --el-color-primary-dark-2: #1d2b3a;
  --el-border-radius-base: 6px;
}
html,
body,
#app {
  margin: 0;
  height: 100%;
  background: #f3f6fa;
  color: #1d2b3a;
  font-family: 'PingFang SC', 'Microsoft YaHei', sans-serif;
}
.panel {
  border: 1px solid #dde4eb !important;
  border-radius: 12px;
}
.panel .el-card__body {
  padding: 16px 18px 18px;
}
.toolbar {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  flex-wrap: wrap;
  margin: 4px 0 14px;
}
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
.num {
  font-variant-numeric: tabular-nums;
}
.filter .el-form-item {
  margin-bottom: 12px;
}
.el-table {
  --el-table-header-bg-color: #edf2f7;
  --el-table-header-text-color: #34495e;
  --el-table-row-hover-bg-color: #f5f8fb;
  --el-table-border-color: #e1e8ef;
  border-radius: 10px;
}
</style>
