<script setup lang="ts">
import { attention } from '../../components/grades/attention'
import MetricProgress from '../../components/shared/MetricProgress.vue'
import ListEmpty from '../../components/shared/ListEmpty.vue'
import LessonNote from '../../components/teaching/LessonNote.vue'
import EvidenceBoard from '../../components/teaching/EvidenceBoard.vue'
import {classEvidence,coverage,type ClassEvidence} from '../../components/teaching/classEvidence'
import InfoPanel from '../../components/shared/InfoPanel.vue'
import PrerequisiteBrief from '../../components/teaching/PrerequisiteBrief.vue'
import { prerequisiteRows,boundaryQuestions } from '../../components/teaching/lessonDecision'
import QuestionPreview from '../../components/shared/QuestionPreview.vue'
import WorkspaceHeading from '../../components/shared/WorkspaceHeading.vue'
import SegmentedControl from '../../components/shared/SegmentedControl.vue'
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowRight,Calendar,ChatDotRound,Document,Plus,Reading,EditPen,Delete,Link } from '@element-plus/icons-vue'
import { ElMessage,ElMessageBox } from 'element-plus'
import { teaching,semesterClasses } from '../../stores/teaching'
import { useCourseKnowledge } from '../../stores/knowledgeHub'
import { getMastery,getMasteryDetail,type MasteryDashboard,type MasteryDetail,type MasteryMetric,type MasteryQuestion } from '../../api/mastery'
import { getResources,type CourseResource } from '../../api/resources'
import request from '../../api/request'
import PracticeNext from '../../components/teacher/PracticeNext.vue'
import ActivityNotes from '../../components/teaching/ActivityNotes.vue'
import {focus,lessonChecks,recentEvidence,reviewChecks,stepDiagnostics,type CheckSummary} from '../../components/teaching/checkEvidence'
import ClassroomChecks from '../../components/teaching/ClassroomChecks.vue'
import LessonPlanner from '../../components/teaching/LessonPlanner.vue'
import { get,post,studio,type Evidence,type Lesson,type Row } from '../../api/teaching'
import ReviewDesk from '../../components/teaching/ReviewDesk.vue'
const router=useRouter(),route=useRoute()
const {confirmed,loadKnowledge,byId,edges}=useCourseKnowledge()
const room=ref<number>(),task=ref<number>()
const reports=ref<MasteryDashboard>(),choices=ref<MasteryDashboard['tasks']>([]),detail=ref<MasteryDetail>()
const resources=ref<CourseResource[]>([]),lessons=ref<Row[]>([]),dialog=ref(false),busy=ref(false),problem=ref(false),selected=ref<number>(),popup=ref(false)
const rooms=computed(()=>semesterClasses.value.filter(r=>r.status==='OPEN'))
const hints=computed(()=>[
  upcoming.value.length?'接下来有 '+upcoming.value.length+' 个课次':'添加本班教学安排',
  '提取知识点，核对原文',confirmed.value.length+' 个已确认知识点',
  '先验题，再开放独立复测','从个人或本课公共题库选题','管理密钥与安装 CLI',
  '选学生，打开学习建议'
])
function chooseNote(index:number){
  if(index===0)return edit()
  if(index===5)return void router.push('/teacher/api-keys')
  if(index===3){
    go('checks')
    return
  }
  const path=['','knowledge-graph?action=import','knowledge-graph?view=globe','','exams?tab=papers&action=ai','','grades?tab=student&classId='+room.value][index]
  if(index===1)return void router.push({path:'/teacher/knowledge-graph',query:{action:'import',from:'lesson',classId:room.value}})
  if(path)void router.push('/teacher/'+path)
}
const tools=[
  {label:'教学日程',short:'日程',icon:Calendar,id:'today'},
  {label:'备课工具',short:'工具',icon:Document,id:'notes'},
  {label:'课堂反馈',short:'反馈',icon:ChatDotRound,id:'checks'},
  {label:'学情与补讲',short:'学情',icon:Reading,id:'evidence'},
  {label:'备课审阅',short:'审阅',icon:Document,id:'review'}
] as const
type Tab = typeof tools[number]['id']
const tab=computed<Tab>(()=>route.query.batch?'review':tools.find(t=>t.id===route.query.tab)?.id??'today')
function go(id:Tab, lesson?:string) {
  if (id===tab.value && !lesson && !route.query.batch) return
  void router.push({path:route.path,query:{tab:id,classId:route.query.classId,lesson}})
}
function openGraph(node:number) {
  void router.push({path:'/teacher/knowledge-graph',query:{knowledgeNodeId:node,from:'lesson',classId:room.value}})
}
const draft=ref<Lesson>({} as Lesson),editKey=ref('')
function stamp(d:Date){return new Date(+d-d.getTimezoneOffset()*60000).toISOString().slice(0,16)}
function edit(row?:Row,n?:Pick<MasteryMetric,'id'|'name'>,source?:CheckSummary){
  if(!room.value)return
  const start=new Date();start.setDate(start.getDate()+1);start.setHours(8,0,0,0)
  const minutes=n?10:90
  for(const {lesson} of byTime.value){
    if(stamp(start)<lesson.end && stamp(new Date(+start+minutes*60000))>lesson.start)start.setTime(+new Date(lesson.end))
  }
  const evidence=n&&detail.value?.node.id===n.id?detail.value:undefined
  const material=evidence?.resources.find(r=>positions.value[r.id]&&resources.value.some(m=>m.id===r.id))
  const report=source??(n?latest.value.get(n.id):undefined)
  const priors=n?priorFor(n.id,stamp(start)):[]
  const prompts=boundaryQuestions(report)
  const plan=evidence||report?[
    report?'依据 · '+report.preview.title+' · '+report.opened.slice(0,10)+' · 复测正确 '+report.retest.correct+' / '+report.retest.submitted+' 人（在班 '+report.enrolled+' 人）':undefined,
    priors.length?'2 分钟 · 先核对'+priors.slice(0,2).map(p=>'「'+p.name+'」').join('、')+'，让学生独立预测并说出依据。':'2 分钟 · 请学生先独立预测，说明判断依据。',
    ...prompts.map(p=>'复测轨迹相符 '+p.count+' 人 · '+p.ask),
    report?.preview.draft.type==='POSITIVE' && report.retest.submitted>report.retest.correct
      ?'先逐项判断是否大于零，再给出正确的真假序列让学生计数。判断错就核对比较条件，判断对但计数错就追踪每轮累加。'
      :report?focus(report):undefined,
    ...(report?stepDiagnostics(report).lines.map(l=>'首偏步诊断 · '+l):[]),
    evidence?.node.sharedQuestions?'同题涉及多个知识点，先分开提问。':undefined,
    source?undefined:evidence?.questions[0]?.stem?.slice(0,220),
    '4 分钟 · '+(material?material.title+' '+positions.value[material.id]?.location+'，':'')+'逐步展示解法，对照最初的预测。',
    '3 分钟 · 换未用过的数据，让学生独立重做，再核对上次复测出错者的本次首答。',
    '1 分钟 · 收集结论和仍有疑问的步骤。',
  ].filter(Boolean).join('\n'):''
  editKey.value=row?.key||''
  draft.value=row?{...row.lesson}:{title:n?'补讲 · '+n.name:'',nodeId:n?.id,resourceId:material?.id,classId:room.value,start:stamp(start),end:stamp(new Date(+start+minutes*60000)),note:plan,sourceCheck:report?.preview.stamp}
  dialog.value=true
}
function when(s:string){return s.slice(5,10).replace('-',' / ')}
const classroom=ref<CheckSummary[]>([])
const latest=computed(()=>recentEvidence(classroom.value))
function priorFor(id:number,start='',omit=''){
  return prerequisiteRows(id,start,confirmed.value,edges.value,lessons.value,reports.value?.nodes,latest.value,omit)
}
const draftPriors=computed(()=>draft.value.nodeId?priorFor(draft.value.nodeId,draft.value.start,editKey.value):[])
const suggested=computed(()=>reviewChecks(latest.value))
function showReport(r:CheckSummary){
  void router.push({path:route.path,query:{tab:'checks',classId:room.value,report:r.preview.stamp}})
}
function reteach(r:CheckSummary){
  const node=confirmed.value.find(n=>n.id===r.preview.nodeId)
  if(!node)return ElMessage.warning('原知识点已变更，请先在图谱核对。')
  if(loadedRoom.value!==room.value)return ElMessage.warning('请等待本班资料加载完成后重试。')
  void inspect({id:node.id},true,r)
}
const historyData=ref<ClassEvidence>()
const attachedNode=ref<number>()
watch(()=>draft.value,lesson=>attachedNode.value=lesson.nodeId)
watch(()=>draft.value.nodeId,id=>{if(id!==attachedNode.value)draft.value.sourceCheck=undefined})
let checkRequest=0
watch([room,tab],async([id,page])=>{
  const current=++checkRequest
  classroom.value=[];historyData.value=undefined
  if(!id||!['today','evidence'].includes(page))return
  try{
    void classEvidence(id).then(data=>{if(current===checkRequest)historyData.value=data}).catch(()=>{if(current===checkRequest)problem.value=true})
    const rows=await get<CheckSummary[]>(studio+'/checks?classId='+id)
    if(current===checkRequest)classroom.value=rows.sort((a,b)=>b.opened.localeCompare(a.opened))
  }catch{if(current===checkRequest)problem.value=true}
},{immediate:true})
function judgment(n:MasteryMetric){
  if(!n.stats.valid)return '暂无考试依据'
  const label=attention(n)
  if(label)return label
  if((n.distinctQuestions??2)<n.stats.questionCount)return '重复题号'
  return n.stats.small?'样本较少':n.stats.weak?'建议补讲':'—'
}
const metrics=computed(()=>reports.value?.nodes.filter(n=>{
  const hw=coverage(historyData.value,n.id)
  return n.stats.valid||latest.value.has(n.id)||hw.total||hw.manual||hw.classManual
}).sort((a,b)=>Number(b.stats.weak)-Number(a.stats.weak)||(a.stats.rate??100)-(b.stats.rate??100))||[])

