const digits = '零一二三四五六七八九'
export function quantity(input: string): number {
  const value = input.normalize('NFKC').trim().replace(/两/g, '二').replace(/〇/g, '零')
  const sign = value.match(/^(?:减少|减|[-−负])/)
  if (sign) {
    const magnitude = value.slice(sign[0].length).trim()
    return /^(?:减少|减|[-−负])/.test(magnitude) ? NaN : -quantity(magnitude)
  }
  if (value === '半') return 0.5
  if (/^\d+(\.\d+)?$/.test(value)) return Number(value)
  if (!/^[零一二三四五六七八九十百千]+(点[零一二三四五六七八九]+)?$/.test(value)) return NaN
  const [integer, fraction = ''] = value.split('点')
  const factors: Record<string, number> = { 十: 10, 百: 100, 千: 1000 }
  let total = 0, current = 0, previous = 10000
  for (const char of integer) {
    const factor = factors[char]
    if (!factor) current = current * 10 + digits.indexOf(char)
    else {
      if (factor >= previous) return NaN
      total += (current || 1) * factor
      previous = factor
      current = 0
    }
  }
  return total + current + Number('0.' + Array.from(fraction, c => digits.indexOf(c)).join(''))
}

export function validRequisitionQuantity(value: number) {
  return Number.isFinite(value) && value !== 0 && Math.abs(value) < 1e15
    && /^-?\d+(?:\.\d{1,3})?$/.test(String(value))
}

const measure = /((?:减少|减|[-−负])?(?:\d+(?:\.\d+)?|[零〇一二两三四五六七八九十百千点]+|半))(公斤|千克|毫升|kg|ml|斤儿|斤|金(?!针菇|枪鱼|桔|橘|瓜)|克|个|只|箱|包|条|把|棵|瓶|盒|份|袋|桶|件|块|根|颗|盘|升|头(?!鲍)|板|筐|框|打|扎|支|g)/gi

function cleanName(text: string) {
  const name = text.replace(/^(?:还有|以及|再要|再来|和(?!牛)|再|要|的)+/, '').replace(/(?:需要|要|以及|和|再)$/, '')
  return name.replace(/^([零〇一二两三四五六七八九十百千]+)头(?=鲍鱼)/, (original, grade: string) => {
    const size = quantity(grade)
    return Number.isInteger(size) && size > 0 ? size + '头' : original
  })
}

export function parseOrder(text: string) {
  const items: { itemName: string; unit: string; quantity: number }[] = []
  const failures: string[] = []
  const corrections = new Set<string>()
  for (const raw of text.normalize('NFKC').split(/[,;。、！？!?\n]|另外|然后|再要|再来|还有/)) {
    const line = raw.replace(/\s/g, '').replace(/^(今天|明天|后天)?(需要|要|来|加|买|申报)?/, '')
    if (!line) continue
    const matches = Array.from(line.matchAll(measure))
    const first = matches[0]
    if (!first) {
      failures.push(raw.trim())
      continue
    }
    // 同一段按首个数量的位置区分「两斤白菜三斤土豆」和「白菜两斤土豆三斤」
    const prefix = first.index === 0
    const rows = matches.map((match, i) => {
      const previous = matches[i - 1]
      const name = prefix
        ? line.slice(match.index + match[0].length, matches[i + 1]?.index)
        : line.slice(previous ? previous.index + previous[0].length : 0, match.index)
      return { itemName: cleanName(name), unit: match[2] === '金' ? '斤' : match[2], quantity: quantity(match[1]) }
    })
    const last = matches[matches.length - 1]
    if ((!prefix && last.index + last[0].length !== line.length) ||
        rows.some(row => !row.itemName || !validRequisitionQuantity(row.quantity))) {
      failures.push(raw.trim())
      continue
    }
    for (const m of matches) {
      if (m[2] === '金') corrections.add(m[0] + ' → ' + m[1] + '斤')
    }
    items.push(...rows)
  }
  return { items, failures, corrections: [...corrections] }
}
