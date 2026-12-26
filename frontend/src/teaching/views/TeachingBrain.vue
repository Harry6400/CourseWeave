<script setup lang="ts">
import TeachingSelect from '../components/TeachingSelect.vue'
import { useTeachingContext } from '../navigation/context'
import { computed, defineAsyncComponent, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import FindButton from '../navigation/FindButton.vue'
import PageContext from '../components/PageContext.vue'
import { Refresh, TrendCharts, ChatDotRound, Guide } from '@element-plus/icons-vue'
import { loadOverview } from '../workbench/loadOverview'
import type { TeachingOverview } from '../api/overview'
import { useTeachingChanges } from '../flow/changes'
import { buildMap, linkedNode, useTopicDetails } from '../brain/context'
import { useClassEvidence } from '../graph/useClassEvidence'
import type { PendingQuestion } from '../brain/ask/returnFromSource'

const pages = {
  radar: {
    title: '教学雷达',
    guide: '先看本班建议，再按单元筛选需要跟进的知识点。',
    icon: TrendCharts,
    view: defineAsyncComponent(() => import('../brain/RadarView.vue')),
  },
  ask: {
    title: '问课程',
    guide: '输入备课问题，或选一道 Python 例题开始讲解。',
    icon: ChatDotRound,
    view: defineAsyncComponent(() => import('../brain/ask/CourseAsk.vue')),
  },
  planner: {
    title: '路径规划',
    guide: '先选教学目标和可用时长，再按课时查看安排。',
    icon: Guide,
    view: defineAsyncComponent(() => import('../brain/planner/PathPlanner.vue')),
  },
}
const route = useRoute()
const router = useRouter()
const page = computed(() => pages[route.meta.section as keyof typeof pages])
const overview = shallowRef<TeachingOverview>()
const rooms = computed(() => overview.value?.rooms.filter((r) => r.status === 'OPEN') ?? [])
const graph = computed(() => (overview.value ? buildMap(overview.value) : undefined))
const firstRoom = ref<string>()
const requested = computed(() => (route.query.classId === undefined ? firstRoom.value : route.query.classId))
const room = computed(() => rooms.value.find((r) => String(r.id) === requested.value)?.id)
const initialNode = computed(() => graph.value && linkedNode(graph.value, route.query))
const stale = ref(false)
const loading = ref(false),
  failed = ref(false)
const notebookChange = ref(0)
const exampleRequest = ref(route.query.tool === 'example' ? 1 : 0)
watch(() => route.path, () => { exampleRequest.value = route.query.tool === 'example' ? 1 : 0 })
const { report, error, checking } = useClassEvidence(graph, room, () => notebookChange.value)
// The buffer lives only in this view. Retain the input across a manual reload, never across a class switch.
let question: { scope: string; input: PendingQuestion } | undefined
watch(() => route.fullPath, () => { question = undefined }, { flush: 'sync' })
const pageProps = computed(() => {
  if (route.meta.section === 'radar')
    return { rooms: rooms.value, graph: graph.value, notebookChange: notebookChange.value }
  if (route.meta.section !== 'ask') return { stale: stale.value }
  const scope = [graph.value?.courseId, graph.value?.version, room.value, initialNode.value].join('/')
  return {
    stale: stale.value,
    exampleRequest: exampleRequest.value,
    pending: question?.scope === scope ? question.input : undefined,
    onDraft: (input: PendingQuestion) => { question = input.draft ? { scope, input } : undefined },
  }
})
const { index, problem } = useTopicDetails(
  graph,
  computed(() => !!room.value && !!page.value && route.meta.section !== 'radar'),
)
useTeachingChanges((updates) => {
  // A planner may be presenting a lesson. A fresh report could rearrange its steps mid-class.
  if (!stale.value && !loading.value && updates.size === 1 && updates.has('studio') &&
      route.meta.section !== 'planner') {
    notebookChange.value++
    return
  }
  stale.value = true
})
let disposed = false
onBeforeUnmount(() => {
  disposed = true
})
async function load() {
  if (loading.value) return
  const previous = requested.value
  loading.value = true
  failed.value = false
  stale.value = false
  overview.value = undefined
  try {
    const data = await loadOverview()
    if (disposed) return
    // Preserve an archived selection on refresh. The teacher explicitly chooses
    // the next class instead of silently receiving another group's evidence.
    firstRoom.value =
      typeof previous === 'string' ? previous : data.rooms.find((r) => r.status === 'OPEN')?.id.toString()
    overview.value = data
  } catch {
    failed.value = true
  } finally {
    loading.value = false
  }
}
void load()

function selectRoom(id: number) {
  if (rooms.value.some(r => r.id === id))
    void router.replace({ path: route.path, query: { classId: id } })
}
const notice = computed(() => {
  if (failed.value) return { message: '课程概览暂时不可用，请重新加载。' }
  if (!rooms.value.length)
    return { message: '请先开放一个 Python 教学班。', path: '/teacher/classes', label: '管理教学班' }
  if (!room.value) return { message: '原教学班不可用，请在上方重新选择。' }
  if (
    overview.value?.confirmedCount === 0 &&
    !overview.value.graph?.nodes.some((n) => n.status === 'CONFIRMED')
  )
    return {
      message: '先上传一份 Python 课件，生成图谱并确认知识点。',
      path: '/teacher/resources',
      label: '去教学资源',
    }
  if (!graph.value)
    return {
      message: '无法核对完整的课程图谱，请检查知识点和版本。',
      path: '/teacher/knowledge-graph',
      label: '查看图谱',
    }
  if (error.value) return { message: error.value }
  if (problem.value) return { message: problem.value }
})
useTeachingContext(() => overview.value?.rooms[0] && !failed.value
  ? { courseId: overview.value.rooms[0].id, classId: room.value, python: true } : undefined)
</script>

<template>
  <section v-if="page" class="brain" :aria-label="page.title">
    <header class="heading">
      <div class="title">
        <PageContext :title="page.title" :note="page.guide" />
        <FindButton :course-id="overview?.rooms[0]?.id" :class-id="room" @local="id => { if (id === 'example') exampleRequest++ }" />
        <span v-if="graph && report">图谱 V{{ graph.version }} · 备课记录 V{{ report.revision }}</span>
      </div>
      <div class="picker">
        <TeachingSelect v-if="rooms.length" :model-value="room" label="选择教学班" placeholder="选择教学班"
          :options="rooms.map(r => ({ value: r.id, label: r.className + ' · #' + r.id }))" @change="selectRoom" />
        <button type="button" aria-label="刷新" title="刷新图谱与备课记录" :disabled="loading" @click="load">
          <el-icon><Refresh /></el-icon>
        </button>
      </div>
    </header>
    <div v-if="stale" class="notice" role="status">
      教学数据有更新，请刷新后查看最新记录。
      <span v-if="route.meta.section === 'planner'">当前推演可以继续，刷新核对后才能选材或带入备课。</span>
    </div>
    <div v-else-if="report && checking" class="notice" role="status">正在核对本班最新记录…</div>
    <div v-if="loading" class="pending" role="status">正在核对课程图谱…</div>
    <div v-else-if="notice" class="empty" role="status">
      <el-icon><component :is="page.icon" /></el-icon>
      <p>{{ notice.message }}</p>
      <RouterLink v-if="notice.path" :to="notice.path">{{ notice.label }}</RouterLink>
      <button v-else-if="failed || error || problem" @click="load">重新加载</button>
    </div>
    <template v-else-if="graph && report && room && index">
      <div v-if="route.query.nodeId !== undefined && initialNode == null" class="notice" role="alert">
        原知识点或图谱版本已变更，未沿用链接中的知识点。请重新选择。
      </div>
      <div v-if="(report.partialMaterials || report.partialNotebook) && !(route.meta.section === 'planner' && report.partialNotebook && !report.partialMaterials)" class="notice" role="status">
        仅核对到部分{{
          [report.partialMaterials ? '资料' : '', report.partialNotebook ? '课堂记录' : '']
            .filter(Boolean)
            .join('和')
        }}，相关计数是已知下限。
      </div>
      <component
        v-if="!stale || route.meta.section !== 'radar'"
        :is="page.view"
        :key="[route.path, room, graph.version, initialNode].join('-')"
        :index="index"
        :report="report"
        :initial-node="initialNode"
        v-bind="pageProps"
      />
    </template>
    <div v-else class="pending" role="status">正在核对本班记录…</div>
  </section>
</template>

<style scoped>
.brain {
  max-width: 1580px;
  margin: auto;
  padding: var(--page-pad);
  color: var(--ink);
  font-size: 14px;
  container-type: inline-size;
}
.title,
.heading,
.picker,
.heading button {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.heading {
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px 12px;
  margin-bottom: 12px;
}
.title {
  order: 2;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 13px;
}
.title span {
  font-size: 12px;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
}
.picker button,
.empty button,
.empty a {
  background: white;
  border: 1px solid #dce7fc;
  border-radius: 9px;
  color: var(--blue);
  padding: 0 12px;
  font: inherit;
  cursor: pointer;
  min-width: 0;
  height: 37px;
  text-decoration: none;
}
.heading button,
.empty a {
  flex-shrink: 0;
  gap: 6px;
}
.picker .teaching-select {
  max-width: min(305px, 56vw);
  font-weight: 550;
}
.picker button { height: 32px; width: 32px; padding: 0; justify-content: center; font-size: 16px; }
.picker .teaching-select :deep(.el-select__wrapper) { min-height: 32px; padding-block: 4px; font-size: 13px; }
@media (pointer: coarse) {
  .picker button, .picker .teaching-select :deep(.el-select__wrapper) { min-height: 40px; min-width: 40px; }
}
.picker button:hover,
.empty button:hover,
.empty a:hover {
  color: var(--blue);
  background: var(--soft);
}
.picker button:disabled {
  opacity: 0.6;
}
.empty,
.pending {
  background: white;
  border-radius: 16px;
  border: 1px solid #dce7fc;
  text-align: center;
  padding: 65px 20px;
  color: var(--muted);
}
.empty .el-icon {
  color: var(--blue);
  font-size: 32px;
}
.empty a {
  display: inline-flex;
  align-items: center;
  color: var(--blue);
}
.notice {
  background: #fff4e2;
  border: 1px solid #f6e3ce;
  color: #885227;
  padding: 10px 14px;
  border-radius: 10px;
  margin-bottom: 12px;
  line-height: 1.6;
  font-size: 13px;
}
@media (max-width: 760px) {
  .brain {
    padding: 15px 12px 28px;
  }
  .heading {
    margin-bottom: 12px;
  }
  .picker {
    gap: 6px;
  }
  .picker .teaching-select {
    flex: 1;
  }
  .picker button { padding: 0; }
}
</style>
