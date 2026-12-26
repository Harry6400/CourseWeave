<script setup lang="ts">
import TeachingSelect from '../../components/TeachingSelect.vue'
import { computed, nextTick, ref, shallowRef, watch } from 'vue'
import {
  ArrowRight,
  ChatLineRound,
  Connection,
  Document,
  Guide,
  MagicStick,
  Right,
} from '@element-plus/icons-vue'
import type { GraphInsight } from '../../api/graphInsight'
import type { Index } from '../../graph/topology'
import { code } from '../../graph/topology'
import { designIds, type Question } from '../../graph/coaching/coach'
import { actionRoute } from '../../flow/actionRoute'
import { courseEngine, firstQuestion } from './askCourse'
import AskSource from './AskSource.vue'
import WorkedQuestion from './WorkedQuestion.vue'
import { pickedExamples } from '../../studio/design/lessonExamples'
import { useSourceReturn, type PendingQuestion } from './returnFromSource'

const props = defineProps<{
  index: Index; report: GraphInsight; initialNode?: number; stale?: boolean; pending?: PendingQuestion
  exampleRequest?: number
}>()
const emit = defineEmits<{ draft: [value: PendingQuestion] }>()
const query = ref('')
const openedTopic = ref<number>()
const context = ref<number>()
const engine = computed(() => courseEngine(props.index, props.report))
const exampleTopics = computed(() => {
  const nodes = props.index.nodes
  const names = new Set(pickedExamples(nodes, nodes.map(n => n.id)).map(e => e.topic))
  return nodes.filter(n => names.has(n.nodeName.trim()))
})
const examples = ref<{ focus: () => void }>()
watch(() => props.exampleRequest, request => {
  if (request) void nextTick(() => examples.value?.focus())
}, { immediate: true })
const exampleOptions = computed(() => exampleTopics.value.map(n => ({ value: n.id, label: n.nodeName })))
function openExample(id: number) {
  const node = props.index.byId.get(id)
  if (node) {
    ask(node.nodeName, node.id, node.id)
    openedTopic.value = node.id
  }
}
const turns = shallowRef<Question[]>([])
const cursor = ref(0)
const limit = ref(5)
const question = computed(() => turns.value[cursor.value])
const answer = computed(() => question.value && engine.value?.(question.value))
const focus = computed(() => props.index.byId.get(answer.value?.focus ?? -1))
const prior = computed(() => context.value !== focus.value?.id && props.index.byId.get(context.value ?? -1))
const record = computed(() => props.report.nodes.find((row) => row.nodeId === focus.value?.id))
const suggestions = computed(() => {
  const edge = props.index.edges.find((e) => props.index.before.get(e.targetNodeId)?.includes(e.sourceNodeId))
  const topic = props.index.byId.get(edge?.targetNodeId ?? -1)
  return [
    firstQuestion,
    '哪些地方需要复练？',
    '哪里缺资料？',
    '哪些点待复测？',
    ...(topic && topic.nodeName.length <= 18 ? [topic.nodeName + '有哪些先修？'] : []),
  ]
})
const design = computed(() => {
  if (!answer.value) return
  const ids = designIds(props.index, false, answer.value)
  if (!ids.length) return
  const { courseId: map, classId, graphVersion: v } = props.report
  return { path: '/teacher/studio', query: { map, classId, v, topics: ids.join(',') } }
})
const planner = computed(() => {
  const { courseId, classId, graphVersion: v } = props.report
  return { path: '/teacher/planner', query: { courseId, classId, v, nodeId: focus.value?.id } }
})
function seek(i: number) {
  openedTopic.value = undefined
  cursor.value = i
  limit.value = 5
  query.value = ''
}
function ask(text: string, target?: number, origin = focus.value?.id) {
  if (props.stale || !text.trim()) return
  const next = { text: text.trim(), context: origin, target }
  turns.value = [...turns.value.slice(0, cursor.value + 1).slice(-7), next]
  seek(turns.value.length - 1)
}
function choose(id: number) {
  const slot = answer.value?.choose
  if (slot) {
    turns.value = turns.value
      .map((q, i) => (i === cursor.value ? { ...q, [slot]: id } : q))
      .slice(0, cursor.value + 1)
    seek(cursor.value)
  } else ask(props.index.byId.get(id)!.nodeName, id)
}
function reset() {
  const node = props.index.byId.get(props.initialNode ?? -1)
  turns.value = [node ? { text: node.nodeName, target: node.id } : { text: firstQuestion }]
  seek(0)
}
watch(
  [
    () => props.index,
    () => props.report.courseId,
    () => props.report.classId,
    () => props.report.graphVersion,
    () => props.initialNode,
  ],
  reset,
  { immediate: true, flush: 'sync' },
)
const restored = useSourceReturn(
  () => props.report,
  () => ({ turns: turns.value, cursor: cursor.value, draft: query.value, context: context.value }),
)
const returnLink = ref<string>()
if (restored) {
  turns.value = restored.conversation.turns
  seek(restored.conversation.cursor)
  returnLink.value = restored.href
  watch(question, () => { returnLink.value = undefined }, { once: true })
}
const pending = restored?.conversation ?? props.pending
if (pending) {
  query.value = pending.draft
  context.value = pending.context
}
// A recommendation may move while a teacher is typing “它的先修呢”. Keep its original referent.
watch(query, (draft, before) => {
  if (!draft.trim()) context.value = undefined
  else if (!before.trim()) context.value = focus.value?.id
  emit('draft', { draft, context: context.value })
}, { flush: 'sync' })
const count = (n: number | undefined, partial: boolean) =>
  partial ? (n ? '≥ ' + n : '待核对') : String(n ?? 0)
</script>

