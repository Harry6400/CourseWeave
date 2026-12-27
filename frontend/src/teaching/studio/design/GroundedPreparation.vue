<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Search } from '@element-plus/icons-vue'
import type { Draft } from '../lesson'
import type { EvidenceSource, ProbeCitation } from '../../api/grounding'
import CitationReader from '../../resource/CitationReader.vue'
import { citation, formatNote, localQuestion } from './groundedNotes'
import { useGrounding, type PreparationScope } from './useGrounding'
import { useDraftUndo } from './useDraftUndo'

const props = defineProps<PreparationScope>()
const draft = defineModel<Draft>({ required: true })
const prompts = useDraftUndo(props, draft, 'probes')
const attachments = useDraftUndo(props, draft, 'resourceIds')
const undoActions = computed(() => [
  { label: '撤销追加的追问', edit: prompts },
  { label: '撤销关联的附件', edit: attachments },
].filter(action => action.edit.available.value))
const {
  open, confirming, busy, problem, blocked, result, selectionNote, selectedKeys, selected, generated,
  canGenerate, run, unavailable,
} = useGrounding(props, draft)

const reading = ref<string>()
const entry = ref<HTMLButtonElement>()
const content = ref<HTMLElement>()
function undo(revert: () => void) {
  revert()
  const target = open.value ? content.value : entry.value
  target?.focus()
}
watch([result, selected, confirming], () => { reading.value = undefined }, { flush: 'sync' })
function coordinates(source: EvidenceSource) {
  const { courseId, classId } = props.api
  const { version, revision, fragmentNumber: fragment, nodeId, resourceId: id } = source
  if (fragment == null || version == null || !Number.isSafeInteger(version) || version < 0 ||
      ![id, revision, courseId, classId, fragment, nodeId].every(n => Number.isSafeInteger(n) && n > 0)) return
  return { courseId, classId, graphVersion: props.version, nodeId, id, revision, version, fragment }
}

const suggestions = computed(() => selected.value.map((source, i) => ({
  source, request: coordinates(source), question: generated.value[i] ?? localQuestion(source),
})))
const current = computed(() => suggestions.value.find(s => s.source.key === reading.value))
const additions = computed(() => suggestions.value
  .map(({ source, request, question }) => ({ source, request, note: formatNote(source, question, !!generated.value.length) }))
  .filter(({ note }) => !draft.value.probes.includes(note)))
const nextProbes = computed(() => [draft.value.probes, ...additions.value.map(a => a.note)].filter(Boolean).join('\n\n'))
const nextCitations = computed(() => {
  const notes: ProbeCitation[] = [...(draft.value.citations ?? [])]
  for (const { source, request } of additions.value) {
    // Older service responses contain no coordinates. Leave those notes as plain text.
    if (!request) continue
    const { id: resourceId, revision, version, nodeId, fragment: fragmentNumber } = request
    const quote = source.quote
    if (!notes.some(c => c.resourceId === resourceId && c.revision === revision && c.version === version &&
      c.nodeId === nodeId && c.fragmentNumber === fragmentNumber && c.quote === quote))
      notes.push({ resourceId, revision, version, nodeId, fragmentNumber, quote })
  }
  return notes
})
const noteWarning = computed(() => {
  if (additions.value.some(({ request, source }) =>
    (!request && (source.version != null || source.fragmentNumber != null)) ||
    !source.quote?.trim() || source.quote.length > 512)) return '引文或出处不完整，请重新检索。'
  if (nextCitations.value.length > 100) return '每份设计最多保留 100 条追问出处，请减少勾选。'
  if (nextProbes.value.length > 16000) return '追加后追问超过 16,000 字，请减少勾选或精简原稿。'
  return ''
})
const resources = computed(() => [...new Set(selected.value.map(s => s.resourceId))]
  .filter(id => !draft.value.resourceIds.includes(id)))
const attachmentWarning = computed(() => {
  if (resources.value.some(id => !props.files.some(f => f.id === id))) return '请刷新本班资料清单后再关联附件。'
  if (resources.value.length + draft.value.resourceIds.length > 50) return '本班附件最多 50 份，请减少勾选。'
  return ''
})
function verify(apply: () => void) {
  // The initiating button becomes disabled while checking the selected passages.
  content.value?.focus({ preventScroll: true })
  return run({ apply })
}
function append() {
  if (busy.value || !additions.value.length || noteWarning.value) return
  return verify(() => {
    prompts.apply(nextProbes.value, nextCitations.value.length ? nextCitations.value : undefined)
    ElMessage.success('已追加至教师追问，核对后请保存本班记录')
  })
}
function attach() {
  if (busy.value || !resources.value.length || attachmentWarning.value) return
  return verify(() => {
    attachments.apply([...draft.value.resourceIds, ...resources.value])
    ElMessage.success('已在草稿中关联附件，请检查学生视角')
  })
}
defineExpose({ search: () => run('search') })
</script>

