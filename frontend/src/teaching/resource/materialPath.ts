import type { KnowledgeGraphData, KnowledgeNodeRecord } from '../api/knowledge'
import { indexGraph, learningPath, type Index } from '../graph/topology'
import type { Scope } from './scope'
import type { LocationQuery } from 'vue-router'
import type { Edition } from '../api/editions'

export function readKnowledgeIds(raw: string | null | undefined): number[] {
  if (!raw) return []
  try {
    const ids: unknown = JSON.parse(raw)
    if (!Array.isArray(ids) || !ids.every((id) => Number.isSafeInteger(id) && id > 0)) return []
    return [...new Set<number>(ids)]
  } catch {
    return []
  }
}

export interface TaggedMaterial {
  id: number
  classId: number
  title: string
  knowledgeIds: number[]
  scope: Scope
  status: 'published' | 'draft'
}

export function materialIndex(graph: KnowledgeGraphData, courseId: number) {
  if (
    graph.courseId !== courseId ||
    !Number.isSafeInteger(graph.graphVersion) ||
    graph.graphVersion < 0 ||
    !Array.isArray(graph.edges) ||
    !Array.isArray(graph.nodes)
  )
    return
  const nodes = graph.nodes.filter(
    (n) =>
      n.status === 'CONFIRMED' &&
      n.courseId === courseId &&
      Number.isSafeInteger(n.id) &&
      n.id > 0 &&
      n.nodeName?.trim(),
  )
  if (!nodes.length || new Set(nodes.map((n) => n.id)).size !== nodes.length) return
  return { courseId, version: graph.graphVersion, graph: indexGraph(nodes, graph.edges, []) }
}
export type MaterialIndex = NonNullable<ReturnType<typeof materialIndex>>

/** The resource list must never silently turn an obsolete graph link into an unfiltered one. */
export function materialTarget(query: LocationQuery, index: MaterialIndex | undefined, open: number[]) {
  if (query.nodeId === undefined) return {}
  if (!index || query.courseId !== String(index.courseId) || query.v !== String(index.version))
    return { error: '课程或图谱版本已变化，请从当前图谱重新选点。' }
  if (query.classId !== undefined && !open.some((id) => String(id) === query.classId))
    return { error: '指定教学班未开放或不属于本课，请重新选择。' }
  const node = index.graph.nodes.find((n) => String(n.id) === query.nodeId)
  if (!node) return { error: '该知识点已变更或尚未确认，请重新选点。' }
  return { node }
}

/** Mirrors EditionService.confirm: retain manual tags, replace only the old quote IDs. */
export function reviewedIds(file: TaggedMaterial | undefined, edition: Edition, positions: number[]) {
  const retained = new Set(file?.knowledgeIds)
  for (const old of edition.confirmed) retained.delete(old.nodeId)
  for (const i of positions) if (edition.hits[i]) retained.add(edition.hits[i].nodeId)
  return [...retained]
}

export function visibleIn(row: TaggedMaterial, room: number) {
  return row.status === 'published' && (row.scope === '*' || row.scope.includes(room))
}

/** Count each published file once even if several classes can read it. */
export function materialCoverage(graph: Index, files: TaggedMaterial[], openRooms: number[]) {
  const byTopic = new Map<number, TaggedMaterial[]>()
  const open = new Set(openRooms)
  for (const file of files) {
    if (
      file.status !== 'published' ||
      !open.size ||
      (file.scope !== '*' && !file.scope.some((id) => open.has(id)))
    )
      continue
    for (const id of file.knowledgeIds) {
      if (!graph.byId.has(id)) continue
      if (!byTopic.has(id)) byTopic.set(id, [])
      byTopic.get(id)!.push(file)
    }
  }
  const count = (id: number) => byTopic.get(id)?.length ?? 0
  const focus = [...byTopic.keys()].sort((a, b) => count(b) - count(a) || a - b)[0]
  return { byTopic, count, focus }
}

export type MaterialCoverage = ReturnType<typeof materialCoverage>

export const maxPackSize = 12

/** Each bit represents one available topic. Project the visible index once in lesson order. */
function smallestSet(sets: TaggedMaterial[][]) {
  const byFile = new Map<TaggedMaterial, number>()
  for (const [i, files] of sets.entries()) {
    for (const file of files) {
      byFile.set(file, (byFile.get(file) ?? 0) | (1 << i))
    }
  }

  const all = (1 << sets.length) - 1
  const masks = new Map<number, TaggedMaterial>()
  let widest = 0
  for (const [file, mask] of byFile) {
    if (mask === all) return [file]
    if (masks.has(mask)) continue // Keep the first (newest) file for equivalent coverage.
    masks.set(mask, file)
    let width = 0
    for (let bits = mask; bits; bits &= bits - 1) width++ // Clear one covered topic per step.
    widest = Math.max(widest, width)
  }
  if (widest <= 1) return [...masks.values()]

  // No file covers more than "widest" targets. Stop only when the bound is attained.
  const lowerBound = Math.ceil(sets.length / widest)
  // At most 4096 slots. Iterate only reached states in discovery order, preserving ties.
  const plans = new Array<TaggedMaterial[] | undefined>(all + 1)
  plans[0] = []
  const states = [0]
  for (const [mask, file] of masks) {
    const reached = states.length
    for (let i = 0; i < reached; i++) {
      const state = states[i]
      const next = state | mask
      if (next === state) continue
      const items = plans[state]!
      const best = plans[next]
      if (best && best.length <= items.length + 1) continue
      const pick = [...items, file]
      if (next === all && pick.length === lowerBound) return pick
      if (!best) states.push(next)
      plans[next] = pick
    }
  }
  return plans[all] ?? []
}

