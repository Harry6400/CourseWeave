<script setup lang="ts">
import { computed, defineAsyncComponent, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowRight, Clock, EditPen, VideoPlay, Aim, Connection } from '@element-plus/icons-vue'
import type { GraphInsight } from '../../api/graphInsight'
import { code, type Index } from '../../graph/topology'
import { useGraphMotion } from '../../graph/atlas/motion'
import { actionRoute } from '../../flow/actionRoute'
import examples from '../../graph/pythonCards.json'
import { durations, schedule, suggestGoal, oneLessonStarts, type Duration } from './schedule'
import { readBookmark } from './bookmark'
import { useLessonDeparture } from '../../flow/lessonReturn'

const props = defineProps<{ index: Index; report: GraphInsight; initialNode?: number; stale?: boolean }>()
const ClassroomPath = defineAsyncComponent(() => import('../../graph/ClassroomPath.vue'))
const router = useRouter()
const { moving } = useGraphMotion()
const budget = ref<Duration>(45)
const target = ref<number>()
const start = ref<number>()
const period = ref(0)
const selected = ref<number>()
const issue = ref('')
const adjustment = ref('')
const presenting = ref(false)
const choices = computed(() =>
  props.index.nodes.filter((n) => n.status === 'CONFIRMED' && n.courseId === props.report.courseId),
)
const plan = computed(() => schedule(props.index, props.report, budget.value, target.value, start.value))
const lesson = computed(() => plan.value.lessons[period.value])
const variants = computed(() => durations.map(minutes => {
  const scenario = minutes === budget.value ? plan.value :
    schedule(props.index, props.report, minutes, target.value, start.value)
  return { minutes, lessons: scenario.lessons.length }
}))
const shortList = computed(() => {
  if (start.value != null || !target.value || plan.value.lessons.length < 2) return []
  return oneLessonStarts(props.index, plan.value.lessons.flatMap(l => l.steps), target.value, budget.value).slice(0, 3)
})
const current = computed(
  () => lesson.value?.steps.find((s) => s.node.id === selected.value) ?? lesson.value?.steps.at(-1),
)
const prompt = computed(() => examples.find((c) => c.topic === current.value?.node.nodeName.trim())?.transfer)
const materialLink = computed(() => {
  if (props.stale || !current.value || !lesson.value) return
  const link = actionRoute(props.report, current.value.node.id, 'resources')
  return { ...link, query: { ...link.query, lesson: lesson.value.order.join(',') } }
})
watch(plan, () => {
  period.value = 0
  presenting.value = false
  selected.value = undefined
  adjustment.value = ''
}, { flush: 'sync' })
watch(period, () => {
  selected.value = undefined
}, { flush: 'sync' })

function restore() {
  const query = router.currentRoute?.value.query
  const saved = query && readBookmark(query, props.index, props.report)
  issue.value = saved?.issue ?? ''
  presenting.value = false
  adjustment.value = ''
  const settings = saved?.settings ?? saved?.replan
  if (settings) budget.value = settings.budget
  target.value = settings?.target ?? suggestGoal(props.index, props.report, props.initialNode)
  start.value = settings?.start
  period.value = settings?.period ?? 0
  selected.value = settings?.focus
}
watch([() => props.initialNode, () => props.index, () => props.report], restore, { immediate: true })

// Only a deliberate edit writes a bookmark. A browser history jump or another planner link
// must be checked against current permissions and the current timetable before it is used.
let pendingPath: string | undefined
watch(() => router.currentRoute?.value, (next) => {
  if (next?.path === '/teacher/planner' && next.fullPath !== pendingPath) restore()
  pendingPath = undefined
})
function settings() {
  const { courseId, classId, graphVersion: v, revision } = props.report
  return {
    courseId, classId, v, revision, nodeId: props.initialNode,
    duration: budget.value, target: target.value, start: start.value,
    period: lesson.value ? period.value + 1 : undefined,
    lesson: lesson.value?.order.join(','), focus: current.value?.node.id,
  }
}
const periods = ref<HTMLElement>()
const returning = useLessonDeparture(router, () => {
  const saved = settings()
  const { period, lesson, focus, target } = saved
  if (props.stale || issue.value || !target || !lesson || !period || !focus) return
  return { ...saved, period, lesson, focus, target }
})
onMounted(() => {
  if (returning && document.activeElement === document.body)
    periods.value?.querySelector<HTMLButtonElement>('button[aria-pressed="true"]')?.focus()
})
function remember() {
  const route = router.currentRoute?.value
  if (route?.path !== '/teacher/planner' || issue.value || !target.value) return
  if (route.query.classId !== undefined && route.query.classId !== String(props.report.classId)) return
  const location = { path: route.path, query: settings() }
  const next = router.resolve(location).fullPath
  if (next === route.fullPath && !pendingPath) return
  pendingPath = next
  void router.replace(location).finally(() => {
    if (pendingPath === next) pendingPath = undefined
  })
}