<template>
  <button ref="entry" type="button" class="entry" :disabled="!!blocked" aria-label="检索本班资料" @click="run('search')">
    <el-icon><Search /></el-icon>
    <span><b>从本班资料备课</b><small>{{ blocked || '用已确认的引文准备追问和变式' }}</small></span>
    <b>检索</b>
  </button>
  <template v-if="!open">
    <el-button v-for="action in undoActions" :key="action.label" link type="primary"
      @click="undo(action.edit.undo)">{{ action.label }}</el-button>
  </template>
  <el-dialog v-model="open" append-to-body destroy-on-close :close-on-click-modal="false"
    :title="confirming ? '核对即将发给模型的内容' : '从本班资料备课'"
    width="min(950px, 95vw)" top="5vh" class="cw-preparation">
    <div ref="content" class="content" tabindex="-1" role="group" aria-label="本班资料与追问">
      <p v-if="problem" class="warning" role="alert">{{ problem }}</p>
      <section v-if="confirming" class="review">
        <p>模型会收到下方教学目标及每段引文的知识点和原文。请检查个人信息及材料授权，发送可能产生模型费用。</p>
        <h3>教学目标</h3>
        <blockquote>{{ draft.goal }}</blockquote>
        <section v-for="(source, i) in selected" :key="source.key">
          <h3>{{ i + 1 }} · {{ source.topic }}</h3>
          <blockquote>{{ source.quote }}</blockquote>
        </section>
      </section>
      <p v-else-if="busy === 'search'" role="status">正在查找当前班级已确认的引文…</p>
      <template v-else-if="result">
        <p v-if="result.partial" class="warning">仅查到部分结果，未列出的知识点可能仍有资料。</p>
        <p v-if="!result.matches.length">本次检索没有找到本班可用的已确认引文。</p>
        <p v-else-if="selectionNote && !selected.length" class="warning" role="status">{{ selectionNote }}</p>
        <p v-if="result.uncovered.length" class="warning">
          本次未找到直接引文的知识点有 {{ result.uncovered.join('、') }}。
        </p>
        <p v-if="!result.matches.length || result.uncovered.length">
          可到<RouterLink to="/teacher/resources" @click="open=false">教学资源</RouterLink>核对班级可见范围，再确认材料片段与知识点的关联。
        </p>
        <div v-if="result.matches.length" class="columns">
          <section>
            <h3>已确认引文 <span>{{ selected.length }} / 4 已选</span></h3>
            <div class="scroll">
              <label v-for="s in result.matches" :key="s.key" :class="{ picked: selectedKeys.includes(s.key) }">
                <input data-teaching-field type="checkbox" v-model="selectedKeys" :value="s.key"
                  :disabled="!!busy || (selectedKeys.length >= 4 && !selectedKeys.includes(s.key))"/>
                <span>
                  <b>{{ s.topic }}</b><em>{{ s.role==='DIRECT' ? '本次选点' : '先修回顾' }}</em>
                  <small>{{ citation(s) }}</small>
                  <span class="quote">{{ s.quote }}</span>
                  <small>{{ s.reason }}</small>
                  <small v-if="s.key === result.suggestedKey && !selectionNote && selectedKeys.includes(s.key)">
                    {{ result.selectionNote }}
                  </small>
                </span>
              </label>
            </div>
          </section>
          <section>
            <h3>{{ generated.length ? 'AI 拟稿 · 请逐项核对' : '本地追问建议' }}
              <el-button v-if="generated.length" link :disabled="!!busy" @click="generated=[]">改用本地建议</el-button>
            </h3>
            <div class="scroll">
              <p v-if="!selected.length">请勾选一至四段引文。</p>
              <article v-for="{source,question,request} in suggestions" :key="source.key">
                <b>{{ source.topic }}</b>
                <small>{{ citation(source) }}</small>
                <el-button v-if="request" link type="primary" :disabled="!!busy" @click="reading = source.key">核对上下文</el-button>
                <p>{{ question.prompt }}</p>
                <p><b>核对</b>　{{ question.expected }}</p>
                <p><b>变式</b>　{{ question.variation }}</p>
              </article>
            </div>
          </section>
        </div>
      </template>
    </div>
    <template #footer>
      <div v-if="!confirming && undoActions.length" class="controls">
        <el-button v-for="action in undoActions" :key="action.label" link type="primary" :disabled="!!busy"
          @click="undo(action.edit.undo)">{{ action.label }}</el-button>
      </div>
      <div class="controls" v-if="confirming">
        <el-button :disabled="!!busy" @click="confirming=false">返回选择</el-button>
        <el-button type="primary" :loading="busy==='generate'" :disabled="!canGenerate" @click="run('generate')">
          确认发送并拟稿
        </el-button>
      </div>
      <template v-else-if="result?.matches.length">
        <p class="warning" v-if="attachmentWarning">{{ attachmentWarning }}</p>
        <p class="warning" v-if="noteWarning">{{ noteWarning }}</p>
        <div class="controls">
          <span class="status" aria-live="polite">
            <template v-if="busy==='verify'">正在复核本班引文及资料版本…</template>
            <template v-else>{{ !result.modelReady ? '未配置模型，可使用本地建议' : !draft.goal.trim() ? '填写教学目标后可选用模型' : '只在确认后发送给模型' }}</template>
          </span>
          <el-button v-if="result.modelReady" :disabled="!canGenerate" @click="confirming=true">用 AI 拟稿</el-button>
          <el-button :disabled="!!busy || !resources.length || !!attachmentWarning" @click="attach">
            {{ selected.length && !resources.length ? '已关联附件' : '关联本班附件' }}
          </el-button>
          <el-button type="primary" :disabled="!!busy || !additions.length || !!noteWarning" @click="append">
            {{ selected.length && !additions.length ? '已加入教师追问' : '追加到教师追问' }}
          </el-button>
        </div>
      </template>
      <el-button v-else-if="!busy" @click="run('search')">重新检索</el-button>
    </template>
  </el-dialog>
  <CitationReader v-if="current?.request" :request="current.request" :expected-quote="current.source.quote"
    return-label="返回备课" @close="reading = undefined" @unavailable="unavailable" />
