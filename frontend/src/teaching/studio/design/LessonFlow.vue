<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { DataLine, Connection, FolderOpened, View, RefreshLeft, ArrowRight } from '@element-plus/icons-vue'
import type { CourseResource } from '../../api/resources'
import type { Node } from '../../graph/topology'
import type { Notebook, attachments } from '../lesson'
import {
  conceptFinder,
  lessonMaterials,
  retestPriority,
  type EditorTarget,
  type LessonIssue,
} from './lessonFlow'

const props = defineProps<{
  book: Notebook
  nodes: Node[]
  selected: Node[]
  files: CourseResource[]
  chosen: CourseResource[]
  flags: ReturnType<typeof attachments>
  issues: LessonIssue[]
  version: number
}>()
const emit = defineEmits<{ focus: [target: EditorTarget]; references: []; review: []; preview: [] }>()
const draft = computed(() => props.book.draft)
const valid = computed(() => draft.value.graphVersion === props.version)
const selected = computed(() => (valid.value ? props.selected : []))
const complete = computed(
  () =>
    selected.value.length > 0 &&
    selected.value.length <= 100 &&
    selected.value.length === draft.value.knowledgeNodeIds.length,
)
const finder = computed(() => conceptFinder(props.nodes))
const topics = computed(() =>
  valid.value && !draft.value.knowledgeNodeIds.length ? finder.value(draft.value, props.chosen) : [],
)
const materials = computed(() => lessonMaterials(props.files, draft.value, props.flags))
const evidence = computed(() =>
  complete.value ? retestPriority(props.book, props.nodes, selected.value) : undefined,
)
const prompt = computed(() => evidence.value?.prompt || '')
const proposed = computed(() => [draft.value.probes, prompt.value].filter(Boolean).join('\n'))
const already = computed(() => !!prompt.value && draft.value.probes.includes(prompt.value))
const gate = computed(() => props.issues[0]?.field)
const focusLabels: Record<EditorTarget, string> = {
  topics: '选择知识点',
  version: '核对图谱版本',
  attachments: '检查附件',
  title: '填写标题',
  goal: '写学习目标',
  statement: '写学生要求',
  probes: '完善教师追问',
  policy: '核对 AI 使用约定',
  time: '调整起止时间',
}
const stations = computed(() => [
  {
    icon: Connection,
    name: '知识点',
    value: !valid.value
      ? '待核对'
      : selected.value.length
        ? '已选 ' + selected.value.length + ' 个'
        : topics.value.length
          ? topics.value.length + ' 个建议'
          : '待选择',
  },
  {
    icon: FolderOpened,
    name: '本班资料',
    value: complete.value
      ? '已配 ' + materials.value.covered.size + '/' + selected.value.length
      : props.files.length + ' 份可见',
  },
  {
    icon: DataLine,
    name: '独立复测',
    value: evidence.value ? (evidence.value.need ? evidence.value.need + ' 人次复练' : '已核实') : '暂无结论',
  },
  { icon: View, name: '交接检查', value: props.issues.length ? props.issues.length + ' 项待查' : '本地通过' },
])
const pinned = ref<number>()
const suggested = computed(() => {
  if (!complete.value) return 0
  if (gate.value === 'attachments' || (props.flags.length && materials.value.candidate)) return 1
  if (prompt.value && !already.value) return 2
  if (materials.value.candidate && draft.value.resourceIds.length < 50) return 1
  return 3
})
const stage = computed(() => pinned.value ?? suggested.value)
const fallback = computed(() =>
  !props.nodes.length
    ? '先在知识图谱确认本课知识点。'
    : !valid.value
      ? '图谱版本已更新，请先核对选点。'
      : !complete.value
        ? draft.value.knowledgeNodeIds.length
          ? '部分选点待核对。'
          : '在标题、目标或要求中写知识点名或 Python 调用，即可匹配本课图谱。'
        : '当前任务关联「' +
          selected.value[0].nodeName +
          '」' +
          (selected.value.length > 1 ? '等 ' + selected.value.length + ' 个知识点' : '') +
          '。',
)
const change = ref<{ text: string; undo: () => void; valid: () => boolean }>()
watch([draft, () => props.version, () => props.files], () => {
  change.value = undefined
  pinned.value = undefined
})
watch([() => draft.value.knowledgeNodeIds.join(','), () => draft.value.resourceIds.join(',')], () => {
  pinned.value = undefined
})
function apply(field: 'probes' | 'resourceIds' | 'knowledgeNodeIds', id?: number) {
  const d = draft.value
  if (!valid.value) return
  let text = '',
    undo: () => void,
    unchanged: () => boolean
  if (field === 'probes') {
    if (!prompt.value || already.value || proposed.value.length > 16000) return
    const before = d.probes,
      after = proposed.value
    d.probes = after
    text = '已追加到教师追问'
    undo = () => {
      d.probes = before
    }
    unchanged = () => d.probes === after
  } else {
    const attachment = field === 'resourceIds'
    if (id == null || d[field].includes(id) || d[field].length >= (attachment ? 50 : 100)) return
    if (attachment ? materials.value.candidate?.id !== id : !topics.value.some((x) => x.node.id === id))
      return
    const before = d[field].slice(),
      after = [...before, id]
    const signature = after.join(',')
    d[field] = after
    text = attachment ? '已加入本班附件' : '已关联知识点'
    undo = () => {
      d[field] = before
    }
    unchanged = () => d[field].join(',') === signature
  }
  change.value = { text, undo, valid: () => draft.value === d && unchanged() }
  pinned.value = undefined
}
function undo() {
  if (change.value?.valid()) change.value.undo()
  change.value = undefined
  pinned.value = undefined
}
</script>

