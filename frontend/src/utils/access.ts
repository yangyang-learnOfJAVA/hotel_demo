import type { UserInfo } from '@/types/api'

export function navigation(user: UserInfo | null) {
  const role = user?.roles?.[0]
  const admin = role === 'ADMIN'
  const warehouse = role === 'WAREHOUSE'
  const applicant = role === 'APPLICANT'
  const buyer = role === 'BUYER'
  const kitchen = role === 'KITCHEN' && !!user?.stationName
  const groups: { title: string; key: string; links: { path: string; title: string }[] }[] = []
  function group(key: string, title: string, links: [boolean, string, string][]) {
    const allowed = links.filter(([show]) => show).map(([, path, label]) => ({ path: '/' + key + '/' + path, title: label }))
    if (allowed.length) groups.push({ key, title, links: allowed })
  }
  group('purchase', '采购请配', [
    [admin || buyer || kitchen, 'requisition', '申报工作台'],
    [kitchen, 'requisition/edit', '新建申报'],
    [admin, 'requisition/review', '申报审核'],
    [admin || buyer || kitchen, 'requisition/sheet', kitchen ? '申报记录' : '申报总表'],
    [admin || buyer || kitchen || warehouse, 'emergency', '紧急审批'],
    [admin || kitchen, 'requisition/losses', '贵重食材登记'],
    [admin || buyer, 'requisition/trace', '贵重追溯'],
    [admin || buyer, 'delivery', '送货单'],
    [admin || buyer, 'allocation', '分给厨房'],
    [admin || buyer, 'cost', '日成本'],
  ])
  group('inventory', '库存申领', [
    [admin || warehouse, 'stock', '用品库存'],
    [admin || warehouse || applicant, 'apply', warehouse ? '申领记录' : '申领备案'],
    [admin || warehouse, 'alert', '安全库存告警'],
    [admin || warehouse, 'check', '贵重品账实'],
  ])
  group('master', '主数据', [[admin, 'supplier', '供应商']])
  group('system', '系统管理', [[admin, 'user', '账号与权限']])
  return groups
}
