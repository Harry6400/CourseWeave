<script setup lang="ts">
import TeachingSelect from '../components/TeachingSelect.vue'
import { computed, ref, watch } from 'vue'
import { ArrowRight, Search, ArrowLeft, Connection, Guide, ChatLineRound, Aim } from '@element-plus/icons-vue'
import { code, type Index } from '../graph/topology'
import { prerequisiteReach } from '../graph/insight'
import type { GraphInsight } from '../api/graphInsight'
import type { RoomSummary } from '../api/overview'
import { prepareBrief, actionRoute } from '../workbench/classFocus'
import CoverageDial from './CoverageDial.vue'
import UnitCoverage from './UnitCoverage.vue'
import { chapters } from './topics'
import { useClassEvidence, type CourseMap } from '../graph/useClassEvidence'
import { displayCount, filters, incomplete, matching, measures, value, brainLink, type Filter } from './radar'
import { useGraphMotion } from '../graph/atlas/motion'

const props = defineProps<{
  index: Index
  report: GraphInsight
  rooms: RoomSummary[]
  graph: CourseMap
  notebookChange: number
  initialNode?: number
}>()
const { moving } = useGraphMotion()
const reach = computed(() => prerequisiteReach(props.index))
const brief = computed(() => prepareBrief(props.index, props.report, reach.value))
const current = ref(props.initialNode)
const focus = computed(() => brief.value.byId.get(current.value ?? -1) ?? brief.value.rows[0])
const options = computed(() =>
  props.rooms.filter((r) => r.id !== props.report.classId && r.status === 'OPEN'),
)
const comparison = ref<number>()
const other = computed(() => options.value.find((r) => r.id === comparison.value))
const { report: second, error, checking } = useClassEvidence(
  computed(() => props.graph),
  computed(() => other.value?.id),
  () => props.notebookChange,
)
const records = computed(() => new Map(second.value?.nodes.map((r) => [r.nodeId, r])))
const filter = ref<Filter>('all')
const term = ref('')
const page = ref(0)
const pageSize = 10
const course = computed(() => chapters(props.index))
const chapter = ref<number>()
const group = computed(() => course.value.groups.find(g => g.id === chapter.value))
const members = computed(() => new Set(group.value?.points.map(p => p.id)))
function scopeTo(id?: number) {
  chapter.value = id
  term.value = ''
  filter.value = 'all'
  const position = rows.value.findIndex(row => row.node.id === focus.value.node.id)
  if (position === -1) current.value = rows.value[0]?.node.id
  page.value = Math.floor(Math.max(0, position) / pageSize)
}
const rows = computed(() => {
  const needle = term.value.trim().toLowerCase()
  return brief.value.rows.filter(
    (r) =>
      (!group.value || members.value.has(r.node.id)) && matching(r.record, filter.value, props.report) &&
      (!needle || (r.node.nodeName + ' ' + code(r.node)).toLowerCase().includes(needle)),
  )
})
const visible = computed(() => rows.value.slice(page.value * pageSize, (page.value + 1) * pageSize))
const activeMeasure = computed(() => measures.find((m) => m.id === filter.value))
watch([filter, term], () => {
  page.value = 0
}, { flush: 'sync' })
watch(() => rows.value.length, (total) => {
  page.value = Math.max(0, Math.min(page.value, Math.ceil(total / pageSize) - 1))
})
function reset() {
  chapter.value = undefined
  filter.value = 'all'
  term.value = ''
}
const suggestions = [
  { text: '问课程', page: 'ask' as const, icon: ChatLineRound },
  { text: '规划路径', page: 'planner' as const, icon: Guide },
]
const filtersShown = computed(() =>
  filters.filter(
    ([id]) =>
      !(id === 'noSource' && props.report.partialMaterials) &&
      !(id === 'noPlan' && props.report.partialNotebook),
  ),
)
function cell(data: GraphInsight, row: typeof focus.value, id: (typeof measures)[number]['id']) {
  const count = value(data === props.report ? row.record : records.value.get(row.node.id), id)
  return displayCount(count, incomplete(data, id))
}
function describeRow(row: typeof focus.value) {
  return [
    row.node.nodeName,
    ...measures.map((m) => {
      const other = second.value ? '，对照班' + cell(second.value, row, m.id) : ''
      return m.title + '，本班' + cell(props.report, row, m.id) + other
    }),
    '本班建议' + row.type,
  ].join('。')
}
</script>
<template>
  <div class="radar" :class="{ moving }">
    <div class="summary">
      <CoverageDial v-model="filter" :brief="brief" :report="report" />
      <section class="priority">
        <div class="priority-head">
          <span
            ><el-icon><Aim /></el-icon
            >{{ brief.hasGaps ? '核对本班记录' : current && current !== brief.rows[0].node.id ? '选中知识点' : '优先跟进' }}</span
          >
          <button v-if="current && current !== brief.rows[0].node.id" @click="current = undefined">
            {{ brief.hasGaps ? '返回首个知识点' : '回到优先建议' }}
          </button>
          <small v-else-if="focus.reach != null">可影响后续 {{ focus.reach }} 点</small>
        </div>
        <div class="advice" :key="focus.node.id" aria-live="polite">
          <h2>
            {{ focus.node.nodeName }}<span>{{ focus.type }}</span>
          </h2>
          <strong>{{ focus.title }}</strong>
          <p>{{ focus.why }}</p>
        </div>
        <div class="actions">
          <RouterLink class="go" :to="actionRoute(report, focus.node.id, focus.action)"
            >{{ focus.button }}<el-icon><ArrowRight /></el-icon
          ></RouterLink>
          <RouterLink
            v-for="item in suggestions"
            :key="item.page"
            :to="brainLink(report, focus.node.id, item.page)"
            ><el-icon><component :is="item.icon" /></el-icon>{{ item.text }}</RouterLink
          >
        </div>
      </section>
    </div>
    <UnitCoverage v-if="course.groups.length" :groups="course.groups" :report="report"
      :selected="chapter" @select="scopeTo" />
    <section class="matrix" aria-label="知识点跟进表">
      <div class="toolbar">
        <h2>
          {{ group ? group.label + ' · ' : '' }}知识点跟进 <small>{{ rows.length }} / {{ group?.points.length ?? brief.rows.length }}</small>
        </h2>
        <div class="tools">
          <label class="search"
            ><el-icon><Search /></el-icon
            ><input type="search" v-model="term" placeholder="知识点名称或编号" aria-label="检索跟进表"
          /></label>
          <TeachingSelect v-if="options.length" :model-value="comparison ?? 0" label="选择对照班级"
            :options="[{ value: 0, label: '＋ 对照其他班' }, ...options.map(r => ({ value: r.id, label: r.className + ' · #' + r.id }))]"
            @change="comparison = $event || undefined" />
        </div>
      </div>
      <div class="filters">
        <button
          v-for="[id, name] in filtersShown"
          :key="id"
          :aria-pressed="filter === id"
          @click="filter = id"
        >
          {{ name }}
        </button>
        <button v-if="activeMeasure" aria-pressed="true" @click="filter = 'all'">
          已覆盖 · {{ activeMeasure.title }} ×
        </button>
        <span v-if="reach.reason">{{ reach.reason }}</span>
      </div>
      <p v-if="error" role="alert" class="warn">对照班{{ error }}</p>
      <p v-else-if="other && checking" role="status">正在读取对照班…</p>
      <div v-else-if="second && other" class="compare" role="status">
        <span>本班 #{{ report.classId }}</span
        ><span>{{ other.className }} · #{{ other.id }}</span>
        <small
          >每格按此顺序对照，建议仅基于本班。{{
            second.partialMaterials || second.partialNotebook ? '对照班有部分记录待核对。' : ''
          }}</small
        >
      </div>
      <div v-if="visible.length" class="records" :class="{ comparing: !!second }" role="list">
        <div class="columns head" aria-hidden="true">
          <span>知识点</span>
          <span v-for="m in measures" :key="m.id"
            >{{ m.title }}<small> / {{ m.unit }}</small></span
          >
          <span>本班建议</span>
        </div>
        <div
          class="record"
          v-for="row in visible"
          :key="row.node.id"
          role="listitem"
          :class="{ active: focus.node.id === row.node.id }"
        >
          <button
            class="columns"
            :aria-label="describeRow(row)"
            :aria-pressed="focus.node.id === row.node.id"
            @click="current = row.node.id"
          >
            <strong :title="code(row.node) + ' · ' + row.node.nodeName">{{ row.node.nodeName }}</strong>
            <span
              v-for="m in measures"
              :key="m.id"
              class="measure"
              :style="{ '--tone': second ? '#098174' : m.color }"
            >
              <small>{{ m.title }}</small>
              <span class="values">
                <b :class="{ present: value(row.record, m.id) > 0 }">{{ cell(report, row, m.id) }}</b>
                <i v-if="second">{{ cell(second, row, m.id) }}</i>
              </span>
            </span>
            <span
              class="status"
              :class="{
                hot: row.record.needsPractice,
                warm: !row.record.needsPractice && row.record.pending,
              }"
              >{{ row.type }}<el-icon><ArrowRight /></el-icon
            ></span>
          </button>
          <div v-if="focus.node.id === row.node.id" class="detail">
            <span v-if="row.record.passed || row.record.needsPractice"
              >{{ report.partialNotebook ? '已核对部分 · ' : '' }}通过 {{ row.record.passed }} 人次 · 需复练
              {{ row.record.needsPractice }} 人次</span
            >
            <span v-else>{{ row.title }}</span>
            <div class="actions">
              <RouterLink :to="actionRoute(report, row.node.id, 'graph')"
                ><el-icon><Connection /></el-icon>查看图谱</RouterLink
              >
              <RouterLink
                v-if="row.action !== 'resources'"
                :to="actionRoute(report, row.node.id, 'resources')"
                >选材</RouterLink
              >
              <RouterLink :to="brainLink(report, row.node.id, 'ask')">问课程</RouterLink>
              <RouterLink :to="brainLink(report, row.node.id, 'planner')">规划路径</RouterLink>
              <RouterLink :to="actionRoute(report, row.node.id, row.action)">{{ row.button }}</RouterLink>
            </div>
          </div>
        </div>
      </div>
      <div class="nothing" v-else>没有符合条件的知识点。<button @click="reset">清除筛选</button></div>
      <footer>
        <span>按本班最新记录统计。观察和复测按人次计算，0 表示暂无记录。</span>
        <div v-if="rows.length > pageSize">
          <button :disabled="!page" @click="page--" aria-label="上一页">
            <el-icon><ArrowLeft /></el-icon>
          </button>
          {{ page + 1 }} / {{ Math.ceil(rows.length / pageSize) }}
          <button :disabled="(page + 1) * pageSize >= rows.length" @click="page++" aria-label="下一页">
            <el-icon><ArrowRight /></el-icon>
          </button>
        </div>
      </footer>
    </section>
  </div>
</template>
<style scoped src="./radar.css"></style>