function changeDuration(minutes: Duration) {
  const previous = current.value?.node
  const previousPeriod = period.value
  const keep = selected.value != null || previousPeriod > 0
  budget.value = minutes
  if (keep && previous) {
    const next = plan.value.lessons.findIndex((part) => part.order.includes(previous.id))
    if (next >= 0) {
      period.value = next
      selected.value = previous.id
      adjustment.value = '按每课 ' + minutes + ' 分钟重新分配，保留「' + previous.nodeName +
        '」。原第 ' + (previousPeriod + 1) + ' 课，现第 ' + (next + 1) + ' 课。'
    }
  }
  remember()
}

function selectGoal(event: Event) {
  start.value = undefined
  target.value = Number((event.target as HTMLSelectElement).value)
  remember()
}
function selectStart(id?: number) {
  start.value = id
  remember()
}
function selectStep(next: number, id?: number) {
  period.value = next
  selected.value = id
  remember()
}
function prepare(ids: number[]) {
  if (props.stale || issue.value || !ids.length || ids.length > 100 || !ids.every((id) => plan.value.order.includes(id))) return
  presenting.value = false
  const { courseId: map, graphVersion: v, classId } = props.report
  void router.push({ path: '/teacher/studio', query: { map, v, classId, topics: ids.join(',') } })
}
</script>

