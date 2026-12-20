import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useClassEvidence } from './useClassEvidence'
import type { useCourseMap } from './useCourseMap'
import { prerequisiteReach, projectInsight, type Layer, type Tone } from './insight'

export function useGraphInsight(map: ReturnType<typeof useCourseMap>, stale: () => boolean) {
  const route = useRoute()
  const enabled = ref(false)
  const chosen = ref<number>()
  const rooms = computed(() => map.course.value?.classes.filter((c) => c.status === 'OPEN') ?? [])
  const visible = computed(() => enabled.value && !map.preview.value && !!map.graph.value?.nodes.length)
  const room = computed(() =>
    chosen.value == null ? rooms.value[0] : rooms.value.find((c) => c.id === chosen.value),
  )
  const refresh = ref(0)
  const scope = computed(() => {
    const graph = map.graph.value
    if (!visible.value || !graph || map.busy.value || map.error.value || stale()) return
    return { courseId: graph.courseId, version: graph.graphVersion, index: map.index.value }
  })
  const { report: snapshot, error } = useClassEvidence(
    scope, computed(() => room.value?.id), () => refresh.value, 'clear',
  )
  const message = computed(() => stale() ? '班级或图谱已更新，请刷新图谱后核对。' : error.value)
  const layer = ref<Layer>('retest')
  const focus = ref<Tone>()
  const reach = computed(() => prerequisiteReach(map.index.value))
  const projection = computed(() =>
    snapshot.value
      ? projectInsight(map.index.value, snapshot.value, reach.value, layer.value, focus.value)
      : undefined,
  )

  watch(
    [() => route.query.insights, () => route.query.classId],
    ([requested, classId]) => {
      enabled.value = requested === '1'
      chosen.value =
        classId === undefined
          ? undefined
          : typeof classId === 'string' && /^[1-9]\d*$/.test(classId) && Number.isSafeInteger(Number(classId))
            ? Number(classId)
            : -1
    },
    { immediate: true },
  )
  watch(
    [layer, scope, room, refresh],
    () => {
      focus.value = undefined
    },
    { flush: 'sync' },
  )

  function highlight(tone?: Tone) {
    focus.value = tone === focus.value ? undefined : tone
    const view = projection.value
    if (!view || !focus.value || !view.ranked.length) return
    const current = view.badges.get(map.selected.value ?? 0)
    if (!current || current.muted) map.locate(view.ranked[0].node.id)
  }

  function trace(start: number, target: number) {
    map.explore('path', target)
    map.from.value = start
  }

  return {
    enabled,
    visible,
    chosen,
    rooms,
    room,
    snapshot,
    message,
    layer,
    focus,
    reach,
    projection,
    highlight,
    trace,
    reload: () => refresh.value++,
  }
}
