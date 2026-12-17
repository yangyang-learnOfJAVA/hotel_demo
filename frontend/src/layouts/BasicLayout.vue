<template>
  <el-container class="layout">
    <button v-if="menuOpen" class="shade" aria-label="收起菜单" @click="menuOpen = false" />
    <el-aside width="232px" class="aside" :class="{ open: menuOpen }">
      <div class="logo">
        <span class="mark"></span>
        <div>
          <div class="logo-name">酒店物资</div>
          <div class="logo-sub">申报与库存工作台</div>
        </div>
      </div>
      <el-menu
        @select="menuOpen = false"
        router
        :default-active="route.path"
        :default-openeds="['purchase', 'inventory', 'master', 'system']"
        background-color="#1d2b3a"
        text-color="#c5d0da"
        active-text-color="#f7f1e6"
      >
        <el-menu-item index="/dashboard">工作台</el-menu-item>
        <el-sub-menu v-for="group in groups" :key="group.key" :index="group.key">
          <template #title>{{ group.title }}</template>
          <el-menu-item v-for="link in group.links" :key="link.path" :index="link.path">{{ link.title }}</el-menu-item>
        </el-sub-menu>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header" height="64px">
        <div class="title">{{ title }}</div>
        <div class="user">
          <span class="name">{{ user.displayName }}</span>
          <el-tag v-for="role in user.roleLabels" :key="role" size="small" effect="plain" class="role">
            {{ role }}
          </el-tag>
          <button class="logout" @click="changing = true">修改密码</button>
          <button class="logout" type="button" @click="onLogout">退出</button>
        </div>
      </el-header>
      <el-main class="main">
        <router-view />
      </el-main>
      <nav class="mobile" aria-label="常用功能">
        <router-link to="/dashboard">工作台</router-link>
        <router-link v-for="link in groups.flatMap(g => g.links).slice(0, 2)" :key="link.path" :to="link.path">{{ link.title }}</router-link>
        <button type="button" @click="menuOpen = true">全部</button>
      </nav>
    </el-container>
  </el-container>
  <el-dialog v-model="changing" title="修改密码" width="min(420px,92vw)" @closed="proof = password = repeat = ''">
    <el-form label-position="top" @submit.prevent="changePassword">
      <el-form-item label="当前密码"><el-input v-model="proof" type="password" autocomplete="current-password" show-password /></el-form-item>
      <el-form-item label="新密码"><el-input v-model="password" type="password" autocomplete="new-password" placeholder="至少 10 位" show-password /></el-form-item>
      <el-form-item label="确认新密码"><el-input v-model="repeat" type="password" autocomplete="new-password" show-password /></el-form-item>
      <el-button type="primary" native-type="submit" :loading="busy">保存并重新登录</el-button>
    </el-form>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { navigation } from '@/utils/access'
import request from '@/utils/request'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useUserStore } from '@/stores/user'

const menuOpen = ref(false)
const route = useRoute()
const router = useRouter()
const user = useUserStore()
const title = computed(() => (route.meta.title as string) || '酒店物资')
const groups = computed(() => navigation(user.userInfo))
const changing = ref(false)
const busy = ref(false)
const proof = ref('')
const password = ref('')
const repeat = ref('')

async function changePassword() {
  if (!proof.value || password.value.trim().length < 10) return ElMessage.warning('填写当前密码，新密码至少 10 位')
  if (password.value !== repeat.value) return ElMessage.warning('两次输入的密码不一致')
  busy.value = true
  try {
    await request.post('/system/auth/password', { proof: proof.value, password: password.value })
    user.logout()
    ElMessage.success('密码已更新，请重新登录')
    await router.replace('/login')
  } finally {
    busy.value = false
  }
}

async function onLogout() {
  try {
    await ElMessageBox.confirm('确定退出当前账号？', '退出登录', {
      type: 'warning',
      confirmButtonText: '退出',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  user.logout()
  router.push('/login')
}
</script>

<style scoped>
.layout {
  height: 100%;
  background: #f3f6fa;
}
.aside {
  background: #1d2b3a;
  display: flex;
  flex-direction: column;
}
.logo {
  height: 64px;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 0 18px;
  flex-shrink: 0;
}
.mark {
  width: 4px;
  height: 28px;
  border-radius: 2px;
  background: #c6a15b;
}
.logo-name {
  color: #f7f1e6;
  font-weight: 600;
  letter-spacing: 1px;
  line-height: 1.2;
}
.logo-sub {
  margin-top: 2px;
  color: #8ea0b0;
  font-size: 12px;
}
.aside :deep(.el-menu) {
  border-right: none;
  flex: 1;
  overflow-y: auto;
}
.aside :deep(.el-menu-item),
.aside :deep(.el-sub-menu__title) {
  height: 44px;
  line-height: 44px;
}
.aside :deep(.el-menu-item:hover),
.aside :deep(.el-sub-menu__title:hover) {
  background: rgba(255, 255, 255, 0.05) !important;
}
.aside :deep(.el-menu-item.is-active) {
  background: rgba(198, 161, 91, 0.16) !important;
  box-shadow: inset 3px 0 0 #c6a15b;
}
.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff;
  border-bottom: 1px solid #dde4eb;
}
.title {
  font-size: 16px;
  font-weight: 600;
  color: #1d2b3a;
}
.user { white-space:nowrap;
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.name { overflow:hidden; text-overflow:ellipsis; white-space:nowrap;
  color: #1d2b3a;
  font-weight: 600;
}
.role {
  border-color: #dce5ee;
  color: #243e58;
  background: #f4f7fb;
}
.logout {
  margin-left: 8px;
  border: none;
  background: transparent;
  color: #52677b;
  cursor: pointer;
  font: inherit;
  padding: 4px 2px;
}
.logout:hover {
  color: #243e58;
}
.main {
  background: #f3f6fa;
  padding: 20px;
}
.mobile, .shade { display: none; }
@media (max-width: 760px) {
  .aside { display: none; }
  .aside.open { display: flex; position: fixed; inset: 0 auto 0 0; z-index: 1002; }
  .shade { display: block; position: fixed; inset: 0; background: #13273677; border: 0; z-index: 1001; }
  .main { padding: 12px; }
  .header { padding: 0 14px; }
  .role { display: none; }
  .mobile { display: flex; background: white; border-top: 1px solid #ddd; padding-bottom: env(safe-area-inset-bottom); }
  .mobile > * { flex: 1; text-align: center; padding: 16px 0; color: #536370; font: inherit; font-size: 14px; border: none; text-decoration: none; background: transparent; }
  .mobile .router-link-exact-active { color: #27435f; font-weight: 700; box-shadow: inset 0 3px #27435f; }
}
</style>