<template>
  <section class="lesson-flow" aria-label="本班备课建议">
    <div class="tracks" role="group" aria-label="切换备课建议">
      <button
        type="button"
        v-for="(item, i) in stations"
        :key="item.name"
        :aria-pressed="stage === i"
        :aria-label="item.name + '，' + item.value"
        @click="pinned = pinned === i ? undefined : i"
      >
        <span class="mark"
          ><el-icon><component :is="item.icon" /></el-icon
        ></span>
        <span>{{ item.name }}</span
        ><strong>{{ item.value }}</strong>
        <svg
          v-if="i < 3"
          class="wire"
          :key="item.value + stage"
          viewBox="0 0 100 16"
          preserveAspectRatio="none"
          aria-hidden="true"
        >
          <path d="M0 8 C34 8 25 2 50 8 S76 8 100 8" />
          <path class="signal" d="M0 8 C34 8 25 2 50 8 S76 8 100 8" />
        </svg>
      </button>
    </div>
    <div class="cue">
      <div class="row" aria-live="polite">
        <b>本班备课建议</b>
        <button v-if="pinned !== undefined && stage !== suggested" type="button" @click="pinned = undefined">
          回到推荐
        </button>
        <button v-if="change?.valid()" type="button" class="undo" @click="undo">
          {{ change.text }} · 撤销 <el-icon><RefreshLeft /></el-icon>
        </button>
      </div>
      <div :key="stage" class="advice">
        <template v-if="stage === 0">
          <template v-if="topics.length">
            <span>{{ topics[0].reason }}</span>
            <button
              type="button"
              class="action"
              v-for="item in topics.slice(0, 2)"
              :key="item.node.id"
              :title="item.reason"
              @click="apply('knowledgeNodeIds', item.node.id)"
            >
              关联{{ item.node.nodeName }}
            </button>
          </template>
          <span v-else>{{ fallback }}</span>
          <button v-if="nodes.length" type="button" @click="emit('focus', valid ? 'topics' : 'version')">
            {{ valid ? '调整选点' : '去核对' }}
          </button>
        </template>
        <template v-else-if="stage === 1">
          <span v-if="!complete">{{ fallback }}</span>
          <template v-else>
            <span>{{
              materials.reason ||
              (materials.related.length
                ? '本班有 ' + materials.related.length + ' 份资料关联选点，可查原文与出处。'
                : '当前资料清单未匹配直接关联，可再检索选点与先修的引文。')
            }}</span>
            <button
              v-if="materials.candidate && draft.resourceIds.length < 50"
              class="action"
              type="button"
              :title="materials.candidate.fileName"
              @click="apply('resourceIds', materials.candidate.id)"
            >
              加入附件
            </button>
            <button type="button" @click="emit('references')">检索引文</button>
          </template>
          <button
            v-if="!complete || gate === 'attachments'"
            type="button"
            @click="emit('focus', 'attachments')"
          >
            检查附件
          </button>
        </template>
        <template v-else-if="stage === 2">
          <template v-if="evidence">
            <span
              >「{{ evidence.node.nodeName }}」本任务 {{ evidence.verified }} 人次已核实，{{
                evidence.need
              }}
              人次需复练。{{ evidence.weak ? '原观察提示先看' + evidence.weak.name + '。' : '' }}</span
            >
            <details v-if="prompt">
              <summary>{{ already ? '已采用追问' : '看建议追问' }}</summary>
              <p>{{ prompt }}</p>
              <button
                type="button"
                v-if="!already && proposed.length <= 16000"
                class="action"
                @click="apply('probes')"
              >
                追加至教师追问
              </button>
              <span v-else-if="!already">追问将超过 16,000 字，请先精简。</span>
            </details>
          </template>
          <span v-else>当前选点与本任务没有可唯一对照的独立复测结论。</span>
          <button type="button" @click="emit('review')">查看复测</button>
        </template>
        <template v-else>
          <span>{{ issues[0]?.message || '本地交接检查已通过。建议再看一遍学生能看到的内容。' }}</span>
          <button type="button" class="action" v-if="gate" @click="emit('focus', gate)">
            {{ focusLabels[gate] }}<el-icon><ArrowRight /></el-icon>
          </button>
          <button type="button" @click="emit('preview')">预览题面</button>
        </template>
      </div>
    </div>
  </section>
