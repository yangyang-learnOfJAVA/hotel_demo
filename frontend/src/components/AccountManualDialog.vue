<template>
  <el-dialog v-model="visible" title="账号使用手册" width="min(860px, 94vw)" top="4vh" class="account-manual-dialog">
    <div class="manual">
      <header class="manual-head">
        <span class="manual-badge">管理员</span>
        <div>
          <h3>账号与权限使用手册</h3>
          <p>先核实身份，再分配角色和权限。一个账号只分配一个角色。</p>
        </div>
      </header>

      <div class="manual-grid">
        <section v-for="(section, index) in sections" :key="section.title" class="manual-section">
          <span class="section-number">{{ String(index + 1).padStart(2, '0') }}</span>
          <div class="section-body">
            <h4>{{ section.title }}</h4>
            <ol>
              <li v-for="step in section.steps" :key="step">{{ step }}</li>
            </ol>
          </div>
        </section>
      </div>

      <section class="role-panel">
        <h4>角色速览</h4>
        <div class="role-grid">
          <div v-for="role in roles" :key="role.name" class="role-card">
            <b>{{ role.name }}</b>
            <p>{{ role.description }}</p>
          </div>
        </div>
      </section>

      <section class="checklist">
        <h4>操作前确认</h4>
        <ul>
          <li>先核对登录名、真实姓名和岗位；身份或工作范围不清楚时，不要审核、启用或调岗。</li>
          <li>新密码至少 10 位、完整密码最多 72 字节；管理员不查看原密码，只核验身份后生成重置码。</li>
          <li>调岗、停用或改密后旧登录凭证失效，需要重新登录。</li>
          <li>「导出当前筛选」只导出当前状态、账号、姓名条件匹配的全部账号数据，操作列不导出。</li>
        </ul>
      </section>
      <p class="manual-footnote">适用范围：系统管理 → 账号与权限</p>
    </div>
    <template #footer>
      <el-button type="primary" @click="visible = false">知道了</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
const visible = defineModel<boolean>({ required: true })

const sections = [
  {
    title: '审核新员工',
    steps: [
      '在「状态」筛选「待审核」，按账号或姓名查找，先线下核实员工身份。',
      '点「审核」选择角色；选择厨房员工时，还需指定具体出品岗位。',
      '确认状态为启用，点「通过并启用」；通知本人使用注册时的密码登录。无法核实时可点「拒绝」，原记录会保留。',
    ],
  },
  {
    title: '调岗、停用与恢复',
    steps: [
      '点「编辑」更新角色或岗位并保存；原登录凭证失效，员工需重新登录。',
      '离岗时关闭状态开关并确认；停用账号不能登录。',
      '返岗时先核对角色和岗位，再重新启用。登录名保存后不能修改。',
    ],
  },
  {
    title: '协助重置密码',
    steps: [
      '先线下核实本人身份，确认账号处于启用状态。',
      '在账号右侧点「重置密码」并确认，系统生成一次性重置码。',
      '将重置码私下交给本人，在登录页「忘记密码」中使用；15 分钟内有效，只能用一次。',
      '重新生成的新码会替换旧码。管理员忘记密码需由另一位管理员协助，建议保留至少两个管理员账号。',
    ],
  },
  {
    title: '查询与导出',
    steps: [
      '用状态、账号或姓名筛选；点「重置」清除查询条件。',
      '「导出当前筛选」导出账号、姓名、手机、岗位、角色、状态和注册日期；不会导出操作列，也不会绕过筛选。',
    ],
  },
]

const roles = [
  { name: '管理员', description: '账号与权限、申报审核、贵重标记、库存管理；处理管理员初审。' },
  { name: '采购', description: '查看已通过申报、导出和追溯；处理采购复核、厨房分配和日成本。' },
  { name: '仓管', description: '用品库存、入库、盘点、安全库存告警；查看用品审批抄送。' },
  { name: '申领人', description: '发起用品申领，查看本人申领记录。' },
  { name: '厨房员工', description: '本岗位食材申报、退回修改，以及正常使用和报损登记。' },
]
</script>

<style scoped>
.manual {
  color: #40556a;
  line-height: 1.65;
  max-height: 68vh;
  padding-right: 6px;
  overflow-y: auto;
}
.manual-head {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 14px 16px;
  border: 1px solid #dbe6ef;
  border-radius: 10px;
  background: #f7fafc;
}
.manual-head h3 {
  margin: 0;
  color: #243e58;
  font-size: 18px;
}
.manual-head p {
  margin: 4px 0 0;
  color: #667b90;
  font-size: 13px;
}
.manual-badge {
  flex-shrink: 0;
  padding: 3px 9px;
  border-radius: 5px;
  background: #eaf1f8;
  color: #2f5b83;
  font-size: 12px;
  font-weight: 600;
}
.manual-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  margin-top: 14px;
}
.manual-section {
  display: flex;
  gap: 10px;
  padding: 13px 14px;
  border: 1px solid #e1eaf2;
  border-radius: 10px;
}
.section-number {
  flex-shrink: 0;
  color: #8aa2b7;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.04em;
}
.section-body {
  min-width: 0;
}
.section-body h4,
.role-panel h4,
.checklist h4 {
  margin: 0;
  color: #243e58;
  font-size: 14px;
}
.section-body ol {
  margin: 6px 0 0;
  padding-left: 19px;
}
.section-body li,
.checklist li {
  margin: 4px 0;
  font-size: 13px;
}
.role-panel,
.checklist {
  margin-top: 14px;
  padding: 13px 14px;
  border: 1px solid #e1eaf2;
  border-radius: 10px;
}
.role-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px 14px;
  margin-top: 8px;
}
.role-card {
  padding: 8px 10px;
  border-radius: 8px;
  background: #f7fafc;
}
.role-card b {
  color: #243e58;
  font-size: 13px;
}
.role-card p {
  margin: 2px 0 0;
  color: #667b90;
  font-size: 12px;
  line-height: 1.6;
}
.checklist ul {
  margin: 6px 0 0;
  padding-left: 20px;
}
.manual-footnote {
  margin: 10px 2px 0;
  color: #8a9bae;
  font-size: 12px;
  text-align: right;
}
@media (max-width: 720px) {
  .manual-grid,
  .role-grid {
    grid-template-columns: 1fr;
  }
}
</style>
