<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import type { Cue } from '../lesson'
import PythonSnippet from '../../graph/PythonSnippet.vue'
import { defaults, topics, type Input, type TopicId } from './catalog'
import { trace } from './traces'
import { activity, downloadWorksheet } from './worksheet'
import { challenge, describeChanges, explanation, narration } from './practice'
import JoinWitness from './JoinWitness.vue'
import type { JoinSource } from './joinWitness'
import TraceBoard from './TraceBoard.vue'
import InputEditor from './InputEditor.vue'

const props = defineProps<{ start: TopicId; remaining?: number; seed?: Input }>()
const emit = defineEmits<{ append: [items: Cue[]]; close: [] }>()
const open = ref(true)
const stage = ref<HTMLElement>()
const topic = ref(props.start)
const input = ref(props.seed ?? defaults(props.start))
const result = computed(() => trace(topic.value, input.value))
const joinSource = computed<JoinSource | undefined>(() => {
  const visual = result.value.visual
  if (visual.kind !== 'join') return
  const keys = (row: string) => [row[0], row[1]] as const
  return { left: visual.left.map(keys), right: visual.right.map(keys), drop: input.value.mode === 'dedup' }
})
const panel = ref<'edit' | 'narrate' | 'practice'>('practice')
const selection = ref<number>()
const cursor = ref(0)
const current = computed(() => result.value.steps[cursor.value - 1])
const finished = computed(() => cursor.value === result.value.steps.length)
const attempt = ref(0)
const independent = computed(() => attempt.value > 0 && !cursor.value)
const changes = ref('')
let recent: string[] = []
const cues = computed(() => narration(result.value))
const revealed = computed(() => (result.value.first ? cursor.value >= result.value.first : finished.value))
const feedback = computed(() => {
  if (revealed.value) {
    return (
      (selection.value === result.value.first ? '预测吻合。' : '预测与推演不同。') +
      explanation(result.value) +
      '。'
    )
  }
  return (selection.value ?? 0) > 0 && selection.value! <= cursor.value ? '到预测位置仍未分歧，继续核对。' : ''
})

function focus() {
  void nextTick(() => stage.value?.focus({ preventScroll: true }))
}

function restart(data: Input, challengeNumber = 0) {
  if (!challengeNumber) {
    changes.value = ''
    recent = []
  }
  input.value = data
  panel.value = 'practice'
  cursor.value = 0
  selection.value = undefined
  attempt.value = challengeNumber
  focus()
}