const reviewGroups=computed(()=>{
  const groups=new Map<string, MasteryMetric[]>()
  for(const n of metrics.value.filter(n=>attention(n)).slice(0,6)){
    const label=judgment(n)
    if(!groups.has(label))groups.set(label,[])
    groups.get(label)!.push(n)
  }
  return groups
})
const byTime=computed(()=>[...lessons.value].sort((a,b)=>a.lesson.start.localeCompare(b.lesson.start)))
const upcoming=computed(()=>byTime.value.filter(x=>x.lesson.end>=stamp(new Date())))
const history=computed(()=>byTime.value.filter(x=>!upcoming.value.includes(x)).reverse())
const pivot=ref(false)
const fmt=(n:number|null)=>n==null?'暂无数据':Number(n.toFixed(1))+'%'
const loadedRoom=ref<number>()
const practice=ref(false)
const proofTab=ref('overview')
const showStudents=ref(false)
const currentCheck=computed(()=>detail.value && latest.value.get(detail.value.node.id))
const priors=computed(()=>detail.value?priorFor(detail.value.node.id):[])
const questionGroups=computed(()=>{
  // 同题号可能有不同版本的题面。只合并完全相同的题号与题干，保留每次考核的原始得分率。
  const groups=new Map<string,{key:string;stem:string;exams:MasteryQuestion[]}>()
  for(const q of detail.value?.questions??[]){
    const key=JSON.stringify([q.questionId,q.stem])
    const group=groups.get(key)??{key,stem:q.stem,exams:[]}
    group.exams.push(q)
    groups.set(key,group)
  }
  return [...groups.values()]
})
const proofTabs=computed(()=>[
  {id:'overview',label:'学情概览'},
  {id:'questions',label:'考核题目',count:questionGroups.value.length},
  {id:'materials',label:'关联资料',count:detail.value?.resources.length}
])
const weakStudents=computed(()=>detail.value?.students.flatMap(row=>{
  const cell=row.cells[detail.value!.node.id]
  return cell?.level==='WEAK'?[{...row.student,rate:cell.mastery}]:[]
})??[])
let epoch=0, seq=0
watch([()=>teaching.classId,rooms],()=>{
  room.value=rooms.value.find(c=>c.id===teaching.classId)?.id??rooms.value[0]?.id
},{immediate:true})
watch(room,async id=>{
  loadedRoom.value=undefined
  const token=++epoch
  task.value=undefined;selected.value=undefined;reports.value=undefined;choices.value=[];detail.value=undefined;popup.value=false
  resources.value=[];lessons.value=[];dialog.value=false;problem.value=false;pivot.value=false
  if(!id)return
  try{
    const [list,materials]=await Promise.all([get<Row[]>(studio+'/lessons?classId='+id),getResources({classId:id,page:1,pageSize:500}),loadKnowledge()])
    if(token===epoch){lessons.value=list;resources.value=materials.data.records.filter(z=>z.classId===id);loadedRoom.value=id}
  }catch{if(token===epoch)problem.value=true}
},{immediate:true})
watch([room,task],async([id,tid])=>{
  const ticket=++seq;reports.value=undefined;detail.value=undefined;popup.value=false
  if(!id)return
  try{
    const r=await getMastery({classId:id,taskId:tid})
    if(ticket!==seq)return
    reports.value=r.data;if(!tid)choices.value=r.data.tasks
  }catch{if(ticket===seq)problem.value=true}
},{immediate:true})
const positions=ref<Record<number,Evidence>>({})
function jump(id:number,node:number){
  const mark=positions.value[id]?.location||''
  const page=mark.match(/^第([0-9]+)页$/)?.[1]
  const cue=mark.match(/^(?:(\d+):)?(\d+):(\d+)[.,](\d+)\s+-->/)
  const time=cue?Number(cue[1]||0)*3600+Number(cue[2])*60+Number(cue[3])+Number(cue[4])/1000:undefined
  void router.push({path:'/teacher/resources',query:{classId:room.value,resourceId:id,knowledgeNodeId:node,page,time}})
}
// 从图谱进入时不代选班级，不自动保存。
watch([loadedRoom,()=>route.query.planNode],([id,target])=>{
  if(!id||!target||tab.value!=='today')return
  const node=confirmed.value.find(n=>n.id===Number(target))
  const linked=Number(route.query.classId)
  void router.replace({path:route.path,query:{tab:'today',classId:id}})
  if(!node || linked!==id)return ElMessage.warning('请核对当前班级和已确认知识点')
  edit()
  draft.value.nodeId=node.id
  draft.value.title=node.nodeName
},{immediate:true})
watch([loadedRoom,reports,()=>route.query.reteach],([id,data,node])=>{
  if(!node||!id||!data||id!==Number(route.query.classId)||id!==data.classId||tab.value!=='evidence')return
  const tid=Number(route.query.taskId)
  if(tid && tid!==task.value && choices.value.some(t=>t.id===tid)){task.value=tid;return}
  const target=data.nodes.find(n=>n.id===Number(node))
  void router.replace({path:route.path,query:{tab:'evidence',classId:id}})
  if(!target||(tid&&tid!==task.value)){ElMessage.warning('找不到对应的考试或知识点，请重新选择。');return}
  void inspect(target,true)
})
let inspection=0
async function inspect(n:Pick<MasteryMetric,'id'>,schedule=false,source?:CheckSummary){
  practice.value=false
  showStudents.value=false
  proofTab.value='overview'
  if(!room.value)return
  const ticket=seq, requestId=++inspection, page=tab.value
  selected.value=n.id;detail.value=undefined
  try{
    const [r,marks,freshChecks]=await Promise.all([
      getMasteryDetail(n.id,{classId:room.value,taskId:source?undefined:task.value}),
      get<Record<number,Evidence>>(studio+'/locations?classId='+room.value+'&nodeId='+n.id).catch(()=>({})),
      source&&tab.value==='checks'?get<CheckSummary[]>(studio+'/checks?classId='+room.value).catch(()=>classroom.value):Promise.resolve(classroom.value)
    ])
    if(ticket!==seq||requestId!==inspection||page!==tab.value||selected.value!==n.id)return
    if(source&&tab.value==='checks')classroom.value=freshChecks.sort((a,b)=>b.opened.localeCompare(a.opened))
    detail.value=r.data
    positions.value=marks
    if(schedule===true)edit(undefined,r.data.node,source)
    else popup.value=true
  }catch{ElMessage.error('未能读取题目证据')}
}
async function save(){
  const id=room.value
  if(!id||busy.value||draft.value.classId!==id)return
  if(!draft.value.title.trim()||!draft.value.start||!draft.value.end||draft.value.end<=draft.value.start)return ElMessage.warning('请输入课次名称和有效时间')
  busy.value=true
  try{
    await post(studio+'/lessons'+(editKey.value?'?key='+editKey.value:''),draft.value)
    const rows=await get<Row[]>(studio+'/lessons?classId='+id)
    if(id===room.value){lessons.value=rows;dialog.value=false;pivot.value=draft.value.end<stamp(new Date());go('today');ElMessage.success('教学日程已保存')}
  }finally{busy.value=false}
}
async function remove(r:Row){
  if(!await ElMessageBox.confirm('确定取消「'+r.lesson.title+'」？已发布的任务不受影响。','取消课次').then(()=>true,()=>false))return
  await request.delete(studio+'/lessons/'+r.key+'?revision='+r.lesson.revision)
  lessons.value=lessons.value.filter(x=>x.key!==r.key)
}
</script>
<template>
  <section class="prep teaching-surface">
    <WorkspaceHeading class="page-band" title="备课中心">
      <el-button data-intent="view" text type="primary" @click="chooseNote(1)">从课件构图<el-icon class="el-icon--right"><ArrowRight/></el-icon></el-button>
    </WorkspaceHeading>
    <SegmentedControl class="segments" label="备课工具" :options="tools" :model-value="tab" @update:model-value="go" />
    <el-alert v-if="problem" type="warning" title="部分班级数据未能读取，请刷新重试"/>
    <div class="prep-body" :key="tab" :class="{ schedule: tab==='today' && room }">
    <el-empty v-if="!room" description="当前学期没有开放的教学班"/>
    <ActivityNotes v-else-if="tab==='notes'" title="快捷入口" :hints="hints" @choose="chooseNote"/>
    <ClassroomChecks v-else-if="tab==='checks'" :key="room" :room="room" @reteach="reteach" :rows="byTime" :initial-report="typeof route.query.report==='string'?route.query.report:undefined" :initial-lesson="typeof route.query.lesson==='string'?route.query.lesson:undefined"/>
    <ReviewDesk v-else-if="tab==='review'" :key="String(route.query.batch || room)"/>
    <div class="grid" v-else-if="tab==='today'">
      <section class="card surface-card">
        <div class="line"><SegmentedControl label="课次时间" :model-value="pivot ? 'past' : 'upcoming'"
            :options="[{ id:'upcoming', label:'即将上课', count:upcoming.length }, { id:'past', label:'已结束' }]"
            @update:model-value="pivot = $event === 'past'" />
          <div class="row-tools">
            <LessonPlanner :key="room" :room="room" :rows="upcoming" :resources="resources" @saved="lessons=$event"/>
            <el-button type="primary" :icon="Plus" @click="edit()">安排课次</el-button>
          </div></div>
        <div class="pane-items" :key="String(pivot)" tabindex="0" aria-label="课次列表">
        <el-empty v-if="!(pivot?history:upcoming).length" :image-size="86" :description="pivot?'还没有已结束的课次':'暂无课次，可从补讲与复核中选择知识点'"/>
        <article v-for="r in (pivot?history:upcoming)" :key="r.key" class="lesson">
          <time><b>{{when(r.lesson.start)}}</b><span>{{r.lesson.start.slice(11,16)}} – {{r.lesson.end.slice(11,16)}}</span></time>
          <div class="main"><h3>{{r.lesson.title}}</h3>
            <div class="tags"><button v-if="r.lesson.nodeId && byId.has(r.lesson.nodeId)" type="button" class="node-link" title="在知识图谱中定位" @click="openGraph(r.lesson.nodeId)">
              {{byId.get(r.lesson.nodeId)?.nodeName}}<el-icon><ArrowRight/></el-icon>
            </button>
            <span v-else-if="r.lesson.nodeId">待核对知识点</span>
            <el-button link type="primary" v-if="r.lesson.resourceId" :icon="Link" @click="router.push({path:'/teacher/resources',query:{resourceId:r.lesson.resourceId,classId:room}})">{{resources.find(m=>m.id===r.lesson.resourceId)?.resourceTitle||'资料待核对'}}</el-button></div>
            <LessonNote v-if="r.lesson.note" :note="r.lesson.note" />
          </div>
          <div class="lesson-actions">
            <template v-for="linked in [lessonChecks(r.key,r.lesson.sourceCheck,classroom)]" :key="r.key+'-checks'">
              <el-button data-intent="view" v-if="linked.after" link type="primary" @click="showReport(linked.after)">{{r.lesson.sourceCheck?'前后对照':'查看反馈'}}</el-button>
              <el-button data-intent="view" v-else-if="linked.before" link type="primary" @click="showReport(linked.before)">补讲前练习</el-button>
            </template>
            <el-button data-intent="view" v-if="r.lesson.nodeId && !pivot" link type="primary" @click="go('checks',r.key)">课堂练习</el-button>
            <el-button data-intent="edit" text :icon="EditPen" aria-label="调整课次" title="调整课次" @click="edit(r)"/><el-button data-intent="remove" text :icon="Delete" aria-label="取消课次" title="取消课次" @click="remove(r)"/></div>
        </article>
        </div>
      </section>
      <aside class="card surface-card"><div class="line"><h2>补讲与复核</h2><el-button data-intent="view" link type="primary" @click="go('evidence')">全部学情 <el-icon><ArrowRight/></el-icon></el-button></div>
        <div class="pane-items" tabindex="0" aria-label="补讲与复核知识点">
        <button v-for="r in suggested.slice(0,3)" :key="r.preview.stamp" class="metric" @click="showReport(r)">
          <span class="line"><strong>{{r.preview.node}}</strong><b>课堂复测</b></span>
          <small class="line"><span>{{r.opened.slice(0,10)}}</span><span>答对 {{r.retest.correct}} / {{r.retest.submitted}} 人</span></small>
        </button>
        <el-skeleton v-if="!reports&&!problem" :rows="4" animated />
        <el-empty v-else-if="!reviewGroups.size && !suggested.length" :image-size="68" :description="metrics.some(n=>n.stats.valid)?'考试暂无补讲提醒':'还没有逐题成绩'"/>
        <section v-for="[label, topics] in reviewGroups" :key="label" class="review-group">
          <div class="line"><strong>{{label}}</strong><small>考试得分率</small></div>
          <button v-for="n in topics" :key="n.id" class="metric" @click="inspect(n)">
            <span class="line"><strong>{{n.name}}</strong><b class="warn">{{fmt(n.stats.rate)}}</b></span>
            <small>有效 {{n.stats.valid}} / {{n.stats.total}} 人<span v-if="n.sharedQuestions"> · 多标签题</span></small>
          </button>
        </section>
        </div>
      </aside>
    </div>
    <section v-else class="card surface-card evidence">
      <div class="line"><h2>知识点得分率</h2><el-select v-model="task" clearable placeholder="全部计分考试" style="width:260px" aria-label="考试范围"><el-option v-for="c in choices" :key="c.id" :label="c.title" :value="c.id"/></el-select></div>
      <el-alert v-if="reports&&(reports.omitted||reports.unlinked)" :title="'有 '+reports.omitted+' 条证据未计入，'+reports.unlinked+' 条未关联'" type="warning"/>
      <ListEmpty v-if="!metrics.length" title="尚无已公布的逐题成绩"/>
      <div v-else :key="task" class="evidence-list" aria-label="知识点得分与补讲依据" tabindex="0">
        <button v-for="row in metrics" :key="row.id" type="button" class="evidence-row" @click="inspect(row)">
          <span><b>{{row.name}}</b><small>{{row.chapter}}</small></span>
          <MetricProgress v-if="row.stats.rate!=null" label="得分率" :value="fmt(row.stats.rate)" :percent="row.stats.rate" :tone="attention(row)?'warning':'primary'"/>
          <span v-else>暂无得分率</span>
          <span>
            <strong v-if="judgment(row)!=='—'" :class="{warn:attention(row)}">{{judgment(row)}}</strong>
            <small v-if="row.stats.valid">有效 {{row.stats.valid}} / {{row.stats.total}} 人<span v-if="row.sharedQuestions"> · 多标签题</span></small>
            <small v-if="latest.has(row.id)">课堂复测 {{latest.get(row.id)?.retest.correct}} / {{latest.get(row.id)?.retest.submitted}} 人答对</small>
          </span>
          <b class="inspect">查看依据</b>
        </button>
      </div>
    </section>
    </div>
    <el-drawer v-model="popup" class="review-drawer" :title="detail?.node.name" size="min(520px,96vw)" append-to-body destroy-on-close>
      <div v-if="detail" class="proof">
        <section class="summary">
          <div class="line">
            <h3>{{task ? choices.find(t=>t.id===task)?.title || '所选考试' : '全部计分考试'}}</h3>
            <span v-if="judgment(detail.node)!=='—'" class="judgment" :class="{warn:attention(detail.node)}">{{judgment(detail.node)}}</span>
          </div>
          <div class="scores">
            <div>
              <span>得分率</span>
              <strong :class="{warn:attention(detail.node)}">{{detail.node.stats.rate==null?'—':fmt(detail.node.stats.rate)}}</strong>
            </div>
            <div>
              <span>有效人数</span>
              <strong>{{detail.node.stats.valid}}<small> / {{detail.node.stats.total}}</small></strong>
            </div>
            <div>
              <span>得分率低于 60%</span>
              <strong :class="{warn:detail.node.stats.weakCount}">{{detail.node.stats.valid?detail.node.stats.weakCount:'—'}}<small v-if="detail.node.stats.valid"> 人</small></strong>
            </div>
          </div>
          <div class="line">
            <div class="next-actions">
              <el-button type="primary" @click="popup=false;edit(undefined,detail.node)">安排 10 分钟补讲</el-button>
              <el-button :aria-expanded="practice" @click="practice=!practice">{{practice?'收起补练':'课后补练'}}</el-button>
            </div>
            <el-button v-if="weakStudents.length" link data-intent="view" :aria-label="showStudents?'收起名单':'查看名单（得分率低于 60%）'" :aria-expanded="showStudents" @click="showStudents=!showStudents">
              {{showStudents?'收起名单':'查看名单'}}
            </el-button>
          </div>
          <div v-if="showStudents" class="students" tabindex="0" aria-label="得分率低于 60% 的学生">
            <b>得分率低于 60% · {{weakStudents.length}} 人</b>
            <div v-for="student in weakStudents" :key="student.id" class="line">
              <span>{{student.name}} · {{student.number}}</span><b class="warn">{{fmt(student.rate)}}</b>
            </div>
          </div>
          <PracticeNext v-if="practice && room" :room="room" :ids="[detail.node.id]" :weak="{}" :history="historyData" :checks="classroom" />
        </section>
        <SegmentedControl v-model="proofTab" variant="panel" label="知识点详情" :options="proofTabs"/>
        <div v-show="proofTab==='overview'" class="overview">
          <section v-if="detail.description || detail.node.sharedQuestions || detail.node.singleTaskAlert">
            <h3>教学重点</h3>
            <p v-if="detail.description">{{detail.description}}</p>
            <p v-if="detail.node.singleTaskAlert" class="caution">仅一次考试，建议换题核对。</p>
            <p v-if="detail.node.sharedQuestions" class="caution">
              <template v-if="detail.node.sameEvidence?.length">与「{{detail.node.sameEvidence.join('、')}}」考题完全相同。</template>
              <template v-else>{{detail.node.sharedQuestions}} 题次涉及多个知识点。</template>建议用单一知识点的题目核对错因。
            </p>
          </section>
          <section v-if="currentCheck">
            <div class="line">
              <h3>课堂复测</h3>
              <el-button data-intent="view" link @click="popup=false;showReport(currentCheck)">查看分组与讲评</el-button>
            </div>
            <p v-if="currentCheck.retest.submitted">复测正确 <b>{{currentCheck.retest.correct}} / {{currentCheck.retest.submitted}}</b> 人 · {{currentCheck.enrolled-currentCheck.retest.submitted}} 人未复测</p>
            <p v-else>还没有人完成复测</p>
            <p v-if="classroom.some(c=>c.preview.nodeId===currentCheck?.preview.nodeId && c.opened>currentCheck.opened)" class="caution">较新的练习尚无复测提交，保留上次依据。</p>
          </section>
          <section v-if="priors.length">
            <h3>直接先修</h3>
            <div v-for="row in priors" :key="row.id" class="prior-row">
              <b>{{row.name}}</b>
              <p>{{row.exam}}</p>
              <p v-if="row.practice">{{row.practice}}</p>
            </div>
          </section>
          <EvidenceBoard v-if="room" supplemental :room="room" :node="detail.node.id" :exam="detail.node" :checks="classroom" :history="historyData" :filtered="!!task"/>
          <InfoPanel>
            <template #title>统计说明</template>
            <p>{{detail.node.advice}}</p>
            <p>人数按当前班级名单统计。考试筛选只影响考试数据。先修关系不能确定错因，跨次作答变化不能证明补讲效果。</p>
          </InfoPanel>
        </div>
        <section v-if="proofTab==='questions'">
          <div v-if="detail.questions.length" class="line question-summary">
            <h3>各次考试得分率</h3>
            <span>{{detail.node.stats.taskCount}} 次考试 · {{detail.questions.length}} 题次</span>
          </div>
          <article v-for="(group,i) in questionGroups" :key="group.key" class="exam-question">
            <QuestionPreview :number="i+1" :stem="group.stem" />
            <div v-for="q in group.exams" :key="q.taskId" class="exam-rate">
              <span>{{q.task}}</span>
              <b :class="{warn:q.stats.rate!=null && q.stats.rate<60}">{{fmt(q.stats.rate)}}</b>
            </div>
          </article>
          <p v-if="!detail.questions.length">暂无可展示的题目证据</p>
        </section>
        <section v-if="proofTab==='materials'">
          <div class="line">
            <h3>本知识点资料</h3>
            <el-button data-intent="view" link @click="router.push('/teacher/resources?knowledgeNodeId='+detail.node.id)">查看资源</el-button>
          </div>
          <article v-for="r in detail.resources" :key="r.id" class="material">
            <el-button data-intent="view" link @click="jump(r.id,detail.node.id)">{{r.title}} {{positions[r.id]?.location}}</el-button>
            <p v-if="positions[r.id]?.text">{{positions[r.id]?.text}}</p>
          </article>
          <p v-if="!detail.resources.length">还没有关联资料</p>
        </section>
      </div>
    </el-drawer>
    <el-dialog v-model="dialog" class="editor-dialog" :title="editKey?'调整课次':'安排课次'" width="min(560px,94vw)" append-to-body :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy">
      <div class="lesson-scope"><b>{{rooms.find(r=>r.id===draft.classId)?.className}}</b><span v-if="draft.start && draft.end && draft.end>draft.start">{{Math.round((Date.parse(draft.end)-Date.parse(draft.start))/60000)}} 分钟</span></div>
      <el-form label-position="top" class="editor-stack">
        <el-form-item label="课次名称" required><el-input v-model="draft.title" maxlength="100"/></el-form-item>
        <div class="editor-grid"><el-form-item label="开始时间" required><el-date-picker popper-class="editor-calendar" v-model="draft.start" type="datetime" value-format="YYYY-MM-DDTHH:mm" format="YYYY-MM-DD HH:mm"/></el-form-item>
        <el-form-item label="结束时间" required><el-date-picker popper-class="editor-calendar" v-model="draft.end" type="datetime" value-format="YYYY-MM-DDTHH:mm" format="YYYY-MM-DD HH:mm"/></el-form-item></div>
        <el-form-item label="知识点"><el-select clearable filterable v-model="draft.nodeId" placeholder="选择后可发起课堂练习"><el-option v-for="n in confirmed" :key="n.id" :value="n.id" :label="n.nodeName"/></el-select></el-form-item>
        <PrerequisiteBrief :rows="draftPriors" :filtered="!!task" />
        <el-form-item label="本班资料"><el-select clearable filterable v-model="draft.resourceId" placeholder="可选，关联本班讲义或视频" no-data-text="本班还没有资料"><el-option v-for="m in resources" :key="m.id" :value="m.id" :label="m.resourceTitle"/></el-select></el-form-item>
        <el-form-item label="教学安排"><el-input type="textarea" v-model="draft.note" :rows="3" maxlength="2000"/></el-form-item>
      </el-form>
      <template #footer><el-button :disabled="busy" @click="dialog=false">取消</el-button><el-button type="primary" :loading="busy" @click="save">保存课次</el-button></template>
    </el-dialog>
  </section>
