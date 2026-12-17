import assert from 'node:assert/strict'
import { parseOrder, quantity } from '../src/utils/quantity.ts'
const expected = [
  { itemName: '大鲈鱼', quantity: 5, unit: '斤' },
  { itemName: '小白菜', quantity: 3, unit: '斤' },
]
for (const input of ['明天要五金大鲈鱼三斤小白菜','五斤大鲈鱼和三斤小白菜','大鲈鱼五斤小白菜三斤','明天要 5 斤大鲈鱼，再要 3 斤小白菜','大鲈鱼五金，小白菜三斤']) {
  assert.deepEqual(parseOrder(input).items, expected, input)
}
assert.deepEqual(parseOrder('明天要五金大鲈鱼三斤小白菜').corrections,['五金 → 五斤'])
assert.deepEqual(parseOrder('三文鱼十二斤，10头鲍鱼六个，半斤金针菇，黄瓜').items, [
  { itemName: '三文鱼', quantity: 12, unit: '斤' },
  { itemName: '10头鲍鱼', quantity: 6, unit: '个' },
  { itemName: '金针菇', quantity: 0.5, unit: '斤' },
])
assert.deepEqual(parseOrder('白菜两斤，黄瓜').failures,['黄瓜'])
assert.deepEqual(parseOrder('五斤三斤白菜').items,[])

assert.equal(quantity('－2'), -2)
assert.equal(quantity('负两'), -2)
assert.ok(Number.isNaN(quantity('--2')))
for (const input of ['白菜-2斤', '白菜减两斤', '减少两斤白菜', '负两斤白菜']) {
  assert.deepEqual(parseOrder(input).items, [{ itemName: '白菜', quantity: -2, unit: '斤' }], input)
}
assert.deepEqual(parseOrder('白菜0斤').items, [])

assert.deepEqual(parseOrder('十头鲍鱼六个').items, [{ itemName: '10头鲍鱼', quantity: 6, unit: '个' }])
assert.deepEqual(parseOrder('10头鲍鱼').failures, ['10头鲍鱼'])
assert.deepEqual(parseOrder('鲍鱼10个').items, [{ itemName: '鲍鱼', quantity: 10, unit: '个' }])
assert.deepEqual(parseOrder('10头鲍鱼0.0001个').items, [])
