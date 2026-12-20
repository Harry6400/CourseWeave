<script setup lang="ts">
import TopicLaunch from './TopicLaunch.vue'
import { computed, defineAsyncComponent, inject, ref, watch } from 'vue'
import { routerKey } from 'vue-router'
import { ArrowRight, Collection, Refresh, Aim, VideoPlay } from '@element-plus/icons-vue'
import type { RoomSummary } from '../api/overview'
import type { KnowledgeGraphData } from '../api/knowledge'
import { useClassEvidence } from '../graph/useClassEvidence'
import { useTopicReturn } from '../flow/citationReturn'
import { useGraphMotion } from '../graph/atlas/motion'
import { indexGraph } from '../graph/topology'
import { prerequisiteReach } from '../graph/insight'
import { prepareBrief, actionRoute } from './classFocus'
import { closestSource } from './lessonFlow'
import LessonNetwork from './LessonNetwork.vue'
import LessonTrail from './LessonTrail.vue'

const ClassroomPath = defineAsyncComponent(() => import('../graph/ClassroomPath.vue'))
const router = inject(routerKey, undefined)
const { moving } = useGraphMotion()
const order = ref<number[]>([])

const props = defineProps<{ rooms: RoomSummary[]; graph: KnowledgeGraphData; notebookChange?: number; stale?: boolean; hidePicker?: boolean }>()
const emit = defineEmits<{ refresh: [] }>()
const room = defineModel<number>('room', { required: true })
const index = computed(() =>
  indexGraph(
    props.graph.nodes.filter((n) => n.status === 'CONFIRMED'),
    props.graph.edges,
    [],
  ),
)
const reach = computed(() => prerequisiteReach(index.value))
const graph = computed(() => ({
  index: index.value, courseId: props.graph.courseId, version: props.graph.graphVersion,
}))
const openRoom = computed(() => props.rooms.find((r) => r.id === room.value && r.status === 'OPEN')?.id)
const { report: snapshot, error, checking } = useClassEvidence(graph, openRoom, () => props.notebookChange ?? 0)
const selected = ref<number>()
const brief = computed(() => snapshot.value && prepareBrief(index.value, snapshot.value, reach.value))
const focus = computed(() => brief.value?.byId.get(selected.value ?? -1) ?? brief.value?.rows[0])
const citation = useTopicReturn((target) => {
  if (target.classId === openRoom.value && target.courseId === props.graph.courseId &&
      target.graphVersion === props.graph.graphVersion && target.nodeId === focus.value?.node.id) return true
})
const returnLink = ref<string>()
if (citation) {
  watch(snapshot, (report) => {
    const { target, href } = citation
    if (report?.classId !== target.classId || report.courseId !== target.courseId ||
        report.graphVersion !== target.graphVersion || !brief.value?.byId.has(target.nodeId)) return
    selected.value = target.nodeId
    returnLink.value = href
    watch([selected, graph, openRoom], () => { returnLink.value = undefined }, { once: true })
  }, { once: true })
}
const source = computed(() => {
  if (!focus.value || !brief.value || snapshot.value?.partialMaterials) return
  return closestSource(index.value, focus.value, brief.value.byId)
})
watch(() => focus.value?.node.id, () => {
  order.value = []
})

function prepare(ids: number[]) {
  const report = snapshot.value
  if (props.stale || !report || !ids.length || ids.length > 100 || !ids.every((id) => order.value.includes(id))) return
  order.value = []
  void router?.push({
    path: '/teacher/studio',
    query: { map: report.courseId, classId: report.classId, v: report.graphVersion, topics: ids.join(',') },
  })
}

