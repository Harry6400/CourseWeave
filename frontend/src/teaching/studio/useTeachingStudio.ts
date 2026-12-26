import { computed, h, inject, onMounted, onUnmounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  getTeacherCourses,
  getKnowledgeGraph,
  type TeacherCourse,
  type KnowledgeEdgeRecord,
  type KnowledgeNodeRecord,
} from '../api/knowledge'
import { roomFiles, confirmMaterials, selectionIds } from './design/materialRequest'
import { publishTeachingChange } from '../flow/changes'
import { getClasses } from '../api/classes'
import { studio, downloadJson, type Mode } from '../api/studio'
import TopicSelection from './TopicSelection.vue'
import { isPython } from '../course'
import { fresh, restoreData, type Notebook } from './lesson'
import { useLessonHistory } from './library/useLessonHistory'
import { otherEdits, type ClassroomChange } from './review/classroomSave'

export { restoreData }

function routeId(value: unknown) {
  if (typeof value !== 'string' || !/^[1-9]\d*$/.test(value)) return
  const number = Number(value)
  return Number.isSafeInteger(number) ? number : undefined
}

export function useTeachingStudio(hasPendingObservation: () => boolean = () => false) {
  const route = useRoute(),
    router = useRouter()
  const course = ref<TeacherCourse>()
  const classId = ref<number>()
  const classes = computed(() => course.value?.classes.filter((c) => c.status === 'OPEN') ?? [])
  const roster = ref<Record<number, number>>({})
  const nodes = ref<KnowledgeNodeRecord[]>([])
  const edges = ref<KnowledgeEdgeRecord[]>([])
  const catalog = ref<Awaited<ReturnType<typeof roomFiles>>>({ files: [], versions: new Map() })
  const files = computed(() => catalog.value.files)
  const versions = computed(() => catalog.value.versions)
  const version = ref(0)
  const revision = ref(0)
  const book = ref<Notebook>(fresh())
  const saved = ref('')
  const busy = ref(false)
  const ready = ref(false)
  const error = ref('')
  const epoch = ref(0)
  const mode = ref<Mode>('OFF')
  const preference = ref('')
  const memoryOpen = ref(false)
  const stored = ref('')
  const storedMode = ref<Mode>('OFF')
  // A cancelled edit must never be carried into the next session or another class.
  watch(memoryOpen, open => {
    if (!open) return
    preference.value = stored.value
    mode.value = storedMode.value
  })
  const expires = ref('')
  const api = computed(() => studio(course.value?.id ?? 0, classId.value ?? 0))
  const dirty = computed(() => ready.value && JSON.stringify(book.value) !== saved.value)
  async function safe(work: () => Promise<void>) {
    if (busy.value) return
    busy.value = true
    error.value = ''
    try {
      await work()
    } catch (e) {
      error.value = e instanceof Error ? e.message : '请求失败，请重试'
    } finally {
      busy.value = false
    }
  }
  const history = useLessonHistory({
    courseId: computed(() => course.value?.id ?? 0),
    classId,
    version,
    revision,
    book,
    ready,
    busy,
    saved,
    safe,
  })
  const { panel } = route.query
  const linkedPanel = ref(panel === 'design' || panel === 'retests' || panel === 'observations' ? panel : undefined)
  const startInEvidence = ref(route.query.panel === 'evidence')
  const pane = ref(startInEvidence.value || linkedPanel.value === 'retests' ||
    linkedPanel.value === 'observations' ? 'classroom' : 'design')
  const evidenceTarget = computed(() => {
    const { nodeId, v, classId: room, courseId } = route.query
    if (!linkedPanel.value && (!startInEvidence.value || nodeId === undefined)) return
    const id = routeId(nodeId)
    const sourceVersion = v === '0' ? 0 : routeId(v)
    if (
      !id ||
      ((linkedPanel.value || courseId !== undefined) && routeId(courseId) !== course.value?.id) ||
      sourceVersion !== version.value ||
      routeId(room) !== classId.value ||
      !nodes.value.some((node) => node.id === id)
    )
      return { problem: '链接中的知识点、图谱版本或班级已失效，请手动选择作业与知识点。' }
    return { id, version: version.value }
  })
  async function discard() {
    if (!dirty.value && !hasPendingObservation()) return true
    const message = hasPendingObservation() ? '课堂观察尚未登记，离开将丢失表单内容及本班未保存的修改。确定放弃？'
      : '本班有未保存的修改，确定放弃？'
    return ElMessageBox.confirm(message, '离开本班编辑区', {
      type: 'warning', autofocus: false, confirmButtonText: '放弃修改并离开', cancelButtonText: '继续编辑',
    }).then(
      () => true,
      () => false,
    )
  }
  onBeforeRouteLeave(async () => !busy.value && (await discard()))
  async function load(id?: number) {
    if (!(await discard())) return
    await safe(async () => {
      ready.value = false
      const [list, info] = await Promise.all([getTeacherCourses(), getClasses({ pageSize: 1000 })])
      course.value = list.data.find((c) => isPython(c.courseName))
      roster.value = Object.fromEntries(info.data.records.map((r) => [r.id, r.studentCount || 0]))
      classId.value = id == null ? classes.value[0]?.id : classes.value.find((c) => c.id === id)?.id
      if (id != null && !classId.value && classes.value.length)
        throw new Error('链接中的教学班未开放或不属于本课程，请重新选择。')
      if (!course.value || !classId.value) return
      const cid = course.value.id
      const [state, graph, materials] = await Promise.all([
        api.value.load(),
        getKnowledgeGraph(cid),
        roomFiles(cid, classId.value),
      ])
      catalog.value = materials
      nodes.value = graph.data.nodes.filter((n) => n.status === 'CONFIRMED')
      edges.value = graph.data.edges
      version.value = graph.data.graphVersion
      book.value = restoreData(state.data.content, version.value)
      saved.value = JSON.stringify(book.value)
      revision.value = state.data.revision
      storedMode.value = mode.value = state.data.mode
      preference.value = stored.value = state.data.preference
      expires.value = state.data.expiresAt || ''
      ready.value = true
    })
  }
  async function switchClass(id: number) {
    await load(id)
    if (classId.value !== id || !ready.value) return
    startInEvidence.value = false
    linkedPanel.value = undefined
    void router.replace({ path: route.path, query: { classId: String(id) } })
  }
  const reviewRequest = new AbortController()
  onUnmounted(() => reviewRequest.abort())
  async function offerReview() {
    const { signal } = reviewRequest
    const courseId = course.value?.id
    const room = classes.value.find((c) => c.id === classId.value)
    const source = { version: version.value, revision: revision.value, draft: book.value.draft }
    const path = route.fullPath
    const current = () =>
      !signal.aborted &&
      ready.value &&
      route.fullPath === path &&
      classId.value === room?.id &&
      course.value?.id === courseId &&
      version.value === source.version &&
      revision.value === source.revision &&
      book.value.draft === source.draft
    if (!room || !courseId || !current() || busy.value) return
    busy.value = true
    try {
      const { confirmReview } = await import('../graph/reviewTransfer')
      const patch = await confirmReview({
        ...source,
        courseId,
        room,
        signal,
        current,
        query: route.query,
        nodes: nodes.value,
        edges: edges.value,
      })
      if (patch && current()) Object.assign(source.draft, patch)
    } catch {
      if (!signal.aborted)
        ElMessage.warning('未能核对本班回讲。请刷新图谱，检查备课版本和选点上限（100 个）。原稿未改动。')
    } finally {
      busy.value = false
    }
  }
  async function offerTopics() {
    const { map, v, topics, review, ...rest } = route.query
    if (route.query.materials !== undefined) {
      const path = route.fullPath
      const room = classes.value.find((c) => c.id === classId.value)
      if (ready.value && course.value && room && !busy.value) {
        const ctx = {
          courseId: course.value.id,
          classId: room.id,
          version: version.value,
          nodes: nodes.value,
          catalog: catalog.value,
          draft: book.value.draft,
        }
        const original = JSON.stringify(ctx.draft)
        const current = () =>
          !reviewRequest.signal.aborted &&
          route.fullPath === path &&
          ready.value &&
          room.id === classId.value &&
          ctx.courseId === course.value?.id &&
          ctx.version === version.value &&
          book.value.draft === ctx.draft &&
          original === JSON.stringify(ctx.draft)
        await safe(async () => {
          try {
            const selection = await confirmMaterials(route.query, ctx, room.className, current)
            if (selection && current()) {
              catalog.value = selection.catalog
              Object.assign(ctx.draft, selection.patch)
              ElMessage.success('知识点和附件已带入本班草稿，请核对后保存。')
            }
          } catch {
            if (current()) ElMessage.warning('未能核对本班资料、选点或版本，请返回教学资源重试。原稿未改动。')
          }
        })
      }
      if (!reviewRequest.signal.aborted && route.fullPath === path)
        void router.replace({ path: route.path, query: { classId: route.query.classId } })
      return
    }
    if (review !== undefined) {
      const path = route.fullPath
      await offerReview()
      if (!reviewRequest.signal.aborted && route.fullPath === path)
        void router.replace({ path: route.path, query: rest })
      return
    }
    if (!ready.value || topics === undefined) return
    const path = route.fullPath
    const ids = selectionIds(topics, 100)
    const confirmed = new Map(nodes.value.map((n) => [n.id, n.nodeName]))
    if (
      map !== String(course.value?.id) ||
      v !== String(version.value) ||
      !ids ||
      !ids.every((id) => confirmed.has(id))
    ) {
      ElMessage.warning('图谱版本或选点已变更，未改动草稿。请核对版本和数量后重试。')
    } else {
      const target = ref(classId.value!)
      const original = JSON.stringify(book.value.draft)
      let chosen = ids
      const message = h(TopicSelection, {
        rooms: classes.value,
        initialRoom: target.value,
        topics: ids.map(id => ({
          id, name: confirmed.get(id)!, existing: book.value.draft.knowledgeNodeIds.includes(id),
        })),
        onRoom: (id: number) => { target.value = id },
        onSelection: (selected: number[]) => { chosen = selected },
      })
      if (
        await ElMessageBox.confirm(message, '从知识图谱带入备课', {
          customClass: 'cw-topic-confirm',
          beforeClose(action, _instance, done) {
            if (action !== 'confirm' || chosen.length) done()
          },
          confirmButtonText: '追加知识点',
          cancelButtonText: '保持原稿',
        }).then(
          () => true,
          () => false,
        )
      ) {
        if (reviewRequest.signal.aborted || path !== route.fullPath || JSON.stringify(book.value.draft) !== original) return
        if (target.value !== classId.value) await load(target.value)
        const draft = book.value.draft
        const merged = [...new Set([...draft.knowledgeNodeIds, ...chosen])]
        if (
          ready.value &&
          !reviewRequest.signal.aborted && path === route.fullPath &&
          target.value === classId.value &&
          map === String(course.value?.id) &&
          v === String(version.value) &&
          draft.graphVersion === version.value &&
          merged.length <= 100 &&
          merged.every((id) => nodes.value.some((n) => n.id === id))
        ) {
          draft.knowledgeNodeIds = merged
        } else ElMessage.warning('班级或版本已变化，或知识点超过 100 个。未追加，请核对本班设计。')
      }
    }
    if (route.query.topics === topics) {
      if (rest.classId != null && classId.value) rest.classId = String(classId.value)
      void router.replace({ path: route.path, query: rest })
    }
  }
  function preventDiscard(event: BeforeUnloadEvent) {
    if (!dirty.value && !hasPendingObservation()) return
    event.preventDefault()
    event.returnValue = true
  }
  onMounted(() => {
    window.addEventListener('beforeunload', preventDiscard)
    const target = route.query.classId
    // A class-bound review must never fall back to the first open class.
    const requested =
      target === undefined && !linkedPanel.value && route.query.review === undefined && route.query.materials === undefined
        ? undefined
        : (routeId(target) ?? 0)
    void load(requested).then(async () => {
      if (!linkedPanel.value) await offerTopics()
      if (route.query.panel === 'library' && ready.value) history.openLibrary()
    })
  })
  onUnmounted(() => window.removeEventListener('beforeunload', preventDiscard))

  function backup() {
    if (hasPendingObservation()) ElMessage.warning('备份只包含已登记的观察，当前未登记的表单仍留在本页。')
    downloadJson('Python-本班教学备份-' + classId.value, {
      schema: 'courseweave.teaching.notebook.v1',
      courseId: course.value?.id,
      classId: classId.value,
      savedAt: new Date().toISOString(),
      content: book.value,
    })
  }

  function restore(event: Event) {
    const input = event.target as HTMLInputElement
    const file = input.files?.[0]
    input.value = ''
    if (!file) return
    return safe(async () => {
      if (file.size > 1800000) throw Error('备份文件超过大小限制')
      const value = JSON.parse(await file.text())
      if (
        value?.schema !== 'courseweave.teaching.notebook.v1' ||
        value.courseId !== course.value?.id ||
        value.classId !== classId.value ||
        !value.content?.draft
      )
        throw Error('请选择本班导出的完整备份')
      if (
        !(await ElMessageBox.confirm(
          (hasPendingObservation() ? '有课堂观察尚未登记。恢复将清空这份表单。' : '') +
            '将在本课后端校验备份。通过后替换当前编辑内容，保存后才会写入本班。请先备份需要保留的工作。',
          '恢复本班备份',
          { type: 'warning', autofocus: false, confirmButtonText: '校验并恢复', cancelButtonText: '保留现稿' },
        ).then(
          () => true,
          () => false,
        ))
      )
        return
      await api.value.validate(value.content)
      book.value = restoreData(value.content, version.value)
      epoch.value++
      ElMessage.success('已恢复到编辑区，请核对当前版本后保存')
    })
  }

  function refreshGraph() {
    return safe(async () => {
      const graph = await getKnowledgeGraph(course.value!.id)
      nodes.value = graph.data.nodes.filter((n) => n.status === 'CONFIRMED')
      edges.value = graph.data.edges
      version.value = graph.data.graphVersion
      ElMessage.success('图谱已更新，交接前请核对选点')
    })
  }

  function refreshSources() {
    return safe(async () => {
      if (!ready.value || !course.value || !classId.value) return
      const { id } = course.value
      const room = classId.value
      const [graph, materials] = await Promise.all([getKnowledgeGraph(id), roomFiles(id, room)])
      if (reviewRequest.signal.aborted || course.value?.id !== id || classId.value !== room) return
      catalog.value = materials
      nodes.value = graph.data.nodes.filter((n) => n.status === 'CONFIRMED')
      edges.value = graph.data.edges
      version.value = graph.data.graphVersion
      ElMessage.success('已刷新本班资料和图谱，未保存的修改已保留')
    })
  }

  const rehearsal = inject('teachingRehearsal', false)
  async function persist(snapshot = JSON.stringify(book.value)) {
    const res = await api.value.save(revision.value, JSON.parse(snapshot))
    revision.value = res.data.revision
    saved.value = snapshot
    if (!rehearsal) publishTeachingChange('studio')
  }
  function save(change?: ClassroomChange) {
    return safe(async () => {
      const snapshot = JSON.stringify(book.value)
      if (!change && hasPendingObservation()) {
        const confirmed = await ElMessageBox.confirm(
          '课堂观察尚未登记。此次保存不含表单内容，表单仍保留在本页。', '保存本班记录',
          { autofocus: false, confirmButtonText: '保存其他内容', cancelButtonText: '取消，保留输入' },
        ).then(() => true, () => false)
        if (!confirmed || reviewRequest.signal.aborted) return
        if (snapshot !== JSON.stringify(book.value)) throw Error('确认期间内容已更改，请核对后重新保存。')
      }
      if (change) {
        const extra = otherEdits(JSON.parse(saved.value), JSON.parse(snapshot), change)
        if (extra.length) {
          const action = change.kind === 'retests' ? '复测记录' : '课堂记录'
          const confirmed = await ElMessageBox.confirm(
            '保存' + action + '会一并保存本班尚未保存的' + extra.join('、') + '。取消后所有修改保留在本页。',
            '确认保存本班全部修改',
            { type: 'warning', autofocus: false, confirmButtonText: '全部保存', cancelButtonText: '取消，保留输入' },
          ).then(() => true, () => false)
          if (!confirmed || reviewRequest.signal.aborted) return
          if (snapshot !== JSON.stringify(book.value)) throw Error('确认期间内容已更改，请核对后重新保存。')
        }
      }
      await persist(snapshot)
      ElMessage.success(rehearsal ? '已在本页更新，可回工作台查看。刷新页面后重置。' : '本班备课记录已保存')
    })
  }
  function remember(clear = false) {
    return safe(async () => {
      if (clear || mode.value === 'OFF') {
        if (!stored.value) { memoryOpen.value = false; return }
        const confirmed = await ElMessageBox.confirm(
          '删除后，本班后续备课将不再带入这条偏好。已保存的教案保持不变。',
          '删除本班教学偏好？',
          { confirmButtonText: '确认删除', cancelButtonText: '保留偏好', type: 'warning' },
        ).then(() => true, () => false)
        if (!confirmed) return
        clear = true
      }
      const res = await api.value.remember(
        revision.value,
        clear ? 'OFF' : mode.value,
        clear ? '' : preference.value,
      )
      revision.value = res.data.revision
      stored.value = preference.value = res.data.preference
      storedMode.value = mode.value = res.data.mode
      expires.value = res.data.expiresAt || ''
      memoryOpen.value = false
      ElMessage.success(clear ? '已清除偏好' : '偏好已更新')
    })
  }
  function handoff() {
    return safe(async () => {
      const snapshot = JSON.stringify(book.value)
      const { draft }: Notebook = JSON.parse(snapshot)
      const before: Notebook = JSON.parse(saved.value)
      const mustSave = JSON.stringify(draft) !== JSON.stringify(before.draft)
      if (mustSave) {
        const areas = otherEdits(before, JSON.parse(snapshot))
        const ok = await ElMessageBox.confirm(
          '导出前需要保存本班的' + areas.join('、') + '。即使导出失败，这些修改也会保存。取消可保留本页输入。',
          '保存本班修改并核验设计',
          { type: 'warning', autofocus: false, confirmButtonText: '保存并核验', cancelButtonText: '取消，保留输入' },
        ).then(() => true, () => false)
        if (!ok || reviewRequest.signal.aborted) return
        if (snapshot !== JSON.stringify(book.value)) throw Error('确认期间内容已更改，请核对后重新导出。')
        await persist(snapshot)
      }
      if (reviewRequest.signal.aborted) return
      try {
        const response = await api.value.handoff(revision.value, draft)
        if (reviewRequest.signal.aborted) return
        downloadJson('Python-教学设计-' + response.data.referenceId, response.data)
      } catch (cause) {
        const detail = cause instanceof Error ? cause.message : '请重试。'
        throw Error((mustSave ? '本班修改已保存。' : '') + '设计未能导出。' + detail)
      }
      ElMessage.success('已导出核验过的教学设计，尚未发布。' + (dirty.value ? '其他修改仍在本页，未保存。' : ''))
    })
  }
  return {
    ...history,
    pane,
    startInEvidence,
    linkedPanel,
    evidenceTarget,
    switchClass,
    course,
    classId,
    classes,
    roster,
    nodes,
    edges,
    files,
    versions,
    version,
    revision,
    book,
    busy,
    ready,
    error,
    epoch,
    mode,
    preference,
    memoryOpen,
    stored,
    expires,
    api,
    dirty,
    saved,
    load,
    save: () => save(),
    saveClassroom: save,
    remember,
    handoff,
    backup,
    restore,
    refreshGraph,
    refreshSources,
  }
}
