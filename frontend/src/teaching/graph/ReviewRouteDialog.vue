<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import { getGraphInsight, type GraphInsight } from '../api/graphInsight'
import { isCurrent, type Reach } from './insight'
import {
  reviewScope,
  reviewBundles,
  scheduleReview,
  reviewSelection,
  routeTiming,
  splitReview,
} from './reviewRoute'
import { code, type Index } from './topology'

const props = defineProps<{
  report: GraphInsight
  index: Index
  reach: Reach
  className: string
}>()
const emit = defineEmits<{ close: []; prepare: [ids: number[], review: string]; refresh: [] }>()
const minutes = ref(20)
const skipped = ref<number[]>([])
const query = ref('')
const visiblePrior = ref(16)
const visibleDeferred = ref(6)
const scope = computed(() => reviewScope(props.index, props.reach, props.report))
const valid = computed(() => (typeof scope.value === 'string' ? undefined : scope.value))
const bundles = computed(() => (valid.value ? reviewBundles(valid.value, new Set(skipped.value)) : undefined))
const plan = computed(() => (bundles.value ? scheduleReview(bundles.value, minutes.value) : undefined))
const options = computed(() => {
  const term = query.value.trim().toLowerCase()
  return (valid.value?.prerequisites ?? []).filter(
    (n) => !term || props.index.search.get(n.id)?.includes(term),
  )
})
const splitId = ref<number>()
const sessions = computed(() =>
  valid.value &&
  splitId.value != null &&
  plan.value?.deferred.some((item) => item.id === splitId.value && item.alone > minutes.value)
    ? splitReview(valid.value, splitId.value, new Set(skipped.value), minutes.value)
    : [],
)
const checking = ref(false)
const failure = ref('')
const stale = ref(false)
let request: AbortController | undefined
onBeforeUnmount(() => request?.abort())

function close() {
  request?.abort()
  emit('close')
}

async function transfer() {
  const route = plan.value
  const sourceScope = valid.value
  if (!sourceScope || !route?.steps.length || checking.value || stale.value) return
  const source = props.report
  checking.value = true
  failure.value = ''
  request = new AbortController()
  const { signal } = request
  try {
    const { data } = await getGraphInsight(source.courseId, source.classId, source.graphVersion, signal)
    if (signal.aborted || props.report !== source || route !== plan.value) return
    if (
      !isCurrent(data, source.courseId, source.classId, source.graphVersion, props.index) ||
      data.partialNotebook ||
      data.revision !== source.revision
    ) {
      stale.value = true
      failure.value = '本班记录或图谱已变化，请刷新后重新安排。'
      return
    }
    emit(
      'prepare',
      route.steps.map((s) => s.node.id),
      reviewSelection(source, minutes.value, sourceScope.prerequisites, skipped.value),
    )
  } catch {
    if (!signal.aborted) failure.value = '未能核对当前班级、图谱与记录版本。未带入备课，请重试或刷新。'
  } finally {
    if (!signal.aborted) checking.value = false
  }
}
</script>

