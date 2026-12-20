import { computed, onBeforeUnmount, ref, shallowRef, watch, type Ref } from 'vue'
import {
  getRemoval,
  getRemovals,
  restoreRemoval,
  type RemovalPage,
  type RemovalPreview,
  type RemovalSummary,
  type RestoreResult,
} from '../../api/graphRecovery'

interface Scope {
  courseId: number
  version: number
}

const refreshMessage = '图谱版本已变化。请关闭窗口，刷新图谱后重新核对。'
const validId = (id: number) => Number.isSafeInteger(id) && id > 0

function validPage(data: RemovalPage, before?: number) {
  if (
    typeof data.more !== 'boolean' ||
    !Array.isArray(data.items) ||
    data.items.length > 20 ||
    (data.more && !data.items.length)
  )
    return false
  const ids = new Set<number>()
  for (const item of data.items) {
    if (
      !item ||
      !validId(item.id) ||
      ids.has(item.id) ||
      (before != null && item.id >= before) ||
      !['NODE', 'EDGE'].includes(item.kind) ||
      typeof item.label !== 'string' ||
      !Number.isSafeInteger(item.edgeCount) ||
      item.edgeCount < 0 ||
      !Number.isSafeInteger(item.removedVersion) ||
      item.removedVersion < 0 ||
      item.removedVersion > data.graphVersion
    )
      return false
    ids.add(item.id)
  }
  return true
}

function validPreview(data: RemovalPreview, item: RemovalSummary) {
  const summary = data.summary
  return (
    summary?.id === item.id &&
    summary.kind === item.kind &&
    summary.label === item.label &&
    summary.removedVersion === item.removedVersion &&
    summary.edgeCount === item.edgeCount &&
    Array.isArray(data.problems) &&
    Array.isArray(data.edges) &&
    data.edges.every(
      (edge) =>
        edge &&
        validId(edge.id) &&
        typeof edge.source === 'string' &&
        typeof edge.target === 'string' &&
        typeof edge.relationType === 'string',
    ) &&
    new Set(data.edges.map((edge) => edge.id)).size === data.edges.length
  )
}

function errorMessage(error: unknown, fallback: string) {
  const response = (error as { response?: { status?: number } })?.response
  const message = error instanceof Error ? error.message : ''
  if (/恢复条件不满足|核对冲突/.test(message)) return '恢复条件已变化，请重新读取并核对冲突。'
  if (response?.status === 409 || /图谱已更新|版本已变化|版本冲突|版本已更新/.test(message))
    return refreshMessage
  if (response?.status === 401 || response?.status === 403 || /未登录|无权|不属于/.test(message)) {
    return '当前身份无法查看本课记录，请核对登录身份和课程。'
  }
  if (response?.status === 404 || /已恢复|记录不存在/.test(message)) return '记录已变化，请重新读取删除列表。'
  return fallback
}