function changeTopic() {
  restart(defaults(topic.value))
}
function practice() {
  recent = [...recent.slice(-3), result.value.code.join('\n')]
  const next = challenge(topic.value, input.value, selection.value, recent)
  changes.value = describeChanges(topic.value, input.value, next)
  restart(next, attempt.value + 1)
}
function move(index: number) {
  if (selection.value === undefined) return
  cursor.value = Math.max(1, Math.min(index, result.value.steps.length))
  focus()
}
function pick(index: number) {
  selection.value = index
}
function changePanel(next: 'edit' | 'narrate' | 'practice') {
  panel.value = next
  focus()
}
function append() {
  if (!open.value || props.remaining == null || cues.value.length > props.remaining) return
  emit('append', cues.value)
  open.value = false
}
function control(event: KeyboardEvent) {
  if (panel.value !== 'practice' || event.ctrlKey || event.metaKey || event.altKey || event.isComposing) return
  if ((event.target as HTMLElement)?.matches('input,select,textarea')) return
  if (event.key === 'ArrowRight') move(cursor.value + 1)
  else if (event.key === 'ArrowLeft' && cursor.value > 1) move(cursor.value - 1)
  else if (event.key === 'End' && cursor.value) move(result.value.steps.length)
  else if (event.key === 'Home' && cursor.value) move(1)
  else if (event.key === 'Enter' && event.target === stage.value && !finished.value) move(cursor.value + 1)
  else return
  event.preventDefault()
}
</script>
<template>
  <el-dialog
    v-model="open"
    fullscreen
    append-to-body
    :show-close="false"
    class="python-projector"
    modal-class="studio-private"
    title="Python 推演台"
    @opened="focus"
    @closed="emit('close')"
  >
    <template #header="{ titleId }">
      <span :id="titleId" class="reader-title">Python 推演台</span>
    </template>
    <section ref="stage" tabindex="-1" class="lab-stage" aria-label="Python 推演台" @keydown="control">
      <header>
        <div class="lab-actions">
          <span class="brand"><span aria-hidden="true">&gt;_</span> Python 推演台</span>
          <select v-model="topic" aria-label="实验主题" :disabled="panel !== 'practice'" @change="changeTopic">
            <option v-for="(task, id) in topics" :key="id" :value="id">{{ task.title }}</option>
          </select>
        </div>
        <div class="lab-actions lab-options">
          <button v-if="panel === 'practice'" @click="changePanel('edit')">修改输入</button>
          <button
            v-if="panel === 'practice'"
            title="保存当前输入和题面为可打印的 HTML，不含答案"
            @click="downloadWorksheet(result)"
          >
            下载练习单
          </button>
          <button v-if="panel === 'practice' && remaining != null" @click="changePanel('narrate')">
            生成讲稿
          </button>
          <button @click="open = false">退出推演</button>
        </div>
      </header>

      <InputEditor
        v-if="panel === 'edit'"
        :topic="topic"
        :input="input"
        @cancel="changePanel('practice')"
        @apply="restart"
      />
      <section v-else-if="panel === 'narrate' && remaining != null" class="cue">
        <h3>追加到本班讲稿</h3>
        <p>逐行预览以下 {{ cues.length }} 步。保留原讲稿，不附上预测与推演结果。核对后再保存到本班。</p>
        <ol>
          <li v-for="(c, i) in cues" :key="i">
            <code>{{ c.code }}</code>
            <div>{{ c.caption }}</div>
          </li>
        </ol>
        <p v-if="cues.length > remaining" role="alert">
          讲稿最多 24 步，还能添加 {{ remaining }} 步。请先精简原讲稿。
        </p>
        <div class="lab-actions">
          <button @click="changePanel('practice')">返回推演</button>
          <button :disabled="cues.length > remaining" class="lab-primary" @click="append">
            确认追加到讲稿
          </button>
        </div>
      </section>
      <template v-else>
        <div class="lead">
          <span>{{ attempt ? '独立验证 ' + attempt : '课堂预测' }}</span>
          <h2>{{ result.question }}</h2>
        </div>
        <p v-if="changes" class="delta">与上一题相比　{{ changes }}</p>
        <div class="display" :class="{ independent }">
          <div class="code-panel">
            <div class="source-label">
              <span>{{ topic }}.py</span><span>内置推演 · 不执行代码</span>
            </div>
            <div
              class="code-row"
              v-for="(line, i) in result.code"
              :key="i"
              :class="{ marked: current?.lines.includes(i + 1) }"
            >
              <span aria-hidden="true">{{ i + 1 }}</span>
              <PythonSnippet :code="line" />
            </div>
          </div>
          <aside v-if="independent" class="work-alone">
            <span>独立练习</span>
            <h3>{{ activity[topic].goal }}</h3>
            <p>{{ activity[topic].record }}</p>
            <p>先在纸上写出预测与判断依据，再查看图解。</p>
          </aside>
          <TraceBoard v-else :result="result" :cursor="cursor" />
        </div>
        <section v-if="!cursor" class="predict">
          <div class="choices" role="group" aria-label="预测首次分歧">
            <button
              v-for="(step, i) in result.steps"
              :key="i"
              :aria-pressed="selection === i + 1"
              @click="pick(i + 1)"
            >
              {{ step.label }}
            </button>
            <button :aria-pressed="selection === 0" @click="pick(0)">始终一致</button>
          </div>
          <div class="decision">
            <span>{{
              attempt
                ? '先独立作答，核对时解释哪一处输入改变了判断。'
                : '先选一个预测，推演时用方向键逐步核对。'
            }}</span>
            <button class="lab-primary" :disabled="selection == null" @click="move(1)">开始推演</button>
          </div>
        </section>
        <section v-else class="explain">
          <div class="step-count">
            <span>第 {{ cursor }} / {{ result.steps.length }} 步　{{ current.label }}</span>
            <progress :value="cursor" :max="result.steps.length" aria-label="推演进度" />
            <span>预测 · {{ selection ? result.steps[selection - 1].label : '始终一致' }}</span>
          </div>
          <p aria-live="polite" aria-atomic="true">
            <strong v-if="feedback">{{ feedback }}</strong
            >{{ current.note }}
          </p>
          <p v-if="finished" class="follow">再想一步　{{ result.followUp }}</p>
          <div class="decision">
            <div class="lab-actions">
              <button @click="restart(input, attempt)">重新预测</button>
              <button
                v-if="!revealed || (result.first && cursor !== result.first)"
                @click="move(result.first || result.steps.length)"
              >
                定位首次分歧
              </button>
            </div>
            <div class="lab-actions">
              <button v-if="!finished && cursor + 1 < result.steps.length" @click="move(result.steps.length)">
                查看最终输出
              </button>
              <button :disabled="cursor === 1" @click="move(cursor - 1)">上一步</button>
              <button v-if="!finished" class="lab-primary" @click="move(cursor + 1)">下一步</button>
              <button v-else class="lab-primary" @click="practice">换一组独立验证</button>
            </div>
          </div>
          <details v-if="finished && joinSource" class="counterexample">
            <summary>找最小反例</summary>
            <JoinWitness :source="joinSource" preserve-codes @project="restart" />
          </details>
        </section>
      </template>
    </section>
  </el-dialog>
