<template>
  <el-card class="panel" shadow="never">
    <header class="intro">
      <h2>账号与权限</h2>
      <p>核实员工身份后，为每个账号分配一个角色，调整权限后，该账号需重新登录</p>
      <div class="roles">
        <div v-for="role in roleOptions" :key="role.id"><b>{{ role.roleName }}</b>{{ role.remark }}</div>
      </div>
    </header>
    <el-form class="filter" :inline="true" @submit.prevent="search">
      <el-form-item label="状态">
        <el-select v-model="query.status" style="width:120px" clearable placeholder="全部" @change="search">
          <el-option label="待审核" :value="2" /><el-option label="已启用" :value="1" /><el-option label="已停用" :value="0" />
        </el-select>
      </el-form-item>
      <el-form-item label="账号">
        <el-input v-model="query.username" clearable placeholder="账号" style="width: 160px" />
      </el-form-item>
      <el-form-item label="姓名">
        <el-input v-model="query.realName" clearable placeholder="姓名" style="width: 160px" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </el-form-item>
    </el-form>
    <div class="toolbar">
      <el-button type="primary" @click="openCreate">新增账号</el-button>
    </div>
    <el-button @click="manualOpen = true">账号使用手册</el-button>
    <el-dialog v-model="manualOpen" title="账号使用手册" width="min(560px, 94vw)">
      <h3>审核新员工</h3><p>筛选待审核账号，核实员工身份，在编辑窗口选择角色并启用。厨房员工还需选择出品岗位。</p>
      <h3>变更与停用</h3><p>员工调岗后更新角色和岗位。离岗时停用账号，已登录的员工下次请求时需要重新认证。</p>
      <h3>找回密码</h3><p>线下核实本人身份后生成重置码，私下交给员工。员工可在登录页使用，有效期为 15 分钟。</p>
    </el-dialog>
    <ExportTable v-loading="loading" :data="rows" stripe export-name="账号列表">
      <el-table-column prop="username" label="账号" min-width="120" />
      <el-table-column prop="realName" label="姓名" min-width="110" />
      <el-table-column prop="mobile" label="手机" min-width="130">
        <template #default="{ row }">{{ row.mobile || '—' }}</template>
      </el-table-column>
      <el-table-column label="岗位" min-width="98">
        <template #default="{ row }">{{ row.stationName || '—' }}</template>
      </el-table-column>
      <el-table-column label="角色" min-width="90">
        <template #default="{ row }">{{ roleNames(row) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="86">
        <template #default="{ row }">
          <el-tag v-if="row.status === 2" type="warning">待审核</el-tag>
          <el-switch v-else :disabled="row.id === current.userInfo?.id"
            :model-value="row.status === 1"
            :loading="statusId === row.id"
            @change="onSwitch(row, $event)"
          />
        </template>
      </el-table-column>
      <el-table-column label="注册日期" min-width="116">
        <template #default="{ row }"><span :title="formatTime(row.createTime)">{{ formatTime(row.createTime).slice(0, 10) }}</span></template>
      </el-table-column>
      <el-table-column label="操作" width="152" fixed="right">
        <template #default="{ row }">
          <span v-if="row.id === current.userInfo?.id">当前账号</span>
          <template v-else>
            <el-button link type="primary" @click="openEdit(row)">{{ row.status === 2 ? '审核' : '编辑' }}</el-button>
            <el-button v-if="row.status === 1" link @click="issue(row)">重置密码</el-button>
            <el-button v-if="row.status === 2" link type="danger" @click="onStatus(row, false)">拒绝</el-button>
          </template>
        </template>
      </el-table-column>
    </ExportTable>
    <div class="pager">
      <el-pagination
        background
        layout="total, sizes, prev, pager, next"
        :total="total"
        :current-page="query.pageNum"
        :page-size="query.pageSize"
        :page-sizes="[10, 20, 50]"
        @current-change="onPage"
        @size-change="onSize"
      />
    </div>
  </el-card>

  <el-dialog v-model="visible" :title="reviewing ? '审核注册申请' : editingId ? '编辑账号' : '新增账号'" width="min(520px,94vw)" destroy-on-close>
    <el-form ref="formRef" :model="form" :rules="rules" label-width="72px">
      <el-form-item label="账号" prop="username">
        <el-input v-model="form.username" :disabled="!!editingId" maxlength="64" />
      </el-form-item>
      <el-form-item v-if="!editingId" label="密码" prop="password">
        <el-input
          v-model="form.password"
          type="password"
          show-password
          maxlength="72"
          autocomplete="new-password"
          :placeholder="editingId ? '留空则不修改' : '至少 10 位'"
        />
      </el-form-item>
      <el-form-item label="姓名" prop="realName">
        <el-input v-model="form.realName" maxlength="64" />
      </el-form-item>
      <el-form-item label="手机">
        <el-input v-model="form.mobile" maxlength="20" />
      </el-form-item>
      <el-form-item label="角色" required>
        <el-select v-model="form.roleId" placeholder="选择角色" style="width: 100%">
          <el-option v-for="item in roleOptions" :key="item.id" :label="item.roleName" :value="item.id" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="isKitchen" label="岗位" required>
        <el-select v-model="form.stationId" clearable placeholder="请选择负责的厨房" style="width: 100%">
          <el-option
            v-for="item in stationOptions"
            :key="item.id"
            :label="item.stationName"
            :value="item.id"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="状态">
        <el-switch v-model="form.enabled" active-text="启用" inactive-text="停用" />
      </el-form-item>
      <el-form-item label="备注">
        <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">{{ reviewing && form.enabled ? '通过并启用' : '保存' }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { exportablePage } from '@/utils/listExport'
