<script setup lang="ts">
import { ref,computed,onMounted,watch } from 'vue'
import { editPractice } from '../../stores/practiceDraft'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Document, Refresh } from '@element-plus/icons-vue'
import { useCourseKnowledge } from '../../stores/knowledgeHub'
import { semesterClasses,teaching } from '../../stores/teaching'
import { getQuestions, type QuestionDto } from '../../api/questions'
import { assistant,get,post } from '../../api/teaching'
interface Item{estimatedMinutes?:number;type:string;stem:string;answer:string;options:string[];analysis:string;points:number;source:string;selected:boolean;knowledgeNodeIds:number[]}
interface Proposal{knowledgeNodeIds?:number[];taskType?:string;title:string;classId:number;graphVersion:number;kind:string;minutes?:number;questions:Item[];description?:string;probe:string;aiPolicy:string;sources?:{source:string;location:string;text:string}[]}
interface Plan{id?:number;requestId:string;proposal:Proposal}
const props=defineProps<{room:number;}>()
const route=useRoute()
const batch=ref(typeof route.query.batch==='string'&&/^[0-9a-f]{64}$/.test(route.query.batch)?route.query.batch:'')
const {confirmed,knowledgeNames}=useCourseKnowledge()
const title=ref('随堂小测'),topic=ref<number>(),count=ref(2),minutes=ref(15),total=ref(10)
const targets=ref([props.room]),answers=ref(false),plan=ref<Plan[]>([]),history=ref<Plan[]>([]),receipt=ref<number[]>([])
const busy=ref(false),message=ref(''),tab=ref(0)
const rooms=computed(()=>semesterClasses.value.filter(c=>c.status==='OPEN'))
const roomName=(id:number)=>teaching.classes.find(c=>c.id===id)?.className||'教学班 '+id