</template>
<style scoped>
:global(.el-dialog.python-projector) {
  padding: 0;
  --el-dialog-padding-primary: 0;
  background: var(--wash);

}
:global(.el-dialog.python-projector .el-dialog__header) {
  padding: 0;
}
.reader-title {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip-path: inset(100%);
}
.lab-stage {
  color: var(--ink);
  font-size: clamp(16px, 1.27vw, 22px);
  max-width: 1560px;
  margin: 0 auto;
  padding: clamp(14px, 1.8vw, 32px) clamp(14px, 3vw, 54px);
  line-height: 1.5;
  outline: none;
  font-variant-numeric: tabular-nums;
}
.lab-stage header,
.decision,
.lab-actions,
.lead,
.step-count,
.choices,
.source-label {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  align-items: center;
}
.lab-stage header,
.source-label,
.decision,
.step-count {
  justify-content: space-between;
}
.brand {
  display: inline-flex;
  gap: 10px;
  align-items: center;
  font-weight: 700;
}
.brand span {
  background: var(--blue);
  font:
    700 17px Consolas,
    monospace;
  color: white;
  border-radius: 9px;
  padding: 6px 8px;
}
.lab-stage :deep(button),
.lab-stage :deep(select) {
  background: #fff;
  border: 1px solid #ced9ed;
  color: #394968;
  padding: 0.55em 0.95em;
  font-size: 0.9em;
  font-family: inherit;
  font-weight: 600;
  cursor: pointer;
  border-radius: 9px;
  line-height: 1.4;
}
.lab-stage :deep(button:disabled),
.lab-stage :deep(select:disabled) {
  opacity: 0.56;
  cursor: not-allowed;
}
.lab-stage :deep(button:focus-visible),
.lab-stage :deep(input:focus-visible),
.lab-stage :deep(select:focus-visible) {
  outline: 3px solid var(--blue);
  outline-offset: 3px;
}
.lab-stage :deep(button:not(:disabled):hover),
.choices button[aria-pressed='true'] {
  color: var(--blue-dark);
  border-color: var(--blue);
  background: #dce7fc;
}
.choices button[aria-pressed='true'] {
  box-shadow: 0 0 0 1px var(--blue) inset;
}
.lab-stage :deep(button.lab-primary) {
  background: var(--blue);
  border-color: var(--blue);
  color: white;
}
.lab-stage :deep(button.lab-primary:not(:disabled):hover) {
  background: var(--blue-dark);
  color: white;
}
.lead {
  margin: clamp(16px, 2vh, 30px) 0;
}
.lead > span {
  color: var(--blue-dark);
  background: #dce7fc;
  font-size: 0.9em;
  font-weight: 600;
  padding: 5px 10px;
  border-radius: 8px;
}
.lead h2 {
  margin: 0;
  font-size: clamp(19px, 1.67vw, 32px);
  line-height: 1.55;
}
.delta {
  margin: -0.4em 0 0.9em;
  color: var(--blue);
  font-size: 0.92em;
  line-height: 1.5;
}
.display {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.12fr);
  gap: clamp(16px, 2.35vw, 40px);
}
.display.independent {
  grid-template-columns: minmax(0, 1.45fr) minmax(0, 1fr);
}
.work-alone {
  align-self: center;
  padding: 1em 0;
  border-block: 1px solid #b8ccf5;
}
.work-alone span {
  color: var(--blue);
  font-weight: 600;
}
.work-alone h3 {
  margin: 0.6em 0;
  font-size: 1.1em;
}
.work-alone p {
  color: var(--muted);
  margin: 0.5em 0 0;
}
.code-panel {
  background: var(--ink);
  border-radius: 16px;
  color: white;
  overflow: hidden;
  min-width: 0;
  padding-bottom: 12px;
  align-self: start;
}
.source-label {
  padding: 12px 19px;
  color: #ced9ed;
  border-bottom: 1px solid #394968;
  margin-bottom: 8px;
  font-size: 0.8em;
}
.code-row {
  display: grid;
  grid-template-columns: 2em minmax(0, 1fr);
  gap: 0.9em;
  padding: 1px 13px 1px 4px;
  border-left: 4px solid transparent;
}
.code-row > span {
  color: #94a2bd;
  text-align: right;
  font:
    normal 0.92em/1.8 Consolas,
    monospace;
}
.code-row :deep(pre),
.code-row :deep(code) {
  font-size: inherit;
  line-height: 1.65;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}
