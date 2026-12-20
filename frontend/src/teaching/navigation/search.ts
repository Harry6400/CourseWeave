import type { Entry } from './catalog'

function compact(value: string) {
  return value.normalize('NFKC').toLowerCase().replace(/[\s·_./—-]+/gu, '')
}

// A single insertion, deletion, substitution or adjacent transposition. No distance matrix per keypress.
function near(a: string, b: string) {
  if (a.length < 3 || b.length < 3 || Math.abs(a.length - b.length) > 1) return false
  let i = 0
  while (i < a.length && a[i] === b[i]) i++
  if (a.length > b.length) return a.slice(i + 1) === b.slice(i)
  if (a.length < b.length) return a.slice(i) === b.slice(i + 1)
  return a.slice(i + 1) === b.slice(i + 1) ||
    (a[i] === b[i + 1] && a[i + 1] === b[i] && a.slice(i + 2) === b.slice(i + 2))
}

function prepare(entry: Entry) {
  const name = compact(entry.name)
  const aliases = entry.group ? entry.terms.split(' ').map(compact) : [compact(entry.terms)]
  const place = entry.group ? compact(entry.place) : ''
  return { entry, name, aliases, place, all: [name, ...aliases, place].join(' ') }
}
function score(item: ReturnType<typeof prepare>, key: string, parts: string[]) {
  const { name, place, aliases, all } = item
  if (name === key) return 120
  if (aliases.includes(key)) return 112
  if (place === key) return 107
  if (name.startsWith(key)) return 100
  if (name.includes(key)) return 94
  if (aliases.some(a => a.includes(key))) return 88
  if (parts.length > 1 && parts.every(word => all.includes(word))) return 81
  if (place.includes(key)) return 77
  // Teachers often interchange the action and object, e.g. 课时规划 and 规划课时.
  if (key.length >= 4 && key.length <= 12 && item.entry.group) {
    for (let i = 2; i <= key.length - 2; i++) {
      if (all.includes(key.slice(0, i)) && all.includes(key.slice(i))) return 73
    }
  }
  if (near(key, name) || aliases.some(a => near(key, a))) {
    // Keep the requested action ahead of a shorter noun (导花名册 vs 花名册).
    return [name, ...aliases].some(a => a[0] === key[0] && near(key, a)) ? 65 : 61
  }
  // Permit gaps such as “导花名册” for “导入花名册”, keeping the character order.
  if (key.length < 2 || key.length > 24) return 0
  for (const word of [name, ...aliases]) {
    if (word.length <= key.length || word.length > key.length * 3) continue
    let cursor = 0
    for (const c of word) if (c === key[cursor] && ++cursor === key.length) return 53
  }
  return 0
}

export function makeIndex(entries: Entry[]) {
  const items = entries.map(prepare)
  return (text: string, limit = 8) => {
    const clean = text.slice(0, 80).trim().replace(/^(?:请问|我想要?|我要|帮我|怎么|如何|在哪儿?|哪里)+/u, '')
      .replace(/(?:在哪里|在哪儿?|怎么弄|怎么做|[?？。])+$/u, '').trim()
    const key = compact(clean)
    if (!key) return []
    const parts = clean.split(/\s+/u).map(compact)
    const best: { score: number; entry: Entry }[] = []
    for (const item of items) {
      const points = score(item, key, parts)
      if (points <= 0) continue
      let i = best.length
      while (i && best[i - 1].score < points) i--
      if (i < limit) {
        best.splice(i, 0, { score: points, entry: item.entry })
        if (best.length > limit) best.pop()
      }
    }
    return best
  }
}