<template>
  <section class="ask">
    <div v-if="!engine" role="alert" class="pane">课程与记录不一致，请刷新后重试。</div>
    <template v-else-if="answer">
      <div class="prompt pane">
        <div class="heading">
          <el-icon><MagicStick /></el-icon> 想了解这门课的什么？
        </div>
        <p>本地检索 · 按已确认知识点、先修关系和本班记录回答，不调用外部模型。</p>
        <form @submit.prevent="ask(query, undefined, context)">
          <input
            v-model="query"
            type="text"
            aria-label="向课程提问"
            maxlength="180"
            autocomplete="off"
            placeholder="输入知识点、Python 函数或备课问题"
          />
          <button type="submit" class="primary" :disabled="stale || !query.trim()">
            提问 <el-icon><Right /></el-icon>
          </button>
        </form>
        <p v-if="stale" role="status">已收起上次的回答和引文。请刷新后再提问。</p>
        <p v-else-if="prior" role="status">当前追问中的“它”仍指「{{ prior.nodeName }}」。清空输入即可改为当前推荐。</p>
        <div v-if="!stale" class="chips">
          <TeachingSelect v-if="exampleTopics.length" ref="examples" label="选择 Python 课堂例题"
            :placeholder="(exampleTopics.length > 8 ? '搜索 ' : '选择 ') + exampleTopics.length + ' 道例题'" :options="exampleOptions" @change="openExample" />
          <span v-else-if="exampleRequest" role="status">当前没有可匹配的已确认 Python 例题。</span>
          <button
            v-for="text in suggestions"
            :key="text"
            type="button"
            :aria-pressed="question.text === text"
            @click="ask(text)"
          >
            {{ text }}
          </button>
        </div>
      </div>
      <div v-if="!stale" class="columns">
        <article class="pane">
          <div class="bar">
            <span
              ><el-icon><ChatLineRound /></el-icon> {{ question.text }}</span
            >
            <button v-if="turns.length > 1" class="link" @click="reset">清空记录</button>
          </div>
          <div :key="answer.title + cursor" class="response" aria-live="polite">
            <h3>{{ answer.title }}</h3>
            <p>{{ answer.basis }}</p>
            <AskSource v-if="answer.quoted && focus"
              :report="report" :node-id="focus.id" :return-link="returnLink" />
            <WorkedQuestion v-if="focus && !answer.choose" :key="focus.id" :topic="focus" :index="index"
              :expanded="openedTopic === focus.id" :shown="answer.rows.map(r => r.node.id)" @choose="choose" />
            <div v-if="answer.rows.length" class="results">
              <button
                v-for="{ node, why } in answer.rows.slice(0, limit)"
                :key="node.id"
                @click="choose(node.id)"
              >
                <b>{{ node.nodeName }}</b>
                <span>{{ answer.choose ? code(node) + ' · ' : '' }}{{ why }}</span>
                <el-icon><ArrowRight /></el-icon>
              </button>
              <button v-if="answer.rows.length > limit" class="link" @click="limit += 8">
                再看 {{ Math.min(8, answer.rows.length - limit) }} 个
              </button>
            </div>
            <div v-if="answer.alternatives?.length" class="chips">
              <button v-for="alt in answer.alternatives" :key="alt" @click="ask(alt)">{{ alt }}</button>
            </div>
            <p v-if="answer.tip" class="tip">{{ answer.tip }}</p>
            <div v-if="focus" class="actions">
              <RouterLink v-if="design" :to="design" class="primary"
                >带入本班备课 <el-icon><Right /></el-icon
              ></RouterLink>
              <RouterLink :to="planner"
                ><el-icon><Guide /></el-icon> 规划路径</RouterLink
              >
            </div>
          </div>
        </article>
        <aside>
          <section class="pane context">
            <h4>
              <el-icon><Connection /></el-icon> {{ focus?.nodeName || '本班依据' }}
            </h4>
            <template v-if="focus">
              <div class="measure">
                <RouterLink :to="actionRoute(report, focus.id, 'resources')">
                  <strong>{{ count(record?.quotes, report.partialMaterials) }}</strong
                  >确认引文
                </RouterLink>
                <RouterLink :to="actionRoute(report, focus.id, record?.observed || record?.designs ? 'observations' : 'design')">
                  <strong>{{ count(record?.observed, report.partialNotebook) }}</strong
                  >观察人次
                </RouterLink>
                <RouterLink :to="actionRoute(report, focus.id, 'retests')">
                  <strong>{{ count(record?.needsPractice, report.partialNotebook) }}</strong
                  >复练人次
                </RouterLink>
              </div>
              <RouterLink class="jump" :to="actionRoute(report, focus.id, 'graph')"
                >核对班级图谱 <el-icon><ArrowRight /></el-icon
              ></RouterLink>
              <div class="chips">
                <button
                  v-for="term in ['先修', '后续', '出处', '复测']"
                  :key="term"
                  @click="ask('它的' + term + '呢？')"
                >
                  查{{ term }}
                </button>
              </div>
            </template>
            <p v-else>
              共
              {{ index.nodes.length }} 个已确认知识点。输入名称或点击候选项，可继续查先修、后续、原文和复测。
            </p>
            <p v-if="report.partialMaterials || report.partialNotebook" class="warning">
              部分数据待核对，≥ 仅为已知下限。
            </p>
          </section>
          <details class="pane recent">
            <summary>
              <el-icon><Document /></el-icon> 本次提问 · {{ turns.length }} 条
            </summary>
            <button v-for="(q, i) in turns" :key="i" :aria-current="cursor === i" @click="seek(i)">
              {{ q.text }}
            </button>
            <small>仅保留最近 8 条，切班后清空</small>
          </details>
        </aside>
      </div>
    </template>
  </section>
</template>
<style scoped src="./ask.css"></style>
