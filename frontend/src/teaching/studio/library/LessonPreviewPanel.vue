<script setup lang="ts">
import TeachingSelect from '../../components/TeachingSelect.vue'
import { computed, ref } from 'vue'
import type { LessonPreview } from '../../api/lessonLibrary'
import type { Draft } from '../lesson'

const props = defineProps<{
  value: LessonPreview['draft']
  current: Draft
  detail?: LessonPreview
  previousEdition?: number
  previous?: LessonPreview
  comparing: boolean
  comparisonError: string
  names: Map<number, string>
  sources: Map<number, string>
}>()

const emit = defineEmits<{ previous: [] }>()
const compare = ref<'none' | 'current' | 'previous'>('none')
const comparisonOptions = computed(() => [
  { value: 'none' as const, label: '单独预览' },
  { value: 'current' as const, label: '与当前草稿对照' },
  ...(props.previousEdition ? [{ value: 'previous' as const, label: '与第 ' + props.previousEdition + ' 版对照' }] : []),
])
const other = computed(() =>
  compare.value === 'current'
    ? props.current
    : compare.value === 'previous'
      ? props.previous?.draft
      : undefined,
)
const otherLabel = computed(() =>
  compare.value === 'current' ? '当前草稿' : '第 ' + props.previousEdition + ' 版',
)
function chooseComparison() {
  if (compare.value === 'previous') emit('previous')
}
const fields = [
  ['goal', '学习目标'],
  ['statement', '任务要求'],
  ['probes', '教师追问'],
  ['aiPolicy', 'AI 使用约定'],
] as const
const changes = computed(() => {
  const baseline = other.value
  if (!baseline) return []
  const changed = fields.filter(([key]) => props.value[key] !== baseline[key]).map(([, label]) => String(label))
  if (props.value.type !== baseline.type) changed.push('类型')
  if (props.value.startAt !== baseline.startAt || props.value.dueAt !== baseline.dueAt) changed.push('时间')
  if (props.value.graphVersion !== baseline.graphVersion) changed.push('图谱版本')
  if (props.value.knowledgeNodeIds.join() !== baseline.knowledgeNodeIds.join()) changed.push('知识点')
  if (props.value.resourceIds.join() !== baseline.resourceIds.join()) changed.push('附件')
  return changed
})
const otherTopics = computed(() =>
  compare.value === 'previous'
    ? props.previous?.topics.map((t) => t.name)
    : props.current.knowledgeNodeIds.map((id) => props.names.get(id) || '#' + id),
)
const otherFiles = computed(() =>
  compare.value === 'previous'
    ? props.previous?.files.map((f) => f.title || '#' + f.id)
    : props.current.resourceIds.map((id) => props.sources.get(id) || '#' + id),
)
const points = computed(
  () =>
    props.detail?.topics.map((topic) => ({
      id: topic.id,
      text:
        topic.name +
        (!topic.currentName ? ' · 已失效' : topic.name !== topic.currentName ? ' → ' + topic.currentName : ''),
      warning: topic.currentName !== topic.name,
    })) ??
    props.value.knowledgeNodeIds.map((id) => ({
      id,
      text: props.names.get(id) || '#' + id + ' · 已失效',
      warning: !props.names.has(id),
    })),
)
const files = computed(
  () =>
    props.detail?.files.map((file) => ({
      id: file.id,
      text: !file.available
        ? '附件 #' + file.id + ' · 已换版或不可见'
        : file.title + ' · 第 ' + file.revision + ' 版' + (file.changed ? ' · 有变更' : ''),
      warning: file.changed || !file.available,
    })) ??
    props.value.resourceIds.map((id) => ({
      id,
      text: props.sources.get(id) || '附件 #' + id + ' · 不可见',
      warning: !props.sources.has(id),
    })),
)
const dates = computed(() =>
  [props.value.startAt, props.value.dueAt].filter(Boolean).map((v) => v.replace('T', ' ')),
)
const plan = computed(() => props.value.plan)
</script>
<template>
  <section class="references">
    <h4>知识点与附件</h4>
    <div class="tokens">
      <span v-for="point in points" :key="point.id" :class="{ changed: point.warning }">{{ point.text }}</span>
      <em v-if="!points.length">未关联知识点</em>
    </div>
    <div v-for="file in files" :key="file.id" class="reference" :class="{ changed: file.warning }">
      {{ file.text }}
    </div>
    <div class="reference" v-if="dates.length">原开放时间　{{ dates.join(' 至 ') }}</div>
  </section>
  <div class="compare">
    <h4>教学内容</h4>
    <TeachingSelect v-model="compare" label="对照教案" @change="chooseComparison"
      :options="comparisonOptions" />
  </div>
  <p v-if="compare === 'previous' && comparing" aria-live="polite">正在读取上一版…</p>
  <p v-else-if="compare === 'previous' && comparisonError" role="alert" class="changed">
    {{ comparisonError }} <el-button link type="primary" @click="emit('previous')">重试</el-button>
  </p>
  <div class="differences" v-if="other">
    <b>对照{{ otherLabel }} · {{ other.title || '未命名' }}</b>
    <p>{{ changes.length ? '有变化的项目　' + changes.join('、') : '正文、任务设置及关联编号一致。' }}</p>
    <p v-if="changes.includes('知识点')">{{ otherLabel }}的知识点　{{ otherTopics?.join('、') || '无' }}</p>
    <p v-if="changes.includes('附件')">{{ otherLabel }}的附件　{{ otherFiles?.join('、') || '无' }}</p>
  </div>
  <section class="field" v-for="[key, title] in fields" :key="key">
    <div class="label">
      {{ title }}<span v-if="other">{{ value[key] === other[key] ? '相同' : '有差异' }}</span>
    </div>
    <div :class="{ columns: other && value[key] !== other[key] }">
      <div>
        <b v-if="other">所选教案</b>
        <p>{{ value[key] || '未填写' }}</p>
      </div>
      <div v-if="other && value[key] !== other[key]">
        <b>{{ otherLabel }}</b>
        <p>{{ other[key] || '未填写' }}</p>
      </div>
    </div>
  </section>
  <details v-if="plan">
    <summary>目标覆盖、口试与迁移练习</summary>
    <section v-if="plan.coverage.length">
      <div v-for="(row, i) in plan.coverage" :key="i" class="field">
        <b>{{ row.goal }}</b>
        <p v-for="(label, j) in ['教学示例', '练习', '独立验证']" :key="j">
          {{ label }}　{{ row.cells[j] || '待补充' }}
        </p>
      </div>
    </section>
    <section v-if="plan.oral.questions.length">
      <b>口试卡 · {{ plan.oral.topic }}</b>
      <ol>
        <li v-for="(question, i) in plan.oral.questions" :key="i">{{ question }}</li>
      </ol>
    </section>
    <section>
      <b>迁移练习 · {{ plan.transfer.algorithm }}</b>
      <p>{{ plan.transfer.scenes.join(' → ') }}</p>
      <p>输入字段　{{ plan.transfer.columns.join('、') }}</p>
      <p v-for="(hint, i) in plan.transfer.hints.filter(Boolean)" :key="i">{{ hint }}</p>
    </section>
  </details>
