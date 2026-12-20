import type { JoinKey } from '../lesson'
import type { Input } from './catalog'

export interface JoinSource {
  left: readonly JoinKey[]
  right: readonly JoinKey[]
  drop: boolean
}

interface Group {
  left: Map<string, number>
  right: Map<string, number[]>
}

interface Pair {
  left: number
  right: number
}

interface Omission extends Pair {
  kept: number
}

export interface Witness {
  left: number[]
  right: number[]
  extra?: Pair
  missing?: Omission
}

function witness(extra?: Pair, missing?: Omission): Witness {
  const rows = (...ids: (number | undefined)[]) =>
    [...new Set(ids.filter((id): id is number => id !== undefined))].sort((a, b) => a - b)
  return {
    left: rows(extra?.left, missing?.left),
    right: rows(extra?.right, missing?.kept, missing?.right),
    extra,
    missing,
  }
}

/**
 * Minimize input rows after preferring equal-size, unequal pair sets. All IDs are 1-based.
 * A mismatch at equal size needs both an extra pair and a suppressed duplicate.
 * A duplicate needs L + R + R. The extra pair needs one more row in the same second-key
 * group, or two more rows in a disjoint group. No enumeration of subsets is necessary.
 */
export function minimumJoin(source: JoinSource): Witness | undefined {
  const { left, right, drop } = source
  if (!left.length || !right.length || left.length > 150 || right.length > 150) {
    throw Error('每张表需要 1 至 150 行数据。')
  }
  const groups = new Map<string, Group>()
  left.forEach(([first, second], i) => {
    const g = groups.get(second) ?? { left: new Map<string, number>(), right: new Map<string, number[]>() }
    if (!g.left.has(first)) g.left.set(first, i + 1)
    groups.set(second, g)
  })
  right.forEach(([first, second], i) => {
    const g = groups.get(second)
    if (!g) return
    const ids = g.right.get(first) ?? []
    if (ids.length < 2) ids.push(i + 1)
    g.right.set(first, ids)
  })

  let extra: Pair | undefined, missing: Omission | undefined, twoByTwo: Witness | undefined
  for (const group of groups.values()) {
    // Among two distinct keys, at least one differs from any given key.
    const rightKeys = [...group.right.keys()].slice(0, 2)
    const leftKeys = [...group.left.keys()].slice(0, 2)
    for (const [key, id] of group.left) {
      const other = rightKeys.find((candidate) => candidate !== key)
      const added = other === undefined ? undefined : { left: id, right: group.right.get(other)![0] }
      extra ??= added
      const matches = group.right.get(key)
      if (!drop || !matches || matches.length < 2) continue
      const lost = { left: id, kept: matches[0], right: matches[1] }
      missing ??= lost
      // At equal input size, prefer 1 × 3 to 2 × 2 for fewer classroom checks.
      if (added) return witness(added, lost)
      const alt = leftKeys.find((candidate) => candidate !== key)
      if (alt !== undefined) {
        twoByTwo ??= witness({ left: group.left.get(alt)!, right: matches[0] }, lost)
      }
    }
  }
  if (twoByTwo) return twoByTwo
  if (extra || missing) return witness(extra, missing)
}

/** Only equality and row order matter. Project at most three key classes and two date classes. */
export function projection(source: JoinSource, found: Witness, preserveCodes = false): Input {
  const labels = [new Map<string, string>(), new Map<string, string>()]
  const literal =
    preserveCodes &&
    [...source.left, ...source.right].every((row) => /^[A-C]$/.test(row[0]) && /^[1-9]$/.test(row[1]))
  function encode(row: JoinKey) {
    if (literal) return row.join('')
    return row
      .map((value, column) => {
        const map = labels[column]
        if (!map.has(value)) map.set(value, (column === 0 ? 'ABC' : '12')[map.size])
        return map.get(value)
      })
      .join('')
  }
  return {
    first: found.left.map((id) => encode(source.left[id - 1])).join(', '),
    second: found.right.map((id) => encode(source.right[id - 1])).join(', '),
    mode: source.drop ? 'dedup' : 'all',
  }
}
