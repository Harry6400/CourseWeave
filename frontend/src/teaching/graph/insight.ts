import type { GraphInsight, InsightNode } from '../api/graphInsight'
import type { Index } from './topology'

export const layers = {
  retest: '独立复测',
  observation: '课堂观察',
  material: '资料引文',
  design: '教学设计',
}
export type Layer = keyof typeof layers

const colors = {
  practice: { ink: '#a13d20', soft: '#ffebe2' },
  pending: { ink: '#865000', soft: '#fff0cb' },
  unresolved: { ink: '#5958a1', soft: '#eeedff' },
  recorded: { ink: '#0d7667', soft: '#daf4ed' },
  empty: { ink: '#597084', soft: '#edf2f6' },
}
export type Tone = keyof typeof colors
interface Badge {
  text: string
  ink: string
  soft: string
  muted: boolean
}
export type Badges = Map<number, Badge>

const count = (n: number) => Number.isSafeInteger(n) && n >= 0
export function isCurrent(snapshot: GraphInsight, course: number, room: number, version: number, index: Index) {
  if (
    !snapshot ||
    snapshot.courseId !== course ||
    snapshot.classId !== room ||
    snapshot.graphVersion !== version ||
    !count(snapshot.revision) ||
    typeof snapshot.partialMaterials !== 'boolean' ||
    typeof snapshot.partialNotebook !== 'boolean' ||
    !Array.isArray(snapshot.nodes)
  )
    return false
  const ids = new Set<number>()
  for (const n of snapshot.nodes) {
    if (!n || index.byId.get(n.nodeId)?.status !== 'CONFIRMED' || ids.has(n.nodeId)) return false
    ids.add(n.nodeId)
    if (
      ![n.quotes, n.designs, n.observed, n.passed, n.needsPractice, n.pending].every(count) ||
      n.pending + n.passed + n.needsPractice > n.observed
    )
      return false
  }
  return true
}

/** Reverse topological union counts a downstream topic once even on converging paths. */
export function prerequisiteReach(index: Index) {
  const ids = index.nodes
    .filter((n) => n.status === 'CONFIRMED')
    .map((n) => n.id)
    .sort((a, b) => a - b)
  const positions = new Map(ids.map((id, slot) => [id, slot]))
  if (ids.length > 4000 || index.edges.length > 60000) return { reason: '图谱过大，未计算后续范围' }
  const after = ids.map((id) =>
    (index.after.get(id) ?? []).filter((target) => positions.has(target)).sort((a, b) => a - b),
  )
  const degree = new Uint32Array(ids.length)
  for (const successors of after) for (const next of successors) degree[positions.get(next)!]++
  const order = ids.filter((_, i) => degree[i] === 0)
  for (let i = 0; i < order.length; i++) {
    for (const next of after[positions.get(order[i])!]) {
      if (!--degree[positions.get(next)!]) order.push(next)
    }
  }
  if (order.length !== ids.length) return { reason: '存在先修环，未计算后续范围' }

  const stride = Math.ceil(ids.length / 32)
  const masks = new Uint32Array(ids.length * stride)
  const totals = new Map<number, number>()
  for (let i = order.length - 1; i >= 0; i--) {
    const id = order[i]
    const slot = positions.get(id)!
    const offset = slot * stride
    for (const next of after[slot]) {
      const successor = positions.get(next)!
      masks[offset + (successor >>> 5)] |= 1 << (successor & 31)
      for (let k = 0; k < stride; k++) masks[offset + k] |= masks[successor * stride + k]
    }
    let total = 0
    for (let k = 0; k < stride; k++) for (let bits = masks[offset + k]; bits; bits &= bits - 1) total++
    totals.set(id, total)
  }
  function targets(id: number) {
    const slot = positions.get(id)
    if (slot === undefined) return []
    return ids.filter((_, i) => masks[slot * stride + (i >>> 5)] & (1 << (i & 31)))
  }
  function precedes(source: number, destination: number) {
    const from = positions.get(source)
    const to = positions.get(destination)
    return from !== undefined && to !== undefined && !!(masks[from * stride + (to >>> 5)] & (1 << (to & 31)))
  }
  return { totals, targets, order, precedes }
}