<template>
  <section class="planner" :class="{ motion: moving }" aria-label="课堂路径规划">
    <div v-if="issue" class="warning" role="alert">
      {{ issue }}
      <button v-if="!stale" @click="issue = ''; remember()">按当前数据重新规划</button>
    </div>
    <div v-else class="settings pane">
      <label>
        <span
          ><el-icon><Aim /></el-icon>教学目标</span
        >
        <select aria-label="教学目标" :value="target" @change="selectGoal">
          <option v-for="n in choices" :key="n.id" :value="n.id">{{ n.nodeName }} · {{ code(n) }}</option>
        </select>
      </label>
      <label>
        <span
          ><el-icon><Connection /></el-icon>起点</span
        >
        <select :value="start ?? ''" aria-label="路径起点"
          @change="selectStart(Number(($event.target as HTMLSelectElement).value) || undefined)">
          <option value="">从全部先修开始</option>
          <option v-for="n in choices" :key="n.id" :value="n.id">{{ n.nodeName }} · {{ code(n) }}</option>
        </select>
      </label>
      <div>
        <span
          ><el-icon><Clock /></el-icon>每课时长（分钟）</span
        >
        <div role="group" aria-label="每课时长" class="durations">
          <button v-for="v in variants" :key="v.minutes" :aria-pressed="v.minutes === budget" @click="changeDuration(v.minutes)">
            {{ v.minutes }}<small v-if="v.lessons">{{ v.lessons }} 课时</small>
          </button>
        </div>
      </div>
    </div>

    <div v-if="!issue && plan.issue" class="warning" role="status">
      {{ plan.issue }}
      <button v-if="start != null" @click="selectStart()">恢复全部先修</button>
      <RouterLink v-if="target" :to="actionRoute(report, target, 'graph')">核对图谱</RouterLink>
    </div>
    <template v-else-if="!issue && lesson && current">
      <p v-if="adjustment" role="status">{{ adjustment }}</p>
      <div v-if="plan.omitted.length" class="warning" role="status">
        仅安排一条最短链。请先确认已讲过其余 {{ plan.omitted.length }} 个先修点。
        <button @click="selectStart()">补齐先修</button>
        <details>
          <summary>查看未安排的知识点</summary>
          {{ plan.omitted.map((n) => n.nodeName).join('、') }}
        </details>
      </div>
      <div v-if="report.partialNotebook" class="warning">本班记录不完整，暂按图谱和难度分配时间。</div>
      <details v-if="shortList.length" class="shortlist pane">
        <summary>只有一节 {{ budget }} 分钟的课？　查看可选起点</summary>
        <p>按能讲完的知识点数排序。只取一条最短先修链，至少留 3 分钟独立练习。先核对省略的知识点再使用。</p>
        <div>
          <button v-for="part in shortList" :key="part.id" @click="selectStart(part.id)">
            <strong>{{ part.count === 1 ? '只讲目标' : '从' }}「{{ index.byId.get(part.id)?.nodeName }}」{{ part.count > 1 ? '开始' : '' }}</strong>
            <span>{{ part.count }} 点 · 练习 {{ budget - part.minutes }} 分钟 · 省略 {{ plan.order.length - part.count }} 点</span>
          </button>
        </div>
      </details>
      <div class="pane agenda">
        <div class="toolbar">
          <div aria-live="polite">
            <h3>本次教学安排</h3>
            <p>{{ plan.order.length }} 个知识点 · 建议分 {{ plan.lessons.length }} 课时</p>
          </div>
          <div class="actions">
            <button class="secondary" @click="presenting = true">
              <el-icon><VideoPlay /></el-icon>课堂推演
            </button>
            <button class="primary" :disabled="stale" @click="prepare(lesson.order)">
              <el-icon><EditPen /></el-icon>本课带入备课
            </button>
          </div>
        </div>
        <div v-if="plan.lessons.length > 1" ref="periods" class="periods" role="group" aria-label="选择课时">
          <button v-for="(part, i) in plan.lessons" :key="i" :aria-pressed="i === period" @click="selectStep(i)">
            第 {{ i + 1 }} 课 · {{ part.order.length }} 点
          </button>
        </div>
        <div :key="lesson.order.join('-') + ':' + budget" class="bar" role="group" aria-label="按时长选择讲解环节">
          <button
            v-for="(step,i) in lesson.steps"
            :key="step.node.id"
            :class="{ focus: step.focus, warm: step.practice || step.pending }"
            :title="step.node.nodeName + ' · ' + step.start + '–' + step.end + ' 分钟'"
            :aria-label="step.node.nodeName + '，讲解 ' + step.minutes + ' 分钟'"
            :aria-pressed="step.node.id === current.node.id"
            @click="selectStep(period,step.node.id)"
            :style="{ flex: step.minutes }"
          ><b>{{ i + 1 }}</b><span>{{ step.node.nodeName }}</span></button>
          <div class="review" :style="{ flex: lesson.spare }" :title="'独立练习 ' + lesson.spare + ' 分钟'"><span>独立练习</span></div>
        </div>
        <div class="legend">
          <span>讲解与示范 {{ budget - lesson.spare }} 分钟</span>
          <span>独立练习 {{ lesson.spare }} 分钟</span>
        </div>
        <div class="layout">
          <div class="steps" aria-label="本课顺序">
            <button
              v-for="(s, i) in lesson.steps"
              :key="s.node.id"
              class="step"
              :aria-pressed="current.node.id === s.node.id"
              @click="selectStep(period, s.node.id)"
            >
              <span class="num">{{ String(i + 1).padStart(2, '0') }}</span>
              <span class="slot">
                <b>{{ s.node.nodeName }}</b>
                <small v-if="s.practice || s.pending" class="warm-text">{{
                  s.practice ? '复练' : '待复测'
                }}</small>
                <small v-if="s.focus">目标</small>
              </span>
              <span>{{ s.start }}–{{ s.end }} 分</span>
              <el-icon><ArrowRight /></el-icon>
            </button>
            <div class="end">
              <svg width="30" height="30" viewBox="0 0 30 30" fill="none" aria-hidden="true">
                <circle cx="15" cy="15" r="13" fill="#edf1fd" />
                <path
                  d="M10 21V9m0 1c4-3 6 3 10 0v6c-4 3-6-3-10 0"
                  stroke="#5875bf"
                  stroke-width="1.5"
                  stroke-linecap="round"
                />
              </svg>
              <b>独立练习</b><span>{{ budget - lesson.spare }}–{{ budget }} 分</span>
            </div>
          </div>
          <aside :key="current.node.id">
            <div class="eyebrow">课堂提示 · {{ current.minutes }} 分钟</div>
            <h3>{{ current.node.nodeName }}</h3>
            <p v-if="current.practice">
              {{ current.practice }} 人次仍需复练，留出 2 分钟对照反例，讲清错误发生在哪一步。
            </p>
            <p v-else-if="current.pending">
              {{ current.pending }} 人次待复测，留出 1 分钟让学生独立预测结果。
            </p>
            <p v-else>
              {{
                current.focus
                  ? '把目标拆成输入、处理步骤和预期输出，再请学生复述。'
                  : '先用最小示例演示，再让学生说明这个先修点的用途。'
              }}
            </p>
            <div class="prompt">
              <b>可用追问</b>
              <p>{{ prompt || '只改变一个输入条件，结果会怎样变化？请给出代码和验证方法。' }}</p>
            </div>
            <div class="links">
              <RouterLink v-if="materialLink" :to="materialLink">为本课选材</RouterLink>
              <RouterLink :to="actionRoute(report, current.node.id, 'graph')">图谱依据 ↗</RouterLink>
            </div>
          </aside>
        </div>
        <details class="method">
          <summary>时间与顺序如何确定</summary>
          <p>沿先修关系回溯，汇合点只讲一次。默认按先修顺序覆盖全部前置知识，指定起点后只取一条最短链。</p>
          <p>
            每点按难度估算 5 至 8 分钟，未提供难度时取 6 分钟，目标加 2 分钟。出现复练再加 2 分钟，仅待复测加
            1 分钟。每课至少留 3 分钟独立练习，优先减少课时，再均衡各课的练习时间。
          </p>
          <p>带入备课只追加当前课时的知识点，保留已有选点。节奏建议仅在本页显示。</p>
        </details>
      </div>
      <ClassroomPath
        v-if="presenting"
        :graph="index"
        :order="lesson.order"
        :preview="false"
        :stale="stale"
        @close="presenting = false"
        @prepare="prepare"
      />
    </template>
  </section>
</template>

<style scoped src="./planner.css"></style>