.code-row.marked {
  background: var(--blue);
  border-color: #849fdf;
}
.predict,
.explain,
.cue {
  background: #fff;
  margin-top: clamp(12px, 1.7vh, 24px);
  padding: clamp(14px, 1.5vw, 24px);
  border: 1px solid #ced9ed;
  border-radius: 16px;
}
.decision {
  margin-top: 14px;
}
.decision > span,
.step-count {
  font-size: 0.88em;
  color: var(--muted);
}
.step-count progress {
  flex: 1;
  max-width: 60%;
  min-width: 35px;
  accent-color: var(--blue);
  height: 10px;
}
.explain p,
.cue p {
  margin: 10px 0 0;
  font-size: 1.03em;
  line-height: 1.55;
}
.explain strong,
.follow {
  color: var(--blue);
}
.explain .follow {
  font-size: 0.94em;
}
.counterexample {
  border-top: 1px solid #ced9ed;
  padding-top: 0.7em;
  margin-top: 0.7em;
}
.counterexample summary {
  cursor: pointer;
  font-weight: 600;
  color: var(--blue);
}
.counterexample :deep(.witness) {
  font-size: 1em;
}
.cue {
  max-width: 880px;
  margin: 1em auto;
}
.cue h3 {
  margin: 0;
}
.cue li {
  border-bottom: 1px solid #ced9ed;
  padding: 10px;
  overflow-wrap: anywhere;
}
.cue code {
  white-space: pre-wrap;
  color: var(--blue-dark);
}
.cue p[role='alert'] {
  color: #93420b;
  margin-bottom: 12px;
}
@media (max-width: 880px) {
  .display,
  .display.independent {
    grid-template-columns: minmax(0, 1fr);
  }
  .lead {
    align-items: flex-start;
    gap: 8px;
  }
  .code-row {
    font-size: 14px;
  }
  .lab-actions,
  .choices {
    gap: 7px;
  }
  .lab-stage :deep(button),
  .lab-stage :deep(select) {
    padding: 8px 11px;
  }
  .code-row {
    gap: 9px;
    grid-template-columns: 17px minmax(0, 1fr);
  }
}
@media (max-width: 460px) {
  .lab-options {
    display: grid;
    grid-template-columns: 1fr 1fr;
    width: 100%;
  }
  .lab-options button:only-child {
    grid-column: 1/-1;
  }
}
@media (max-height: 760px) and (min-width: 881px) {
  .lab-stage {
    padding-block: 12px;
  }
  .lead {
    margin-block: 12px;
  }
  .predict,
  .explain {
    padding: 13px 16px;
  }
  .decision {
    margin-top: 10px;
  }
}
</style>
