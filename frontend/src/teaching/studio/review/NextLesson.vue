<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ArrowRight } from '@element-plus/icons-vue'
import type { EvidenceReport, studio } from '../../api/studio'
import type { KnowledgeNodeRecord } from '../../api/knowledge'
import type { Notebook } from '../lesson'
import { additions, inScope, nextLesson } from './nextLesson'

const props = defineProps<{
  report: EvidenceReport
  api: ReturnType<typeof studio>
  book: Notebook
  nodes: KnowledgeNodeRecord[]
  blocked: boolean
}>()
const emit = defineEmits<{ design: [] }>()
const plan = computed(() => nextLesson(props.report))
const changes = computed(() => plan.value && additions(props.book.draft, props.report.knowledgeNodeId, plan.value))
const problem = computed(() => {
  const { draft, designs } = props.book
  if (draft.graphVersion !== props.report.graphVersion)
    return '请先在任务设计中核对当前草稿的图谱版本。'
  if (draft.title.trim() && designs.some(d => d.title.trim() === draft.title.trim()))
    return '草稿与归档设计重名，请先核对标题。'
  const available = new Set(props.nodes.filter(n => n.status === 'CONFIRMED').map(n => n.id))
  if (changes.value?.patch.knowledgeNodeIds.some(id => !available.has(id)))
    return '当前草稿有失效的知识点，请先重新选点。'
  return changes.value?.problem
})
const open = ref(false)
const checking = ref(false)
const error = ref('')
let generation = 0
function clear() {
  generation++
  checking.value = false
  open.value = false
  error.value = ''
}
watch([()=>props.book, ()=>props.book.draft, ()=>props.blocked, ()=>props.report], clear)
onBeforeUnmount(clear)

async function apply() {
  if (!open.value || props.blocked || problem.value || checking.value || !changes.value) return
  checking.value = true
  error.value = ''
  const request = ++generation
  const {report, book} = props
  const draft = book.draft
  const preview = changes.value
  try {
    // Verify the persisted revision and graph again before modifying the local editor.
    const {data} = await props.api.evidence(report.revision, report.task, report.knowledgeNodeId)
    if (request !== generation) return
    const latest = nextLesson(data)
    if (!inScope(data, report) || !latest || latest.goal !== plan.value?.goal ||
        latest.reason !== plan.value.reason || props.blocked || problem.value ||
        draft !== props.book.draft || preview !== changes.value) {
      error.value = '班级、证据或草稿有变化，请重新生成本班汇总。'
      return
    }
    Object.assign(draft, preview.patch)
    ElMessage.success('已追加到任务设计，核对后再保存本班记录。')
    emit('design')
  } catch {
    if (request === generation) error.value = '无法核实最新记录，草稿未改动。请重新生成汇总后再试。'
  } finally {
    if (request === generation) checking.value = false
  }
}
</script>

<template>
  <section v-if="plan && changes" class="next" aria-label="下一课建议">
    <div class="decision">
      <span>下一课建议</span>
      <strong>{{ plan.action }}</strong>
      <el-button type="primary" link :aria-expanded="open" :disabled="checking" @click="open=!open">
        {{ open ? '收起' : '预览备课内容' }}<el-icon :class="{ expanded:open }"><ArrowRight/></el-icon>
      </el-button>
    </div>
    <p>{{ plan.reason }}</p>
    <div class="meter">
      <progress aria-label="独立复测核实人数" :value="plan.verified" :max="report.all.people"/>
      独立复测已核实 {{ plan.verified }} / {{ report.all.people }} 人
    </div>
    <div v-if="open" class="preview">
      <strong>本班 #{{ report.classId }} · 追加到「{{ book.draft.title || '未命名草稿' }}」</strong>
      <p>保留原内容。{{ changes.addTopic ? '将关联' : '已关联' }}「{{ report.topic }}」。仅修改编辑区。</p>
      <b>学习目标{{ changes.addGoal?'':' · 已有' }}</b>
      <p>{{ plan.goal }}</p>
      <b>教师追问与复测{{ changes.addProbe?'':' · 已有' }}</b>
      <pre>{{ plan.probes }}</pre>
      <p v-if="problem || error" role="alert">{{ problem || error }}</p>
      <el-button type="primary" :loading="checking" :disabled="blocked || !!problem" @click="apply">
        确认追加，返回任务设计
      </el-button>
    </div>
  </section>
</template>
<style scoped>
.next{border:1px solid #b8ccf5;border-radius:10px;padding:14px 16px;background:var(--wash);margin:14px 0;font-size:14px}
.decision,.meter{display:flex;align-items:center;flex-wrap:wrap;gap:6px 12px}
.decision span{font-size:12px;font-weight:600;padding:3px 7px;background:#dce7fc;color:var(--blue);border-radius:5px}
.decision button{margin-left:auto;color:var(--blue)}
.expanded{transform:rotate(90deg)}
.meter{color:#394968;font-size:12px}
progress{width:min(150px,100%);height:10px;accent-color:var(--blue)}
.preview{padding-top:13px;margin-top:14px;border-top:1px solid #dce7fc}
.preview b{display:block;margin-top:12px;font-size:13px;color:var(--blue)}
pre{overflow-wrap:anywhere;white-space:pre-wrap;font-size:13px;line-height:1.7;background:#fff;color:#394968;padding:10px 12px;border-radius:8px}
.preview [role="alert"]{color:#905412}
</style>
