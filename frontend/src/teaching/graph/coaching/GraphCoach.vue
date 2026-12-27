<script setup lang="ts">
import { computed, nextTick, ref, shallowRef, watch } from 'vue'
import { Aim, ArrowLeft, ArrowRight, Connection, Document, Reading, Search } from '@element-plus/icons-vue'
import type { GraphInsight } from '../../api/graphInsight'
import { code, isPrior, type Index, type Node } from '../topology'
import practiceCards from '../pythonCards.json'
import { coach, designIds, type Question } from './coach'

const props = defineProps<{
  index: Index
  active?: Node
  preview: boolean
  report?: GraphInsight
  initial?: string
  version?: number
  courseId?: number
}>()
const emit = defineEmits<{
  close: []
  locate: [id: number]
  path: [target: number, start?: number]
  design: [ids: number[]]
}>()
const query = ref('')
const question = shallowRef<Question>({ text: '' })
const history = shallowRef<Question[]>([])
const limit = ref(5)
const input = ref<HTMLInputElement>()
const body = ref<HTMLElement>()
const engine = computed(() => coach(props))
const answer = computed(() => engine.value(question.value))
const rows = computed(() => answer.value.rows.slice(0, limit.value))
const focus = computed(() =>
  answer.value.focus != null ? props.index.byId.get(answer.value.focus) : undefined,
)
const target = computed(() =>
  answer.value.rows.some((r) => r.node.id === focus.value?.id) ? undefined : focus.value,
)
const selection = computed(() => designIds(props.index, props.preview, answer.value))
const exercise = computed(() =>
  answer.value.quoted ? undefined : practiceCards.find((card) => card.topic === focus.value?.nodeName),
)
const chapter = (n: Node) => props.index.chapter.get(n.catalogNodeId ?? 0)
const chips = computed(() => {
  const g = props.index
  if (!g.nodes.length) return []
  const examples: string[] = []
  const edge = g.edges.find(isPrior)
  if (focus.value) {
    examples.push('它的先修呢', '它的后续呢', '它的出处呢')
    if (props.report && !props.preview) examples.push('它的复测呢')
    const first = g.before.get(focus.value.id)?.[0]
    if (first != null) examples.push('从 ' + g.byId.get(first)!.nodeName + ' 到它怎么教')
  } else if (edge) {
    const a = g.byId.get(edge.sourceNodeId)!,
      b = g.byId.get(edge.targetNodeId)!
    examples.push('学 ' + b.nodeName + ' 前先讲什么', '从 ' + a.nodeName + ' 到 ' + b.nodeName + ' 怎么教')
  } else examples.push('介绍一下 ' + g.nodes[0].nodeName)
  if (!props.preview && props.report) examples.push('本班最需要回讲什么')
  examples.push('哪些内容没资料')
  if (g.nodes.some((n) => /字典|数据框|KeyError|多键连接/i.test(n.nodeName + ' ' + (n.description || ''))))
    examples.push('KeyError 怎么排查')
  return examples.filter((item) => item !== question.value.text && item.length < 80)
})
watch(
  [
    () => props.index,
    () => props.active?.id,
    () => props.preview,
    () => props.report,
    () => props.initial,
    () => props.courseId,
    () => props.version,
    () => props.report?.revision,
    () => props.report?.classId,
  ],
  () => {
    const id = props.active?.id
    const context = id != null && props.index.byId.has(id) ? id : undefined
    question.value = { text: props.initial?.trim() || (context != null ? '当前知识点' : ''), context }
    history.value = []
    query.value = ''
    limit.value = 5
  },
  { immediate: true },
)

