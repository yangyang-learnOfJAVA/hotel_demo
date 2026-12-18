import { toRaw } from 'vue'

interface Page<T> { rows: T[]; total: number }
const readers = new WeakMap<object, (pageNum: number) => Promise<Page<unknown>>>()

export function bindExportPages<T>(rows: T[], fetch: (page: number) => Promise<Page<T>>) {
  readers.set(rows, fetch)
}

export async function exportablePage<T, Q extends { pageNum?: number; pageSize?: number }>(
  fetch: (query: Q) => Promise<Page<T>>, query: Q,
) {
  const filters = { ...query }
  const page = await fetch(filters)
  readers.set(page.rows, pageNum => fetch({ ...filters, pageNum, pageSize: 100 }))
  return page
}

export async function* exportPages<T>(rows: T[]) {
  const fetch = readers.get(toRaw(rows))
  if (!fetch) {
    yield rows
    return
  }
  let count = 0
  for (let n = 1; ; n++) {
    const page = await fetch(n)
    count += page.rows.length
    yield page.rows as T[]
    if (count >= page.total) break
    if (!page.rows.length) throw new Error('列表已变化，请刷新后重新导出')
  }
}

export function saveCsv(name: string, rows: string[][]) {
  const quote = (value: string) => quoteCsvCell(value)
  const blob = new Blob(['\ufeff', rows.map(row => row.map(quote).join(',')).join('\r\n')], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = name + '.csv'
  // Attach the download link for browsers that ignore clicks on detached anchors.
  link.style.display = 'none'
  document.body.appendChild(link)
  try {
    link.click()
  } finally {
    link.remove()
    setTimeout(() => URL.revokeObjectURL(url), 10000)
  }
}

/** CSV 单元格：防止文本被 Excel 当作公式执行，同时保留负数等正常数字。 */
export function quoteCsvCell(value: string) {
  const safe = /^\s*[=+@-]/.test(value) && !/^-?\d+(\.\d+)?$/.test(value) ? "'" + value : value
  return '"' + safe.replace(/"/g, '""') + '"'
}
