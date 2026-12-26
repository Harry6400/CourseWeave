<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { downloadJson, type EvidenceReport, type studio } from '../../api/studio'
import type { KnowledgeNodeRecord } from '../../api/knowledge'
import type { Notebook } from '../lesson'
import NextLesson from './NextLesson.vue'
import RecordBar from './RecordBar.vue'
import { inScope } from './nextLesson'

const props=defineProps<{
  book:Notebook; task:string; nodes:KnowledgeNodeRecord[]; api:ReturnType<typeof studio>
  version:number; revision:number; dirty:boolean
  busy?:boolean; classId?:number; courseId?:number; preferredNodeId?:number
}>()
const emit = defineEmits<{ design: [] }>()
const selected=ref<number>()
const report=ref<EvidenceReport>()
const loading=ref(false)
const error=ref('')
const designs=computed(()=>[props.book.draft,...props.book.designs].filter(d=>d.title===props.task))
const options=computed(()=>props.nodes.filter(n=>designs.value[0]?.knowledgeNodeIds.includes(n.id)))
const notice=computed(()=>{
  if(!props.task)return '先在上方选择一份作业，再核对本班的五项能力与复测证据。'
  if(props.dirty)return '请先保存本班记录，再生成汇总。'
  if(designs.value.length!==1)return '需要一份与观察记录同名的任务设计。若标题重复，请先核对。'
  if(designs.value[0]?.graphVersion!==props.version)return '图谱已更新，请先核对设计的知识点并保存。'
  if(!options.value.length)return '请在设计中关联已确认的知识点。'
  return ''
})
let request=0
function reset(){
  request++
  report.value=undefined
  error.value=''
  loading.value=false
}
watch([()=>props.task,()=>props.version,()=>props.revision,()=>props.dirty,()=>props.classId,()=>props.courseId,()=>props.book,()=>props.preferredNodeId],()=>{
  const preferred=options.value.find(n=>n.id===props.preferredNodeId)?.id
  selected.value=preferred ?? (options.value.length===1 ? options.value[0]?.id : undefined)
  reset()
},{immediate:true})
watch(selected,reset)
async function summarize(){
  if(!selected.value||notice.value||props.busy||loading.value)return
  reset()
  const id=request
  loading.value=true
  try{
    const result=await props.api.evidence(props.revision,props.task,selected.value)
    if(id!==request)return
    if (props.classId != null && props.courseId != null && !inScope(result.data, {
      courseId:props.courseId, classId:props.classId, revision:props.revision, task:props.task,
      graphVersion:props.version, knowledgeNodeId:selected.value,
      topic:options.value.find(n=>n.id===selected.value)?.nodeName ?? '',
    })) throw Error('班级或图谱已变化，请重新生成汇总。')
    report.value=result.data
  }catch(e){
    if(id===request)error.value=e instanceof Error?e.message:'暂时无法汇总，请核对记录后重试。'
  }finally{
    if(id===request)loading.value=false
  }
}
const cohorts=computed(()=>report.value ? [
  {label:'本次观察',...report.value.all},{label:'其中有 AI 帮助记录',...report.value.withAiHelp},
] : [])
</script>
<template>
  <h2>从课堂观察到独立复测</h2>
  <p>同一作业、同一知识点，每个代号取最近新增的一条观察。更正保留原顺序，仅匹配该条观察的复测。</p>
  <div v-if="notice" class="note">{{ notice }}</div>
  <div v-else class="tools">
    <el-select popper-class="teaching-options" :show-arrow="false" v-model="selected" aria-label="汇总知识点" placeholder="选择作业知识点" style="max-width:260px">
      <el-option v-for="n in options" :key="n.id" :label="n.nodeName" :value="n.id"/>
    </el-select>
    <el-button :disabled="!selected||busy" :loading="loading" type="primary" @click="summarize">生成本班汇总</el-button>
  </div>
  <div v-if="error" role="alert" class="note warning">{{ error }}</div>
  <template v-if="report">
    <h3>{{ report.task }} · {{ report.topic }}　{{ report.observations }} 条观察，覆盖 {{ report.all.people }} 人</h3>
    <NextLesson v-if="classId != null && courseId != null" :report="report" :api="api" :book="book" :nodes="nodes"
      :blocked="!!busy||!!notice" @design="emit('design')"/>
    <div class="duo section-rule">
      <div class="flow">
        <div><h3>五项课堂表现</h3><small>每一行按有有效观察的 {{ report.all.people }} 人统计，同一人可有多项练习需求。</small></div>
        <div class="dimension" v-for="d in report.dimensions" :key="d.name">
          <strong>{{ d.name }}</strong>
          <RecordBar :label="d.name" :parts="[['已展示',d.shown],['需练习',d.practice],['待核实',d.unknown]]"/>
        </div>
      </div>
      <div class="flow">
        <div><h3>独立复测</h3><small>仅在已核实的独立作答中计算通过比例。缺席和未答单列。</small></div>
        <div v-for="c in cohorts" :key="c.label" class="cohort">
          <strong>{{ c.label }} · {{ c.people }} 人</strong>
          <p v-if="c.passed+c.needsPractice">独立复测通过 {{ c.passed }} / {{ c.passed+c.needsPractice }} 人</p>
          <p v-else>暂无独立复测结论</p>
          <RecordBar v-if="c.people" :label="c.label+'的复测状态'" :parts="[['独立通过',c.passed],['独立需练习',c.needsPractice],['待核实',c.unverified],['其他',c.absent+c.blank+c.pending+c.notScheduled]]"/>
          <small>其他 · 缺席 {{ c.absent }}　未答 {{ c.blank }}　待复测 {{ c.pending }}　未安排 {{ c.notScheduled }}</small>
        </div>
      </div>
    </div>
    <p class="section-rule">仅把明确记录了 AI 解释报错、给出思路或提供代码的观察计入子集。不能据此推断依赖、作弊或 AI 的因果效果。</p>
    <p>导出仅含课程与班级编号、设计标题、知识点、版本和上方统计。请核对标题与小样本识别风险，仅用于授权联调。</p>
    <el-button @click="downloadJson('Python-证据汇总-'+report.classId,report)">导出评估组汇总 JSON</el-button>
  </template>
</template>
<style scoped>
.dimension{display:grid;grid-template-columns:6em minmax(0,1fr);gap:6px 10px}
.cohort+.cohort{border-top:1px solid var(--rule);padding-top:14px}
.cohort .records{margin:8px 0}
@container (max-width:430px){.dimension{grid-template-columns:1fr}}
</style>