function navigate(next: Question, remember = true) {
  if (remember) history.value = [...history.value.slice(-9), question.value]
  question.value = next
  query.value = ''
  limit.value = 5
  nextTick(() => {
    if (body.value) body.value.scrollTop = 0
    input.value?.focus()
  })
}
function ask(text: string) {
  if (text.trim()) navigate({ text: text.trim(), context: focus.value?.id })
}
function back() {
  const last = history.value.at(-1)
  if (!last) return
  history.value = history.value.slice(0, -1)
  navigate(last, false)
}
function choose(id: number) {
  if (answer.value.choose && answer.value.rows.some((r) => r.node.id === id))
    navigate({ ...question.value, [answer.value.choose]: id })
}
function path() {
  const link = answer.value.link
  if (link) emit('path', link.target, link.start)
}
function design() {
  const ids = designIds(props.index, props.preview, answer.value)
  if (ids.length) emit('design', [...ids])
}
</script>
<template>
  <el-dialog
    :model-value="true"
    title="图谱问答"
    append-to-body
    width="min(720px,96vw)"
    top="4vh"
    @close="emit('close')"
    @opened="input?.focus()"
  >
    <template #header="{ titleId }">
      <div class="heading">
        <el-icon><Connection /></el-icon>
        <strong :id="titleId">图谱问答</strong>
        <span>本地图谱分析 · {{ index.nodes.length }} 个知识点{{ preview ? ' · 预览' : '' }}</span>
      </div>
    </template>
    <div class="coach">
      <form @submit.prevent="ask(query)" role="search">
        <el-icon><Search /></el-icon>
        <input
          ref="input"
          v-model="query"
          type="search"
          maxlength="180"
          autocomplete="off"
          aria-label="向当前图谱提问"
          :placeholder="focus ? '继续问它的先修、后续或出处' : '输入知识点、先修问题或两个路径端点'"
        />
        <button type="submit" :disabled="!query.trim()" class="primary">
          提问 <el-icon><ArrowRight /></el-icon>
        </button>
      </form>
      <div v-if="chips.length" class="chips" role="group" aria-label="可继续追问">
        <button v-for="item in chips" :key="item" @click="ask(item)">{{ item }}</button>
      </div>
      <div ref="body" class="body" tabindex="0" role="region" aria-label="分析结果">
        <div v-if="question.text || history.length" class="asked">
          <button v-if="history.length" @click="back">
            <el-icon><ArrowLeft /></el-icon>上一问
          </button>
          <span>{{ question.text }}</span>
        </div>
        <h3 aria-live="polite">{{ answer.title }}</h3>
        <p class="basis">{{ answer.basis }}</p>
        <div v-if="target" class="anchor">
          <button :aria-label="'定位 ' + target.nodeName" @click="emit('locate', target.id)">
            <el-icon><Aim /></el-icon>{{ target.nodeName }}
          </button>
          <small>{{ code(target) }}　{{ chapter(target) }}</small>
          <details v-if="target.sourceQuote?.trim()" :key="question.text" :open="answer.quoted">
            <summary>查看引文 · {{ target.sourceLocation || '位置未标注' }}</summary>
            <blockquote>{{ target.sourceQuote }}</blockquote>
          </details>
          <small v-else>{{ target.sourceLocation || '此点未附原文' }}</small>
        </div>
        <div v-if="answer.alternatives?.length" class="chips">
          <button v-for="v in answer.alternatives" :key="v" @click="ask(v)">改问 “{{ v }}”</button>
        </div>
        <ol
          v-if="rows.length"
          :key="history.length + '-' + question.text"
          :class="{ sequence: answer.link?.start != null }"
        >
          <li v-for="({ node, why, count }, i) in rows" :key="node.id">
            <span v-if="answer.link?.start != null" class="order">{{ i + 1 }}</span>
            <div class="point">
              <div class="name">
                <strong>{{ node.nodeName }}</strong
                ><small>{{ code(node) }}　{{ chapter(node) }}</small>
              </div>
              <span class="reason">{{ why }}</span>
              <progress
                v-if="count"
                :aria-label="node.nodeName + '需练习人次'"
                :max="count.verified"
                :value="count.need"
              />
              <details v-if="node.sourceQuote?.trim()">
                <summary>引文 · {{ node.sourceLocation || '位置未标注' }}</summary>
                <blockquote>{{ node.sourceQuote }}</blockquote>
              </details>
              <p v-else-if="answer.choose && node.description">{{ node.description }}</p>
            </div>
            <button
              v-if="answer.choose"
              :aria-label="'选择 ' + node.nodeName + ' ' + code(node)"
              @click="choose(node.id)"
            >
              选择 <el-icon><ArrowRight /></el-icon>
            </button>
            <button v-else :aria-label="'定位 ' + node.nodeName" @click="emit('locate', node.id)">
              <el-icon><Aim /></el-icon>定位
            </button>
          </li>
        </ol>
        <button v-if="answer.rows.length > limit" @click="limit += 8">
          展开更多 · 还有 {{ answer.rows.length - limit }} 项
        </button>
        <div v-if="answer.tip" class="tip">
          <el-icon><Reading /></el-icon><span>{{ answer.tip }}</span>
        </div>
        <details v-if="exercise" :key="exercise.topic" class="exercise">
          <summary>本地练习示例 · {{ exercise.topic }}</summary>
          <strong>{{ exercise.question }}</strong>
          <pre><code>{{ exercise.code.includes('pd.')?'import pandas as pd\n':'' }}{{ exercise.code }}</code></pre>
          换题追问　{{ exercise.transfer }}
        </details>
      </div>
      <div class="footer">
        <small>{{
          preview
            ? '预览仅供查看'
            : answer.design?.length && !selection.length
              ? '仅可带入 1 至 100 个已确认点'
              : '只使用当前图谱与已载入证据'
        }}</small>
        <button v-if="answer.link" class="outline" @click="path">
          <el-icon><Connection /></el-icon>查看先修路径
        </button>
        <button v-if="selection.length" class="primary" @click="design">
          <el-icon><Document /></el-icon>带入备课 · {{ selection.length }} 点
        </button>
      </div>
    </div>
  </el-dialog>
