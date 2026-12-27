import { canSummarize, partitionGraph, coreTopic, nodeSummary } from './atlas/units'
import { publishTeachingChange } from '../flow/changes'
import { graphSearch } from './pythonSearch'
import { computed, nextTick, onMounted, ref, shallowRef, watch, type Ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '../../api/request'
import {
  type KnowledgeGraphData,
  type TeacherCourse,
  getKnowledgeGraph,
  getTeacherCourses,
  deleteKnowledgeNode,
} from '../api/knowledge'
import { getClassDetail } from '../api/classes'
import { getNodeUsage } from '../api/nodeUsage'
import { usageMatches } from '../flow/citation'
import { isPython } from '../course'
import { useGraphSync } from './useGraphSync'
import {
  type Lens,
  type Section,
  type Node,
  type Issue,
  code,
  indexGraph,
  isPrior,
  kind,
  learningPath,
  neighborhood,
} from './topology'

const url = '/api/knowledge/v1/python-template'

function matchesCourse(data: KnowledgeGraphData | undefined, courseId: number): data is KnowledgeGraphData {
  return data?.courseId === courseId && Number.isSafeInteger(data.graphVersion) &&
    Array.isArray(data.nodes) && Array.isArray(data.edges) &&
    data.nodes.every(n => n?.courseId === courseId && Number.isSafeInteger(n.id) && typeof n.nodeName === 'string') &&
    data.edges.every(e => Number.isSafeInteger(e?.sourceNodeId) && Number.isSafeInteger(e.targetNodeId) &&
      typeof e.relationType === 'string')
}

async function readGraph(courseId: number, signal?: AbortSignal) {
  const { data } = await getKnowledgeGraph(courseId, signal)
  if (!matchesCourse(data, courseId)) {
    throw new Error('图谱数据与当前课程不符，请刷新后重试')
  }
  if (!data.nodes.length && !signal?.aborted) {
    const trial = await request.get<unknown, { data: KnowledgeGraphData }>(url, {
      params: { courseId, scope: 'course' }, signal, skipGlobalErrorMessage: true,
    }).catch(() => null)
    if (matchesCourse(trial?.data, courseId) && trial.data.graphVersion === data.graphVersion)
      return { view: trial.data, example: true }
  }
  return { view: data, example: false }
}

export function useCourseMap() {
  const route = useRoute(),
    router = useRouter()
  const course = shallowRef<TeacherCourse>()
  const availableCourses = shallowRef<TeacherCourse[]>([])
  const sections = shallowRef<Section[]>([])
  const graph = shallowRef<KnowledgeGraphData>()
  const busy = ref(false),
    error = ref(''),
    preview = ref(false),
    catalogError = ref(false)
  const selected = ref<number>(),
    anchor = ref<number>(),
    from = ref<number>()
  const keyword = ref(''),
    chapter = ref(-1),
    difficulty = ref(''),
    relation = ref(''),
    issue = ref<Issue>()
  const lens = ref<Lens>('all'),
    depth = ref(1),
    table = ref(false),
    wide = ref(false)
  const surface = ref<{ locate: (id: number) => void; fit: (readable?: boolean) => void }>()
  const referencesOpen = ref(false),
    importOpen = ref(false)
  const courseId = computed(() => course.value?.id ?? 0)
  const version = computed(() => graph.value?.graphVersion ?? 0)
  const index = computed(() => indexGraph(graph.value?.nodes ?? [], graph.value?.edges ?? [], sections.value))
  const partition = computed(() => partitionGraph(index.value))
  const grouped = computed(() => canSummarize(partition.value))
  const nodeCounts = computed(() => nodeSummary(index.value.nodes.length,
    partition.value.units.filter(u => u.type === '单元').length))
  const unit = computed(() => partition.value.unitOf.get(anchor.value ?? selected.value!))
  const active = computed(() => index.value.byId.get(selected.value!))
  const choices = computed(() =>
    index.value.nodes.map((n) => ({ name: n.nodeName, rawId: n.id, code: code(n) })),
  )
  const searchIndex = computed(() => graphSearch(index.value, code))
  const matches = computed(() => searchIndex.value(keyword.value))
  const suggestions = computed(() => matches.value.hits.slice(0, 9))
  const alternatives = computed(() => matches.value.alternatives)
  const filterOn = computed(
    () => !!(chapter.value !== -1 || difficulty.value || issue.value || relation.value),
  )
  const branches = shallowRef(new Map<number, number>())
  watch([anchor, from], () => { branches.value = new Map() }, { flush: 'sync' })
  const path = computed(() => learningPath(index.value, anchor.value ?? 0, from.value, branches.value))
  function selectBranch(at: number, next: number) {
    if (lens.value !== 'path' || !path.value.forks.some(f => f.at === at && f.choices.includes(next))) return
    branches.value = new Map(branches.value).set(at, next)
    selected.value = next
    nextTick(() => surface.value?.fit(true))
  }
  const nearby = computed(() => lens.value === 'near' && anchor.value != null
    ? neighborhood(index.value, anchor.value, depth.value)
    : undefined)
  const area = computed(() => {
    const g = index.value
    if (lens.value === 'path') return path.value.ids
    if (lens.value === 'unit' && unit.value) return new Set(unit.value.members.map((n) => n.id))
    if (nearby.value) return nearby.value.ids
    const checks = issue.value ? new Set(g.checks.get(issue.value)?.map((n) => n.id)) : null
    return new Set(
      g.nodes
        .filter((n) => {
          const section = g.chapter.has(n.catalogNodeId ?? 0) ? n.catalogNodeId : 0
          return (
            (!checks || checks.has(n.id)) &&
            (chapter.value === -1 || chapter.value === section) &&
            (!difficulty.value || difficulty.value === n.difficulty) &&
            (!relation.value || g.incident.get(n.id)?.some((e) => kind(e) === relation.value))
          )
        })
        .map((n) => n.id),
    )
  })
  const displayed = computed(() => index.value.nodes.filter((n) => area.value.has(n.id)))
  const links = computed(() => {
    const ids = area.value
    const chain =
      lens.value === 'path' && from.value != null
        ? new Map(path.value.order.map((id, i) => [id, path.value.order[i + 1]]))
        : null
    return index.value.edges.filter((e) => {
      if (!ids.has(e.sourceNodeId) || !ids.has(e.targetNodeId)) return false
      if (lens.value === 'path') return isPrior(e) && (!chain || chain.get(e.sourceNodeId) === e.targetNodeId)
      return !relation.value || kind(e) === relation.value
    })
  })
  const panorama = computed(() => grouped.value && lens.value === 'all' && !filterOn.value && !table.value)
  const storageKey = computed(() =>
    (lens.value === 'all' || lens.value === 'unit') && !filterOn.value && !preview.value && courseId.value
      ? 'cw.graph.positions.v1.' + courseId.value + (lens.value === 'unit' ? '.unit.' + unit.value?.id : '')
      : '',
  )
  function reset() {
    keyword.value = ''
    chapter.value = -1
    difficulty.value = ''
    relation.value = ''
    issue.value = undefined
    from.value = undefined
    anchor.value = undefined
    lens.value = 'all'
  }
  function explore(mode: Lens, id = selected.value) {
    reset()
    depth.value = 1
    selected.value = id ?? index.value.hub?.id
    lens.value = mode
    anchor.value = mode === 'all' ? undefined : selected.value
    table.value = false
    nextTick(() => surface.value?.fit(true))
  }
  function openUnit(root: number, preferred?: number) {
    const group = partition.value.unitOf.get(root)
    if (!group) return
    const pick =
      preferred !== undefined && partition.value.unitOf.get(preferred) === group
        ? preferred
        : coreTopic(index.value, group)
    explore('unit', group.id)
    selected.value = pick
    if (displayed.value.length > 160 || links.value.length > 700) explore('near', pick)
  }
  function locate(id: number) {
    if (!index.value.byId.has(id)) return
    keyword.value = ''
    if (!area.value.has(id)) reset()
    selected.value = id
    table.value = false
    if (panorama.value) return
    if (displayed.value.length > 160 || links.value.length > 700) explore('near', id)
    else nextTick(() => surface.value?.locate(id))
  }
  function filterChanged() {
    if (!area.value.has(selected.value!)) selected.value = displayed.value[0]?.id
  }
  function inspect(name: Issue) {
    reset()
    issue.value = name
    table.value = true
    filterChanged()
  }
  const confirming = ref(false)
  function syncChanges(stale: Ref<boolean>, editing: () => boolean) {
    return useGraphSync({
      graph, stale, read: readGraph,
      paused: () => busy.value || !!error.value || referencesOpen.value || importOpen.value ||
        confirming.value || editing(),
      apply({ view, example }) {
        const scopeChanged = preview.value !== example
        preview.value = example
        graph.value = view
        const g = index.value
        if (scopeChanged || (anchor.value != null && !g.byId.has(anchor.value)) ||
            (lens.value === 'unit' && !unit.value)) reset()
        if (from.value != null && !g.byId.has(from.value)) from.value = undefined
        if (scopeChanged || !g.byId.has(selected.value!)) selected.value = anchor.value ?? g.hub?.id
        filterChanged()
      },
    })
  }
  let sequence = 0
  async function load(prefer?: number, initial = false) {
    busy.value = true
    error.value = ''
    const turn = ++sequence
    referencesOpen.value = false
    try {
      const available = (await getTeacherCourses()).data
      if (turn !== sequence) return
      availableCourses.value = available
      const current = available.find((c) => isPython(c.courseName))
      if (!current) {
        course.value = undefined
        graph.value = undefined
        return
      }
      const [{ view, example }, detail] = await Promise.all([
        readGraph(current.id),
        getClassDetail(current.id).catch(() => null),
      ])
      if (turn !== sequence) return
      const old = selected.value
      const newScope = initial || preview.value !== example || course.value?.id !== current.id
      const addedInPanorama = !newScope && prefer != null && panorama.value && !index.value.byId.has(prefer)
      course.value = current
      preview.value = example
      catalogError.value = !detail
      sections.value = (detail?.data.courseInfo?.catalogNodes ?? []) as unknown as Section[]
      graph.value = view
      if (newScope || prefer != null) {
        reset()
        table.value = false
      }
      const g = index.value
      if (anchor.value != null && !g.byId.has(anchor.value)) reset()
      if (from.value != null && !g.byId.has(from.value)) from.value = undefined
      const requested = initial && typeof route.query.node === 'string' ? route.query.node : ''
      const requestedId = initial && typeof route.query.nodeId === 'string' ? route.query.nodeId : ''
      const stale = initial && (
        (route.query.courseId !== undefined && route.query.courseId !== String(current.id)) ||
        (route.query.v !== undefined && route.query.v !== String(view.graphVersion))
      )
      const deepLink = stale || example ? undefined : requestedId
        ? g.byId.get(Number(requestedId))
        : g.nodes.find((n) => n.nodeName === requested)
      const keep = prefer ?? (!newScope ? old : undefined)
      selected.value = deepLink?.id ?? (keep != null && g.byId.has(keep) ? keep : g.hub?.id)
      if ((requested || requestedId) && !deepLink && !example) {
        keyword.value = stale ? '' : requested
        ElMessage.info(stale ? '原链接与当前课程或图谱版本不符，请重新选择知识点' : '原知识点已变更，请重新选择')
      }
      if (lens.value === 'unit' && !unit.value) reset()
      if (prefer != null && g.byId.has(prefer) && panorama.value && !addedInPanorama) openUnit(prefer, prefer)
      else if (deepLink && panorama.value && route.query.view !== 'panorama') openUnit(deepLink.id, deepLink.id)
      else if (newScope && g.nodes.length > 160 && !panorama.value) explore('near')
      else filterChanged()
      if (deepLink && !grouped.value) nextTick(() => surface.value?.locate(deepLink.id))
    } catch (e) {
      if (turn === sequence) error.value = e instanceof Error ? e.message : '读取失败，请重试'
    } finally {
      if (turn === sequence) busy.value = false
    }
  }
  async function accept() {
    if (!preview.value || busy.value || confirming.value) return
    confirming.value = true
    const ok = await ElMessageBox.confirm(
      '将在本课创建 ' +
        nodeCounts.value +
        ' 与 ' +
        index.value.edges.length +
        ' 条关系，所有教学班共用。之后可逐项编辑。',
      '使用 Python 示例图谱',
      { confirmButtonText: '确认创建', cancelButtonText: '再看看' },
    ).then(
      () => true,
      () => false,
    )
    confirming.value = false
    if (!ok) return
    busy.value = true
    try {
      await request.post(url, null, {
        params: { courseId: courseId.value, expectedVersion: version.value, scope: 'course' },
      })
      publishTeachingChange('graph')
      await load()
      if (!error.value) ElMessage.success('已创建图谱，可在知识点详情中关联章节')
    } catch {
      await load()
    } finally {
      busy.value = false
    }
  }
  async function remove(n: Node) {
    if (preview.value || busy.value) return
    if (index.value.nodes.some((v) => v.parentId === n.id))
      return ElMessage.warning('先在下级知识点的编辑面板中调整上级')
    const id = courseId.value,
      v = version.value
    busy.value = true
    try {
      let impact = '未能核对引用情况，请先检查相关教学设计。'
      try {
        const { data } = await getNodeUsage(id, n.id, v)
        if (!usageMatches(data, { courseId: id, graphVersion: v }, n.id)) throw Error('使用范围已变化')
        impact =
          (data.partial ? '仅查到部分记录，至少涉及 ' : '涉及 ') +
          data.materials.length +
          ' 份资料、' +
          data.designs.length +
          ' 份设计、' +
          data.references.length +
          ' 条历史引用。'
      } catch {
        /* keep an explicit unavailable warning */
      }
      const msg =
        impact +
        ' 将同时移除 ' +
        (index.value.incident.get(n.id)?.length ?? 0) +
        ' 条关系。历史引用保留，已保存设计需要重新选点。'
      const ok = await ElMessageBox.confirm(msg, '删除「' + n.nodeName + '」？', {
        type: 'warning',
        autofocus: false,
        confirmButtonClass: 'el-button--danger',
        confirmButtonText: '确认删除',
        cancelButtonText: '取消',
      }).then(
        () => true,
        () => false,
      )
      if (ok) {
        await deleteKnowledgeNode(n.id, v)
        publishTeachingChange('graph')
        await load()
        ElMessage.success('已删除知识点，可在「最近删除」中恢复')
      }
    } catch {
      await load()
    } finally {
      busy.value = false
    }
  }
  function design(ids: number[], classId?: number, review?: string) {
    if (!ids.length || ids.length > 100 || preview.value ||
        ids.some(id => index.value.byId.get(id)?.status !== 'CONFIRMED')) return
    void router.push({
      path: '/teacher/studio',
      query: {
        map: courseId.value,
        v: version.value,
        topics: ids.join(','),
        ...(classId ? { classId } : {}),
        ...(review ? { review } : {}),
      },
    })
  }
  onMounted(() => void load(undefined, true))
  return {
    course,
    availableCourses,
    sections,
    graph,
    preview,
    busy,
    error,
    catalogError,
    courseId,
    version,
    index,
    partition,
    nodeCounts,
    grouped,
    panorama,
    unit,
    openUnit,
    choices,
    active,
    selected,
    anchor,
    from,
    chapter,
    issue,
    depth,
    lens,
    keyword,
    difficulty,
    relation,
    suggestions,
    alternatives,
    filterOn,
    path,
    selectBranch,
    nearby,
    displayed,
    links,
    table,
    wide,
    referencesOpen,
    importOpen,
    surface,
    storageKey,
    syncChanges,
    load,
    reset,
    explore,
    locate,
    inspect,
    filterChanged,
    accept,
    remove,
    design,
  }
}
