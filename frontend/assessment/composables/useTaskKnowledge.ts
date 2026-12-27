import { computed, ref, shallowRef, watch } from 'vue'
import {
  getKnowledgeGraph, validateReference, type KnowledgeGraphData, type ReferenceRequest,
} from '../../src/teaching/public'

export function useTaskKnowledge(course: () => number | undefined) {
  const graph = shallowRef<KnowledgeGraphData>()
  const loading = ref(false)
  const error = ref('')
  const reload = ref(0)
  const options = computed(() => (graph.value?.nodes ?? []).filter(node =>
    node.courseId === graph.value?.courseId && node.status === 'CONFIRMED' && Number.isSafeInteger(node.id) && node.id > 0))
  const names = computed(() => new Map(options.value.map(node => [node.id, node.nodeName])))

  watch([course, reload], async ([id], _, onCleanup) => {
    graph.value = undefined
    error.value = ''
    loading.value = !!id
    if (!id) return
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    try {
      const { data } = await getKnowledgeGraph(id, controller.signal)
      if (controller.signal.aborted) return
      if (data?.courseId !== id || !Number.isSafeInteger(data.graphVersion) || data.graphVersion < 0 || !Array.isArray(data.nodes)) {
        throw Error('图谱与当前课程不一致，请重新读取')
      }
      graph.value = data
    } catch (reason) {
      if (!controller.signal.aborted) error.value = reason instanceof Error ? reason.message : '读取知识图谱失败'
    } finally {
      if (!controller.signal.aborted) loading.value = false
    }
  }, { immediate: true, flush: 'sync' })

  // Verify every target before uploads or writes. The server repeats this check under the course lock.
  async function check(classIds: number[], ids: number[]): Promise<Omit<ReferenceRequest, 'classId'>> {
    const current = graph.value
    if (!current || current.courseId !== course()) throw Error('请先读取本课程的知识图谱')
    if (!classIds.length) throw Error('请选择开放的教学班')
    const knowledgeNodeIds = [...new Set(ids)]
    if (!knowledgeNodeIds.length || knowledgeNodeIds.length > 100) throw Error('请选择 1 到 100 个已确认的知识点')
    if (knowledgeNodeIds.some(id => !names.value.has(id))) throw Error('有知识点已失效，请重新选择')
    const selection = { courseId: current.courseId, graphVersion: current.graphVersion, knowledgeNodeIds }
    await Promise.all(classIds.map(async classId => {
      const { data } = await validateReference({ ...selection, classId })
      const returned = new Set(data.nodes.map(node => node.id))
      if (graph.value !== current || data.courseId !== selection.courseId || data.classId !== classId ||
          data.graphVersion !== selection.graphVersion || returned.size !== knowledgeNodeIds.length ||
          knowledgeNodeIds.some(id => !returned.has(id))) {
        throw Error('课程、班级或知识点已变化，请重新核对')
      }
    }))
    return selection
  }

  return { graph, loading, error, options, names, check, refresh: () => { reload.value++ } }
}