const counts = computed(() => {
  const data = brief.value
  const s = snapshot.value
  if (!data || !s) return []
  const counters = [
    { label: '需复练', key: 'needsPractice', partial: s.partialNotebook },
    { label: '待复测', key: 'pending', partial: s.partialNotebook },
    { label: '已有设计', key: 'designs', partial: s.partialNotebook },
    { label: '已有引文', key: 'quotes', partial: s.partialMaterials },
  ] as const
  return counters.map(({ label, key, partial }) => {
    const rows = data.rows.filter((row) => row.record[key] > 0)
    const current = rows.findIndex((row) => row.node.id === focus.value?.node.id)
    const next =
      rows.length && !(rows.length === 1 && current === 0) ? rows[(current + 1) % rows.length] : undefined
    return { label, partial, size: rows.length, current, next }
  })
})
watch([openRoom, graph], () => {
  selected.value = undefined
  order.value = []
}, { flush: 'sync' })
</script>

<template>
  <article class="brief" aria-label="本班备课建议" :aria-busy="checking">
    <div class="mast">
      <h2>
        <el-icon><Aim /></el-icon>{{ brief?.hasGaps ? '核对本班记录' : '备课建议' }}
      </h2>
      <select v-if="!hidePicker" v-model="room" aria-label="切换工作台教学班">
        <option v-for="item in rooms" :key="item.id" :value="item.id">
          {{ item.className }} · #{{ item.id }}
        </option>
      </select>
      <RouterLink class="shelf" :to="{ path: '/teacher/studio', query: { classId: room, panel: 'library' } }">
        <el-icon><Collection /></el-icon> 本班教案库
      </RouterLink>
      <button
        class="refresh"
        type="button"
        aria-label="刷新工作台"
        title="刷新工作台"
        @click="emit('refresh')"
      >
        <el-icon><Refresh /></el-icon>
      </button>
    </div>
    <div v-if="snapshot && checking" role="status">正在核对本班最新记录…</div>
    <div v-if="!openRoom" class="notice" role="alert">教学班已不可用，请刷新工作台。</div>
    <div v-else-if="stale" class="notice" role="status">请重新核对本班资料与记录，再查看建议。</div>
    <div v-else-if="error" class="notice" role="alert">{{ error }}</div>
    <el-skeleton v-else-if="!brief || !snapshot || !focus" animated :rows="4" />
    <template v-else>
      <TopicLaunch :index="index" :topic="focus.node" :report="snapshot" @select="selected = $event" />
      <div class="body">
        <div class="decision" :class="{ motion: moving }" aria-live="polite">
          <div :key="focus.node.id" class="reason">
            <div class="topic">
              <span :class="{ warm: focus.record.needsPractice }">{{ focus.type }}</span>
              <strong>{{ focus.node.nodeName }}</strong>
            </div>
            <h3>{{ focus.title }}</h3>
            <p>{{ focus.why }}</p>
          </div>
          <details v-if="source" :key="focus.node.id" class="hint">
            <summary>
              从先修「{{ source.source.node.nodeName }}」借用讲解 · 相隔 {{ source.chain.length - 1 }} 步
            </summary>
            <p>{{ source.chain.map((id) => index.byId.get(id)?.nodeName).join(' → ') }}</p>
            <div>
              <button type="button" @click="selected = source.source.node.id">查看来源点</button>
              <button type="button" v-if="source.chain.length <= 100" @click="order = source.chain">
                沿路径试讲
              </button>
              <RouterLink
                v-if="source.chain.length <= 100"
                :to="{
                  path: '/teacher/studio',
                  query: {
                    map: snapshot.courseId,
                    classId: snapshot.classId,
                    topics: source.chain.join(','),
                    v: snapshot.graphVersion,
                  },
                }"
              >
                按这条路径备课 <el-icon><ArrowRight /></el-icon>
              </RouterLink>
            </div>
          </details>
          <div class="links">
            <RouterLink class="main" :to="actionRoute(snapshot, focus.node.id, focus.action)">
              {{ focus.button }} <el-icon><ArrowRight /></el-icon>
            </RouterLink>
            <button
              v-if="selected !== undefined && selected !== brief.rows[0].node.id"
              type="button"
              @click="selected = undefined"
            >
              {{ brief.hasGaps ? '返回首个知识点' : '回到优先建议' }}
            </button>
            <button type="button" class="trial" @click="order = [focus.node.id]">
              <el-icon><VideoPlay /></el-icon> 单题投屏
            </button>
          </div>
        </div>
        <LessonNetwork
          :focus="focus"
          :brief="brief"
          :index="index"
          :report="snapshot"
          :via="source?.chain.at(-2)"
          @select="selected = $event"
        />
      </div>
      <LessonTrail :focus="focus" :report="snapshot" :return-link="returnLink" />
      <div class="scope">
        <span>本班共用全课 {{ brief.rows.length }} 个知识点</span>
        <button
          v-for="item in counts"
          :key="item.label"
          type="button"
          :disabled="!item.next"
          :title="item.next ? '切换到' + item.next.node.nodeName : undefined"
          @click="selected = item.next?.node.id"
        >
          {{ item.label }} <b>{{ item.partial ? '≥' : '' }}{{ item.size }}</b>
          <span v-if="item.current >= 0 && item.size > 1">（{{ item.current + 1 }}/{{ item.size }}）</span>
          <el-icon v-if="item.next"><ArrowRight /></el-icon>
        </button>
        <details>
          <summary>{{ brief.hasGaps ? '核对范围' : '建议依据' }}</summary>
          <p v-if="brief.hasGaps">只展示已查到的记录，暂不判断全班的优先顺序。仍可选择知识点核对先修与后续。</p>
          <p v-else>
            按已核实需复练、待复测、缺少明确结论等顺序推荐。同一类优先考虑可达的后续知识点数量，多条路径汇合只计一次。点击计数可逐个切换对应的知识点。缺少本班引文时，沿先修关系向前查找最近的引文，同等距离优先引用条数较多的点。
          </p>
          <p>
            四类汇总按知识点计数，可以重叠。上方引文、设计、观察和复测按当前知识点归集，不推断彼此因果。复测人次按作业和知识点对每个代号取最新记录，不代表全班人数。不会据此判断
            AI 依赖或成绩。
          </p>
          <p v-if="reach.reason">{{ reach.reason }}</p>
        </details>
      </div>
      <div v-if="brief.hasGaps" class="notice">
        本次只能核对部分{{
          [snapshot.partialMaterials ? '资料' : '', snapshot.partialNotebook ? '课堂记录' : '']
            .filter(Boolean)
            .join('和')
        }}，带 ≥ 的数量为已知下限。
      </div>
    </template>
    <ClassroomPath
      v-if="order.length"
      :graph="index"
      :order="order"
      :preview="false"
      :stale="stale || !snapshot || checking"
      @close="order = []"
      @prepare="prepare"
    />
  </article>