</template>
<style scoped>
.heading,
.coach {
  font-size: 14px;
  line-height: 1.6;
  color: var(--ink);
  overflow-wrap: anywhere;
}
.heading,
.footer,
.asked,
.name,
.anchor,
.chips,
form,
li,
button,
.tip {
  display: flex;
  align-items: center;
  gap: 6px 10px;
}
.heading,
.footer,
.name,
.anchor,
.chips {
  flex-wrap: wrap;
}
.heading {
  margin-right: 22px;
}
.heading strong {
  font-size: 19px;
}
.heading .el-icon {
  font-size: 21px;
  color: var(--blue);
}
.heading span,
small,
.asked {
  font-size: 13px;
  color: var(--muted);
}
.coach {
  height: auto;
  max-height: calc(90dvh - 74px);
  padding: 2px 3px 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
  --accent: var(--blue);
  container-type: inline-size;
}
form {
  flex: none;
  background: var(--wash);
  min-width: 0;
  border-radius: 12px;
  border: 1px solid #ced9ed;
  padding: 5px 6px 5px 13px;
}
form:has(> input:focus-visible) {
  outline: 2px solid var(--accent);
  outline-offset: -2px;
}
form > .el-icon {
  font-size: 17px;
  color: var(--muted);
}
input {
  min-width: 0;
  flex: 1;
  border: 0;
  background: transparent;
  font: inherit;
  line-height: 1.5;
  padding: 4px 0;
  outline: none;
  color: var(--ink);
}
button {
  font: inherit;
  font-weight: 550;
  line-height: 1.5;
  cursor: pointer;
  max-width: 100%;
  padding: 5px 4px;
  color: var(--accent);
  background: none;
  border: 0;
  border-radius: 8px;
  gap: 5px;
  justify-content: center;
}
button:hover {
  background: var(--soft);
}
button:focus-visible,
.body:focus-visible,
summary:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
button:disabled {
  cursor: default;
  opacity: 0.5;
}
.primary,
.outline {
  padding: 7px 13px;
  flex: none;
}
.primary {
  background: var(--blue);
  color: #fff;
}
.primary:hover:not(:disabled) {
  background: var(--blue-dark);
}
.primary:disabled:hover {
  background: var(--blue);
}
.outline {
  border: 1px solid #b8ccf5;
}
.chips {
  gap: 6px;
  flex-shrink: 0;
}
.chips button {
  font-size: 13px;
  color: var(--blue);
  background: var(--soft);
  padding: 5px 10px;
  text-align: left;
}
.chips button:hover {
  background: #dce7fc;
}
.body {
  min-height: 0;
  overflow: auto;
  padding: 4px 8px 5px 2px;
  scrollbar-width: thin;
  scrollbar-color: #b8ccf5 transparent;
}
.asked {
  margin-bottom: 5px;
}
.asked button,
li > button {
  flex: none;
  font-size: 13px;
}
h3 {
  font-size: 18px;
  line-height: 1.45;
  margin: 0;
}
.basis {
  margin: 5px 0 12px;
  color: #394968;
  max-height: 112px;
  overflow: auto;
  white-space: pre-line;
}
.anchor {
  border-left: 3px solid var(--blue);
  padding: 6px 12px;
  background: var(--soft);
  border-radius: 0 10px 10px 0;
}
.anchor button {
  text-align: left;
}
ol {
  padding: 0;
  margin: 10px 0;
  list-style: none;
}
li {
  padding: 10px 3px;
  border-bottom: 1px solid var(--line);
  align-items: flex-start;
  position: relative;
  gap: 10px;
}
.order {
  flex: none;
  border-radius: 100%;
  width: 26px;
  height: 26px;
  text-align: center;
  background: var(--soft);
  color: var(--blue-dark);
  font-weight: 650;
  line-height: 26px;
}
.sequence li:not(:last-child):after {
  content: '';
  position: absolute;
  left: 15px;
  top: 38px;
  bottom: -8px;
  border-left: 2px solid #b8ccf5;
}
.point {
  min-width: 0;
  flex: 1;
}
.name {
  gap: 3px 12px;
}
.name strong {
  font-size: 15px;
}
.reason,
details,
p {
  font-size: 13px;
  color: var(--muted);
}
.point p {
  margin: 3px 0;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
summary {
  cursor: pointer;
  color: var(--blue);
}
.exercise {
  margin: 8px 0 0;
}
.exercise summary {
  padding: 5px 0;
}
.exercise pre {
  background: var(--wash);
  border-radius: 10px;
  padding: 10px 12px;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  margin: 5px 0;
}
blockquote {
  white-space: pre-wrap;
  margin: 6px 0 0;
  max-height: 165px;
  overflow: auto;
  padding: 8px 12px;
  background: var(--wash);
  border-left: 2px solid #b8ccf5;
  color: var(--blue);
}
progress {
  display: block;
  width: min(260px, 100%);
  height: 9px;
  accent-color: #b97518;
}
.tip {
  align-items: flex-start;
  background: var(--soft);
  color: var(--blue);
  border-radius: 12px;
  padding: 11px 14px;
}
.tip .el-icon {
  margin-top: 3px;
  flex: none;
  font-size: 16px;
}
.footer {
  border-top: 1px solid var(--line);
  padding: 12px 0 0;
  justify-content: flex-end;
  flex-shrink: 0;
}
.footer small {
  margin-right: auto;
}
@container (max-width:470px) {
  .footer {
    gap: 5px;
    justify-content: flex-start;
  }
  .footer small {
    width: 100%;
  }
  .primary,
  .outline {
    padding: 7px 9px;
    font-size: 13px;
  }
  .chips {
    max-height: 78px;
    overflow-y: auto;
    padding: 2px;
  }
  form {
    gap: 5px;
    padding-left: 8px;
  }
}
@media (max-height: 540px) {
  .coach > .chips,
  .footer small {
    display: none;
  }
  .coach {
    gap: 5px;
  }
  .footer {
    padding-top: 4px;
  }
}
</style>