import ExportTable from '@/components/ExportTable.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { changeUserStatus, createUser, listRoles, listStations, pageUsers, updateUser } from '@/api/system'
import type { RoleInfo, StationInfo, UserInfo, UserSave } from '@/types/api'
import { formatTime, roleLabel } from '@/utils/format'

import { useUserStore } from '@/stores/user'
import request from '@/utils/request'
const current = useUserStore()
async function issue(row: UserInfo) {
  const ok = await ElMessageBox.confirm('已通过线下方式核实「' + row.realName + '」本人身份？新码将替换旧码', '生成重置码', { confirmButtonText: '确认并生成' }).catch(() => false)
  if (!ok) return
  const res = await request.post('/system/users/' + row.id + '/reset-code')
  await ElMessageBox.alert(res.data.data, '仅向本人提供 · 15 分钟内有效', { confirmButtonText: '已记录' }).catch(() => undefined)
}
const loading = ref(false)
const saving = ref(false)
const rows = ref<UserInfo[]>([])
const total = ref(0)
const roles = ref<RoleInfo[]>([])
const stations = ref<StationInfo[]>([])
const statusId = ref<number | null>(null)
const visible = ref(false)
const reviewing = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()

const manualOpen = ref(false)
const query = reactive({ status: undefined as number | undefined, pageNum: 1, pageSize: 10, username: '', realName: '' })
const form = reactive({
  username: '',
  password: '',
  realName: '',
  mobile: '',
  stationId: null as number | null,
  roleId: undefined as number | undefined,
  enabled: true,
  remark: '',
})

const rules: FormRules = {
  username: [{ required: true, message: '请输入账号', trigger: 'blur' }],
  realName: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  password: [
    {
      validator: (rule, value, callback) => {
        void rule
        if (!editingId.value && !String(value || '').trim()) callback(new Error('至少 10 位'))
        else callback()
      },
      trigger: 'blur',
    },
  ],
}

const roleOptions = computed(() =>
  [...roles.value]
    .filter((item) => item.status !== 0 || item.id === form.roleId)
    .sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0)),
)
const isKitchen = computed(() => roles.value.some(r => r.id === form.roleId && r.roleCode === 'KITCHEN'))
const stationOptions = computed(() =>
  [...stations.value]
    .filter((item) => item.status !== 0 || item.id === form.stationId)
    .sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0)),
)