</template>

<style scoped>
.brief {
  background: white;
  border: 1px solid #dce7fc;
  border-radius: 15px;
  padding: 16px 22px;
  color: var(--ink);
  container-type: inline-size;
  min-width: 0;
}
.mast,
.mast h2,
.topic,
.links,
.scope,
a,
button {
  display: flex;
  align-items: center;
  gap: 9px;
}
.mast,
.scope,
.links,
.topic {
  flex-wrap: wrap;
}
h2,
h3,
p {
  margin: 0;
}
.mast h2 {
  font-size: 18px;
  margin-right: 4px;
}
.mast h2 i {
  color: var(--blue);
  font-size: 20px;
}
.mast {
  margin-bottom: 12px;
}
.shelf {
  margin-left: auto;
}
.refresh {
  font-size: 17px;
  border-left: 1px solid #dce7fc;
  padding-left: 14px;
  margin-left: 4px;
}
a,
button {
  color: var(--blue);
  font: inherit;
  font-weight: 550;
  text-decoration: none;
  cursor: pointer;
}
button {
  border: none;
  padding: 0;
  background: none;
}
a:hover,
button:hover {
  text-decoration: underline;
}
select {
  min-width: 0;
  max-width: 100%;
  border: 1px solid #b8ccf5;
  border-radius: 7px;
  background: white;
  padding: 7px 10px;
  font: inherit;
  color: #394968;
  cursor: pointer;
}
select:focus-visible,
button:focus-visible,
a:focus-visible {
  outline: 3px solid #486fd0;
  outline-offset: 3px;
}
.body {
  display: grid;
  grid-template-columns: minmax(260px, 0.84fr) minmax(385px, 1.16fr);
  gap: 22px;
  align-items: stretch;
}
.decision {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  justify-content: center;
  gap: 11px;
  padding: 6px 0;
  overflow-wrap: anywhere;
}
.reason {
  display: grid;
  gap: 11px;
}
.topic span {
  color: var(--blue);
  background: var(--soft);
  border-radius: 6px;
  padding: 4px 8px;
  font-size: 12px;
  font-weight: 600;
}
.topic .warm {
  color: #a34926;
  background: #fff0e6;
}
.topic strong {
  min-width: 0;
}
h3 {
  font-size: clamp(20px, 1.7vw, 25px);
  line-height: 1.4;
}
.decision p {
  line-height: 1.75;
  color: var(--muted);
}
.links {
  margin-top: 6px;
  gap: 16px;
}
.main {
  background: var(--blue);
  color: white;
  border-radius: 8px;
  padding: 10px 15px;
}
.trial {
  padding: 8px 0;
  gap: 4px;
}
.trial .el-icon {
  font-size: 18px;
}
.main:hover {
  background: var(--blue);
  text-decoration: none;
}
.scope {
  margin-top: 9px;
  padding-top: 8px;
  border-top: 1px solid var(--line);
  font-size: 13px;
  color: var(--muted);
  gap: 6px 16px;
}
.scope b {
  color: var(--ink);
  margin-left: 3px;
  font-variant-numeric: tabular-nums;
}
details {
  margin-left: auto;
}
details[open] {
  flex-basis: 100%;
}
summary {
  user-select: none;
  cursor: pointer;
  color: var(--blue);
}
details p {
  line-height: 1.7;
  padding-top: 6px;
}
.notice {
  padding: 10px 12px;
  background: #fff7e8;
  color: #804600;
  font-size: 13px;
  margin-top: 10px;
  border-radius: 8px;
}