<template>
  <el-dialog
    :model-value="true"
    title="安排回讲"
    class="cw-review-route"
    append-to-body
    :close-on-click-modal="false"
    width="min(760px,96vw)"
    top="5vh"
    @close="close"
  >
    <div class="route-body">
      <div class="scope">
        <strong>#{{ report.classId }} {{ className }}</strong>
        <span>图谱 V{{ report.graphVersion }} · 备课记录 V{{ report.revision }}</span>
      </div>
      <p v-if="typeof scope === 'string'" role="alert" class="notice">{{ scope }}</p>
      <template v-if="valid && plan">
        <section class="budget">
          <div>
            <label for="cw-review-time"
              >可用时间　<b>{{ minutes }}</b> 分钟</label
            >
            <span aria-live="polite">用时 {{ plan.elapsed }} 分 · 余 {{ minutes - plan.elapsed }} 分</span>
          </div>
          <input data-teaching-field
            id="cw-review-time"
            type="range"
            v-model.number="minutes"
            :min="routeTiming.min"
            :max="routeTiming.max"
            step="1"
            :disabled="checking"
            :aria-valuetext="minutes + ' 分钟'"
          />
          <div class="scale">
            <small>{{ routeTiming.min }} 分钟</small><small>每格 1 分钟</small
            ><small>{{ routeTiming.max }} 分钟</small>
          </div>
        </section>

        <details v-if="valid.prerequisites.length" class="prior">
          <summary>已讲先修 · 跳过 {{ skipped.length }} / {{ valid.prerequisites.length }} 项</summary>
          <p>勾选本次可以跳过的先修。只跳过所选项，保留其余前置步骤和需复练点。</p>
          <input
            v-if="valid.prerequisites.length > 16"
            v-model="query"
            type="search"
            aria-label="查找已讲先修"
            placeholder="搜索名称、编码或说明"
          />
          <p v-if="!options.length">没有匹配的先修，试试知识点名称或编码。</p>
          <div v-else class="options">
            <label v-for="n in options.slice(0, visiblePrior)" :key="n.id">
              <input data-teaching-field type="checkbox" v-model="skipped" :value="n.id" :disabled="checking" />
              {{ n.nodeName }} <small>{{ code(n) }}</small>
            </label>
          </div>
          <el-button link v-if="options.length > visiblePrior" @click="visiblePrior += 24"
            >更多先修</el-button
          >
          <el-button link v-if="skipped.length" :disabled="checking" @click="skipped = []"
            >清除已讲标记</el-button
          >
        </details>

        <div class="result">
          <h3>回讲顺序</h3>
          <span aria-live="polite"
            >选入 {{ plan.goals }} / {{ valid.goals.size }} 个复练点 · 涉及 {{ plan.gain }} 人次</span
          >
        </div>
        <p>
          每个先修回顾 {{ routeTiming.prerequisite }} 分钟，复练点
          {{ routeTiming.practice }} 分钟。共享先修只讲一次。
        </p>
        <ol v-if="plan.steps.length" aria-label="回讲顺序">
          <li v-for="step in plan.steps" :key="step.node.id" :class="{ practice: !!step.target }">
            <time>{{ step.start }}–{{ step.end }} 分</time>
            <div>
              <b>{{ step.node.nodeName }}</b> <small>{{ code(step.node) }}</small>
              <p v-if="step.target">
                本班独立复测已核实 {{ step.target.needsPractice + step.target.passed }} 人次，{{
                  step.target.needsPractice
                }}
                人次需练习。
              </p>
              <p v-else>为{{ step.supports.map((n) => '「' + n + '」').join('、') }}回顾先修。</p>
            </div>
            <span>{{ step.target ? '复练' : '先修' }}</span>
          </li>
        </ol>
        <p v-else class="notice" role="status">
          当前时间放不下完整的复练路线。{{
            plan.deferred.every((item) => item.alone > routeTiming.max)
              ? '请勾选已经讲过的先修，或拆为多次回顾。'
              : '可以增加时间，或勾选已经讲过的先修。'
          }}
        </p>
        <section v-if="plan.deferred.length" class="deferred">
          <h3>本次放不下 · {{ plan.deferred.length }} 个复练点</h3>
          <div v-for="item in plan.deferred.slice(0, visibleDeferred)" :key="item.id">
            <strong>{{ item.name }}</strong> 单独安排需 {{ item.alone }} 分钟，追加到本次还差
            {{ item.short }} 分钟。
            <div class="choices">
              <el-button
                v-if="item.short > 0 && minutes + item.short <= routeTiming.max"
                type="primary"
                link
                :disabled="checking"
                @click="minutes += item.short"
                >按 {{ minutes + item.short }} 分钟重排</el-button
              >
              <el-button
                v-if="item.alone > minutes"
                type="primary"
                link
                :aria-expanded="splitId === item.id"
                @click="splitId = splitId === item.id ? undefined : item.id"
              >
                {{ splitId === item.id ? '收起分次方案' : '按每次 ' + minutes + ' 分钟拆开看' }}
              </el-button>
            </div>
            <div class="sessions" v-if="splitId === item.id && sessions.length">
              <p v-for="(block, i) in sessions" :key="i">
                <b>第 {{ i + 1 }} 次 · {{ block.duration }} 分</b>　{{
                  block.nodes.map((n) => n.nodeName).join(' → ')
                }}
              </p>
              <small>仅预览这个目标的分次安排。每次回讲后再勾选已讲先修，不会自动跳过或带入备课。</small>
            </div>
          </div>
          <el-button v-if="plan.deferred.length > visibleDeferred" link @click="visibleDeferred += 12"
            >查看更多</el-button
          >
        </section>
        <details class="method">
          <summary>为什么选这些点</summary>
          <p>
            按本班全图计算，只采用独立复测已核实需练习的记录。相同学生在不同作业或知识点会重复计入，人次反映记录量，不能推断全班掌握率。
          </p>
          <p>
            {{
              plan.exact
                ? '逐一比较可行组合。'
                : '可选目标较多，比较按每分钟新增人次和按新增人次选点的两条路线，不保证全局最优。'
            }}
            优先覆盖更多需练习人次，持平时优先更多复练点，再选更短的安排。先修顺序由当前图谱决定。
          </p>
          <p v-if="report.partialMaterials">本班资料读取不完整。回讲顺序只依据复测和先修关系。</p>
        </details>
      </template>
    </div>
    <template #footer>
      <div class="actions">
        <span v-if="failure" role="alert">{{ failure }}</span>
        <span v-else>下一步可预览并选用回讲步骤和教师追问。</span>
        <el-button v-if="failure || !valid" @click="emit('refresh')">刷新图谱</el-button>
        <el-button v-else @click="close">取消</el-button>
        <el-button
          type="primary"
          :disabled="!plan?.steps.length || stale"
          :loading="checking"
          @click="transfer"
          >带入本班备课</el-button
        >
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
:global(.cw-review-route.el-dialog) {

  --el-border-radius-base: 8px;
  border-radius: 14px;
  padding: 20px 22px;
  max-height: 90dvh;
  display: flex;
  flex-direction: column;
}
:global(.cw-review-route .el-dialog__header),
:global(.cw-review-route .el-dialog__footer) {
  flex: none;
}
:global(.cw-review-route .el-dialog__body) {
  overflow: auto;
  scrollbar-width: thin;
}
.route-body {
  font-size: 14px;
  line-height: 1.65;
  color: var(--ink);
  overflow-wrap: anywhere;
}
.scope,
.budget div,
.actions,
.result {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}
.scope span,
small,
.actions span,
p,
.deferred {
  color: var(--muted);
  font-size: 13px;
}
p,
h3,
ol {
  margin: 0;
}
h3 {
  font-size: 15px;
  color: var(--ink);
}
.budget {
  padding: 12px 16px;
  border-radius: 10px;
  background: var(--soft);
  color: var(--blue);
  margin: 12px 0;
}
.budget b {
  font-size: 21px;
  line-height: 1.1;
}
.budget input {
  width: 100%;
  accent-color: var(--blue);
  margin: 8px 0 0;
}
.scale small {
  font-size: 12px;
}
.prior {
  border: 1px solid var(--line);
  padding: 8px 12px;
  border-radius: 8px;
}
summary {
  cursor: pointer;
  color: var(--blue);
  font-weight: 600;
}
.prior p,
.method p {
  margin-top: 6px;
}
.options {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(196px, 100%), 1fr));
  gap: 6px;
  margin: 8px 0;
}
.options label {
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}
.options input {
  accent-color: var(--blue);
  flex: none;
}
.prior input[type='search'] {
  border: 1px solid var(--line);
  border-radius: 7px;
  padding: 8px;
  margin-top: 6px;
  max-width: 100%;
}
.result {
  margin-top: 15px;
}
.result span {
  color: var(--blue);
  font-size: 13px;
}
ol {
  list-style: none;
  padding: 0;
  margin-top: 7px;
}
li {
  display: grid;
  grid-template-columns: 76px minmax(0, 1fr) auto;
  align-items: baseline;
  gap: 8px;
  padding: 9px 12px;
  border-top: 1px solid var(--line);
}
li time {
  font-variant-numeric: tabular-nums;
  font-size: 13px;
  color: var(--muted);
}
li small {
  margin-left: 5px;
  font-size: 12px;
}
li span {
  font-size: 12px;
  padding: 1px 6px;
  background: var(--wash);
  color: var(--muted);
  border-radius: 5px;
}
li.practice {
  border-radius: 8px;
  background: var(--soft);
}
li.practice span {
  background: #dce7fc;
  color: var(--blue);
}
.notice,
.deferred {
  background: #fff6e8;
  border-radius: 8px;
  padding: 9px 12px;
  margin-top: 9px;
  color: #815215;
}
.choices {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 5px 14px;
  margin: 3px 0 6px;
}
.choices .el-button {
  margin: 0;
  color: var(--blue);
  min-height: 28px;
}
.sessions {
  margin: 6px 0 10px;
  padding: 8px 10px;
  background: white;
  color: #394968;
  border-radius: 6px;
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.sessions small {
  color: var(--muted);
}
.deferred h3 {
  font-size: 14px;
  color: inherit;
  margin-bottom: 4px;
}
.method {
  margin-top: 12px;
  font-size: 13px;
}
.actions {
  justify-content: flex-end;
}
.actions span {
  margin-right: auto;
  flex: 1;
  min-width: 160px;
  text-align: left;
}
.actions span[role='alert'] {
  color: #a64a19;
}
.actions .el-button {
  margin: 0;
}
@media (max-width: 520px) {
  :global(.cw-review-route.el-dialog) {
    padding: 14px;
  }
  .budget {
    padding: 10px;
  }
  li {
    padding: 8px 3px;
    column-gap: 5px;
    grid-template-columns: 60px minmax(0, 1fr) auto;
  }
  .actions span {
    flex-basis: 100%;
  }
}
</style>
