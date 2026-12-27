<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessageBox } from 'element-plus'
import { assistant, moment, stages, problem, type Header, type Outcome, type Observation } from './api'
import { nextLesson, makeRetest } from './followup'
import type { KnowledgeNodeRecord } from '../api/knowledge'
const props = defineProps<{ head: Header; nodes: Pick<KnowledgeNodeRecord,'id'|'nodeName'>[]; ids: number[]; canPrepare:boolean }>()
const emit = defineEmits<{ received: [has: boolean]; retest: [value: ReturnType<typeof makeRetest>] }>()
const rows = ref<Observation[]>([])
const error = ref(''), busy = ref(false), message = ref('')
const form = ref<Outcome>()
const open = ref(false)
const sample = ref('')
let turn = 0
function blank(): Outcome {
  const h = props.head, recent = rows.value[0]?.outcome
  return {
    courseId:h.courseId, classId:h.classId, draftRevision:h.revision, graphVersion:h.graphVersion, referenceId:h.referenceId!,
    knowledgeNodeId:props.ids[0]!, externalTaskId:recent?.externalTaskId || '', taskVersion:recent?.taskVersion || '',
    stage:recent?'INDEPENDENT':'OBSERVED',roundId:'',enrolled:recent?.enrolled || 0,responded:0,assessed:0,correct:0,
    missedUnmatched:0,missedRepeat:0,action:'',
  }
}
const metricLabels = {
  enrolled:'应答总人数', responded:'已作答', assessed:'能判断', correct:'答对',
  missedUnmatched:'漏保留未匹配行', missedRepeat:'漏重复匹配',
}
const invalid = computed(() => {
  const o=form.value
  if (!o) return ''
  if (![o.externalTaskId,o.taskVersion,o.roundId].every(k => /^[A-Za-z0-9._:-]{1,80}$/.test(k))) return '任务、版次和轮次请使用字母、数字、点、短线、冒号或下划线'
  if (!(Object.keys(metricLabels) as Array<keyof typeof metricLabels>).every(k=>Number.isSafeInteger(o[k]) && o[k]>=0) ||
      !o.enrolled || o.responded>o.enrolled || o.assessed>o.responded || o.correct+o.missedRepeat+o.missedUnmatched>o.assessed)
    return '人数不一致，按主要表现互斥计数。不确定的答卷只计入已作答。'
  return ''
})
function point(id: number) { return props.nodes.find(n=>n.id===id)?.nodeName || '历史点 #' + id }
const lessons=computed(()=>rows.value.map(r=>({...r,plan:nextLesson(r.outcome,point(r.outcome.knowledgeNodeId))})))
function prepare(o:Outcome) {
  if(!props.canPrepare || !props.ids.includes(o.knowledgeNodeId)) return
  try { emit('retest',makeRetest(o,props.head,point(o.knowledgeNodeId))) }
  catch(e){ error.value=problem(e) }
}
function paste() {
  error.value = ''
  try {
    const value = JSON.parse(sample.value) as Outcome
    const expected = blank()
    if (!value || Object.keys(value).some(k=>!Object.hasOwn(expected,k)) ||
        Object.keys(expected).some(k=>typeof value[k as keyof Outcome]!==typeof expected[k as keyof Outcome]) ||
        value.courseId!==expected.courseId || value.classId!==expected.classId || value.graphVersion!==expected.graphVersion ||
        value.referenceId!==expected.referenceId || value.draftRevision!==expected.draftRevision ||
        !props.ids.includes(value.knowledgeNodeId) || !Object.hasOwn(stages,value.stage))
      throw Error()
    form.value = value
    sample.value = ''
  } catch { error.value = '回执字段不完整、引用不匹配或含额外字段，请对照本版交接包。' }
}
async function fetchRows() {
  const id = ++turn
  busy.value = true
  error.value = ''
  try {
    const value = await assistant(props.head.courseId).observations(props.head.id)
    if(id!==turn) return
    rows.value = value
    emit('received', !!value.length)
    form.value = blank()
  } catch(e) { if(id===turn) error.value=problem(e) }
  finally { if(id===turn) busy.value=false }
}
async function send() {
  if (busy.value || !form.value || invalid.value) return
  const snapshot = { ...form.value }
  const id = ++turn
  try {
    await ElMessageBox.confirm('确认本次为 '+stages[snapshot.stage]+'，任务 '+snapshot.externalTaskId+'、版本 '+snapshot.taskVersion+
      '、轮次 '+snapshot.roundId+'。保存后保留这版设计，后续更改需另建变式。','核对汇总记录',
      {confirmButtonText:'记录汇总',cancelButtonText:'继续核对'})
  } catch { return }
  if (id!==turn) return
  busy.value = true
  error.value = message.value = ''
  try {
    const receipt = await assistant(snapshot.courseId).observe(props.head.id,snapshot)
    if (id!==turn) return
    await fetchRows()
    if (rows.value.some(item=>item.id===receipt.id)) {
      open.value=false
      message.value = '已回读第 '+receipt.id+' 条记录'
    } else error.value='暂时没有查到这条回执，请刷新核实。'
  } catch(e) { if (id===turn) error.value=problem(e) }
  finally { if (id===turn) busy.value=false }
}
watch(() => props.head.id, () => {
  open.value=false
  rows.value=[]
  message.value=sample.value=''
  void fetchRows()
},{immediate:true})
onBeforeUnmount(()=>turn++)
</script>
<template>
  <section aria-label="诊断与独立复测" class="review-section">
    <div class="ws-title">
      <h3>诊断与独立复测</h3>
      <div class="ws-actions">
        <button class="ws-link" v-if="!open" :disabled="busy" @click="fetchRows()">刷新</button>
        <el-button v-if="head.state==='APPROVED'" size="small" :disabled="busy || !form" @click="open=!open">
          {{ open?'收起录入':'核对一轮回执' }}
        </el-button>
      </div>
    </div>
    <p v-if="error" role="alert" class="ws-warn">{{ error }}</p>
    <small role="status" v-if="message">{{ message }}</small>
    <div v-if="open && form" class="ws-inset">
      <p>仅登记经核实的班级汇总，未从评估组同步。第一次登记会绑定任务和版次，后续换轮次记录。禁止填写学生身份或原答。</p>
      <details class="ws-details">
        <summary>粘贴汇总回执 JSON</summary>
        <el-input v-model="sample" type="textarea" :rows="3" maxlength="5000" aria-label="回执 JSON"/>
        <el-button :disabled="!sample.trim()" @click="paste">检查并填入</el-button>
      </details>
      <div class="ws-grid">
        <label>外部任务编号<el-input v-model="form.externalTaskId" :disabled="!!rows.length" maxlength="80"/></label>
        <label>任务版次<el-input v-model="form.taskVersion" :disabled="!!rows.length" maxlength="80"/></label>
        <label>本轮编号<el-input v-model="form.roundId" maxlength="80"/></label>
        <label>作答条件<select v-model="form.stage"><option v-for="(text,k) in stages" :value="k" :key="k">{{ text }}</option></select></label>
      </div>
      <label>对应知识点<select v-model="form.knowledgeNodeId"><option v-for="id in ids" :key="id" :value="id">{{ point(id) }}</option></select></label>
      <div class="ws-grid counts">
        <label v-for="(label,k) in metricLabels" :key="k">{{ label }}
          <el-input-number v-model="form[k]" :precision="0" :min="0" :max="100000" :value-on-clear="0" controls-position="right" />
        </label>
      </div>
      <small>两类遗漏用于多表匹配题。其他主题可保留两项为零，再记录观察和教学处理。</small>
      <label>教师处理<el-input v-model="form.action" type="textarea" maxlength="500" :rows="2"/></label>
      <div class="ws-actions">
        <el-button :disabled="!!invalid || busy" @click="send" type="primary">核对后保存</el-button>
        <span v-if="invalid" class="amber">{{ invalid }}</span>
        <span v-else>未答 {{ form.enrolled-form.responded }} 人，暂不能判断 {{ form.responded-form.assessed }} 人</span>
      </div>
    </div>
    <p class="ws-help" v-if="!rows.length && !busy && !error">尚未收到汇总，暂时无法判断学生表现。</p>
    <template v-if="rows.length">
      <small>任务 {{ rows[0]!.outcome.externalTaskId }} · {{ rows[0]!.outcome.taskVersion }} · 最近 {{ rows.length }} 条记录。不同情境、提示和分母请分开解释。</small>
      <article v-for="{id,outcome:o,unanswered,undecided,other,suggestion,receivedAt,plan} in lessons" :key="id">
        <div class="ws-title">
          <b>{{ stages[o.stage] }} · {{ o.roundId }}</b>
          <small>{{ point(o.knowledgeNodeId) }} · {{ moment(receivedAt) }}</small>
        </div>
        <div class="metrics">
          <strong>答对 {{ o.correct }} / {{ o.assessed }} 人可判断</strong><span>作答 {{ o.responded }} / {{ o.enrolled }}</span>
          <span>未答 {{ unanswered }}</span><span>未判断 {{ undecided }}</span>
        </div>
        <p v-if="o.missedUnmatched+o.missedRepeat">漏保留 {{ o.missedUnmatched }} · 漏重复匹配 {{ o.missedRepeat }} · 其他错误 {{ other }}</p>
        <p v-if="o.missedUnmatched+o.missedRepeat || !o.assessed || o.correct===o.assessed" class="advice">{{ suggestion }}</p>
        <p v-else class="advice">有 {{ other }} 份可判断的作答仍有错误，请回查具体表现再决定补讲内容。</p>
        <p v-if="o.action">{{ o.action }}</p>
        <details class="ws-details">
          <summary>用十分钟再核对 · {{ stages[o.stage] }} {{ o.roundId }}</summary>
          <p><b>前 2 分钟</b>　{{ plan.opening }}</p>
          <p><b>随后 3 分钟</b>　{{ plan.prompt }}</p>
          <p><b>最后 5 分钟</b>　{{ plan.check }}</p>
          <small>{{ plan.rule }} 未回应者单独补测。</small>
          <div class="ws-actions" v-if="plan.isJoin && canPrepare && head.state==='APPROVED'">
            <el-button size="small" @click="prepare(o)" :disabled="busy || open">预览两题变式</el-button>
            <small>复用本轮知识点，先核对题源，不自动保存。</small>
          </div>
        </details>
      </article>
    </template>
  </section>
</template>
<style scoped>
article { padding-block:10px; border-bottom:1px solid var(--line); font-size:13px; line-height:1.65 }
article p { margin:7px 0;overflow-wrap:anywhere }
.metrics { display:flex; gap:12px; align-items:baseline; flex-wrap:wrap; color:var(--muted) }
.metrics strong { color:var(--ink); font-size:15px }
.advice { color:#14695e; background:#eaf7f4; border-radius:6px; padding:8px 10px }
.counts { grid-template-columns:repeat(3,minmax(0,1fr)) }
.counts :deep(.el-input-number){width:100%}
@container (max-width:520px){.counts{grid-template-columns:repeat(2,minmax(0,1fr))}}
</style>