.hint,
.hint[open] {
  margin: 0;
  flex-basis: auto;
  font-size: 13px;
  max-width: 100%;
  overflow-wrap: anywhere;
}
.hint p {
  max-height: 96px;
  overflow: auto;
}
.hint div {
  display: flex;
  align-items: center;
  gap: 5px 15px;
  flex-wrap: wrap;
  margin-top: 6px;
}
.hint summary {
  font-size: 13px;
  text-align: left;
  line-height: 1.6;
}
.scope button {
  gap: 2px;
  min-height: 30px;
  font-size: 13px;
  font-weight: 500;
  border-radius: 6px;
}
.scope button:disabled {
  color: var(--muted);
  cursor: default;
  text-decoration: none;
}
.scope button .el-icon {
  margin-left: 3px;
}
@container (max-width: 710px) {
  .body {
    grid-template-columns: minmax(0, 1fr);
    gap: 14px;
  }
  .decision {
    gap: 8px;
  }
}
@container (max-width: 525px) {
  .mast h2 {
    width: 100%;
  }
  .shelf {
    margin-left: 0;
  }
  .mast select {
    flex: 1;
    min-width: 110px;
  }
  .scope {
    gap: 6px 12px;
  }
  .scope > span {
    flex-basis: 100%;
  }
}
@media (max-width: 760px) {
  .brief {
    padding: 12px;
  }
  .refresh {
    padding-left: 8px;
  }
}

.motion .reason {
  animation: recommend 0.34s cubic-bezier(0.2, 0.8, 0.3, 1) both;
}
@keyframes recommend {
  from {
    opacity: 0.4;
    transform: translateY(7px);
  }
  to {
    opacity: 1;
    transform: none;
  }
}
</style>