</template>
<style scoped src="./teaching-surface.css"></style>
<style scoped>
.next-actions{display:flex;gap:8px;flex-wrap:wrap}
.prep {
  display:flex; flex-direction:column; min-height:0; flex:1;
}
.prep > :not(.prep-body) { flex:none }
.prep-body { flex:1 0 210px; min-width:0; overflow:auto }
.prep-body > .evidence {
  height:100%; min-height:280px; display:flex; flex-direction:column;
}
.evidence > :not(.evidence-list) { flex:none }
.evidence-list { min-height:0; flex:1; overflow:auto; container-type:inline-size }
.evidence-row { display:grid; width:100%; grid-template-columns:minmax(0,1fr) 24% minmax(0,1fr) auto; align-items:center; gap:12px 4%; border:0; border-bottom:1px solid #edf0f5; padding:15px 8px; background:white; text-align:left; color:#364b56; font:inherit; font-size:14px; overflow-wrap:anywhere }
.evidence-row:hover { background:#f6fafb }
.evidence-row small { display:block; margin-top:4px; line-height:1.55 }
.evidence-row .inspect { color:var(--ws-blue) }
.evidence-row .warn { color:var(--ws-amber) }
.evidence-row :deep(.el-progress) { margin:7px 0 0 }
@container (max-width:680px) {
  .evidence-row { grid-template-columns:1fr 38% }
  .inspect { justify-self:end }
}
@container (max-width:380px) {
  .evidence-row { grid-template-columns:1fr }
}
@media (min-width:1081px) {
  .schedule .grid { height:100%; align-items:stretch }
  .schedule .card { display:flex; flex-direction:column; min-height:0 }
  .schedule .card > :not(.pane-items) { flex:none }
  .pane-items { overflow:auto; min-height:0; padding:2px 6px 2px 2px }
}
@media (max-height:560px) {
  .prep { --page-gap:10px }
  .prep-body > .evidence { min-height:200px; padding-block:10px }
}
.line,.row-tools,.tags { display:flex; align-items:center; gap:10px; flex-wrap:wrap }
.line { justify-content:space-between }
h2,h3,p { margin:0 }
h2 { font-size:16px }
h3 { font-size:15px }
.grid {
  display:grid; grid-template-columns:minmax(0,2fr) minmax(295px,1fr);
  gap:var(--page-gap); align-items:start;
}
.card { padding:20px var(--gutter) }
.card > .line { margin-bottom:16px }
.grid section.card { padding-top:16px }
.grid section.card > .line { padding-bottom:16px; border-bottom:1px solid var(--rule) }
.row-tools { gap:8px }
.lesson {
  display:grid; grid-template-columns:100px minmax(0,1fr) auto; align-items:start;
  gap:10px 16px; padding:16px; border-radius:10px; background:#f7f8fa;
}
.lesson + .lesson { margin-top:8px }
time { display:grid; gap:5px; color:var(--action); font-size:16px }
time span,small,.tags { font-size:12px; color:var(--muted) }
.main { display:grid; gap:7px; min-width:0; overflow-wrap:anywhere }
.lesson:has(.plan) { grid-template-columns:minmax(0,1fr) auto; gap:6px; padding:14px; background:#fbfcfe; border:1px solid #e6edf4 }
.lesson:has(.plan) time { display:flex; flex-wrap:wrap; align-items:baseline; gap:8px }
.lesson:has(.plan) .main { grid-column:1/-1; grid-row:2; grid-template-columns:auto 1fr; align-items:center; gap:8px }
.lesson:has(.plan) .lesson-actions { grid-column:2; grid-row:1; justify-content:flex-end }
.lesson .main :deep(.plan) { grid-column:1/-1 }
@media(max-width:720px) {
  .lesson:has(.plan),.lesson:has(.plan) .main { grid-template-columns:minmax(0,1fr) }
  .lesson:has(.plan) .lesson-actions { grid-row:3; grid-column:1; justify-content:flex-start }
}
.proof p { font-size:14px; line-height:1.65; color:#4e5969; white-space:pre-wrap }
.lesson .el-button+.el-button { margin:0 }
.lesson-actions,.node-link { display:flex; align-items:center }
.lesson-actions { gap:2px; flex-wrap:wrap; justify-content:flex-end }
.lesson-actions :deep(.el-button) { padding:6px; min-height:32px; min-width:32px; border-radius:8px }
.lesson-actions :deep(.el-button.is-link) { font-weight:600; padding-inline:0; margin-right:6px }
.lesson-actions :deep(.el-button.is-text) { font-size:16px }
.lesson-actions :deep(.el-button.is-text:hover) { background:var(--el-button-hover-bg-color) }
.node-link {
  gap:4px; color:#096459; background:#e1f3ee; border:0; border-radius:6px;
  font:inherit; padding:4px 7px; max-width:100%; text-align:left; overflow-wrap:anywhere;
}
.node-link:hover { background:#cfebe4 }
aside.card > .line { margin-bottom:6px }
.review-group > .line { margin-top:14px; font-size:13px; color:var(--ws-amber) }
.metric .warn { color:var(--ws-amber) }
.metric {
  display:grid; gap:6px; width:100%; padding:13px 0; text-align:left;
  border:0; background:none; border-bottom:1px solid var(--rule); font-size:14px; color:var(--ink);
}
.metric:hover strong { color:var(--action) }
.metric:last-child { border-bottom:0; padding-bottom:0 }
.metric strong { overflow-wrap:anywhere }
.metric b { font-variant-numeric:tabular-nums; color:var(--action) }
.proof { display:grid; grid-template-columns:minmax(0,1fr); gap:20px; overflow-wrap:anywhere; font-variant-numeric:tabular-nums; container-type:inline-size }
.proof h3 { color:#20363e; line-height:1.5 }
.summary { display:grid; grid-template-columns:minmax(0,1fr); gap:14px }
.summary h3 { flex:1; font-size:14px }
.judgment { padding:3px 9px; background:#f0f2f6; color:#4e5969; font-size:13px; font-weight:600; border-radius:6px }
.judgment.warn { background:var(--ws-amber-soft) }
.proof .warn { color:var(--ws-amber) }
.scores { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); background:#f6f8fa; padding:15px 0; border-radius:12px }
.scores div { display:grid; text-align:center; gap:6px; font-size:13px; color:#52616d }
.scores div+div { border-left:1px solid #dfe6ea }
.scores strong { color:#193c40; font-size:24px; line-height:1.2 }
.scores small { font-size:14px; font-weight:500; color:#52616d }
.students { max-height:clamp(150px,32vh,320px); overflow:auto; padding:10px 14px; border-radius:10px; background:#f7f8fa; font-size:13px }
.students .line { border-top:1px solid #e5ebef; padding-block:8px }
.students>b { display:block; margin-bottom:8px }
.overview>section+section,.overview>.info-panel { border-top:1px solid #e8edf0; padding-top:14px; margin:14px 0 0 }
.overview p,.material p { margin-top:6px }
.proof .caution { color:var(--ws-amber); font-size:13px }
.prior-row { margin-top:8px; padding:11px 14px; border-radius:8px; background:#f5f8fc }
.prior-row p { font-size:13px; margin-top:3px }
.question-summary,.exam-rate { color:#52616d; font-size:13px }
.exam-question,.material { padding:14px 0 }
.exam-question+.exam-question,.material+.material { border-top:1px solid #e8edf0 }
.exam-rate { display:grid; grid-template-columns:minmax(0,1fr) auto; gap:10px; align-items:center; padding:7px 10px; margin-top:8px; background:#f6f8fa; border-radius:6px; line-height:1.5 }
.exam-rate b { font-size:14px; color:#193c40 }
.material .el-button { white-space:normal; height:auto; max-width:100%; line-height:1.5; text-align:left }
@container(max-width:380px){
  .scores div { font-size:12px }
  .scores strong { font-size:20px }
  .scores small { font-size:13px }
  .summary .el-button { font-size:13px; padding-inline:8px }
  .summary .el-button.is-link { padding-inline:0 }
}
.proof .el-button { margin:0 }
.prep :focus-visible { outline:2px solid var(--action); outline-offset:2px }
@media(max-width:1260px) {
  .lesson { grid-template-columns:96px minmax(0,1fr) }
  .lesson-actions { grid-column:2; justify-content:flex-start }
}
@media(max-width:1080px) {
  .grid { grid-template-columns:1fr }
}
@media(max-width:720px) {
  .lesson { grid-template-columns:minmax(0,1fr); padding:14px }
  .lesson-actions { grid-column:1 }
  time { display:flex; align-items:baseline; gap:10px }
  .card { padding:14px var(--gutter) }
  .row-tools { flex-wrap:wrap }
  .tags :deep(.el-button) { max-width:100%; height:auto; white-space:normal; overflow-wrap:anywhere }
}
.lesson-scope{display:flex;align-items:center;justify-content:space-between;gap:12px;background:#f1f7f5;border-radius:8px;color:#295951;padding:12px 14px;margin-bottom:14px}.lesson-scope span{white-space:nowrap}

</style>
