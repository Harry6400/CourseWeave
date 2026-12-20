import { onBeforeUnmount, onMounted, watch, type Ref } from 'vue'
import request from '../../api/request'
import type { KnowledgeGraphData } from '../api/knowledge'

type Revision = Pick<KnowledgeGraphData, 'courseId' | 'graphVersion'>
type GraphView = { view: KnowledgeGraphData; example: boolean }

export function useGraphSync(options: {
  graph: Ref<KnowledgeGraphData | undefined>
  stale: Ref<boolean>
  paused: () => boolean
  read: (courseId: number, signal: AbortSignal) => Promise<GraphView>
  apply: (next: GraphView) => void
}) {
  const { graph, stale, paused } = options
  let active: AbortController | undefined
  let timer: number | undefined
  let mounted = false
  let polling = true
  let notified = false
  let classesChanged = false
  // A lagging full response must never replace a newer advertised revision.
  let minimum = 0

  function cancel() {
    active?.abort()
    active = undefined
  }

  async function check() {
    const current = graph.value
    if (!mounted || !current || document.hidden || paused() || classesChanged || active) return
    if (!notified && !polling) return
    const { courseId, graphVersion } = current
    const controller = new AbortController()
    active = controller
    const { signal } = controller
    let checkingVersion = !notified
    try {
      // A broadcast has no payload. Re-read under this tab's own course permissions.
      if (checkingVersion) {
        const { data } = await request.get<unknown, { data: Revision }>(
          '/api/knowledge/v1/graph-version',
          { params: { courseId }, signal, skipGlobalErrorMessage: true },
        )
        if (signal.aborted || data?.courseId !== courseId || !Number.isSafeInteger(data.graphVersion)) return
        if (data.graphVersion <= graphVersion) return
        minimum = Math.max(minimum, data.graphVersion)
        checkingVersion = false
      }
      stale.value = true
      const next = await options.read(courseId, signal)
      if (signal.aborted || graph.value !== current || paused() || document.hidden) return
      if (next.view.graphVersion < Math.max(graphVersion, minimum)) return
      active = undefined
      if (next.view.graphVersion > graphVersion) options.apply(next)
      notified = false
      stale.value = false
    } catch (error) {
      // Older deployments can still respond to tab broadcasts and manual refreshes.
      const status = (error as { response?: { status?: number } })?.response?.status
      if (!signal.aborted && checkingVersion && (status === 404 || status === 405)) polling = false
    } finally {
      if (active === controller) active = undefined
    }
  }
  watch(graph, () => {
    cancel()
    classesChanged = false
    minimum = 0
  }, { flush: 'sync' })
  watch(paused, (blocked) => {
    if (blocked) cancel()
    else if (notified || minimum) queueMicrotask(check)
  }, { flush: 'sync' })
  function visibilityChanged() {
    if (document.hidden) cancel()
    else void check()
  }
  onMounted(() => {
    mounted = true
    timer = window.setInterval(check, 6000)
    document.addEventListener('visibilitychange', visibilityChanged)
    window.addEventListener('focus', check)
  })
  onBeforeUnmount(() => {
    mounted = false
    cancel()
    window.clearInterval(timer)
    document.removeEventListener('visibilitychange', visibilityChanged)
    window.removeEventListener('focus', check)
  })

  return (classes: boolean) => {
    cancel()
    if (classes) {
      // Graph-only refresh cannot verify a changed class list or access scope.
      classesChanged = true
      stale.value = true
    } else {
      notified = true
      void check()
    }
  }
}
