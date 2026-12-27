import { graphSearch } from './pythonSearch'
import type { KnowledgeEdgeRecord, KnowledgeNodeRecord } from '../api/knowledge'

export type Node = KnowledgeNodeRecord
export type Edge = KnowledgeEdgeRecord
export type Lens = 'all' | 'near' | 'path' | 'unit'
export interface Section {
  id: number
  title: string
}
export const difficulties = ['入门', '基础', '进阶', '综合']
export const relations: Record<string, string> = {
  PREREQUISITE: '先修',
  CONTAINS: '包含',
  EXPLAINS: '解释',
  RELATED: '相关',
  APPLIES_TO: '应用',
}
export const kind = (e: Edge) => (e.relationType === 'PRECEDES' ? 'PREREQUISITE' : e.relationType)
export const opposite = (e: Edge, id: number) => (e.targetNodeId === id ? e.sourceNodeId : e.targetNodeId)
export const code = (n: Node) => n.nodeCode || 'KN-' + n.id
export const isPrior = (e: Edge) => kind(e) === 'PREREQUISITE'
export const tier = (n: Node) => Math.max(0, difficulties.indexOf(n.difficulty || '基础'))
export const issues = ['孤立知识点', '未关联章节', '缺少说明', '名称重复', '缺少引文'] as const
export type Issue = (typeof issues)[number]

function append<T>(map: Map<number, T[]>, id: number, value: T) {
  const current = map.get(id)
  if (current) current.push(value)
  else map.set(id, [value])
}

export function indexGraph(nodes: Node[], edges: Edge[], sections: Section[]) {
  const byId = new Map(nodes.map((n) => [n.id, n]))
  const chapter = new Map(sections.map((c) => [c.id, c.title]))
  const incident = new Map<number, Edge[]>()
  const before = new Map<number, number[]>(),
    after = new Map<number, number[]>()
  const names = new Map<string, number>()
  const search = new Map<number, string>()
  const tidy = (text: string) => text.trim().toLowerCase()
  const valid = edges.filter((e) => byId.has(e.sourceNodeId) && byId.has(e.targetNodeId))
  const danglingPrior = new Set(
    edges
      .filter((e) => isPrior(e) && byId.has(e.targetNodeId) && !byId.has(e.sourceNodeId))
      .map((e) => e.targetNodeId),
  )
  const danglingAfter = new Set(
    edges
      .filter((e) => isPrior(e) && byId.has(e.sourceNodeId) && !byId.has(e.targetNodeId))
      .map((e) => e.sourceNodeId),
  )
  for (const e of valid) {
    const { sourceNodeId: s, targetNodeId: t } = e
    append(incident, s, e)
    append(incident, t, e)
    if (isPrior(e)) {
      append(before, t, s)
      append(after, s, t)
    }
  }
  for (const n of nodes) {
    const key = tidy(n.nodeName)
    names.set(key, (names.get(key) || 0) + 1)
    search.set(n.id, tidy([n.nodeName, code(n), chapter.get(n.catalogNodeId ?? 0), n.description].join(' ')))
  }
  const checks = new Map<Issue, Node[]>(issues.map((i) => [i, []]))
  let hub = nodes[0]
  for (const n of nodes) {
    if ((incident.get(n.id)?.length ?? 0) > (incident.get(hub.id)?.length ?? 0)) hub = n
    if (!incident.has(n.id)) checks.get('孤立知识点')!.push(n)
    if (!chapter.has(n.catalogNodeId ?? 0)) checks.get('未关联章节')!.push(n)
    if (!n.description?.trim()) checks.get('缺少说明')!.push(n)
    if ((names.get(tidy(n.nodeName)) ?? 0) > 1) checks.get('名称重复')!.push(n)
    if (!n.sourceQuote?.trim()) checks.get('缺少引文')!.push(n)
  }
  return { byId, chapter, incident, before, after, search, nodes, edges: valid, checks, hub, danglingPrior, danglingAfter }
}
export type Index = ReturnType<typeof indexGraph>

export function findNodes(g: Index, q: string) {
  return graphSearch(g, code)(q).hits.map((item) => item.node)
}

/** Shortest undirected distance for exploration, independent of prerequisite order.
 * Keep one real edge for each first visit so the reading view never invents a link. */