</template>

<style scoped>
.entry, .controls, h3 { display:flex; align-items:center; gap:10px; flex-wrap:wrap }
.entry { width:100%; padding:10px 13px; margin:0 0 12px; text-align:left; border:1px solid #b8ccf5;
  border-radius:9px; background:var(--soft); color:var(--blue); font-size:14px }
.entry:hover:not(:disabled) { border-color:var(--blue) }
.entry:disabled { cursor:default; color:var(--blue) }
.entry .el-icon { font-size:19px }
.entry span { flex:1; min-width:120px }
.entry small, small { display:block; margin-top:3px; color:var(--muted); font-size:12px; line-height:1.55 }
:global(.el-dialog.cw-preparation) {
  border-radius:13px; padding:20px }
.cw-preparation .content, .review, .columns, .controls, .warning { overflow-wrap:anywhere; text-align:left }
.content { max-height:60vh; overflow:auto; color:var(--ink); line-height:1.65 }
.columns { display:grid; grid-template-columns:minmax(0, 1fr) minmax(0,1fr); gap:18px }
h3 { color:var(--ink); font-size:15px; justify-content:space-between; margin:10px 0 }
h3 span, .status { color:var(--muted); font-size:13px; font-weight:400 }
.scroll { max-height:44vh; overflow:auto; padding-right:4px; scrollbar-width:thin }
label, article { margin-bottom:9px; border-radius:9px; padding:12px; background:var(--wash) }
label { display:flex; gap:10px; border:1px solid var(--line); cursor:pointer; background:#fff }
label.picked { background:var(--soft); border-color:#486fd0 }
label:has(input:disabled) { background:var(--wash); cursor:default }
input { margin:4px 0; width:16px; height:16px; accent-color:var(--blue); flex:none }
em { font-style:normal; color:var(--blue); margin-left:8px; font-size:12px }
.quote, blockquote, article p { display:block; white-space:pre-wrap; margin:7px 0 }
blockquote { padding:12px; border-left:3px solid #486fd0; background:var(--wash) }
article b, a { color:var(--blue) }
p { margin:6px 0 }
.warning { color:#915014; background:#fff6e4; border-radius:6px; padding:6px 10px; font-size:13px }
.controls { justify-content:flex-end }
.controls .el-button { margin:0 }
.status { margin-right:auto }
@media (max-width:720px) {
  .columns { grid-template-columns:100%; gap:4px }
  .scroll { max-height:32vh }
  .status { width:100% }
  .controls { gap:6px }
  .controls .el-button { padding:0 9px; font-size:13px }
}
</style>
