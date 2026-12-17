import type { KitchenAllocationLine } from '@/api/purchase'

export function purchaseDate(value: unknown) {
  if (typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value)) return value
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit',
  }).format(new Date())
}

export function money(value: number | null) {
  return value == null ? '—' : value.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

export function allocated(line: KitchenAllocationLine) {
  return line.splits.reduce((sum, split) => sum + Math.round(split.quantity * 1000), 0) / 1000
}

export function remaining(line: KitchenAllocationLine) {
  return line.quantity == null ? null : Math.round((line.quantity - allocated(line)) * 1000) / 1000
}