export const noConclusion = (n: InsightNode) => n.observed - n.passed - n.needsPractice - n.pending

function categories(layer: Layer, n: InsightNode, partial: boolean) {
  const states: { tone: Tone; label: string; text: string }[] = []
  const shown = (total: number) => (partial ? '≥' : '') + total
  if (layer === 'retest') {
    if (n.needsPractice)
      states.push({ tone: 'practice', label: '需复练', text: '复练 ' + shown(n.needsPractice) })
    if (n.pending) states.push({ tone: 'pending', label: '待复测', text: '待测 ' + shown(n.pending) })
    if (noConclusion(n))
      states.push({ tone: 'unresolved', label: '未核实', text: '待核 ' + shown(noConclusion(n)) })
    if (!states.length && n.passed)
      states.push({ tone: 'recorded', label: '已核实', text: '通过 ' + shown(n.passed) })
    if (!states.length && !partial) states.push({ tone: 'empty', label: '无观察', text: '无观察' })
  } else {
    const [value, label] =
      layer === 'material'
        ? [n.quotes, '引文']
        : layer === 'design'
          ? [n.designs, '设计']
          : [n.observed, '观察']
    if (value) states.push({ tone: 'recorded', label: '有' + label, text: label + ' ' + shown(value) })
    else if (!partial) states.push({ tone: 'empty', label: '无' + label, text: '无' + label })
  }
  if (!states.length) states.push({ tone: 'empty', label: '数据不全', text: '待核对' })
  return states
}

export function projectInsight(
  index: Index,
  snapshot: GraphInsight,
  reach: ReturnType<typeof prerequisiteReach>,
  layer: Layer,
  filter?: Tone,
) {
  const rows = new Map(snapshot.nodes.map((n) => [n.nodeId, n]))
  const groups = new Map<Tone, { tone: Tone; label: string; ink: string; soft: string; count: number }>()
  const badges: Badges = new Map()
  const partial = layer === 'material' ? snapshot.partialMaterials : snapshot.partialNotebook
  const priority: Tone[] = ['practice', 'pending', 'unresolved', 'empty', 'recorded']
  const items = index.nodes
    .filter((node) => node.status === 'CONFIRMED')
    .map((node) => {
      const record = rows.get(node.id) ?? {
        nodeId: node.id,
        quotes: 0,
        designs: 0,
        observed: 0,
        passed: 0,
        needsPractice: 0,
        pending: 0,
      }
      const states = categories(layer, record, partial)
      for (const { tone, label } of states) {
        const group = groups.get(tone)
        if (group) group.count++
        else groups.set(tone, { tone, label, ...colors[tone], count: 1 })
      }
      const matched = states.find((s) => s.tone === filter)
      const active = matched ?? states[0]
      const muted = !!filter && !matched
      const badge = { ...colors[active.tone], text: active.text, muted }
      badges.set(node.id, badge)
      const weight =
        active.tone === 'practice' ? record.needsPractice : active.tone === 'pending' ? record.pending : 0
      return {
        node,
        record,
        badge,
        rank: priority.indexOf(active.tone),
        reach: reach.totals?.get(node.id),
        weight,
      }
    })
  const byId = new Map(items.map((item) => [item.node.id, item]))
  const ranked = items
    .filter((item) => !item.badge.muted)
    .sort(
      (a, b) =>
        a.rank - b.rank || (b.reach ?? 0) - (a.reach ?? 0) || b.weight - a.weight || a.node.id - b.node.id,
    )
  const legend = priority.flatMap((tone) => groups.get(tone) ?? [])
  return { badges, legend, ranked, byId }
}

export type InsightProjection = ReturnType<typeof projectInsight>
export type Reach = ReturnType<typeof prerequisiteReach>
