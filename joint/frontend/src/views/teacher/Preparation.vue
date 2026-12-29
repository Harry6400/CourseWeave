<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowRight,Calendar,ChatDotRound,Document,Plus,Reading,EditPen,Delete,Link } from '@element-plus/icons-vue'
import { ElMessage,ElMessageBox } from 'element-plus'
import { teaching,semesterClasses } from '../../stores/teaching'
import { useCourseKnowledge } from '../../stores/knowledgeHub'
import { getMastery,getMasteryDetail,type MasteryDashboard,type MasteryDetail,type MasteryMetric } from '../../api/mastery'
import { getResources,type CourseResource } from '../../api/resources'
import request from '../../api/request'
import ActivityNotes from '../../components/teaching/ActivityNotes.vue'
import ClassroomChecks from '../../components/teaching/ClassroomChecks.vue'
import LessonPlanner from '../../components/teaching/LessonPlanner.vue'
import { get,post,studio,type Evidence,type Lesson,type Row } from '../../api/teaching'
import ReviewDesk from '../../components/teaching/ReviewDesk.vue'
const router=useRouter(),route=useRoute()
const {confirmed,loadKnowledge,byId}=useCourseKnowledge()
const room=ref<number>(),task=ref<number>()
const reports=ref<MasteryDashboard>(),choices=ref<MasteryDashboard['tasks']>([]),detail=ref<MasteryDetail>()
const resources=ref<CourseResource[]>([]),lessons=ref<Row[]>([]),dialog=ref(false),busy=ref(false),problem=ref(false),selected=ref<number>(),popup=ref(false)
const rooms=computed(()=>semesterClasses.value.filter(r=>r.status==='OPEN'))
const hints=computed(()=>[
  upcoming.value.length?'接下来有 '+upcoming.value.length+' 个课次':'添加本班教学安排',
  '提取知识点，核对原文',confirmed.value.length+' 个已确认知识点',
  '先验题，再开放独立复测','从自有题库选题成卷','分班出卷，教师核对',
  '选学生，打开学习建议'
])
function chooseNote(index:number){
  if(index===0)return edit()
  if(index===3 || index===5){
    const next=index===3?'checks':'review'
    void router.push({path:route.path,query:{tab:next,classId:room.value,action:index===5?'connect':undefined}})
    return
  }
  const path=['','knowledge-graph?action=import','knowledge-graph?view=globe','','exams?tab=papers&action=ai','','grades?tab=student&classId='+room.value][index]
  if(path)void router.push('/teacher/'+path)
}
const tools=[
  {label:'教学日程',short:'日程',icon:Calendar,id:'today'},
  {label:'教学便签',short:'便签',icon:Document,id:'notes'},
  {label:'课堂反馈',short:'反馈',icon:ChatDotRound,id:'checks'},
  {label:'学情与补讲',short:'学情',icon:Reading,id:'evidence'},
  {label:'备课审阅',short:'审阅',icon:Document,id:'review'}
] as const
type Tab = typeof tools[number]['id']
const tab=computed<Tab>(()=>route.query.batch?'review':tools.find(t=>t.id===route.query.tab)?.id??'today')
function go(id:Tab, lesson?:string) {
  if (id===tab.value && !lesson && !route.query.batch) return
  void router.push({path:route.path,query:{tab:id,classId:room.value,lesson}})
}
function openGraph(node:number) {
  void router.push({path:'/teacher/knowledge-graph',query:{knowledgeNodeId:node,from:'lesson',classId:room.value}})
}
const draft=ref<Lesson>({} as Lesson),editKey=ref('')
function stamp(d:Date){return new Date(+d-d.getTimezoneOffset()*60000).toISOString().slice(0,16)}
function edit(row?:Row,n?:MasteryMetric){
  if(!room.value)return
  const start=new Date();start.setDate(start.getDate()+1);start.setHours(8,0,0,0)
  const minutes=n?10:90
  for(const {lesson} of byTime.value){
    if(stamp(start)<lesson.end && stamp(new Date(+start+minutes*60000))>lesson.start)start.setTime(+new Date(lesson.end))
  }
  const evidence=n&&detail.value?.node.id===n.id?detail.value:undefined
  const material=evidence?.resources.find(r=>positions.value[r.id]&&resources.value.some(m=>m.id===r.id))
  const plan=evidence?[
    '2 分钟 · 请学生先独立预测，说明判断依据。',
    evidence.questions[0]?.stem?.slice(0,220),
    '4 分钟 · '+(material?material.title+' '+positions.value[material.id]?.location+'，':'')+'逐步展示解法，对照最初的预测。',
    '3 分钟 · 改变一个条件，让学生独立重做。',
    '1 分钟 · 收集结论和仍有疑问的步骤。',
  ].filter(Boolean).join('\n'):''
  editKey.value=row?.key||''
  draft.value=row?{...row.lesson}:{title:n?'补讲 · '+n.name:'',nodeId:n?.id,resourceId:material?.id,classId:room.value,start:stamp(start),end:stamp(new Date(+start+minutes*60000)),note:plan}
  dialog.value=true
}
function when(s:string){return s.slice(5,10).replace('-',' / ')}
const metrics=computed(()=>reports.value?.nodes.filter(n=>n.stats.valid).sort((a,b)=>Number(b.stats.weak)-Number(a.stats.weak)||(a.stats.rate??100)-(b.stats.rate??100))||[])
const weak=computed(()=>metrics.value.filter(n=>n.stats.weak&&!n.stats.small))
const byTime=computed(()=>[...lessons.value].sort((a,b)=>a.lesson.start.localeCompare(b.lesson.start)))
const upcoming=computed(()=>byTime.value.filter(x=>x.lesson.end>=stamp(new Date())))
const history=computed(()=>byTime.value.filter(x=>!upcoming.value.includes(x)).reverse())
const pivot=ref(false)
const fmt=(n:number|null)=>n==null?'暂无数据':Number(n.toFixed(1))+'%'
let epoch=0, seq=0
watch([()=>teaching.classId,rooms],()=>{
  room.value=rooms.value.find(c=>c.id===teaching.classId)?.id??rooms.value[0]?.id
},{immediate:true})
watch(room,async id=>{
  const token=++epoch
  task.value=undefined;selected.value=undefined;reports.value=undefined;choices.value=[];detail.value=undefined;popup.value=false
  resources.value=[];lessons.value=[];dialog.value=false;problem.value=false;pivot.value=false
  if(!id)return
  try{
    const [list,materials]=await Promise.all([get<Row[]>(studio+'/lessons?classId='+id),getResources({classId:id,page:1,pageSize:500}),loadKnowledge()])
    if(token===epoch){lessons.value=list;resources.value=materials.data.records.filter(z=>z.classId===id)}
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
  void router.push({path:'/teacher/resources',query:{resourceId:id,knowledgeNodeId:node,page,time}})
}
async function inspect(n:MasteryMetric){
  if(!room.value)return
  const ticket=seq
  selected.value=n.id;detail.value=undefined
  try{
    const [r,marks]=await Promise.all([getMasteryDetail(n.id,{classId:room.value,taskId:task.value}),
      get<Record<number,Evidence>>(studio+'/locations?classId='+room.value+'&nodeId='+n.id).catch(()=>({}))])
    if(ticket===seq&&selected.value===n.id){detail.value=r.data;positions.value=marks;popup.value=true}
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
  <section class="prep">
    <header class="line"><h1>备课中心</h1>
      <el-button text type="primary" @click="chooseNote(1)">从课件构图<el-icon class="el-icon--right"><ArrowRight/></el-icon></el-button>
    </header>
    <nav aria-label="备课工具"><button v-for="item in tools" :key="item.label" :aria-label="item.label" :class="{active:item.id===tab}" type="button" :aria-current="item.id===tab?'page':undefined" @click="go(item.id)"><el-icon><component :is="item.icon"/></el-icon><span class="long-label">{{item.label}}</span><span class="short-label">{{item.short}}</span></button></nav>
    <el-alert v-if="problem" type="warning" title="部分班级数据未能读取，请刷新重试"/>
    <el-empty v-if="!room" description="当前学期没有开放的教学班"/>
    <ActivityNotes v-else-if="tab==='notes'" title="课堂活动便签" :hints="hints" @choose="chooseNote"/>
    <ClassroomChecks v-else-if="tab==='checks'" :key="room" :room="room" :rows="byTime" :initial-lesson="typeof route.query.lesson==='string'?route.query.lesson:undefined"/>
    <ReviewDesk v-else-if="tab==='review'" :key="room" :room="room" :show-connection="route.query.action==='connect'"/>
    <div class="grid" v-else-if="tab==='today'">
      <section class="card">
        <div class="line"><div class="tabs"><button :class="{active:!pivot}" @click="pivot=false">即将上课 · {{upcoming.length}}</button><button :class="{active:pivot}" @click="pivot=true">已结束</button></div>
          <div class="tabs">
            <LessonPlanner :key="room" :room="room" :rows="upcoming" :resources="resources" @saved="lessons=$event"/>
            <el-button type="primary" :icon="Plus" @click="edit()">安排课次</el-button>
          </div></div>
        <el-empty v-if="!(pivot?history:upcoming).length" :image-size="86" :description="pivot?'还没有已结束的课次':'暂无课次，可从建议补讲中选择知识点'"/>
        <article v-for="r in (pivot?history:upcoming)" :key="r.key" class="lesson">
          <time><b>{{when(r.lesson.start)}}</b><span>{{r.lesson.start.slice(11,16)}} – {{r.lesson.end.slice(11,16)}}</span></time>
          <div class="main"><h3>{{r.lesson.title}}</h3>
            <div class="tags"><button v-if="r.lesson.nodeId && byId.has(r.lesson.nodeId)" type="button" class="node-link" title="在知识图谱中定位" @click="openGraph(r.lesson.nodeId)">
              {{byId.get(r.lesson.nodeId)?.nodeName}}<el-icon><ArrowRight/></el-icon>
            </button>
            <span v-else-if="r.lesson.nodeId">待核对知识点</span>
            <el-button link type="primary" v-if="r.lesson.resourceId" :icon="Link" @click="router.push({path:'/teacher/resources',query:{resourceId:r.lesson.resourceId,classId:room}})">{{resources.find(m=>m.id===r.lesson.resourceId)?.resourceTitle||'资料待核对'}}</el-button></div>
            <p v-if="r.lesson.note">{{r.lesson.note}}</p>
          </div>
          <div class="lesson-actions">
            <el-button v-if="r.lesson.nodeId && !pivot" link type="primary" @click="go('checks',r.key)">课堂练习</el-button>
            <el-button text :icon="EditPen" aria-label="调整课次" title="调整课次" @click="edit(r)"/><el-button text :icon="Delete" aria-label="取消课次" title="取消课次" @click="remove(r)"/></div>
        </article>
      </section>
      <aside class="card"><div class="line"><h2>建议补讲</h2><el-button link type="primary" @click="go('evidence')">全部学情 <el-icon><ArrowRight/></el-icon></el-button></div>
        <small>已公布的计分考试 · 按知识点得分率</small>
        <el-skeleton v-if="!reports&&!problem" :rows="4" animated />
        <el-empty v-else-if="!weak.length" :image-size="68" :description="metrics.length?'暂无足量证据的薄弱点':'还没有逐题成绩'"/>
        <button v-for="n in weak.slice(0,6)" :key="n.id" class="metric" @click="inspect(n)">
          <span class="line"><strong>{{n.name}}</strong><b>{{fmt(n.stats.rate)}}</b></span>
          <el-progress :percentage="n.stats.rate||0" :show-text="false" color="#16887a" :stroke-width="6"/>
          <small>{{n.stats.valid}} 人有成绩 · {{n.stats.noData}} 人无数据</small>
        </button>
      </aside>
    </div>
    <section v-else class="card">
      <div class="line"><h2>知识点得分率</h2><el-select v-model="task" clearable placeholder="全部计分考试" style="width:260px" aria-label="考试范围"><el-option v-for="c in choices" :key="c.id" :label="c.title" :value="c.id"/></el-select></div>
      <el-alert v-if="reports&&(reports.omitted||reports.unlinked)" :title="'有 '+reports.omitted+' 条证据未计入，'+reports.unlinked+' 条未关联'" type="warning"/>
      <el-table :data="metrics" empty-text="尚无已公布的逐题成绩" @row-click="inspect" style="cursor:pointer">
        <el-table-column prop="name" label="知识点" min-width="170"/><el-table-column prop="chapter" label="章节" min-width="180"/>
        <el-table-column label="得分率" min-width="95"><template #default="{row}">{{fmt(row.stats.rate)}}</template></el-table-column>
        <el-table-column prop="stats.valid" label="有效人数" width="98"/><el-table-column prop="stats.noData" label="无数据" width="85"/>
        <el-table-column label="判断" width="120"><template #default="{row}">{{row.stats.small?'样本较少':row.stats.weak?'建议补讲':'—'}}</template></el-table-column>
        <el-table-column width="96"><template #default="{row}"><el-button link type="primary" @click.stop="inspect(row)">查看依据</el-button></template></el-table-column>
      </el-table>
    </section>
    <el-drawer v-model="popup" :title="detail?.node.name" size="min(500px,95vw)" append-to-body>
      <div v-if="detail" class="proof">
        <b>得分率 {{fmt(detail.node.stats.rate)}} · {{detail.node.stats.valid}} 人有效 · {{detail.node.stats.noData}} 人无数据</b>
        <el-alert v-if="detail.node.stats.small" type="info" :closable="false" :title="detail.node.advice||'样本较少，请结合后续作答判断'"/>
        <p>{{detail.description}}</p><h3>考核依据</h3>
        <article v-for="q in detail.questions" :key="q.taskId+'-'+q.questionId"><small>{{q.task}} · {{fmt(q.stats.rate)}}</small><p>{{q.stem}}</p></article>
        <p v-if="!detail.questions.length">暂无可展示的题目证据</p>
        <h3>关联资料</h3>
        <article v-for="r in detail.resources" :key="r.id">
          <el-button link type="primary" @click="jump(r.id,detail.node.id)">{{r.title}}　{{positions[r.id]?.location}}</el-button>
          <p>{{positions[r.id]?.text}}</p>
        </article><p v-if="!detail.resources.length">还没有关联资料</p>
        <el-button type="primary" @click="popup=false;edit(undefined,detail.node)">安排 10 分钟补讲</el-button>
        <el-button @click="router.push('/teacher/resources?knowledgeNodeId='+detail.node.id)">查看资源</el-button>
      </div>
    </el-drawer>
    <el-dialog v-model="dialog" :title="editKey?'调整课次':'安排课次'" width="min(560px,94vw)" append-to-body :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy">
      <div class="lesson-scope"><b>{{rooms.find(r=>r.id===draft.classId)?.className}}</b><span v-if="draft.start && draft.end && draft.end>draft.start">{{Math.round((Date.parse(draft.end)-Date.parse(draft.start))/60000)}} 分钟</span></div>
      <el-form label-position="top" class="lesson-fields">
        <el-form-item label="课次名称" required><el-input v-model="draft.title" maxlength="100"/></el-form-item>
        <div class="line"><el-form-item label="开始" required><el-date-picker v-model="draft.start" type="datetime" value-format="YYYY-MM-DDTHH:mm" format="YYYY-MM-DD HH:mm"/></el-form-item>
        <el-form-item label="结束" required><el-date-picker v-model="draft.end" type="datetime" value-format="YYYY-MM-DDTHH:mm" format="YYYY-MM-DD HH:mm"/></el-form-item></div>
        <el-form-item label="知识点"><el-select clearable filterable v-model="draft.nodeId" placeholder="选择后可发起课堂练习"><el-option v-for="n in confirmed" :key="n.id" :value="n.id" :label="n.nodeName"/></el-select></el-form-item>
        <el-form-item label="本班资料"><el-select clearable filterable v-model="draft.resourceId" placeholder="可选，关联本班讲义或视频" no-data-text="本班还没有资料"><el-option v-for="m in resources" :key="m.id" :value="m.id" :label="m.resourceTitle"/></el-select></el-form-item>
        <el-form-item label="教学安排"><el-input type="textarea" v-model="draft.note" :rows="3" maxlength="2000"/></el-form-item>
      </el-form>
      <template #footer><el-button :disabled="busy" @click="dialog=false">取消</el-button><el-button type="primary" :loading="busy" @click="save">保存课次</el-button></template>
    </el-dialog>
  </section>
</template>
<style scoped>
.prep{display:grid;grid-template-columns:minmax(0,1fr);align-content:start;gap:18px;overflow:auto;min-height:0;padding:22px 24px 32px;color:#17363e}
.line,.tabs,nav,nav button,.tags{display:flex;align-items:center;gap:10px;flex-wrap:wrap}.line{justify-content:space-between}
h1,h2,h3,p{margin:0}h1{font-size:23px}h2,h3{font-size:16px}nav,.tabs{gap:4px}nav{padding:5px;background:#e7efef;border-radius:9px;width:fit-content;max-width:100%}
:where(nav button,.tabs button,.metric){font-family:inherit;cursor:pointer;border:none;background:none;color:inherit}
nav button,.tabs button{font-size:14px;padding:10px clamp(8px,1vw,14px);border-radius:6px;color:#4a666b;font-weight:600}
nav .active,.tabs .active{color:#007969;background:white;box-shadow:0 1px 4px #22464717}.tabs .active{background:#e5f5ef}.tabs :deep(.el-button--primary){color:white}.tabs :deep(.el-button){margin:0}
nav button:hover,.tabs button:hover,.metric:hover{background:#f2f9f8}
.grid{display:grid;grid-template-columns:minmax(0,2fr) minmax(295px,1fr);gap:18px;align-items:start}
.card{background:white;border:1px solid #dbe7e8;border-radius:10px;padding:21px;min-width:0}.card>.line{margin-bottom:16px}
.lesson{padding:23px 0;border-top:1px solid #e5ecec;display:flex;align-items:flex-start;gap:20px}
time{display:grid;gap:6px;min-width:104px;color:#07766a;font-size:18px}time span,small,.tags{font-size:13px;color:#62797f}
.main{flex:1;overflow-wrap:anywhere;display:grid;gap:10px}.lesson p,.proof p{font-size:14px;line-height:1.75;color:#52686d;white-space:pre-wrap}
.lesson .el-button+.el-button{margin:0}.metric{display:grid;gap:9px;width:100%;padding:16px 4px;text-align:left;border-bottom:1px solid #edf1f1;font-size:14px}.metric b{font-variant-numeric:tabular-nums;color:#08786a}
.proof{display:grid;gap:16px}.proof article{padding:14px;background:#f5f9f8;border-radius:8px}.proof .el-button{margin:0}
@media(max-width:1080px){.grid{grid-template-columns:1fr}.lesson{flex-wrap:wrap}.main{flex-basis:60%}nav button{padding:9px}.card{padding:13px}}
@media(max-width:600px){nav{display:grid;grid-template-columns:1fr 1fr;width:auto}nav button{padding:8px 4px;gap:5px;font-size:13px}.main{flex-basis:100%}.prep{gap:12px;padding:14px 10px}.lesson{gap:12px}.tabs button{padding:8px}}
.lesson-scope{display:flex;align-items:center;justify-content:space-between;gap:12px;background:#f1f7f5;border-radius:8px;color:#295951;padding:12px 14px;margin-bottom:14px}.lesson-scope span{white-space:nowrap}.lesson-fields :deep(.el-date-editor.el-input){width:100%}
.lesson-fields .line{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px}.lesson-fields .el-form-item{margin-bottom:14px}
@media(max-width:560px){.lesson-fields .line{grid-template-columns:minmax(0,1fr);gap:0}}

.prep :focus-visible{outline:2px solid #087769;outline-offset:2px}
.lesson-actions,.node-link{display:flex;align-items:center}
.lesson-actions{gap:2px;flex-wrap:wrap;justify-content:flex-end}
.lesson-actions :deep(.el-button){padding:6px;min-height:32px}
.node-link{gap:4px;color:#096459;background:#e5f5ef;border:0;border-radius:5px;font:inherit;padding:4px 7px;cursor:pointer;max-width:100%;text-align:left}
.node-link:hover{background:#cfebe4}
.lesson .main{min-width:0}
@media(max-width:1260px){
  .lesson{display:grid;grid-template-columns:auto minmax(0,1fr);gap:12px}
  .lesson-actions{grid-column:2;justify-content:flex-start}
}
.short-label{display:none}
@media(max-width:720px){
  .lesson{grid-template-columns:minmax(0,1fr)}
  .lesson-actions{grid-column:1}
  time{display:flex;align-items:baseline;gap:10px}
  nav{display:flex;flex-wrap:wrap;width:auto}
  nav button{justify-content:center;flex:1 0 auto;min-height:36px}
  nav .el-icon,.long-label{display:none}
  .short-label{display:inline}
  nav{display:grid;grid-template-columns:repeat(5,minmax(0,1fr));gap:2px;padding:3px}
}
</style>
