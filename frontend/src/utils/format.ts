const ROLE_LABEL: Record<string, string> = {
  KITCHEN: '厨房员工',
  ADMIN: '管理员',
  WAREHOUSE: '仓管',
  APPLICANT: '申领人',
  BUYER: '采购',
}

export function roleLabel(code?: string) {
  if (!code) return ''
  return ROLE_LABEL[code] || code
}

export function formatTime(value?: string | null) {
  if (!value) return '—'
  return value.replace('T', ' ').slice(0, 19)
}

export function formatQty(value?: number | string | null) {
  if (value === null || value === undefined || value === '') return '—'
  const n = Number(value)
  if (Number.isNaN(n)) return String(value)
  return new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 3 }).format(n)
}

export function formatPrice(value?: number | string | null) {
  if (value === null || value === undefined || value === '') return '—'
  const n = Number(value)
  if (Number.isNaN(n)) return String(value)
  return new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 6 }).format(n)
}

export function formatMoney(value?: number | string | null) {
  if (value === null || value === undefined || value === '') return '—'
  const n = Number(value)
  if (Number.isNaN(n)) return String(value)
  return new Intl.NumberFormat('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 }).format(n)
}

export function kindLabel(kind?: string, customName?: string) {
  if (kind === 'KITCHEN') return '食材厨房'
  if (kind === 'OFFICE') return '办公用品'
  if (kind === 'CUSTOM') return customName || '自定义分类'
  return kind || '—'
}

export function txnLabel(type?: string) {
  if (type === 'IN') return '入库'
  if (type === 'OUT_APPLY') return '申领出库'
  if (type === 'ADJUST') return '调整'
  return type || '—'
}

export function todayText() {
  const date = new Date()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${date.getFullYear()}-${month}-${day}`
}
