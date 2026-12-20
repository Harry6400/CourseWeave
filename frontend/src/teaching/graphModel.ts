import type { KnowledgeGraphData } from './api/knowledge'
import type { CourseResource } from './api/resources'
import { linkedIds } from './materialCoverage'

export const relationLabels: Record<string, string> = {
  PREREQUISITE: '前置', PRECEDES: '前置', CONTAINS: '包含', RELATED: '关联', APPLIES_TO: '应用', EXPLAINS: '解释',
}

// Longest completed prerequisite path. Containment depth is a different concept.
// Old cycles cannot be ordered, so leave those nodes in the default group.
function prerequisiteStages(ids: number[], prerequisites: Map<number, number[]>) {
  const next = new Map<number, number[]>()
  const pending = new Map<number, number>()
  for (const [id, parents] of prerequisites) {
    pending.set(id, parents.length)
    for (const parent of parents) {
      const targets = next.get(parent) ?? []
      targets.push(id)
      next.set(parent, targets)
    }
  }
  const stages = new Map<number, number>()
  const queue = ids.filter(id => !pending.has(id))
  for (const id of queue) {
    let stage = 0
    for (const parent of prerequisites.get(id) ?? []) stage = Math.max(stage, stages.get(parent)! + 1)
    stages.set(id, stage)
    for (const target of next.get(id) ?? []) {
      const remaining = pending.get(target)! - 1
      pending.set(target, remaining)
      if (!remaining) queue.push(target)
    }
  }
  return stages
}

export function graphModel(graph: Pick<KnowledgeGraphData, 'nodes' | 'edges'>, resources: CourseResource[] | null) {
  const byNode = new Map<number, CourseResource[]>()
  for (const resource of resources ?? []) {
    for (const id of linkedIds(resource.knowledgeNodeIdsJson) ?? []) {
      const list = byNode.get(id) ?? []
      list.push(resource)
      byNode.set(id, list)
    }
  }

  const names = new Map(graph.nodes.map(node => [node.id, node.nodeName]))
  const prerequisites = new Map<number, number[]>()
  const edges = graph.edges.filter(edge => names.has(edge.sourceNodeId) && names.has(edge.targetNodeId))
    .map(edge => {
      if (edge.relationType === 'PREREQUISITE' || edge.relationType === 'PRECEDES') {
        const list = prerequisites.get(edge.targetNodeId) ?? []
        list.push(edge.sourceNodeId)
        prerequisites.set(edge.targetNodeId, list)
      }
      return {
        ...edge, source: String(edge.sourceNodeId), target: String(edge.targetNodeId),
        relation: relationLabels[edge.relationType] || edge.relationType,
      }
    })
  const stages = prerequisiteStages([...names.keys()], prerequisites)
  const nodes = graph.nodes.map(node => {
    const linked = byNode.get(node.id) ?? []
    return {
      id: String(node.id), rawId: node.id, name: node.nodeName, parentId: node.parentId,
      sourceLocation: node.sourceLocation, sourceQuote: node.sourceQuote,
      code: node.nodeCode ?? '', description: node.description ?? '',
      difficulty: node.difficulty || '基础', level: Math.max(1, node.level),
      stage: stages.get(node.id) ?? 0,
      prerequisites: (prerequisites.get(node.id) ?? []).map(id => names.get(id)!),
      resources: linked, resourceCount: resources === null ? '—' : linked.length,
    }
  })
  return { nodes, edges }
}

export type GraphNode = ReturnType<typeof graphModel>['nodes'][number]
export type GraphEdge = ReturnType<typeof graphModel>['edges'][number]
type Point = { x: number; y: number }
export type Positions = Record<string, Point>

export function layoutKey(teacherId: number | undefined, courseId: number) {
  return teacherId && courseId ? `courseweave:layout:v1:${teacherId}:${courseId}` : ''
}

export function readPositions(key: string): Positions {
  if (!key) return {}
  try {
    const saved = JSON.parse(localStorage.getItem(key) ?? '{}')
    return Object.fromEntries(Object.entries(saved).filter(([id, value]) => {
      const point = value as Point | null
      return /^\d+$/.test(id) && point && [point.x, point.y].every(n => Number.isFinite(n) && n >= 0 && n <= 1)
    })) as Positions
  } catch {
    return {}
  }
}

// Use relative positions, independent of zoom, the available window size and the current filter.
export function placeNodes(nodes: Pick<GraphNode, 'id' | 'level' | 'parentId' | 'stage'>[], saved: Positions, portrait = false) {
  const points: Positions = {}
  const directed = nodes.some(node => node.stage > 0)
  const columnLayout = directed && !portrait
  const group = (node: typeof nodes[number]) => directed ? node.stage : node.level
  const ordered = [...nodes].sort((a, b) =>
    group(a) - group(b) || a.level - b.level || (a.parentId ?? 0) - (b.parentId ?? 0) || Number(a.id) - Number(b.id))
  const capacity = columnLayout || portrait
    ? Math.max(4, Math.ceil(Math.sqrt(ordered.length / 1.5)))
    : Math.max(2, Math.ceil(Math.sqrt(ordered.length * 1.5)))
  const rows: typeof ordered[] = []
  for (const node of ordered) {
    const last = rows.at(-1)
    if (last?.length && last.length < capacity && group(last[0]!) === group(node)) last.push(node)
    else rows.push([node])
  }
  rows.forEach((row, r) => {
    row.forEach((node, c) => {
      const along = (r + 0.5) / rows.length
      const across = (c + 0.5) / row.length
      points[node.id] = saved[node.id] ?? (columnLayout ? { x: along, y: across } : { x: across, y: along })
    })
  })
  return points
}

// A direct link can skip a prerequisite stage. Bend only if an intermediate
// node would hide the link or its label. ECharts uses a quadratic Bézier curve.
export function edgeCurve(from: Point, to: Point, points: Point[], size: number, width: number, height: number) {
  const dx = to.x - from.x
  const dy = to.y - from.y
  const length = Math.hypot(dx, dy)
  if (length <= size) return
  const clearance = size / 2 + 18
  let positive = 0
  let negative = 0
  for (const point of points) {
    if (point === from || point === to) continue
    const x = point.x - from.x
    const y = point.y - from.y
    const t = (x * dx + y * dy) / (dx * dx + dy * dy)
    const distance = (x * dy - y * dx) / length
    if (t <= 0 || t >= 1 || Math.abs(distance) >= clearance) continue
    const factor = 2 * t * (1 - t) * length
    positive = Math.max(positive, (clearance + distance) / factor)
    negative = Math.max(negative, (clearance - distance) / factor)
  }
  if (!positive) return
  const towardCentre = (width - from.x - to.x) * dy - (height - from.y - to.y) * dx
  return positive < negative || (positive === negative && towardCentre >= 0)
    ? Math.min(.65, positive) : -Math.min(.65, negative)
}
