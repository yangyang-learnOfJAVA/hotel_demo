import assert from 'node:assert/strict'
import fs from 'node:fs'
import { materialSuggestions, needsNameConfirmation } from '../src/utils/materialMatch.ts'

const catalog = [
  { itemName: '苹果', category: '水果', unit: '斤' },
  { itemName: '苹果', category: '水果', unit: '斤' },
  { itemName: '苹果醋', category: '调料', unit: '瓶' },
  { itemName: '胡萝卜', category: '蔬菜', unit: '斤' },
  { itemName: '小龙虾', category: '水产', unit: '斤' },
  { itemName: '西瓜', category: '水果', unit: '斤' },
  { itemName: '麒麟西瓜', category: '水果', unit: '斤' },
]
assert.equal(materialSuggestions('平果', catalog)[0].itemName, '苹果')
assert.equal(materialSuggestions('胡罗卜', catalog)[0].itemName, '胡萝卜')
assert.equal(materialSuggestions('龙小虾', catalog)[0].itemName, '小龙虾')
assert.equal(materialSuggestions('胡卜', catalog)[0].itemName, '胡萝卜')
assert.equal(materialSuggestions('胡萝萝卜', catalog)[0].itemName, '胡萝卜')
assert.equal(materialSuggestions('苹果', catalog).filter(x => x.itemName === '苹果').length, 1)
assert.deepEqual(materialSuggestions('完全不同新品名', catalog), [])
assert.deepEqual(materialSuggestions('', catalog), [])
assert.deepEqual(materialSuggestions('果', [{ itemName: '虾', category: '水产', unit: '斤' }]), [])
assert.equal(needsNameConfirmation('平果', catalog), true)
assert.equal(needsNameConfirmation('平果', catalog, '平果'), false)
assert.equal(needsNameConfirmation('胡罗卜', catalog, '平果'), true)
assert.equal(needsNameConfirmation('新品种', catalog), true)
assert.equal(needsNameConfirmation('苹果', catalog), false)
assert.equal(needsNameConfirmation('西瓜', catalog), false)
assert.equal(needsNameConfirmation('麒麟西瓜', catalog), false)
assert.equal(needsNameConfirmation('苹 果', catalog), false)
assert.equal(catalog[0].itemName, '苹果')
const source = JSON.parse(fs.readFileSync(new URL('../../backend/hotel-modules/hotel-purchase/src/main/resources/kitchen/requisition-catalog.json', import.meta.url), 'utf8'))
const pastry = source.departments.find(x => x.name === '点心').items
assert.equal(materialSuggestions('平果', pastry)[0].itemName, '苹果', '实际岗位目录应优先展示常见错字候选')
console.log('物料品名候选与确认检查通过')