</template>
<style scoped>
h4,
p {
  margin: 0;
}
h4 {
  font-size: 14px;
  color: var(--ink);
}
.references {
  background: var(--wash);
  padding: 14px;
  border-radius: 10px;
}
.reference {
  margin-top: 7px;
  font-size: 13px;
  color: var(--muted);
}
.tokens {
  display: flex;
  gap: 5px;
  flex-wrap: wrap;
  margin-top: 8px;
}
.tokens span {
  color: var(--blue-dark);
  padding: 3px 8px;
  border-radius: 5px;
  background: #dce7fc;
  font-size: 13px;
}
.changed,
.tokens .changed {
  color: #8c4a00;
  background: #fff3d7;
}
.compare,
.label {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  align-items: center;
  flex-wrap: wrap;
}
.compare {
  margin: 18px 0 10px;
}
.compare .teaching-select { --picker-width: 184px; }
.differences {
  padding: 10px 12px;
  border-left: 3px solid #486fd0;
  background: var(--wash);
  margin: 8px 0;
  font-size: 13px;
}
.label {
  color: #394968;
  font-weight: 600;
  margin-bottom: 5px;
}
.label span {
  font-weight: 400;
  color: var(--blue);
  font-size: 12px;
}
.columns {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}
.columns > div {
  background: var(--soft);
  padding: 10px;
  border-radius: 6px;
}
.columns > div + div {
  background: var(--wash);
}
.field,
details {
  border-top: 1px solid #dce7fc;
  padding: 12px 0;
  font-size: 13px;
}
.field b {
  font-size: 12px;
  color: var(--muted);
}
p,
li {
  white-space: pre-wrap;
  line-height: 1.75;
  color: #394968;
}
details summary {
  cursor: pointer;
  font-weight: 600;
  color: var(--blue);
}
details section {
  margin-top: 10px;
}
@media (max-width: 720px) {
  .columns {
    grid-template-columns: 1fr;
  }
}
</style>
