import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import BasicLayout from '@/layouts/BasicLayout.vue'
import { readToken } from '@/utils/session'

import { useUserStore } from '@/stores/user'
import { navigation } from '@/utils/access'

let verified = ''
const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    meta: { title: '登录', public: true },
    component: () => import('@/views/login/index.vue'),
  },
  {
    path: '/',
    component: BasicLayout,
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        meta: { title: '工作台', module: 'common' },
        component: () => import('@/views/dashboard/index.vue'),
      },
      {
        path: 'purchase/requisition',
        name: 'purchase-requisition',
        meta: { title: '申报工作台', module: 'purchase', view: 'overview' },
        component: () => import('@/views/purchase/requisition/index.vue'),
      },
      {
        path: 'purchase/requisition/edit',
        name: 'purchase-requisition-edit',
        meta: { title: '新建申报', module: 'purchase', view: 'edit' },
        component: () => import('@/views/purchase/requisition/index.vue'),
      },
      {
        path: 'purchase/requisition/review',
        name: 'purchase-requisition-review',
        meta: { title: '申报审核', module: 'purchase', view: 'review' },
        component: () => import('@/views/purchase/requisition/index.vue'),
      },
      {
        path: 'purchase/requisition/sheet',
        name: 'purchase-requisition-sheet',
        meta: { title: '申报总表', module: 'purchase', view: 'sheet' },
        component: () => import('@/views/purchase/requisition/index.vue'),
      },
      {
        path: 'purchase/requisition/losses',
        name: 'purchase-requisition-losses',
        meta: { title: '贵重食材登记', module: 'purchase', view: 'losses' },
        component: () => import('@/views/purchase/requisition/index.vue'),
      },
      {
        path: 'purchase/requisition/trace',
        name: 'purchase-requisition-trace',
        meta: { title: '贵重追溯', module: 'purchase', view: 'trace' },
        component: () => import('@/views/purchase/requisition/index.vue'),
      },
      {
        path: 'purchase/emergency',
        name: 'purchase-requisition-emergency',
        meta: { title: '紧急审批', module: 'purchase' },
        component: () => import('@/views/purchase/emergency/index.vue'),
      },
      {
        path: 'purchase/delivery',
        name: 'purchase-delivery',
        meta: { title: '送货单', module: 'purchase' },
        component: () => import('@/views/purchase/delivery/index.vue'),
      },
      {
        path: 'purchase/allocation',
        name: 'purchase-allocation',
        meta: { title: '分给厨房', module: 'purchase' },
        component: () => import('@/views/purchase/allocation/index.vue'),
      },
      {
        path: 'purchase/cost',
        name: 'purchase-cost',
        meta: { title: '日成本', module: 'purchase' },
        component: () => import('@/views/purchase/cost/index.vue'),
      },
      {
        path: 'inventory/stock',
        name: 'inventory-stock',
        meta: { title: '用品库存', module: 'inventory' },
        component: () => import('@/views/inventory/stock/index.vue'),
      },
      {
        path: 'inventory/apply',
        name: 'inventory-apply',
        meta: { title: '申领备案', module: 'inventory' },
        component: () => import('@/views/inventory/apply/index.vue'),
      },
      {
        path: 'inventory/approval',
        name: 'inventory-approval',
        meta: { title: '用品审批', module: 'inventory' },
        component: () => import('@/views/inventory/approval/index.vue'),
      },
      {
        path: 'inventory/alert',
        name: 'inventory-alert',
        meta: { title: '安全库存告警', module: 'inventory' },
        component: () => import('@/views/inventory/alert/index.vue'),
      },
      {
        path: 'inventory/check',
        name: 'inventory-check',
        meta: { title: '贵重品账实', module: 'inventory' },
        component: () => import('@/views/inventory/check/index.vue'),
      },
      {
        path: 'system/user',
        name: 'system-user',
        meta: { title: '账号与权限', module: 'system' },
        component: () => import('@/views/system/user/index.vue'),
      },
    ],
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

router.beforeEach(async (to) => {
  const token = readToken()
  if (to.path === '/login') {
    return token ? '/dashboard' : true
  }
  if (!token) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  const user = useUserStore()
  if (verified !== token) {
    try {
      await user.loadMe()
      verified = token
    } catch {
      user.logout()
      return '/login'
    }
  }
  if (to.path === '/dashboard' || navigation(user.userInfo).some(g => g.links.some(l => l.path === to.path))) return true
  return '/dashboard'
})

router.afterEach((to) => {
  const title = (to.meta.title as string) || '酒店餐饮物资'
  document.title = `${title} · 酒店餐饮物资`
})

export default router
