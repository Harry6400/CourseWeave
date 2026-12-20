import type { Index } from '../graph/topology'
import type { Brief, Focus } from './classFocus'

/**
 * Search breadth-first through prerequisites only. A source for a prerequisite is a
 * possible opening example, never a claim that the current topic has a citation.
 * Resolve equal-length choices by count of confirmed excerpts, then stable id.
 */
export function closestSource(index: Index, row: Focus, byId: Brief['byId']) {
  if (row.record.quotes || row.reach === undefined) return
  const next = new Map<number, number>()
  const root = row.node.id
  let layer = [root]
  while (layer.length) {
    let best: Focus | undefined
    const upstream: number[] = []
    for (const from of layer) {
      for (const id of index.before.get(from) ?? []) {
        if (id === root || next.has(id)) continue
        const item = byId.get(id)
        if (!item) continue
        next.set(id, from)
        upstream.push(id)
        const count = item.record.quotes
        if (
          count &&
          (!best || count > best.record.quotes || (count === best.record.quotes && id < best.node.id))
        )
          best = item
      }
    }
    if (best) {
      const chain = [best.node.id]
      while (chain[chain.length - 1] !== root) chain.push(next.get(chain[chain.length - 1])!)
      return { source: best, chain }
    }
    layer = upstream
  }
}

export function branches(index: Index, focus: Focus, brief: Brief, first?: number) {
  const id = focus.node.id
  function ranked(edges?: number[], ahead?: number) {
    const ids = new Set(edges)
    ids.delete(id)
    const items = brief.rows.filter((item) => ids.has(item.node.id))
    const pos = items.findIndex((item) => item.node.id === ahead)
    if (pos > 0) items.unshift(...items.splice(pos, 1))
    return items
  }
  return [
    { label: '直接先修', items: ranked(index.before.get(id), first) },
    { label: '直接后续', items: ranked(index.after.get(id)) },
  ]
}
