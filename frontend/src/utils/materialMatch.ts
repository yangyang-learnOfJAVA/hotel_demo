export type NamedMaterial = { itemName: string; category: string; unit: string }

function nameKey(value: string) {
  return value.normalize('NFKC').replace(/\s/g, '').toLowerCase()
}

// Used to rank suggestions, never to replace a submitted name automatically.
function commonTypoKey(value: string) {
  const characters: Record<string, string> = { 平: '苹', 罗: '萝', 波: '菠' }
  return Array.from(value, char => characters[char] ?? char).join('')
}

// One insertion, deletion, substitution or adjacent transposition. These are
// suggestions only: even a single character can identify a different ingredient.
function nearby(left: string, right: string) {
  const a = Array.from(left), b = Array.from(right)
  if (Math.min(a.length, b.length) < 2 || Math.abs(a.length - b.length) > 1) return false
  if (a.length === b.length) {
    const differences = a.map((char, i) => char === b[i] ? -1 : i).filter(i => i >= 0)
    if (differences.length === 1) return true
    const [i, j] = differences
    return differences.length === 2 && j === i + 1 && a[i] === b[j] && a[j] === b[i]
  }
  const short = a.length < b.length ? a : b
  const long = a.length < b.length ? b : a
  let i = 0, j = 0
  while (i < short.length && j < long.length) {
    if (short[i] === long[j]) { i++; j++ }
    else if (i === j) j++
    else return false
  }
  return true
}

export function materialSuggestions<T extends NamedMaterial>(name: string, catalog: T[], limit = 5): T[] {
  const key = nameKey(name)
  if (!key) return []
  const seen = new Set<string>()
  return catalog.map(item => {
    const candidate = nameKey(item.itemName)
    const rank = candidate === key ? 0 : candidate.includes(key) ? 1
      : nearby(key, candidate) ? (commonTypoKey(key) === commonTypoKey(candidate) ? 2 : 3) : 4
    return { item, rank }
  }).filter(({ item, rank }) => {
    const identity = JSON.stringify([item.itemName, item.category, item.unit])
    if (rank === 4 || seen.has(identity)) return false
    seen.add(identity)
    return true
  }).sort((a, b) => a.rank - b.rank).slice(0, limit).map(({ item }) => item)
}

export function needsNameConfirmation(name: string, catalog: NamedMaterial[], confirmedName?: string) {
  const key = nameKey(name)
  return !!key && confirmedName !== name && !catalog.some(item => nameKey(item.itemName) === key)
}