const saved=ref<Record<string,number>>({})
const picked=(p:Proposal)=>p.questions?.filter(q=>q.selected)||[]
function estimated(p:Proposal){
  const rows=picked(p)
  return rows.length&&rows.every(q=>q.estimatedMinutes)?rows.reduce((sum,q)=>sum+(q.estimatedMinutes||0),0):null
}
const duplicates=computed(()=>{
  const stems=plan.value.flatMap(p=>picked(p.proposal).map(q=>q.stem.trim()))
  return stems.length-new Set(stems).size
})
function parse(raw:string){try{return JSON.parse(raw)}catch{return raw}}
function make(q:QuestionDto,pts:number):Item{
  const options=parse(q.optionsJson||'[]')
  const answer=parse(q.answerJson)
  return {type:q.questionType,stem:q.stem,answer:Array.isArray(answer)&&q.questionType==='MULTIPLE'?answer.join(''):typeof answer==='string'?answer:JSON.stringify(answer),analysis:q.analysis||'',points:pts,options:Array.isArray(options)?options:[],selected:true,source:'题库 #'+q.id,knowledgeNodeIds:q.validKnowledgeNodeIds||[]}
}
function show(list:Plan[],ids:number[]=[],key=''){
  batch.value=key;plan.value=list;answers.value=false;receipt.value=ids;tab.value=0;message.value=''
}
async function generate(){
  if(busy.value)return
  if(!targets.value.length||!title.value.trim()||!count.value||!(total.value>=count.value)||!minutes.value)return ElMessage.warning('请核对班级、标题、题数、分值和时长')
  busy.value=true;show([])
  try{
    const version=await get<number>(assistant+'/version')
    const used=new Set<string>(),result:Plan[]=[]
    for(const room of targets.value){
      const pool:QuestionDto[]=[]
      for(let page=1;page<=20;page++){
        const r=(await getQuestions({classId:room,page,pageSize:100,knowledgeNodeIds:topic.value?String(topic.value):undefined})).data
        pool.push(...r.records)
        if(!r.records.length||pool.length>=r.total)break
      }
      const eligible=pool.filter(q=>q.status==='PUBLISHED'&&q.answerJson&&q.validKnowledgeNodeIds?.length&&!q.invalidKnowledgeNodeIds?.length&&['SHORT','SINGLE','MULTIPLE','FILL','JUDGE'].includes(q.questionType)&&(!topic.value||q.validKnowledgeNodeIds.includes(topic.value)))
      const distinct=[...new Map(eligible.map(q=>[q.stem.trim(),q])).values()]
      distinct.sort((a,b)=>Number(used.has(a.stem.trim()))-Number(used.has(b.stem.trim())) || (a.usageCount??0)-(b.usageCount??0) || a.id-b.id)
      if(distinct.length<count.value){message.value=roomName(room)+'仅找到 '+distinct.length+' 道可用题，请调整范围';return}
      const chosen=distinct.slice(0,count.value)
      chosen.forEach(q=>used.add(q.stem.trim()))
      const requestId='web-'+crypto.randomUUID()
      const questions=chosen.map((q,i)=>make(q,Math.floor(total.value/count.value)+(i<total.value%count.value?1:0)))
      result.push({requestId,proposal:{kind:'PAPER',classId:room,graphVersion:version,title:title.value.trim(),minutes:minutes.value,questions,aiPolicy:'先独立作答，再使用工具核对。',probe:'改变一个输入条件，独立解释输出的变化。'}})
    }
    show(result)
  }finally{busy.value=false}
}
async function refresh(){
  history.value=await get<Plan[]>(assistant+'/reviews')
}
async function approve(){
  busy.value=true
  try{
    const r=await post<{draftIds:number[]}>(batch.value?assistant+'/previews/'+batch.value+'/confirm':assistant+'/review',batch.value?{}:plan.value)
    receipt.value=r.draftIds
    ElMessage.success('已送审，尚未发布给学生')
    await refresh()
  }finally{busy.value=false}
}
async function toBank(row:Plan,index:number){
  const id=receipt.value[index]
  if(!id||busy.value||saved.value[row.requestId])return
  const added=picked(row.proposal).filter(q=>!/^题库 #[0-9]{1,18}$/.test(q.source)).length
  if(added&&!await ElMessageBox.confirm('将向本课题库新增 '+added+' 道题，并创建试卷草稿。学生暂不可见。','确认入库').then(()=>true,()=>false))return
  busy.value=true
  try{
    const result=await post<{paperId:number}>(assistant+'/reviews/'+id+'/paper',{})
    saved.value[row.requestId]=result.paperId
    ElMessage.success('试卷草稿 #'+result.paperId+' 可在题库组卷中查看')
  }finally{busy.value=false}
}
watch([title,count,total,minutes,topic,targets],()=>{if(!batch.value&&plan.value.length&&!receipt.value.length)show([])},{deep:true})
onMounted(async()=>{
  await refresh()
  if(batch.value){
    try{show(await get<Plan[]>(assistant+'/previews/'+batch.value),[],batch.value)}
    catch{message.value='预览不可用，请核对登录账号、授权和图谱版本。'}
  }
})
</script>
<template>
  <section class="desk">
    <header><b>{{batch?'外部助手送来的备课方案':'分班组卷'}}</b><el-button v-if="batch" @click="show([]);$router.replace({path:$route.path,query:{tab:'review'}})">返回自主组卷</el-button><el-button link type="primary" @click="$router.push('/teacher/api-keys')">管理 API 密钥</el-button></header>
    <el-form v-if="!batch" label-position="top" :disabled="busy" class="fields">
      <el-form-item label="测验名称"><el-input v-model="title" maxlength="105"/></el-form-item>
      <el-form-item label="教学班"><el-select v-model="targets" multiple collapse-tags collapse-tags-tooltip><el-option v-for="r in rooms" :key="r.id" :value="r.id" :label="r.className"/></el-select></el-form-item>
      <el-form-item label="知识点"><el-select v-model="topic" filterable clearable placeholder="全部知识点"><el-option v-for="n in confirmed" :key="n.id" :value="n.id" :label="n.nodeName"/></el-select></el-form-item>
      <el-form-item label="题数"><el-input-number v-model="count" :min="1" :max="30" :precision="0" controls-position="right"/></el-form-item>
      <el-form-item label="总分"><el-input-number v-model="total" :min="count" :max="300" :precision="0" controls-position="right"/></el-form-item>
      <el-form-item label="时限（分钟）"><el-input-number v-model="minutes" :min="1" :max="300" :precision="0" controls-position="right"/></el-form-item>
      <el-form-item><el-button type="primary" :icon="Refresh" @click="generate">生成预览</el-button></el-form-item>
    </el-form>
    <el-alert v-if="message" type="warning" :title="message"/>
    <template v-if="plan.length">
      <header><b>{{batch?'外部助手预览':'整卷核对'}} · {{plan.length}} 份<span v-if="plan.length>1"> · 重复 {{duplicates}} 题次</span></b>
        <el-radio-group v-if="plan.some(p=>p.proposal.kind==='PAPER')" v-model="answers"><el-radio-button :value="false">看题面</el-radio-button><el-radio-button :value="true">核对答案</el-radio-button></el-radio-group>
      </header>
      <div class="switcher" :class="{show:plan.length>2}"><el-radio-group v-model="tab"><el-radio-button v-for="(r,i) in plan" :key="r.requestId" :value="i">{{roomName(r.proposal.classId)}}</el-radio-button></el-radio-group></div>
      <div class="papers" :class="{pair:plan.length===2}">
        <article v-for="(r,i) in plan" :key="r.requestId" :class="{other:i!==tab}" v-show="plan.length<=2||tab===i">
          <small>{{roomName(r.proposal.classId)}}</small>
          <h3>{{r.proposal.title}}</h3>
          <p v-if="r.proposal.kind==='TASK'">补练 · {{knowledgeNames(r.proposal.knowledgeNodeIds||[]).join('、')}}</p>
          <p v-if="r.proposal.minutes&&r.proposal.kind==='PAPER'">{{picked(r.proposal).length}} 题　{{picked(r.proposal).reduce((s,q)=>s+q.points,0)}} 分　限时 {{r.proposal.minutes}} 分钟<span v-if="estimated(r.proposal)">　预计 {{estimated(r.proposal)}} 分钟</span></p>
          <p v-if="r.proposal.description">{{r.proposal.description}}</p>
          <div v-for="src in r.proposal.sources" :key="src.source+src.location"><small>{{src.source}} · {{src.location}}</small><p>{{src.text}}</p></div>
          <div class="question" v-for="(q,j) in picked(r.proposal)" :key="j">
            <p><strong>{{j+1}}.</strong> {{q.stem}} <small>（{{q.points}} 分）</small></p>
            <p v-for="(opt,k) in q.options" :key="k">{{String.fromCharCode(65+k)}}. {{opt}}</p>
            <div class="answer" v-if="answers"><b>答案　{{q.answer}}</b><p>{{q.analysis}}</p><small>{{q.source}} · {{knowledgeNames(q.knowledgeNodeIds).join('、')}}</small></div>
          </div>
          <p v-if="r.proposal.probe">独立复测　{{r.proposal.probe}}</p>
          <el-button v-if="receipt.length&&r.proposal.kind==='TASK'&&r.proposal.taskType==='HOMEWORK'" @click="editPractice($router,{classId:r.proposal.classId,ids:r.proposal.knowledgeNodeIds||[],title:r.proposal.title,description:[r.proposal.description,r.proposal.probe,r.proposal.aiPolicy].filter(Boolean).join('\n')})">带到任务编辑页</el-button>
          <p v-if="r.proposal.aiPolicy">{{r.proposal.aiPolicy}}</p>
          <el-button v-if="receipt.length&&r.proposal.kind==='PAPER'" :disabled="!!saved[r.requestId]||busy" @click="toBank(r,i)">{{saved[r.requestId]?'已存为试卷 #'+saved[r.requestId]:'存为试卷草稿'}}</el-button>
        </article>
      </div>
      <header><el-tag v-if="receipt.length">送审记录 #{{receipt.join('、#')}} · 未发布</el-tag><span v-else>整批送审后仍需教师发布</span>
        <el-button v-if="!receipt.length" :loading="busy" type="primary" @click="approve">确认整批送审</el-button>
        <el-button v-else-if="plan.some(p=>p.proposal.kind==='PAPER')" @click="$router.push('/teacher/exams')">前往题库组卷</el-button>
      </header>
    </template>
    <header><b>最近送审</b></header>
    <el-empty v-if="!history.length" :image-size="70" description="暂无送审记录"/>
    <button v-for="row in history" :key="row.id" class="history" @click="show([row],[row.id!])"><el-icon><Document/></el-icon>{{row.proposal.title}}<small>{{roomName(row.proposal.classId)}} · #{{row.id}}</small></button>
  </section>
</template>
<style scoped>
.desk{background:white;border:1px solid #dde8e8;border-radius:10px;padding:22px;min-width:0;color:#193940}
header,.history{display:flex;gap:12px;align-items:center;justify-content:space-between;flex-wrap:wrap;margin:14px 0}
header:first-child{margin-top:0}.fields{display:grid;grid-template-columns:1.2fr 1.7fr 1.4fr 95px 95px 105px auto;gap:12px;align-items:end}.fields .el-input-number{width:100%}
.papers{display:grid;gap:18px}.papers.pair{grid-template-columns:1fr 1fr}article{border:1px solid #dce7e7;border-radius:9px;padding:20px;min-width:0}
small{color:#587079;font-size:13px}h3{margin:8px 0}p{line-height:1.7;white-space:pre-wrap;overflow-wrap:anywhere;margin:8px 0;font-size:14px}
.question{border-top:1px solid #e4edec;margin-top:16px;padding-top:10px}.answer{background:#edf8f5;color:#176658;padding:12px;font-size:14px;border-radius:6px}
.history{justify-content:flex-start;background:none;border:none;cursor:pointer;padding:14px 0;border-top:1px solid #e0ecea;width:100%;color:#17675e;margin:0;font:inherit;font-size:14px;text-align:left}.history small{margin-left:auto}.switcher{display:none;margin:12px 0}.switcher.show{display:block}
@media(max-width:1340px){.fields{grid-template-columns:repeat(3,minmax(0,1fr))}}
@media(max-width:900px){.papers.pair,.fields{grid-template-columns:1fr}.other{display:none}.switcher{display:block}.desk,article{padding:12px}}
</style>