/** A planner lesson may span several branches. Do not add prerequisites from a different lesson. */
export function lessonPack(index: MaterialIndex, coverage: MaterialCoverage, target: number, raw: unknown) {
  // A 90-minute period has 87 usable minutes and each topic costs at least five.
  if (typeof raw !== 'string' || raw.length > 17 * 17) return
  const keys = raw.split(',')
  if (!keys.length || keys.length > 17 || new Set(keys).size !== keys.length) return
  const topics = keys.map(Number)
  if (!topics.includes(target) || topics.some((id, i) =>
    String(id) !== keys[i] || !index.graph.byId.has(id) || index.graph.danglingPrior.has(id))) return
  const covered = topics.filter((id) => coverage.count(id) > 0)
  const missing = topics.filter((id) => !coverage.count(id)).map((id) => index.graph.byId.get(id)!.nodeName)
  const sets = covered.map((id) => coverage.byTopic.get(id)!)
  const exact = covered.length <= maxPackSize
  const materials = exact ? smallestSet(sets)
    : [...new Map(sets.map(([file]) => [file.id, file])).values()]
  return { topics, materials, missing, exact }
}

export function materialPlan(index: MaterialIndex, coverage: MaterialCoverage, target: number) {
  const { graph } = index
  if (!graph.byId.has(target)) return
  const related = (ids?: number[]) =>
    [...new Set(ids)]
      .map((id) => graph.byId.get(id)!)
      .sort((a, b) => coverage.count(b.id) - coverage.count(a.id) || a.id - b.id)
  const before = related(graph.before.get(target))
  const after = related(graph.after.get(target))
  const path = learningPath(graph, target)
  const invalid = path.cycle || [...path.ids].some((id) => graph.danglingPrior.has(id))
  const missing = before.filter((n) => !coverage.count(n.id))
  // Bound the optimiser even on imported maps. For a large fan-in offer just the goal.
  const onlyTarget = before.length + 1 > maxPackSize
  const requested = new Set(onlyTarget ? [target] : [target, ...before.map((n) => n.id)])
  const topics = path.order.filter((id) => requested.has(id) && coverage.count(id))
  const materials = invalid || !coverage.count(target) ? [] : smallestSet(topics.map((id) => coverage.byTopic.get(id)!))
  return { before, after, missing, topics, materials, onlyTarget, invalid }
}

/** Count newly covered points per selected room, with published alternatives deduplicated.
 * The previous edition may be replaced or withdrawn. Count losses only when no other file remains. */
export function projectCoverage(
  index: MaterialIndex,
  files: TaggedMaterial[],
  roomIds: number[],
  ids: number[],
  scope: Scope,
  previousId?: number,
  series?: { ids: number[]; replacing: boolean },
) {
  // Publishing a different file only displaces the selected rooms. Editing an existing scope can withdraw it.
  const related = new Set(series?.ids)
  if (previousId != null) related.add(previousId)
  const current = files.filter((file) => file.status === 'published' && related.has(file.id))
  const next = new Set(ids.filter((id) => index.graph.byId.has(id)))
  const involved = new Set([...current.flatMap(file => file.knowledgeIds).filter(id => index.graph.byId.has(id)), ...next])
  const alternatives = new Map<number, Set<number> | '*'>()
  for (const file of files) {
    if (file.status === 'draft' || related.has(file.id)) continue
    for (const id of file.knowledgeIds) {
      if (!involved.has(id)) continue
      const seen = alternatives.get(id)
      if (seen === '*') continue
      if (file.scope === '*') alternatives.set(id, '*')
      else {
        const rooms = seen ?? new Set()
        for (const room of file.scope) rooms.add(room)
        alternatives.set(id, rooms)
      }
    }
  }
  const audience = scope === '*' ? null : new Set(scope)
  return roomIds.flatMap((room) => {
    const willShow = !audience || audience.has(room)
    const displaced = current.filter(file => visibleIn(file, room) &&
      (willShow || (!series?.replacing && file.id === previousId)))
    if (!willShow && !displaced.length) return []
    const previous = new Set(displaced.flatMap(file => file.knowledgeIds))
    const gained: KnowledgeNodeRecord[] = []
    const lost: KnowledgeNodeRecord[] = []
    for (const id of involved) {
      const others = alternatives.get(id)
      if (others === '*' || others?.has(room)) continue
      const had = previous.has(id)
      const has = willShow && next.has(id)
      if (!had && has) gained.push(index.graph.byId.get(id)!)
      if (had && !has) lost.push(index.graph.byId.get(id)!)
    }
    return [{ room, gained, lost }]
  })
}
