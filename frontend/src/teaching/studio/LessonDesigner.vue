<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import { ElMessage } from 'element-plus'
import type { CourseResource } from '../api/resources'
import type { EditionSummary } from '../api/editions'
import type { KnowledgeNodeRecord, KnowledgeEdgeRecord } from '../api/knowledge'
import type { studio } from '../api/studio'
import { taskTypes, questions, attachments, type Draft, type Notebook } from './lesson'
import LessonSeed from './design/LessonSeed.vue'
import LessonFlow from './design/LessonFlow.vue'
import LessonWalkthrough from './design/LessonWalkthrough.vue'
import { lessonReview, type EditorTarget } from './design/lessonFlow'
import JoinLab from './JoinLab.vue'
import GoalMatrix from './design/GoalMatrix.vue'
import OralCard from './design/OralCard.vue'
import TransferPair from './design/TransferPair.vue'
import GroundedPreparation from './design/GroundedPreparation.vue'
import DraftSources from './design/DraftSources.vue'
import { usePromptCandidate } from './design/usePromptCandidate'
import { useDraftUndo } from './design/useDraftUndo'

const d = defineModel<Draft>({ required: true })
const props = defineProps<{
  nodes: KnowledgeNodeRecord[]
  edges: KnowledgeEdgeRecord[]
  files: CourseResource[]
  versions?: ReadonlyMap<number, EditionSummary>
  api: ReturnType<typeof studio>
  version: number
  revision: number
  memory: string
  book?: Notebook
}>()
defineEmits<{ archive: []; handoff: []; lecture: [topic: string]; retests: []; refreshSources: [] }>()
const editor = ref<HTMLElement>()
const walkthrough = ref<InstanceType<typeof LessonWalkthrough>>()
defineExpose({ walkthrough })
const references = ref<InstanceType<typeof GroundedPreparation>>()
function focusField(key: EditorTarget) {
  const field = editor.value?.querySelector<HTMLElement>('[data-focus="' + key + '"]')
  if (!field) return
  const control = field.matches('button')
    ? field
    : field.querySelector<HTMLElement>('input, textarea, button')
  control?.focus({ preventScroll: true })
  field.scrollIntoView?.({ block: 'center', behavior: 'instant' })
}
const preview = ref(false)
const reading = ref(false)
const selected = computed(() => props.nodes.filter((n) => d.value.knowledgeNodeIds.includes(n.id)))
const topic = computed(() => selected.value.map((n) => n.nodeName).join('、'))
const { includeMemory, candidate, pending, warning, choose, ask } = usePromptCandidate(props, d, topic)
const { apply: applyQuestion, undo: undoQuestion, available: canUndoQuestion } = useDraftUndo(props, d, 'probes')
const working = computed(() => reading.value || pending.value)
const prerequisites = computed(() => {
  const topics = new Set(d.value.knowledgeNodeIds)
  const before = new Set(
    props.edges
      .filter((e) => ['PREREQUISITE', 'PRECEDES'].includes(e.relationType) && topics.has(e.targetNodeId))
      .map((e) => e.sourceNodeId),
  )
  return props.nodes.filter((n) => !topics.has(n.id) && before.has(n.id))
})
const chosen = computed(() => props.files.filter((f) => d.value.resourceIds.includes(f.id)))
const flags = computed(() =>
  attachments(
    d.value.statement,
    chosen.value.map((f) => f.fileName),
  ),
)
const issues = computed(() => lessonReview(d.value, selected.value, chosen.value, props.version))
function appendPrompt(text: string) {
  const next = [d.value.probes, text].filter(Boolean).join('\n')
  if (next.length > 16000) {
    ElMessage.warning('追问超过 16,000 字，请精简后追加')
    return false
  }
  applyQuestion(next)
  void nextTick(() => focusField('probes'))
  return true
}
function appendQuestion() {
  if (appendPrompt(candidate.value)) choose('')
}
function revertQuestion() {
  undoQuestion()
  void nextTick(() => focusField('probes'))
}
async function read(event: Event) {
  const input = event.target as HTMLInputElement,
    file = input.files?.[0]
  input.value = ''
  if (!file) return
  const target = d.value
  reading.value = true
  try {
    const parts = (await props.api.instructions(file)).data
    if (target !== d.value) return ElMessage.warning('设计已切换，未追加指导书')
    const text = parts.map((p) => '【' + p.location + '】\n' + p.text).join('\n')
    if (d.value.statement.length + text.length + 1 > 16000)
      return ElMessage.warning('请截取与本任务相关的指导内容，合计不超过 16000 字')
    d.value.statement = [d.value.statement, text].filter(Boolean).join('\n')
  } finally {
    reading.value = false
  }
}
function blueprint() {
  return selected.value
    .map((n) => {
      const difficulty = n.difficulty || '基础'
      const activity = /综合|进阶/.test(difficulty) ? '独立变式，解释失败边界' : '预测输出，解释关键步骤'
      return [
        n.catalogNodeId ? '章节 #' + n.catalogNodeId : '待分章',
        n.nodeName,
        difficulty,
        activity + ' 1 题',
      ].join(' · ')
    })
    .join('\n')
}
</script>
<template>
  <LessonWalkthrough v-if="book" ref="walkthrough" :nodes="nodes" :version="version" :draft="d" :locked="working"
    @append="appendPrompt" @locate="focusField(d.graphVersion === version ? 'topics' : 'version')"
    @rehearse="$emit('lecture',$event)" />
  <LessonFlow
    v-if="book"
    :book="book"
    :nodes="nodes"
    :selected="selected"
    :files="files"
    :chosen="chosen"
    :flags="flags"
    :issues="issues"
    :version="version"
    @focus="focusField"
    @references="references?.search()"
    @review="$emit('retests')"
    @preview="preview = true"
  />
  <div class="split" ref="editor">
    <section class="sheet">
      <h2><span class="step">01</span>本次学习任务</h2>
      <el-form label-position="top">
        <el-form-item label="任务类型"
          ><el-radio-group v-model="d.type"
            ><el-radio-button v-for="(label, k) in taskTypes" :key="k" :value="k">{{
              label
            }}</el-radio-button></el-radio-group
          ></el-form-item
        >
        <el-form-item label="标题" data-focus="title"
          ><el-input v-model="d.title" placeholder="例　线路告警为什么少了两条" maxlength="120"
        /></el-form-item>
        <el-form-item label="关联知识点" required data-focus="topics">
          <el-select popper-class="teaching-options" :show-arrow="false"
            v-model="d.knowledgeNodeIds"
            multiple
            :multiple-limit="100"
            filterable
            placeholder="选择一个或多个已确认知识点"
          >
            <el-option v-for="n in nodes" :key="n.id" :label="n.nodeName" :value="n.id" />
          </el-select>
          <RouterLink v-if="!nodes.length" to="/teacher/knowledge-graph">先完善课程图谱</RouterLink>
        </el-form-item>
        <LessonSeed :nodes="nodes" :version="version" v-model="d" @lecture="$emit('lecture', $event)" />
        <div class="note warning" data-focus="version" v-if="d.graphVersion !== version">
          本次设计基于 V{{ d.graphVersion }}，当前为 V{{ version }}。请重新核对名称与前置关系。
          <el-button link @click="d.graphVersion = version">已核对，采用当前版本</el-button>
        </div>
        <p v-if="prerequisites.length">建议先回顾 {{ prerequisites.map((n) => n.nodeName).join('、') }}</p>
        <el-form-item label="完成后，学生能独立做什么（每行一个目标）" data-focus="goal"
          ><el-input
            type="textarea"
            maxlength="16000"
            :rows="2"
            v-model="d.goal"
            placeholder="解释双键连接的依据，构造一个只看行数无法识别的错误。"
        /></el-form-item>
        <div class="pair" data-focus="time">
          <el-form-item label="开放时间"
            ><el-date-picker popper-class="teaching-calendar"
              :value-on-clear="''"
              v-model="d.startAt"
              type="datetime"
              value-format="YYYY-MM-DDTHH:mm:ss"
              format="MM-DD HH:mm"
          /></el-form-item>
          <el-form-item label="截止时间"
            ><el-date-picker popper-class="teaching-calendar"
              :value-on-clear="''"
              v-model="d.dueAt"
              type="datetime"
              value-format="YYYY-MM-DDTHH:mm:ss"
              format="MM-DD HH:mm"
          /></el-form-item>
        </div>
        <el-form-item label="学生可见的要求" data-focus="statement">
          <el-input
            v-model="d.statement"
            type="textarea"
            :rows="6"
            maxlength="16000"
            placeholder="交代输入文件名、输出形式和验证方法。可追加指导书原文。"
          />
          <label class="import-file"
            >追加指导书内容<input
              type="file"
              :disabled="working"
              accept=".docx,.pptx,.pdf,.txt,.md"
              @change="read"
          /></label>
        </el-form-item>
        <el-form-item label="本班附件" data-focus="attachments"
          ><el-select popper-class="teaching-options" :show-arrow="false"
            v-model="d.resourceIds"
            multiple
            :multiple-limit="50"
            filterable
            placeholder="添加本班可见的资料"
          >
            <el-option
              v-for="f in files"
              :key="f.id"
              :label="f.resourceTitle + ' · ' + f.fileName"
              :value="f.id"
            /> </el-select
        ></el-form-item>
        <div class="note warning" v-if="flags.length">
          <strong>请核对指导书中的文件名</strong>
          <p v-for="(m, i) in flags.slice(0, 10)" :key="i">
            第 {{ m.index }} 行 · {{ m.file }} · {{ m.problem }}
          </p>
          <small>共 {{ flags.length }} 处。示例输出或由学生生成的文件可忽略。</small>
        </div>
        <el-form-item label="AI 使用约定" data-focus="policy"
          ><el-input type="textarea" v-model="d.aiPolicy"
        /></el-form-item>
      </el-form>
    </section>
    <div>
      <section class="sheet">
        <h2><span class="step">02</span>教师追问与独立验证</h2>
        <GroundedPreparation
          ref="references"
          v-model="d"
          :api="api.grounding"
          :version="version"
          :revision="revision"
          :active-count="selected.length"
          :files="files"
        />
        <p>先挑出一条能区分两种解法的追问。生成内容经你核对后才会进入设计。</p>
        <div class="tools">
          <el-button :disabled="!topic" @click="choose(questions(topic))">生成分层追问</el-button>
          <el-button :disabled="!topic" @click="choose(blueprint())">组卷建议</el-button>
          <el-button :loading="pending" :disabled="reading" @click="ask">AI 拟稿</el-button>
          <el-checkbox v-if="memory" v-model="includeMemory">带入本班偏好</el-checkbox>
        </div>
        <p v-if="warning" role="alert" class="note warning">{{ warning }}</p>
        <div v-if="candidate" class="note">
          {{ candidate }}
          <div class="tools">
            <el-button size="small" @click="appendQuestion">追加到追问</el-button
            ><el-button link @click="choose('')">丢弃</el-button>
          </div>
        </div>
        <el-button v-if="canUndoQuestion" link type="primary" @click="revertQuestion">撤销追加的追问</el-button>
        <div data-focus="probes">
          <el-input
            maxlength="16000"
            v-model="d.probes"
            type="textarea"
            :rows="7"
            style="margin: 12px 0"
            placeholder="教师专用。记录口试问题、边界测试和验收依据。"
          />
        </div>
        <DraftSources v-if="versions && api.grounding" v-model="d" :api="api.grounding" :version="version"
          :versions="versions" :files="files" :revision="revision" @refresh="$emit('refreshSources')" />
        <el-collapse v-if="d.plan" accordion>
          <el-collapse-item title="目标覆盖矩阵">
            <GoalMatrix
              v-model="d.plan.coverage"
              :goal="d.goal"
              :statement="d.statement"
              :probes="d.probes"
              :sources="[
                ...selected.map((n) => '知识点 · ' + n.nodeName),
                ...chosen.map((f) => '课件 · ' + f.resourceTitle + ' · ' + f.fileName),
              ]"
            />
          </el-collapse-item>
          <el-collapse-item title="90 秒自适应口试"
            ><OralCard v-model="d.plan.oral" :topics="selected.map((n) => n.nodeName)"
          /></el-collapse-item>
          <el-collapse-item title="逐隐提示与等目标迁移题对"
            ><TransferPair v-model="d.plan.transfer"
          /></el-collapse-item>
          <el-collapse-item title="反例实验　两份结果都是六行，哪里不同？"><JoinLab /></el-collapse-item>
        </el-collapse>
      </section>
      <section class="sheet">
        <h2><span class="step">03</span>交给任务中心</h2>
        <div class="note" :class="{ warning: issues.length }">
          {{
            issues.map((issue) => issue.message).join('。') ||
            '已完成本地检查，导出时将再次核验知识点、附件和权限。'
          }}
        </div>
        <div class="tools">
          <el-button @click="preview = true">学生视角</el-button>
          <el-button @click="$emit('archive')">归档并新建</el-button>
          <el-button type="primary" :disabled="!!issues.length" @click="$emit('handoff')"
            >核验并导出</el-button
          >
        </div>
        <p>导出包含教师追问，仅供任务中心对接。不会向学生发布。</p>
      </section>
    </div>
    <el-dialog v-model="preview" title="学生视角预览" fullscreen modal-class="studio-private">
      <section class="sheet" style="max-width: 820px; margin: 4vh auto">
        <h2>{{ d.title }}</h2>
        <p>
          {{ taskTypes[d.type] }}　{{
            d.startAt && d.dueAt
              ? d.startAt.replace('T', ' ') + ' 至 ' + d.dueAt.replace('T', ' ')
              : '开放时间待定'
          }}
        </p>
        <p>{{ topic }}</p>
        <div class="note">{{ d.goal }}</div>
        <p style="white-space: pre-wrap">{{ d.statement }}</p>
        <h3>AI 使用约定</h3>
        <p>{{ d.aiPolicy }}</p>
        <p v-for="f in chosen" :key="f.id">{{ f.resourceTitle }} · {{ f.fileName }}</p>
      </section>
    </el-dialog>
  </div>
</template>
<style scoped>
.step {
  display: inline-grid;
  place-items: center;
  font:
    600 13px/1 Arial,
    sans-serif;
  color: var(--blue);
  background: var(--soft);
  padding: 7px;
  border-radius: 7px;
  margin-right: 9px;
}
.sheet :deep(.el-form-item__label) {
  font-weight: 550;
  color: #394968;
}
.sheet :deep(.el-radio-group) {
  max-width: 100%;
}
@container (max-width:500px) {
  .sheet :deep(.el-radio-button__inner) {
    font-size: 12px;
    padding: 9px 8px;
  }
}
.import-file {
  color: var(--blue);
  cursor: pointer;
  font-size: 13px;
}
.import-file input {
  position: absolute;
  width: 1px;
  height: 1px;
  opacity: 0;
}
.import-file:focus-within {
  outline: 2px solid var(--blue);
}
</style>
