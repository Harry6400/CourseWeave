<script setup lang="ts">
import TeachingSelect from '../components/TeachingSelect.vue'
import { useTeachingContext } from '../navigation/context'
import { computed, defineAsyncComponent, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import {
  ArrowDown,
  ArrowUp,
  ChatDotRound,
  Connection,
  QuestionFilled,
  Clock,
  Reading,
  Filter,
  List,
  MagicStick,
  Plus,
  Refresh,
  Search,
  Share,
  CollectionTag,
  DataAnalysis,
  Back,
} from '@element-plus/icons-vue'
import { publishTeachingChange, useTeachingChanges } from '../flow/changes'
import { useTopicReturn } from '../flow/citationReturn'
import { COURSE_NAME, isPython } from '../course'
import KnowledgeReferences from '../components/KnowledgeReferences.vue'
import GraphImportDialog from '../components/GraphImportDialog.vue'
import GraphCanvas from '../graph/GraphCanvas.vue'
import NeighborhoodView from '../graph/NeighborhoodView.vue'
import PageContext from '../components/PageContext.vue'
import CoursePanorama from '../graph/atlas/CoursePanorama.vue'
import { ripple, type Direction } from '../graph/atlas/ripple'
import PathBranches from '../graph/PathBranches.vue'
import { useTraversal } from '../graph/atlas/useTraversal'
import { useGraphMotion } from '../graph/atlas/motion'
import Inspector from '../graph/Inspector.vue'
import MapEditor from '../graph/MapEditor.vue'
import { useCourseMap } from '../graph/useCourseMap'
import { useGraphInsight } from '../graph/useGraphInsight'
import InsightPanel from '../graph/InsightPanel.vue'
import InsightStrip from '../graph/InsightStrip.vue'
import { useRouter } from 'vue-router'
import FindButton from '../navigation/FindButton.vue'
import { type Lens, relations, code, difficulties, kind } from '../graph/topology'
import { edgeInk, dash } from '../graph/theme'

const CourseMaterialsMap = defineAsyncComponent(() => import('../graph/CourseMaterialsMap.vue'))
const resourcesView = ref(false)
const GraphRecovery = defineAsyncComponent(() => import('../graph/recovery/GraphRecovery.vue'))
const JoinPrediction = defineAsyncComponent(() => import('../studio/lab/JoinPrediction.vue'))
const joinOpen = ref(false)
const recoveryOpen = ref(false)
const AdditionDialog = defineAsyncComponent(() => import('../graph/atlas/AdditionDialog.vue'))
const GraphCoach = defineAsyncComponent(() => import('../graph/coaching/GraphCoach.vue'))
const addOpen = ref(false)
const question = ref<string>()
function ask(text = '') {
  searching.value = false
  question.value = text
}
function showAnswer(id: number) {
  question.value = undefined
  locate(id)
  returnToMap()
}
function showPath(target: number, start?: number) {
  question.value = undefined
  explore('path', target)
  from.value = start
  returnToMap()
}
function prepareAnswer(ids: number[]) {
  question.value = undefined
  prepare(ids)
}
function saved(id?: number) {
  addOpen.value = false
  publishTeachingChange('graph')
  void load(id)
}
const board = ref<HTMLElement>()
const details = ref<HTMLElement>()
function jumpToDetails() {
  const box = details.value
  box?.focus({ preventScroll: true })
  box?.scrollIntoView?.({ block: 'start' })
}
function inspectOnMap(item: Parameters<typeof inspect>[0]) {
  inspect(item)
  returnToMap()
}
function exploreNearby(id: number) {
  explore('near', id)
  returnToMap()
}
function returnToMap() {
  nextTick(() => {
    if (!details.value?.getClientRects().length) return
    board.value?.focus({ preventScroll: true })
    board.value?.scrollIntoView?.({ block: 'start' })
  })
}
const router = useRouter()
const map = useCourseMap()
const newerGraph = ref(false)
const usageChange = ref(0)
const {
  enabled: classMode,
  visible: classVisible,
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
  reload: reloadInsight,
} = useGraphInsight(map, () => newerGraph.value)
const {
  course,
  sections,
  graph,
  preview,
  busy,
  error,
  catalogError,
  version,
  index,
  partition,
  nodeCounts,
  unit,
  openUnit,
  panorama,
  grouped,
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
  load,
  explore,
  inspect,
  filterChanged,
  accept,
  remove,
  design,
} = map
// Keep the Python network as the default. A direct link to another owned course
// must select its own graph rather than silently falling back to the Python course.
watch(map.availableCourses, courses => {
  const query = router.currentRoute?.value.query
  const linked = courses.find(item => query?.courseId != null
    ? String(item.id) === query.courseId : item.courseName === query?.course)
  resourcesView.value = !!linked && !isPython(linked.courseName)
    || (!linked && !query?.courseId && !query?.course && courses.length > 0 && !courses.some(c => isPython(c.courseName)))
}, { once: true })
function returnToPython() {
  resourcesView.value = false
  void load()
}
function localTool(id: string) {
  if (!course.value || !graph.value || busy.value || error.value || preview.value) return
  if (id === 'extract') importOpen.value = true
  if (id === 'recovery') recoveryOpen.value = true
  if (id === 'references') referencesOpen.value = true
}
const entryTool = router.currentRoute?.value.query.tool
if (typeof entryTool === 'string') {
  const stop = watch([graph, busy], ([data, loading]) => {
    if (!data || loading) return
    stop()
    localTool(entryTool)
  })
}
const usageBlocked = computed<'refresh' | 'choose' | undefined>(() => {
  if (newerGraph.value) return 'refresh'
  if (chosen.value != null && !room.value) return 'choose'
})
const allowJoin = computed(() => !usageBlocked.value && !preview.value &&
  active.value?.status === 'CONFIRMED' && active.value.nodeName.trim() === '多键连接')
watch([selected, graph, room], () => { joinOpen.value = false })
const citation = useTopicReturn((target) => {
  if (!preview.value && target.courseId === course.value?.id && target.classId === room.value?.id &&
      target.graphVersion === version.value && target.nodeId === selected.value) return classVisible.value
})
const returnLink = ref<string>()
if (citation) {
  // Recheck membership before restoring the panel that opened the citation.
  watch(graph, (data) => {
    const { target, href } = citation
    if (preview.value || data?.courseId !== target.courseId || data.graphVersion !== target.graphVersion ||
        !rooms.value.some(r => r.id === target.classId) || index.value.byId.get(target.nodeId)?.status !== 'CONFIRMED') return
    classMode.value = citation.data
    chosen.value = target.classId
    returnLink.value = href
  }, { once: true, flush: 'sync' })
  watch(graph, () => {
    if (!returnLink.value) return
    locate(citation.target.nodeId)
    watch([selected, classMode, chosen, graph], () => { returnLink.value = undefined }, { once: true })
  }, { once: true })
}
const direction = ref<Direction>()
const canTraceBefore = computed(() => !!index.value.before.get(selected.value!)?.length)
const canTraceAfter = computed(() => !!index.value.after.get(selected.value!)?.length)
const enabledImpact = computed(
  () =>
    !grouped.value &&
    lens.value === 'all' &&
    !table.value &&
    !filterOn.value &&
    !many.value &&
    selected.value != null &&
    (canTraceBefore.value || canTraceAfter.value),
)
const localImpact = computed(() =>
  direction.value && enabledImpact.value
    ? ripple(index.value, partition.value, selected.value!, direction.value, snapshot.value)
    : undefined,
)
const { moving: motion } = useGraphMotion()
const { step: waveStep, total: waveTotal, seek: seekImpact, current: layerTopics,
  playing: wavePlaying, togglePlay } = useTraversal(localImpact, motion)
function selectChain(id: number) {
  const wave = localImpact.value
  if (!wave || wave.issue || !layerTopics.value.includes(id)) return
  if (wave.direction === 'before') showPath(wave.origin, id)
  else showPath(id, wave.origin)
}
const pathProblem = computed(() => {
  if (path.value.cycle) return '存在先修环，请先核对关系。'
  if (path.value.missing) return '先修点缺失，请补齐关系后再推演或带入备课。'
  if (!preview.value && [...path.value.order, ...path.value.omitted].some(id =>
    index.value.byId.get(id)?.status !== 'CONFIRMED')) return '部分知识点尚未确认，请先核对后再使用这条路径。'
  return ''
})
const network = ref<InstanceType<typeof CoursePanorama>>()
const darkCanvas = ref(false)
function locate(id: number) {
  const alreadySelected = panorama.value && selected.value === id
  map.locate(id)
  if (alreadySelected) network.value?.locate(id)
}
function rippleFrom(id: number) {
  explore('all', id)
  nextTick(() => network.value?.init('after'))
  returnToMap()
}
function chooseMaterials(nodeId: number) {
  if (!course.value || preview.value || newerGraph.value) return
  const bound = classVisible.value || chosen.value != null
  if (bound && !room.value) {
    classMode.value = true
    return
  }
  void router.push({
    path: '/teacher/resources',
    query: {
      courseId: course.value.id,
      nodeId,
      v: version.value,
      classId: bound ? room.value?.id : undefined,
    },
  })
}
function prepare(ids: number[]) {
  if (newerGraph.value) return
  const bound = classVisible.value || chosen.value != null
  if (bound && !room.value) {
    presenting.value = false
    classMode.value = true
    return
  }
  design(ids, bound ? room.value?.id : undefined)
}
function review() {
  if (!room.value || !snapshot.value) return
  const topic =
    selected.value && projection.value?.byId.has(selected.value)
      ? { nodeId: selected.value, v: version.value }
      : {}
  void router.push({
    path: '/teacher/studio',
    query: { classId: room.value.id, panel: 'evidence', ...topic },
  })
}
const ReviewRouteDialog = defineAsyncComponent(() => import('../graph/ReviewRouteDialog.vue'))
const planning = ref(false)
watch(snapshot, () => {
  planning.value = false
})
function transferReview(ids: number[], review: string) {
  if (
    !planning.value ||
    !snapshot.value ||
    !room.value ||
    snapshot.value.classId !== room.value.id ||
    snapshot.value.graphVersion !== version.value
  )
    return
  planning.value = false
  design(ids, room.value.id, review)
}
const ClassroomPath = defineAsyncComponent(() => import('../graph/ClassroomPath.vue'))
const presenting = ref(false)
const presentationOrder = ref<number[]>([])
function present(order: number[]) {
  if (!order.length) return
  presentationOrder.value = [...order]
  presenting.value = true
}
const modes: { key: Lens; label: string }[] = [
  { key: 'all', label: '全课图谱' },
  { key: 'near', label: '局部探索' },
  { key: 'path', label: '先修路径' },
]
const editor = ref<InstanceType<typeof MapEditor>>()
const page = ref(1),
  searching = ref(false),
  cursor = ref(0)
const search = ref<HTMLInputElement>()
const optionCount = computed(() => suggestions.value.length || alternatives.value.length)
function chooseResult(index: number) {
  if (!searching.value) return
  const hint = alternatives.value[index]
  if (hint) keyword.value = hint
  else if (!optionCount.value && keyword.value.trim()) ask(keyword.value.trim())
  else searchPick(suggestions.value[index]?.node.id)
}
const classLabel = computed(() => index.value.byId.get(anchor.value!)?.nodeName)
const many = computed(() => !panorama.value && (displayed.value.length > 160 || links.value.length > 700))
watch([selected, enabledImpact, graph], () => {
  direction.value = undefined
})
const distanceLabels = ['直接相连', '两步内', '三步内']
const layerChoice = ref<boolean>()
watch([anchor, depth, lens], () => { layerChoice.value = undefined })
const list = computed(() => table.value || (many.value && !nearby.value))
const layered = computed(() => !list.value && !!nearby.value?.via.size &&
  (many.value || (layerChoice.value ?? (displayed.value.length > 16 || links.value.length > 32))))
function switchList() {
  if (many.value && !nearby.value && !(grouped.value && lens.value === 'all' && !filterOn.value))
    explore('near', selected.value ?? displayed.value[0]?.id)
  else table.value = !table.value
}
const rows = computed(() => displayed.value.slice((page.value - 1) * 20, page.value * 20))
const legend = computed(() => [...new Set(links.value.map(kind))].filter((k) => relations[k]))
function searchPick(id?: number) {
  if (id == null) return
  searching.value = false
  search.value?.blur()
  if (layered.value && nearby.value?.ids.has(id)) {
    keyword.value = ''
    selected.value = id
  } else locate(id)
}
function keyboard(e: KeyboardEvent) {
  if (
    resourcesView.value ||
    e.isComposing ||
    presenting.value ||
    recoveryOpen.value ||
    addOpen.value ||
    question.value != null ||
    document.querySelector('[role=dialog]:not([aria-hidden=true])')
  )
    return
  if (e.key === '0' && e.altKey) {
    if (panorama.value) network.value?.resetView()
    else surface.value?.fit()
    return
  }
  if (e.key === 'Escape') {
    if (searching.value) {
      searching.value = false
      return
    }
    if (lens.value === 'unit' && !wide.value) {
      explore('all')
      return
    }
    searching.value = false
    wide.value = false
    return
  }
  if (
    e.key === '/' &&
    !/^(INPUT|TEXTAREA|SELECT)$/.test((e.target as HTMLElement)?.tagName) &&
    !document.querySelector('[role=dialog]')
  ) {
    e.preventDefault()
    search.value?.focus()
  }
}
watch(keyword, () => {
  cursor.value = 0
  searching.value = !!keyword.value.trim()
})
watch(
  cursor,
  () => {
    search.value?.parentElement?.querySelector('.results .focus')?.scrollIntoView?.({ block: 'nearest' })
  },
  { flush: 'post' },
)
watch(
  [selected, lens, from],
  () => {
    const rail = board.value?.querySelector<HTMLElement>('.steps')
    const current = rail?.querySelector<HTMLElement>('[aria-current]')
    if (current && rail)
      rail.scrollLeft +=
        current.getBoundingClientRect().left -
        rail.getBoundingClientRect().left -
        (rail.clientWidth - current.clientWidth) / 2
  },
  { flush: 'post' },
)
watch(displayed, () => {
  page.value = 1
})
watch([depth, from], () => {
  if (anchor.value != null && !displayed.value.some((n) => n.id === selected.value))
    selected.value = anchor.value
})
const syncGraph = map.syncChanges(newerGraph, () =>
  resourcesView.value || !!editor.value?.visible || recoveryOpen.value || addOpen.value || question.value != null ||
  planning.value || presenting.value || joinOpen.value,
)
useTeachingChanges((changes) => {
  if (changes.has('graph') || changes.has('classes')) syncGraph(changes.has('classes'))
  else if (classVisible.value) reloadInsight()
  else usageChange.value++
})
watch(graph, () => {
  newerGraph.value = false
})
onMounted(() => window.addEventListener('keydown', keyboard))
onUnmounted(() => window.removeEventListener('keydown', keyboard))
useTeachingContext(() => !resourcesView.value && course.value && !preview.value && !error.value
  ? { courseId: course.value.id, classId: room.value?.id, python: true } : undefined)
</script>

<template>
  <CourseMaterialsMap v-if="resourcesView" :preferred="course?.id" @back="returnToPython" />
  <div v-else class="atlas" :class="{ wide }" v-loading="busy">
    <header v-if="!wide || !graph || error" class="head">
      <PageContext title="知识图谱" :note="course?.courseName || COURSE_NAME" />
      <FindButton v-if="!preview" :course-id="course?.id" :class-id="room?.id" @local="localTool" />
      <div class="headline">
        <b class="mobile-course">{{ course?.courseName || COURSE_NAME }}</b>
        <span v-if="graph && !preview" class="summary">{{ nodeCounts }} · {{ index.edges.length }} 条关系</span>
        <span v-if="graph && !preview" class="version">V{{ version }}</span>
        <button v-if="newerGraph" class="room-link" type="button" @click="load()">有更新 · 刷新</button>
        <button v-else-if="course" aria-label="刷新图谱" title="刷新图谱" class="icon" @click="load()">
          <el-icon><Refresh /></el-icon>
        </button>
        <button v-if="chosen != null && !classVisible && graph && !preview" type="button" class="room-link"
          :title="room ? '切换备课班级 · #' + room.id + ' ' + room.className : '切换备课班级'" @click="classMode = true">
          {{ room ? '#' + room.id + ' ' + room.className : '重新选班' }}
        </button>
      </div>
      <div class="actions">
        <button type="button" class="icon" title="课程与资源关系图" aria-label="课程与资源关系图"
          :disabled="busy" @click="resourcesView = true"><el-icon><Share /></el-icon></button>
        <template v-if="course && graph && !error">
          <button type="button" class="icon" title="最近删除" aria-label="最近删除"
            :disabled="busy" @click="recoveryOpen = true"><el-icon><Clock /></el-icon></button>
          <button v-if="!preview" class="icon" title="知识点引用" aria-label="知识点引用"
            @click="referencesOpen = true"><el-icon><CollectionTag /></el-icon></button>
          <el-button v-if="!preview && index.nodes.length" :icon="Connection" @click="addOpen = true">补齐图谱</el-button>
          <el-button :icon="Plus" class="add-point" title="新增知识点" aria-label="新增知识点" @click="editor?.node()">新增知识点</el-button>
          <el-button type="primary" :icon="MagicStick" title="本地提取，也可以选择 AI 辅助" @click="importOpen = true">
            {{ preview || !index.nodes.length ? '从材料构图' : '从材料增补' }}
          </el-button>
        </template>
      </div>
    </header>
    <section v-if="error" class="empty">
      <h2>暂时无法读取图谱</h2>
      <p>{{ error }}</p>
      <el-button @click="load()">重新加载</el-button>
    </section>
    <section v-else-if="!course || !graph" class="empty">
      <template v-if="!busy"
        ><el-icon size="40"><Share /></el-icon>
        <h2>先准备一门 Python 课程</h2>
        <p>创建课程后，可以从示例开始，或从讲义提取知识点。</p>
        <el-button type="primary" @click="$router.push('/teacher/courses')">前往课程管理</el-button>
      </template>
    </section>
    <template v-else>
      <div v-if="preview" class="sample">
        <el-icon><Reading /></el-icon>
        <b>示例预览</b
        ><span
          >Python 编程与数据分析 · {{ nodeCounts }}，{{
            index.edges.length
          }}
          条关系。尚未写入课程。</span
        >
        <el-button size="small" @click="accept">使用此模板</el-button>
      </div>
      <div v-if="catalogError" class="sample alert">
        暂时无法加载课程目录，章节标注可能不完整。<el-button link @click="load()">重试</el-button>
      </div>
      <section v-if="!index.nodes.length" class="empty">
        <h2>开始构建课程知识图谱</h2>
        <p>可以上传课程大纲生成草稿，也可以手动创建第一个知识点。</p>
        <el-button @click="editor?.node()">手动创建</el-button>
      </section>
      <section v-else class="work">
        <button v-if="!wide" class="open-small" @click="wide = true">展开图谱</button>
        <div class="toolbar">
          <button v-if="wide" class="icon" title="退出大图模式" @click="wide = false">
            <el-icon><Back /></el-icon>
          </button>
          <div class="lenses" role="group" aria-label="图谱视图">
            <button
              v-for="m in modes"
              :key="m.key"
              :aria-pressed="lens === m.key"
              :disabled="m.key !== 'all' && !active"
              @click="explore(m.key)"
            >
              {{ m.label }}
            </button>
          </div>
          <button
            v-if="!preview"
            class="class-switch"
            :aria-pressed="classVisible"
            title="按班级核对引文、教案和独立复测"
            @click="classMode = !classMode"
          >
            <el-icon><DataAnalysis /></el-icon>班级视角
          </button>
          <div class="search">
            <el-icon><Search /></el-icon>
            <input
              ref="search"
              v-model="keyword"
              type="search"
              aria-label="搜索知识点"
              placeholder="搜知识点、API 或提问"
              maxlength="120"
              role="combobox"
              aria-autocomplete="list"
              :aria-expanded="searching && !!keyword.trim()"
              aria-controls="graph-search-results"
              :aria-activedescendant="searching && optionCount ? 'graph-hit-' + cursor : undefined"
              autocomplete="off"
              @focus="searching = !!keyword.trim()"
              @blur="searching = false"
              @keydown.esc="searching = false"
              @keydown.down.prevent="cursor = Math.min(cursor + 1, Math.max(optionCount - 1, 0))"
              @keydown.up.prevent="cursor = Math.max(0, cursor - 1)"
              @keydown.enter="!$event.isComposing && chooseResult(cursor)"
            />
            <kbd v-if="!keyword">/</kbd>
            <div
              v-if="searching && keyword.trim()"
              id="graph-search-results"
              class="results"
              role="listbox"
              aria-label="匹配知识点"
            >
              <button
                v-for="({ node: n, hint }, i) in suggestions"
                :key="n.id"
                :id="'graph-hit-' + i"
                role="option"
                :aria-selected="cursor === i"
                :class="{ focus: cursor === i }"
                @mousedown.prevent
                @click="searchPick(n.id)"
              >
                <span
                  >{{ n.nodeName }}<small v-if="hint" class="match-reason">{{ hint }}</small></span
                >
                <small>{{ code(n) }}</small>
              </button>
              <template v-if="!suggestions.length">
                <p role="status">
                  {{
                    alternatives.length
                      ? '没有直接匹配。你要找的是…'
                      : '未找到直接匹配，按回车让图谱助手分析。'
                  }}
                </p>
                <button
                  v-for="(term, i) in alternatives"
                  :key="term"
                  type="button"
                  role="option"
                  :aria-selected="cursor === i"
                  :id="'graph-hit-' + i"
                  :class="{ focus: cursor === i }"
                  @mousedown.prevent
                  @click="chooseResult(i)"
                >
                  {{ term }}
                </button>
              </template>
            </div>
          </div>
          <button
            class="ask"
            aria-label="问图谱"
            @mousedown.prevent
            @click="ask(keyword.trim())"
            title="结合先修关系、引文或本班证据分析"
          >
            <el-icon><ChatDotRound /></el-icon><span class="ask-name">问图谱</span>
          </button>
          <el-popover v-if="lens === 'all'" trigger="click" placement="bottom-end" width="260">
            <template #reference
              ><button class="icon" :class="{ lit: filterOn }" title="筛选知识点" aria-label="筛选知识点">
                <el-icon><Filter /></el-icon><span class="tool-label">筛选</span>
              </button></template
            >
            <el-form label-position="top" size="small">
              <el-form-item label="所属章节">
                <el-select popper-class="teaching-options" :show-arrow="false" v-model="chapter" filterable @change="filterChanged">
                  <el-option label="全部章节" :value="-1" /><el-option label="未关联章节" :value="0" />
                  <el-option v-for="s in sections" :key="s.id" :value="s.id" :label="s.title" />
                </el-select>
              </el-form-item>
              <el-form-item label="知识难度"
                ><el-select popper-class="teaching-options" :show-arrow="false" v-model="difficulty" @change="filterChanged"
                  ><el-option label="全部难度" value="" /><el-option
                    v-for="s in difficulties"
                    :key="s"
                    :value="s" /></el-select
              ></el-form-item>
              <el-form-item label="关系类型"
                ><el-select popper-class="teaching-options" :show-arrow="false" v-model="relation" @change="filterChanged"
                  ><el-option label="全部关系" value="" /><el-option
                    v-for="(label, k) in relations"
                    :key="k"
                    :value="k"
                    :label="label" /></el-select
              ></el-form-item>
              <el-button @click="explore('all')">重置筛选</el-button>
            </el-form>
          </el-popover>
          <button
            class="icon"
            :title="list ? '切回画布' : '知识点列表'"
            :aria-label="list ? '切回画布' : '知识点列表'"
            :aria-pressed="list"
            :class="{ lit: list }"
            @click="switchList"
          >
            <el-icon><Share v-if="list" /><List v-else /></el-icon
            ><span class="tool-label">{{ list ? '画布' : '列表' }}</span>
          </button>
          <el-popover placement="bottom-end" trigger="click" width="min(330px,90vw)">
            <template #reference
              ><button class="icon" title="图谱使用帮助" aria-label="图谱使用帮助">
                <el-icon><QuestionFilled /></el-icon></button
            ></template>
            <div class="graph-help">
              <b>用图谱备一节课</b>
              <p>按 / 搜知识点或 Python 方法。也可以点「问图谱」，试试“学 merge 前先讲什么”。</p>
              <p v-if="grouped">
                拖动空白区域平移，滚轮或双指缩放。单击知识点会居中并高亮直接关联，点击空白处取消高亮。方向键切换焦点，回车选择。点「进入主题」查看单元内部关系。
              </p>
              <p>在单元内点连线核对关系。选择先修路径后，可指定起点、课堂推演或带入备课。</p>
              <p>局部探索按连接次数分层。点选知识点能看一条最短联系，箭头保留原关系方向。需要教学顺序时，请用「先修路径」。</p>
              <p v-if="!panorama && !layered">
                聚焦画布后，用方向键平移，+ 和 − 缩放，0 适应画布。聚焦节点后用 Shift 和方向键移动。窄屏可用
                Ctrl 和滚轮缩放。
              </p>
            </div>
          </el-popover>
        </div>
        <div
          class="board"
          tabindex="-1"
          aria-label="图谱操作区"
          ref="board"
          :class="{ 'class-view': classVisible, overview: panorama }"
        >
          <InsightStrip
            v-if="classVisible"
            v-model:layer="layer"
            :rooms="rooms"
            :class-id="room?.id"
            :view="projection"
            :focus="focus"
            @room="chosen = $event"
            @highlight="highlight"
            @refresh="reloadInsight"
          />
          <div v-if="filterOn || lens !== 'all' || many" class="context" :class="{ nearby: !!nearby }">
            <button class="back" @click="explore('all')">
              <el-icon><Back /></el-icon>全课
            </button>
            <template v-if="lens === 'unit' && unit">
              <TeachingSelect :model-value="unit.id" label="切换图谱主题" @change="openUnit"
                :options="partition.units.map(u => ({ value: u.id, label: u.label }))" />
              <button v-if="active" class="back" @click="explore('near', active.id)">看跨主题关联</button>
            </template>
            <template v-else-if="lens === 'near'">
              <b :title="classLabel">{{ classLabel }}</b>
              <div class="range-actions">
                <div class="distances" role="group" aria-label="查看与中心点相隔几步的关联">
                  <button v-for="(label, i) of distanceLabels" :key="label" :class="{ lit: depth === i + 1 }"
                    :aria-pressed="depth === i + 1" @click="depth = i + 1">{{ label }}</button>
                </div>
                <button v-if="!layered && selected !== anchor && active" class="back" @click="explore('near')">
                  以所选为中心
                </button>
                <button v-if="nearby?.via.size && !list && !many" class="back layer-mode" type="button"
                  :title="layered ? '查看范围内的所有连线' : '按距离分组，每次只看一条联系'"
                  @click="layerChoice = !layered">
                  <el-icon><Share v-if="layered" /><List v-else /></el-icon>{{ layered ? '完整连线' : '分层查看' }}
                </button>
              </div>
            </template>
            <template v-else-if="lens === 'path'">
              <el-select popper-class="teaching-options" :show-arrow="false"
                v-model="from"
                size="small"
                filterable
                clearable
                placeholder="全部先修"
                aria-label="指定起点"
                style="width: 136px"
              >
                <el-option
                  v-for="n in index.nodes"
                  :key="n.id"
                  :label="n.nodeName"
                  :value="n.id"
                  :disabled="n.id === anchor"
                />
              </el-select>
              <b>→ {{ classLabel }}</b>
            </template>
            <template v-else>{{
              [
                issue,
                chapter === -1 ? '' : index.chapter.get(chapter) || '未关联章节',
                difficulty,
                relations[relation],
              ]
                .filter(Boolean)
                .join(' · ')
            }}</template>
            <span class="range-size">{{ displayed.length }} 个点 · {{ links.length }} 条关系</span>
            <span v-if="many && !nearby">内容较多，已切换列表，点击知识点局部探索</span>
          </div>
          <div v-if="!displayed.length" class="empty">
            <h3>{{ lens === 'path' ? '起点到目标之间没有先修路径' : '暂无匹配的知识点' }}</h3>
            <p v-if="lens === 'path'">路径只沿先修关系向前查找。试试清除起点查看全部先修。</p>
            <el-button @click="explore('all')">返回全课</el-button>
          </div>
          <CoursePanorama
            v-else-if="panorama"
            v-model:night="darkCanvas"
            ref="network"
            :parts="partition"
            :index="index"
            :report="snapshot"
            @path="showPath"
            :wide="wide"
            :badges="projection?.badges"
            :selected="selected"
            @choose="selected = $event"
            @enter="openUnit"
            @expand="wide = !wide"
          />
          <div v-else-if="list" class="catalog">
            <button
              v-for="n in rows"
              :key="n.id"
              :class="{ lit: n.id === selected, muted: projection?.badges.get(n.id)?.muted }"
              @click="many && !nearby ? explore('near', n.id) : (selected = n.id)"
            >
              <b>{{ n.nodeName }}</b
              ><span>{{ code(n) }}</span
              ><span>{{ index.chapter.get(n.catalogNodeId ?? 0) || '未关联章节' }}</span>
              <span>{{ n.difficulty }}</span>
              <span v-if="projection" :style="{ color: projection.badges.get(n.id)?.ink }">
                {{ projection.badges.get(n.id)?.text ?? '未确认' }}
              </span>
              <span v-else>{{ index.incident.get(n.id)?.length || 0 }} 条关系</span>
            </button>
            <el-pagination
              v-model:current-page="page"
              hide-on-single-page
              :page-size="20"
              layout="prev,pager,next"
              :total="displayed.length"
              size="small"
            />
          </div>
          <NeighborhoodView v-else-if="layered && nearby" :index="index" :area="nearby"
            :selected="selected" :badges="projection?.badges" @choose="selected = $event" @center="exploreNearby" />
          <GraphCanvas
            v-else
            :lesson-network="(lens === 'all' || lens === 'unit' || lens === 'near') && !filterOn"
            :graph-version="version"
            v-model:night="darkCanvas"
            :trace="localImpact?.issue ? undefined : localImpact"
            :layer="waveStep"
            ref="surface"
            :nodes="displayed"
            :edges="links"
            :badges="projection?.badges"
            :active="selected"
            :focal="lens === 'unit' || (lens === 'near' && depth === 1) ? anchor : undefined"
            :wide="wide"
            :storage-key="storageKey"
            :read-only="preview"
            @choose="selected = $event"
            @edit="editor?.edge($event)"
            @expand="wide = !wide"
          />
          <div v-if="lens === 'path' && displayed.length" class="itinerary">
            <div v-if="pathProblem" role="status">{{ pathProblem }}</div>
            <template v-else>
              <div class="path-label">
                <b>{{ from != null ? '最短先修链' : '建议备课顺序' }}</b>
                <span>{{ from != null ? (path.order.length - 1) + ' 步 · 只沿先修关系' : '同层知识点可调整顺序' }}</span>
                <el-button link type="primary" @click="present(path.order)">课堂推演</el-button>
                <el-button
                  v-if="!preview"
                  link
                  type="primary"
                  :disabled="newerGraph || path.order.length > 100 || (classVisible && !room)"
                  @click="prepare(path.order)"
                  >整条带入备课</el-button
                >
              </div>
              <div class="steps" aria-label="按备课顺序定位知识点">
                <button
                  v-for="(id, i) in path.order"
                  :key="id"
                  :class="{ lit: selected === id }"
                  :aria-current="selected === id ? 'step' : undefined"
                  @click="locate(id)"
                >
                  {{ i + 1 }} · {{ index.byId.get(id)?.nodeName }}
                </button>
              </div>
              <PathBranches :index="index" :forks="path.forks" :omitted="path.omitted"
                @branch="selectBranch" @all="explore('path', anchor)" />
            </template>
          </div>
          <footer v-else-if="!panorama && !list && !layered && displayed.length">
            <span v-for="type in legend" :key="type"
              ><svg width="23" height="9" aria-hidden="true">
                <path d="M0 4.5h20" :stroke="edgeInk[type]" stroke-width="2" :stroke-dasharray="dash(type)" />
                <path v-if="type !== 'RELATED'" d="M17 1l6 3.5-6 3.5Z" :fill="edgeInk[type]" /></svg
              >{{ relations[type] }}</span
            >
            <template v-if="enabledImpact">
              <small v-if="localImpact?.issue" role="status">{{ localImpact.issue }}</small>
              <template v-else-if="localImpact && waveTotal">
                <el-button v-if="motion && waveTotal > 1" link @click="togglePlay">
                  {{ wavePlaying ? '暂停推演' : '播放推演' }}
                </el-button>
                <input data-teaching-field
                  aria-label="推演层数"
                  class="wave-control"
                  type="range"
                  :min="1"
                  :max="waveTotal"
                  :value="waveStep"
                  @input="seekImpact(Number(($event.target as HTMLInputElement).value))"
                />
                <span>{{ waveStep }} / {{ waveTotal }} 层 · {{ direction === 'before' ? '先修' : '后续' }}
                  {{ localImpact.depth.size - 1 }} 点</span>
                <TeachingSelect label="本层知识点" :placeholder="'查看本层 ' + layerTopics.length + ' 点的先修链'"
                  :options="layerTopics.map(value => ({ value, label: index.byId.get(value)?.nodeName + ' · ' + code(index.byId.get(value)!) }))"
                  @focus="seekImpact(waveStep)" @change="selectChain" />
              </template>
              <el-button v-if="canTraceBefore && direction !== 'before'" link type="primary"
                @click="direction = 'before'">回溯先修</el-button>
              <el-button v-if="canTraceAfter && direction !== 'after'" link type="primary"
                @click="direction = 'after'">推演影响</el-button>
              <el-button v-if="direction" link type="primary" @click="direction = undefined">结束推演</el-button>
            </template>
            <small v-else>{{
              preview ? '示例仅供预览' : !storageKey ? '局部布局不保存' : '拖动节点调整位置'
            }}</small>
          </footer>
          <button
            v-if="active"
            class="detail-jump"
            aria-controls="course-graph-details"
            @click="jumpToDetails"
          >
            <span>{{ active.nodeName }}</span
            >{{ classVisible ? '查看班级证据' : '查看详情与备课建议' }}<el-icon><ArrowDown /></el-icon>
          </button>
        </div>
        <button type="button" ref="details" class="board-jump" @click="returnToMap">
          <el-icon><ArrowUp /></el-icon>回到图谱
        </button>
        <InsightPanel
          id="course-graph-details"
          v-if="classVisible"
          v-model:layer="layer"
          :allow-join="allowJoin"
          :return-link="returnLink"
          @join="joinOpen = true"
          :report="snapshot"
          :view="projection"
          :reach="snapshot ? reach : undefined"
          :focus="focus"
          :selected="selected"
          :message="message"
          :has-rooms="rooms.length > 0"
          :class-id="room?.id"
          @close="classMode = false"
          @retry="load()"
          @design="prepare([$event])"
          @review="review"
          @locate="locate"
          @trace="trace"
          @plan="planning = true"
        />
        <Inspector
          id="course-graph-details"
          v-else
          :usage-blocked="usageBlocked"
          :usage-change="usageChange"
          :allow-join="allowJoin"
          :return-link="returnLink"
          @join="joinOpen = true"
          :class-id="room?.id"
          :unit-label="unit?.label"
          :allow-ripple="grouped && !panorama"
          @ripple="rippleFrom"
          @material="chooseMaterials"
          @ask="ask"
          @project="active && present([active.id])"
          :index="index"
          :active="active"
          :course-id="course.id"
          :version="version"
          :preview="preview"
          @edit="editor?.node($event)"
          @remove="remove"
          @child="editor?.node(undefined, $event)"
          @add="editor?.edge(undefined, $event)"
          @edge="editor?.edge($event)"
          @go="showAnswer"
          @inspect="inspectOnMap"
          @design="prepare([$event])"
          @near="exploreNearby"
          @path="showPath"
        />
      </section>
      <AdditionDialog
        v-if="addOpen && !preview"
        :key="version"
        :selected="selected"
        :course-id="course.id"
        :version="version"
        @close="addOpen = false"
        @saved="saved"
      />
      <JoinPrediction v-if="joinOpen && allowJoin"
        @close="joinOpen = false" />
      <GraphCoach
        v-if="question != null"
        :initial="question"
        :index="index"
        :active="active"
        :report="snapshot"
        :course-id="course.id"
        :version="version"
        :preview="preview"
        @locate="showAnswer"
        @path="showPath"
        @design="prepareAnswer"
        @close="question = undefined"
      />
      <ReviewRouteDialog
        v-if="planning && classVisible && room && snapshot"
        :report="snapshot"
        :class-name="room.className"
        :index="index"
        :reach="reach"
        @close="planning = false"
        @refresh="load()"
        @prepare="transferReview"
      />
      <ClassroomPath
        v-if="presenting && presentationOrder.length"
        :graph="index"
        :order="presentationOrder"
        :preview="preview"
        :stale="!!usageBlocked"
        @close="presenting = false"
        @prepare="prepare"
      />
      <MapEditor
        ref="editor"
        :preview="preview"
        :course-id="course.id"
        :version="version"
        :sections="sections"
        :index="index"
        :catalog-error="catalogError"
        @saved="saved"
      />
      <KnowledgeReferences
        v-if="referencesOpen && !preview"
        :course="course"
        :version="version"
        :nodes="choices"
        :initial-id="active?.id"
        @close="referencesOpen = false"
        @refresh="load()"
      />
      <GraphRecovery
        v-if="recoveryOpen"
        v-model="recoveryOpen"
        :course-id="course.id"
        :version="version"
        @restored="saved"
      />
      <GraphImportDialog v-model="importOpen" :course-id="course.id" @confirmed="saved()" />
    </template>
  </div>
</template>
<style scoped src="../graph/workspace.css"></style>

<style scoped>
.match-reason {
  display: block;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.5;
  margin-top: 2px;
  max-width: 160px;
  overflow-wrap: anywhere;
}
</style>
