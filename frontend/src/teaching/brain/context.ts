import { computed, shallowRef, watch, type Ref } from 'vue'
import { getKnowledgeGraph, type KnowledgeGraphData } from '../api/knowledge'
import type { CourseMap } from '../graph/useClassEvidence'
import type { TeachingOverview } from '../api/overview'
import { indexGraph, type Index } from '../graph/topology'

export function buildMap(overview: TeachingOverview): CourseMap | undefined {
  const graph = overview.graph
  if (
    !graph ||
    graph.courseId !== overview.rooms[0]?.id ||
    !Number.isSafeInteger(graph.graphVersion) ||
    graph.graphVersion < 0 ||
    !Array.isArray(graph.edges) ||
    graph.edges.length > 60000 ||
    !Array.isArray(graph.nodes)
  )
    return
  const confirmed = graph.nodes.filter((n) => n.status === 'CONFIRMED')
  if (
    confirmed.length !== overview.confirmedCount ||
    !confirmed.length ||
    confirmed.length > 4000 ||
    confirmed.some((n) => n.courseId !== graph.courseId || !Number.isSafeInteger(n.id) || n.id <= 0)
  )
    return
  const index = indexGraph(confirmed, graph.edges, [])
  if (index.byId.size !== confirmed.length) return
  return { index, courseId: graph.courseId, version: graph.graphVersion }
}

// A link from another view must still refer to this exact graph revision.
export function linkedNode(map: CourseMap, query: Record<string, unknown>) {
  if (
    typeof query.nodeId !== 'string' ||
    !/^[1-9]\d*$/.test(query.nodeId) ||
    query.courseId !== String(map.courseId) ||
    query.v !== String(map.version)
  )
    return
  const id = Number(query.nodeId)
  return map.index.byId.has(id) ? id : undefined
}

// The overview is deliberately sparse. Only course-level topic metadata is
// enriched here. Class quotes come from the separate visibility-checked lookup.
export function detailIndex(map: CourseMap, data: KnowledgeGraphData): Index | undefined {
  if (data.courseId !== map.courseId || data.graphVersion !== map.version || !Array.isArray(data.nodes))
    return
  const confirmed = data.nodes.filter((n) => n.status === 'CONFIRMED')
  const topics = new Map(confirmed.map((n) => [n.id, n]))
  if (
    confirmed.length !== map.index.nodes.length ||
    topics.size !== confirmed.length ||
    confirmed.some((n) => n.courseId !== map.courseId || map.index.byId.get(n.id)?.nodeName !== n.nodeName)
  )
    return
  const index = indexGraph(
    map.index.nodes.map((n) => {
      const { description, difficulty } = topics.get(n.id)!
      return { ...n, description, difficulty }
    }),
    map.index.edges,
    [],
  )
  index.danglingPrior = map.index.danglingPrior
  index.danglingAfter = map.index.danglingAfter
  return index
}

export function useTopicDetails(map: Readonly<Ref<CourseMap | undefined>>, needed: Readonly<Ref<boolean>>) {
  const cached = shallowRef<Index>()
  const problem = shallowRef('')
  watch(
    [map, needed],
    async ([graph, active], [old], onCleanup) => {
      if (graph !== old) cached.value = undefined
      problem.value = ''
      if (!graph || !active || cached.value) return
      const controller = new AbortController()
      onCleanup(() => controller.abort())
      try {
        const { data } = await getKnowledgeGraph(graph.courseId, controller.signal)
        if (controller.signal.aborted) return
        cached.value = detailIndex(graph, data)
        if (!cached.value) problem.value = '知识点或图谱版本已变更，请刷新后再使用。'
      } catch {
        if (!controller.signal.aborted) problem.value = '无法核对知识点说明和难度，请刷新重试。'
      }
    },
    { immediate: true, flush: 'sync' },
  )
  return { index: computed(() => (needed.value ? cached.value : map.value?.index)), problem }
}