function roleNames(row: UserInfo) {
  const codes = row.roles || []
  if (!codes.length) return '—'
  return codes
    .map((code) => roles.value.find((item) => item.roleCode === code)?.roleName || roleLabel(code))
    .join('、')
}

async function loadMeta() {
  const [roleList, stationList] = await Promise.all([listRoles(), listStations()])
  roles.value = roleList || []
  stations.value = stationList || []
}

async function load() {
  loading.value = true
  try {
    const page = await exportablePage(pageUsers, {
      status: query.status,
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      username: query.username.trim() || undefined,
      realName: query.realName.trim() || undefined,
    })
    rows.value = page.rows || []
    total.value = Number(page.total || 0)
  } finally {
    loading.value = false
  }
}

function search() {
  query.pageNum = 1
  load()
}

function reset() {
  query.status = undefined
  query.username = ''
  query.realName = ''
  search()
}

function onPage(page: number) {
  query.pageNum = page
  load()
}

function onSize(size: number) {
  query.pageSize = size
  query.pageNum = 1
  load()
}

function fillForm(row?: UserInfo) {
  form.username = row?.username || ''
  form.password = ''
  form.realName = row?.realName || ''
  form.mobile = row?.mobile || ''
  form.stationId = row?.stationId ?? null
  form.roleId = row?.roleIds?.length === 1 ? row.roleIds[0] : undefined
  form.enabled = row ? row.status !== 0 : true
  form.remark = row?.remark || ''
}

function openCreate() {
  reviewing.value = false
  editingId.value = null
  fillForm()
  visible.value = true
}

function openEdit(row: UserInfo) {
  reviewing.value = row.status === 2
  editingId.value = row.id
  fillForm(row)
  visible.value = true
}

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid || saving.value) return
  if (!form.roleId) return ElMessage.warning('请选择角色')
  if (isKitchen.value && !form.stationId) return ElMessage.warning('请选择厨房岗位')
  const payload: UserSave = {
    username: form.username.trim(),
    realName: form.realName.trim(),
    mobile: form.mobile.trim(),
    stationId: isKitchen.value ? form.stationId : null,
    roleIds: [form.roleId],
    status: form.enabled ? 1 : 0,
    remark: form.remark.trim(),
  }
  if (form.password.trim()) payload.password = form.password
  saving.value = true
  try {
    if (editingId.value) {
      payload.id = editingId.value
      await updateUser(payload)
    } else {
      await createUser(payload)
    }
    ElMessage.success('已保存')
    visible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

function onSwitch(row: UserInfo, val: boolean | string | number) {
  onStatus(row, val === true)
}

async function onStatus(row: UserInfo, enabled: boolean) {
  const status = enabled ? 1 : 0
  const action = row.status === 2 ? '拒绝注册申请' : enabled ? '启用' : '停用'
  try {
    await ElMessageBox.confirm(`确定${action}「${row.realName || row.username}」？`, '确认', {
      type: 'warning',
      confirmButtonText: action,
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  statusId.value = row.id
  try {
    await changeUserStatus(row.id, status)
    ElMessage.success(`已${action}`)
    await load()
  } finally {
    statusId.value = null
  }
}

onMounted(() => {
  loadMeta().catch(() => undefined)
  load()
})
</script>

<style scoped>
.intro h2 { margin: 4px 0; }
.intro p { color: #647481; font-size: 14px; }
.roles { display: grid; grid-template-columns: repeat(auto-fit,minmax(180px,1fr)); gap: 10px; margin: 18px 0 24px; }
.roles div { background: #f2f7f5; border-radius: 10px; padding: 14px; font-size: 13px; color: #546860; line-height: 1.6; }
.roles b { display: block; font-size: 15px; color: #17584f; margin-bottom: 4px; }
.pager { overflow: auto; justify-content: start; }
</style>
