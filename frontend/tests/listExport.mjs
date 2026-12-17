import assert from 'node:assert/strict'
import { ref } from 'vue'
import { exportablePage, exportPages, quoteCsvCell } from '../src/utils/listExport.ts'

assert.equal(quoteCsvCell('=1+1'), '"\'=1+1"')
assert.equal(quoteCsvCell('=SUM(A1:A2)'), '"\'=SUM(A1:A2)"')
assert.equal(quoteCsvCell('-12.5'), '"-12.5"')
assert.equal(quoteCsvCell('a"b'), '"a""b"')

const source = Array.from({ length: 5 }, (_, index) => index + 1)
const calls = []
async function fetchPage(query) {
  calls.push({ ...query })
  const start = (query.pageNum - 1) * query.pageSize
  return { rows: source.slice(start, start + query.pageSize), total: source.length }
}
const firstLoad = await exportablePage(fetchPage, { pageNum: 2, pageSize: 2, keyword: '白菜' })
assert.deepEqual(firstLoad.rows, [3, 4])
const reactiveRows = ref(firstLoad.rows)
const exported = []
for await (const batch of exportPages(reactiveRows.value)) exported.push(...batch)
assert.deepEqual(exported, source)
assert.deepEqual(calls, [
  { pageNum: 2, pageSize: 2, keyword: '白菜' },
  { pageNum: 1, pageSize: 100, keyword: '白菜' },
])

const plain = [{ id: 1 }, { id: 2 }]
const plainBatch = []
for await (const batch of exportPages(plain)) plainBatch.push(...batch)
assert.deepEqual(plainBatch, plain)