</template>

<style scoped>
.lesson-flow {
  display: grid;
  grid-template-columns: minmax(350px, 42%) 1fr;
  align-items: center;
  background: linear-gradient(105deg, var(--soft) 0%, var(--wash) 42%, white 75%);
  border: 1px solid #b8ccf5;
  border-radius: 13px;
  padding: 12px 16px 12px 8px;
  gap: 14px;
  color: var(--ink);
  font-size: 13px;
  line-height: 1.55;
}
button,
summary {
  border: 0;
  font: inherit;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  cursor: pointer;
  color: var(--blue);
  background: transparent;
  border-radius: 6px;
  padding: 4px;
}
button:hover,
summary:hover {
  background: #dce7fc;
}
button:focus-visible,
summary:focus-visible {
  outline: 2px solid var(--blue);
  outline-offset: 1px;
}
.tracks {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
}
.tracks button {
  position: relative;
  flex-direction: column;
  gap: 0;
  padding: 1px 0 0;
  color: var(--muted);
  min-width: 0;
}
.tracks .mark {
  border-radius: 50%;
  width: 30px;
  height: 30px;
  background: white;
  border: 1px solid #b8ccf5;
  color: var(--blue);
  display: grid;
  place-items: center;
  font-size: 16px;
  margin-bottom: 4px;
}
.tracks strong {
  font-size: 12px;
  font-weight: 500;
  color: var(--muted);
}
.tracks [aria-pressed='true'] {
  font-weight: 650;
  color: var(--blue);
}
.tracks [aria-pressed='true'] .mark {
  background: var(--blue);
  color: white;
  border-color: var(--blue);
  box-shadow: 0 0 0 4px #b8ccf5;
}
.wire {
  position: absolute;
  left: calc(50% + 20px);
  top: 8px;
  width: calc(100% - 40px);
  height: 16px;
  pointer-events: none;
}
path {
  fill: none;
  stroke: #b8ccf5;
  stroke-width: 1.5;
  vector-effect: non-scaling-stroke;
}
.signal {
  stroke: var(--blue);
  stroke-dasharray: 17 88;
  stroke-width: 2.5;
  stroke-linecap: round;
}
.cue {
  border-left: 1px solid #dce7fc;
  padding-left: 18px;
  min-width: 0;
  overflow-wrap: anywhere;
}
.row,
.advice {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 10px;
}
.row {
  margin-bottom: 4px;
  color: var(--blue);
}
.advice > span {
  flex: 1 1 180px;
}
.undo {
  margin-left: auto;
  color: var(--muted);
  font-size: 12px;
}
.action {
  color: white;
  background: var(--blue);
  padding: 5px 12px;
  font-weight: 550;
}
.action:hover {
  background: var(--blue);
}
summary {
  background: #dce7fc;
  padding: 5px 10px;
  font-weight: 600;
}
details[open] {
  flex-basis: 100%;
}
details[open] summary {
  color: var(--blue);
}
@media (prefers-reduced-motion: no-preference) {
  .signal {
    animation: transmit 1.45s ease-in-out 2;
  }
  .advice {
    animation: appear 0.22s ease-out;
  }
  .mark {
    transition:
      box-shadow 0.25s,
      color 0.25s,
      background 0.25s;
  }
}
@keyframes transmit {
  from {
    stroke-dashoffset: 105;
  }
  to {
    stroke-dashoffset: 0;
  }
}
@keyframes appear {
  from {
    opacity: 0;
    transform: translateY(4px);
  }
  to {
    opacity: 1;
    transform: none;
  }
}
@container (max-width:850px) {
  .lesson-flow {
    grid-template-columns: minmax(0, 1fr);
    padding: 12px;
    gap: 9px;
  }
  .cue {
    border: 0;
    border-top: 1px solid #dce7fc;
    padding: 9px 0 0;
  }
}
@container (max-width:420px) {
  .tracks button {
    font-size: 12px;
  }
  .tracks strong {
    font-size: 11px;
  }
  .lesson-flow {
    padding-inline: 6px;
  }
  .cue {
    padding-inline: 5px;
  }
}
</style>
