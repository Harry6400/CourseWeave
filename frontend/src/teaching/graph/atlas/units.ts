import { isPrior, kind, type Index, type Node } from '../topology'

export type Unit = {
  id: number
  label: string
  type: '单元' | '章节' | '相邻主题' | '未分组'
  members: Node[]
}
export type Bridge = { source: number; target: number; count: number; prior: number }
export type Partition = { units: Unit[]; unitOf: Map<number, Unit>; bridges: Bridge[] }

export function nodeSummary(total: number, roots: number) {
  const parts = []
  if (roots) parts.push(roots + ' 个单元')
  if (total > roots || !roots) parts.push(total - roots + ' 个知识点')
  return parts.join('、')
}

/** Local teaching order only. Never imply the whole course's prerequisites have been met. */
export function unitOrder(index: Index, root: number) {
  const children = new Set(index.nodes.filter(n => n.parentId === root).map(n => n.id))
  for (const e of index.incident.get(root) ?? []) {
    if (e.sourceNodeId !== root || kind(e) !== 'CONTAINS') continue
    const parent = index.byId.get(e.targetNodeId)?.parentId
    if (parent == null || !index.byId.has(parent)) children.add(e.targetNodeId)
  }
  if (children.has(root) || children.size > 99) return []
  // Take the earliest available item in author order, keeping parallel branches stable.
  const order: number[] = []
  const nodes = index.nodes.filter(n => children.has(n.id))
  while (children.size) {
    const ready = nodes.find(n => children.has(n.id) && !index.before.get(n.id)?.some(id => children.has(id)))
    if (!ready || index.danglingPrior.has(ready.id)) return []
    order.push(ready.id)
    children.delete(ready.id)
  }
  return order
}

/**
 * Use the author's hierarchy before the catalogue. For an unstructured import,
 * keep adjacent concepts together in bounded groups, without adding graph edges.
 */
export function partitionGraph(index: Index): Partition {
  const units: Unit[] = []
  const unitOf = new Map<number, Unit>()
  const bridges: Bridge[] = []
  const result = { units, unitOf, bridges }
  if (index.nodes.length < 18) return result
  const parents = new Map<number, number>()
  for (const item of index.nodes) {
    if (item.parentId != null && index.byId.has(item.parentId)) parents.set(item.id, item.parentId)
  }
  for (const edge of index.edges) {
    if (kind(edge) === 'CONTAINS' && !parents.has(edge.targetNodeId))
      parents.set(edge.targetNodeId, edge.sourceNodeId)
  }
  const roots = new Map<number, number>()
  function rootOf(id: number) {
    const seen = new Set<number>()
    let cursor = id
    while (parents.has(cursor) && !roots.has(cursor)) {
      if (seen.has(cursor)) {
        cursor = Math.min(...seen)
        break
      }
      seen.add(cursor)
      cursor = parents.get(cursor)!
    }
    const root = roots.get(cursor) ?? cursor
    for (const n of seen) roots.set(n, root)
    return root
  }
  function group(items: Node[], key: (n: Node) => number) {
    const itemsById = new Map<number, Node[]>()
    for (const item of items) {
      const id = key(item)
      if (!itemsById.has(id)) itemsById.set(id, [])
      itemsById.get(id)!.push(item)
    }
    return itemsById
  }
  function add(unit: Unit) {
    units.push(unit)
    for (const node of unit.members) unitOf.set(node.id, unit)
  }
  const remainder: Node[] = []
  for (const [id, members] of group(index.nodes, (n) => rootOf(n.id))) {
    if (members.length === 1) remainder.push(members[0])
    else add({ id, members, type: '单元', label: index.byId.get(id)!.nodeName })
  }
  const loose: Node[] = []
  for (const [key, members] of group(remainder, (n) => n.catalogNodeId ?? 0)) {
    const name = index.chapter.get(key)
    if (!name || members.length < 2) loose.push(...members)
    else add({ id: members[0].id, members, type: '章节', label: name })
  }

  // Prefer prerequisite neighbours. Never coerce an unrelated point into a topic.
  const remaining = new Set(loose.map((n) => n.id))
  const ungrouped: Node[] = []
  const degree = (n: Node) => index.incident.get(n.id)?.length ?? 0
  loose.sort((a, b) => degree(b) - degree(a) || a.id - b.id)
  for (const first of loose) {
    if (!remaining.delete(first.id)) continue
    const members = [first]
    for (let i = 0; i < members.length && members.length < 10; i++) {
      const current = members[i].id
      const incident = [...(index.incident.get(current) ?? [])]
      incident.sort((a, b) => Number(isPrior(b)) - Number(isPrior(a)) || a.id - b.id)
      for (const e of incident) {
        const peer = e.sourceNodeId === current ? e.targetNodeId : e.sourceNodeId
        if (remaining.delete(peer)) members.push(index.byId.get(peer)!)
        if (members.length === 10) break
      }
    }
    if (members.length === 1) ungrouped.push(first)
    else add({ id: first.id, members, type: '相邻主题', label: first.nodeName })
  }
  if (ungrouped.length) {
    add({ id: ungrouped[0].id, members: ungrouped, type: '未分组', label: '其他知识点' })
  }
  const order = new Map(index.nodes.map((n, i) => [n.id, i]))
  units.sort((a, b) => {
    const left = index.byId.get(a.id)!
    const right = index.byId.get(b.id)!
    if (left.sourceType === 'TEMPLATE' && right.sourceType === 'TEMPLATE' && left.nodeCode && right.nodeCode)
      return left.nodeCode.localeCompare(right.nodeCode, 'en', { numeric: true })
    return order.get(a.id)! - order.get(b.id)!
  })
  const weights = new Map<string, Bridge>()
  for (const edge of index.edges) {
    const a = unitOf.get(edge.sourceNodeId)!
    const b = unitOf.get(edge.targetNodeId)!
    if (a === b || kind(edge) === 'CONTAINS') continue
    const key = a.id + ':' + b.id
    const bridge = weights.get(key) ?? { source: a.id, target: b.id, count: 0, prior: 0 }
    bridge.count++
    if (isPrior(edge)) bridge.prior++
    weights.set(key, bridge)
  }
  bridges.push(...weights.values())
  return result
}

export function canSummarize(p: Partition) {
  return p.units.length >= 2 && p.units.length <= 36
}

export function coreTopic(g: Index, unit: Unit) {
  let best = unit.members[0]
  let max = -1
  for (const n of unit.members) {
    if (n.id === unit.id && unit.type === '单元') continue
    const score = (g.before.get(n.id)?.length ?? 0) + (g.after.get(n.id)?.length ?? 0)
    if (score > max) {
      max = score
      best = n
    }
  }
  return best.id
}