export function useGraphRecovery(scope: Scope, open: Ref<boolean>, complete: (result: RestoreResult) => void) {
  const page = shallowRef<RemovalPage>()
  const selected = ref<number>()
  const preview = shallowRef<RemovalPreview>()
  const previewCourse = ref<number>()
  const confirmed = shallowRef<RemovalPreview>()
  const cursors = ref<number[]>([])
  const reading = ref<'page' | 'preview'>()
  const saving = ref(false)
  const error = ref('')
  const pageNumber = computed(() => cursors.value.length + 1)

  // Each page or detail owns its own signal. A write may have committed after the user
  // changed courses, so invalidate its UI effects without treating cancellation as rollback.
  let operation: AbortController | undefined
  function clear() {
    operation?.abort()
    previewCourse.value = undefined
    preview.value = confirmed.value = undefined
    error.value = ''
    reading.value = undefined
    saving.value = false
  }
  function begin() {
    clear()
    operation = new AbortController()
    const { signal } = operation
    const { courseId, version } = scope
    const current = () =>
      !signal.aborted && open.value && courseId === scope.courseId && version === scope.version
    return { courseId, version, signal, current }
  }
  async function load(stack: number[] = []) {
    if (!open.value || saving.value) return
    const { courseId, version, signal, current } = begin()
    page.value = undefined
    selected.value = undefined
    cursors.value = stack
    if (!validId(courseId) || !Number.isSafeInteger(version) || version < 0) {
      error.value = '请先选择课程并加载图谱。'
      return
    }
    const before = stack.at(-1)
    reading.value = 'page'
    try {
      const { data } = await getRemovals(courseId, before, signal)
      if (!current()) return
      if (data.graphVersion !== version) {
        error.value = refreshMessage
        return
      }
      if (!validPage(data, before)) throw Error()
      page.value = data
      if (data.items.length) void inspect(data.items[0])
    } catch (e) {
      if (current()) error.value = errorMessage(e, '删除记录读取失败，请重试。')
    } finally {
      if (current()) reading.value = undefined
    }
  }

  function turn(direction: -1 | 1) {
    if (saving.value || !page.value) return
    const tail = page.value.items.at(-1)
    if (direction === 1 && page.value.more && tail) void load([...cursors.value, tail.id])
    if (direction === -1 && cursors.value.length) void load(cursors.value.slice(0, -1))
  }

  async function inspect(item: RemovalSummary) {
    if (saving.value || !open.value || !page.value?.items.includes(item)) return
    const { courseId, version, signal, current } = begin()
    selected.value = item.id
    reading.value = 'preview'
    try {
      const { data } = await getRemoval(courseId, item.id, version, signal)
      if (!current()) return
      if (data.graphVersion !== version) {
        error.value = refreshMessage
        return
      }
      if (!validPreview(data, item)) throw Error()
      previewCourse.value = courseId
      preview.value = data
    } catch (e) {
      if (current()) error.value = errorMessage(e, '无法核对这次删除，请重新读取。')
    } finally {
      if (current()) reading.value = undefined
    }
  }

  const permitted = computed(() => {
    const p = preview.value
    if (
      !p ||
      !open.value ||
      previewCourse.value !== scope.courseId ||
      p.graphVersion !== scope.version ||
      p.summary.id !== selected.value ||
      p.restorable !== true ||
      p.problems.length ||
      p.edges.some((edge) => edge.problem) ||
      p.edges.length !== p.summary.edgeCount
    )
      return false
    return p.summary.kind === 'NODE'
      ? !!p.node && validId(p.node.id) && typeof p.node.name === 'string'
      : !p.node && p.edges.length === 1
  })

  function review() {
    if (permitted.value && !saving.value) confirmed.value = preview.value
  }

  async function restore() {
    const checked = confirmed.value
    const token = operation
    const { courseId, version } = scope
    if (
      !token ||
      token.signal.aborted ||
      !checked ||
      checked !== preview.value ||
      !permitted.value ||
      saving.value
    )
      return
    saving.value = true
    const current = () =>
      !token.signal.aborted &&
      open.value &&
      courseId === scope.courseId &&
      version === scope.version &&
      checked === preview.value
    try {
      const { data } = await restoreRemoval(courseId, checked.summary.id, version)
      if (!current()) return
      if (
        !Number.isSafeInteger(data.graphVersion) ||
        data.graphVersion <= version ||
        data.edges !== checked.edges.length ||
        (data.nodeId != null && data.nodeId !== checked.node?.id)
      ) {
        throw Error()
      }
      confirmed.value = preview.value = undefined
      open.value = false
      complete(data)
    } catch (e) {
      if (!current()) return
      // A timed-out request can have succeeded. Never retry a write from the same preview.
      confirmed.value = preview.value = undefined
      page.value = undefined
      error.value = errorMessage(e, '未能确认恢复结果。请重新读取记录并核对图谱，避免重复操作。')
    } finally {
      if (!token.signal.aborted) saving.value = false
    }
  }

  watch(
    [open, () => scope.courseId, () => scope.version],
    () => {
      clear()
      page.value = undefined
      selected.value = undefined
      cursors.value = []
      if (open.value) void load()
    },
    { immediate: true },
  )
  onBeforeUnmount(() => operation?.abort())

  return {
    page,
    selected,
    preview,
    confirmed,
    pageNumber,
    reading,
    saving,
    error,
    permitted,
    load,
    turn,
    inspect,
    review,
    restore,
  }
}