export function neighborhood(g: Index, start: number, depth: number) {
  const ids = new Set([start])
  const layers: number[][] = []
  const via = new Map<number, Edge>()
  let layer = [start]
  for (let i = 0; i < depth && layer.length; i++) {
    const next: number[] = []
    for (const id of layer)
      for (const e of g.incident.get(id) ?? []) {
        const v = opposite(e, id)
        if (!ids.has(v)) {
          ids.add(v)
          via.set(v, e)
          next.push(v)
        }
      }
    if (next.length) layers.push(next)
    layer = next
  }
  return { start, ids, layers, via }
}

export type Neighborhood = ReturnType<typeof neighborhood>

export function vicinity(g: Index, start: number, depth: number) {
  return neighborhood(g, start, depth).ids
}

export function connectionTo(area: Neighborhood, destination: number) {
  const route: { id: number; edge?: Edge }[] = []
  let id = destination
  while (id !== area.start) {
    const edge = area.via.get(id)
    if (!edge) return []
    route.push({ id, edge })
    id = opposite(edge, id)
  }
  route.push({ id })
  return route.reverse()
}

export interface PathFork { at: number; next: number; choices: number[] }

/** Reverse breadth-first depths identify all shortest continuations. Follow only the
 * teacher's chosen chain, since the number of complete paths may be exponential. */
export function learningPath(g: Index, target: number, from?: number, choices?: ReadonlyMap<number, number>) {
  const forks: PathFork[] = []
  const omitted: number[] = []
  if (!g.byId.has(target)) return { order: [], cycle: false, ids: new Set<number>(), forks, omitted, missing: true }
  const next = new Map<number, number>()
  const depth = new Map([[target, 0]])
  const queue = [target],
    ids = new Set(queue)
  for (let i = 0; i < queue.length; i++) {
    const v = queue[i]
    for (const u of g.before.get(v) ?? []) {
      if (ids.has(u)) continue
      next.set(u, v)
      depth.set(u, depth.get(v)! + 1)
      ids.add(u)
      queue.push(u)
    }
  }
  const degree = new Map(queue.map((id) => [id, g.before.get(id)?.length ?? 0]))
  const order = queue.filter((id) => degree.get(id) === 0).reverse()
  for (let i = 0; i < order.length; i++) {
    for (const v of g.after.get(order[i]) ?? []) {
      if (!ids.has(v)) continue
      degree.set(v, degree.get(v)! - 1)
      if (!degree.get(v)) order.push(v)
    }
  }
  const missing = queue.some(id => g.danglingPrior.has(id))
  if (order.length !== ids.size) return { order: [], cycle: true, ids, missing, forks, omitted }
  if (from != null) {
    const chain: number[] = []
    if (ids.has(from)) {
      let current = from
      while (current !== target) {
        chain.push(current)
        const first = next.get(current)!
        const remaining = depth.get(current)! - 1
        const routes = new Set([first])
        for (const id of g.after.get(current) ?? []) if (depth.get(id) === remaining) routes.add(id)
        const preferred = choices?.get(current)
        const selected = preferred != null && routes.has(preferred) ? preferred : first
        if (routes.size > 1) forks.push({ at: current, next: selected, choices: [...routes] })
        current = selected
      }
      chain.push(target)
    }
    const included = new Set(chain)
    return { order: chain, cycle: false, ids: included, missing, forks, omitted: order.filter(id => !included.has(id)) }
  }
  return { order, cycle: false, ids, missing, forks, omitted }
}

export function edgeProblem(g: Index, source: number, target: number, type: string, ignore?: number) {
  if (source === target) return '知识点不能连接自身'
  if (
    (g.incident.get(source) || []).some(
      (e) => e.id !== ignore && kind(e) === type &&
        ((e.sourceNodeId === source && e.targetNodeId === target) ||
          (type === 'RELATED' && e.sourceNodeId === target && e.targetNodeId === source)),
    )
  )
    return '这条关系已经存在'
  if (type !== 'PREREQUISITE' && type !== 'CONTAINS') return ''
  const queue = [target]
  const prev = new Map<number, number>([[target, source]])
  for (let i = 0; i < queue.length; i++) {
    const u = queue[i]
    for (const e of g.incident.get(u) ?? []) {
      if (e.id === ignore || kind(e) !== type || e.sourceNodeId !== u) continue
      const v = e.targetNodeId
      if (v === source) {
        const chain = [source, u]
        while (chain.at(-1) !== target) chain.push(prev.get(chain.at(-1)!)!)
        chain.push(source)
        return (
          '会形成循环：' +
          chain
            .reverse()
            .map((id) => g.byId.get(id)?.nodeName)
            .join(' → ')
        )
      }
      if (!prev.has(v)) {
        prev.set(v, u)
        queue.push(v)
      }
    }
  }
  return ''
}
