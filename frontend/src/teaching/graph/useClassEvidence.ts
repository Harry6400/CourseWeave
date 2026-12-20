import { shallowRef, watch, type Ref } from 'vue'
import { getGraphInsight, type GraphInsight } from '../api/graphInsight'
import { isCurrent } from './insight'
import type { Index } from './topology'

export type CourseMap = { index: Index; courseId: number; version: number }

// Only a notebook notification may refresh an existing view in place. A different
// course, graph or class must clear its previous counts before the request starts.
export function useClassEvidence(
  map: Readonly<Ref<CourseMap | undefined>>,
  room: Readonly<Ref<number | undefined>>,
  refresh: () => number,
  policy: 'retain' | 'clear' = 'retain',
) {
  const report = shallowRef<GraphInsight>()
  const error = shallowRef('')
  const checking = shallowRef(false)
  let lastRevision = -1
  watch(
    [map, room, refresh],
    async ([graph, id], [previous, priorRoom], onCleanup) => {
      if (graph !== previous || id !== priorRoom) {
        report.value = undefined
        lastRevision = -1
      } else if (policy === 'clear') report.value = undefined
      checking.value = false
      error.value = ''
      if (!graph || id == null) return
      const controller = new AbortController()
      onCleanup(() => controller.abort())
      checking.value = true
      const { courseId, version, index } = graph
      try {
        const { data } = await getGraphInsight(courseId, id, version, controller.signal)
        if (controller.signal.aborted) return
        if (!isCurrent(data, courseId, id, version, index)) {
          error.value = '班级记录与当前图谱版本不一致，请刷新图谱后核对。'
        } else if (data.revision < lastRevision) {
          error.value = '收到较早的备课修订，请刷新后核对。'
        } else {
          lastRevision = data.revision
          report.value = data
        }
      } catch (e) {
        if (controller.signal.aborted) return
        const status = (e as { response?: { status?: number } })?.response?.status
        error.value = status === 403 ? '该班级已不可访问，请刷新后重新选择。'
          : status === 409 ? '图谱或班级已更新，请刷新图谱。'
          : '未能读取本班教学记录，请刷新后重试。'
      } finally {
        if (!controller.signal.aborted) {
          if (error.value) report.value = undefined
          checking.value = false
        }
      }
    },
    { immediate: true, flush: 'sync' },
  )
  return { report, error, checking }
}
