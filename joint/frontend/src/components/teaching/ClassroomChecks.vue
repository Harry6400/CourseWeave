<script setup lang="ts">
import SegmentedControl from '../shared/SegmentedControl.vue'
import TaskDetailHeader from '../shared/TaskDetailHeader.vue'
import ListEmpty from '../shared/ListEmpty.vue'
import ContextNote from '../shared/ContextNote.vue'
import InfoPanel from '../shared/InfoPanel.vue'
import {computed,nextTick,onMounted,ref,watch} from 'vue'
import {ElMessage,ElMessageBox} from 'element-plus'
import {Refresh,Plus} from '@element-plus/icons-vue'
import {get,post,studio,type Row} from '../../api/teaching'
import {invalidateClassEvidence} from './classEvidence'
import {getTasks,type LearningTask} from '../../api/tasks'

import {repeatedTrace,timing,paths,describe,focus,confidenceGroups,contrast,followUp,inputKey,seenInputs,stepDiagnostics,type CheckSummary,type Learner} from './checkEvidence'
type Type=keyof typeof templates
interface Exercise {question:string;expected:number;alternative:number;mistake:string;hint:string;reasoning:string}
interface Draft {classId:number;lessonKey:string;revision:number;taskId?:number;type:Type;first:number[];retest:number[]}
interface Preview {nodeId:number;stamp:string;draft:Draft;node:string;title:string;sourceTask:string;first:Exercise;retest:Exercise;distinguishable:boolean}
interface Count {submitted:number;correct:number;unsure:number}
interface Report {plannedStart?:string;sourceCheck?:string;learners:Learner[];preview:Preview;opened:string;closed?:string;enrolled:number;first:Count;support:Count;retest:Count;recovered:number;missedAgain:number;alternativeAnswers:number;examples:number;unanswered:number;feedback?:string}
const props=defineProps<{room:number;rows:Row[];initialLesson?:string;initialReport?:string}>()
const emit=defineEmits<{reteach:[report:CheckSummary]}>()
const api=studio+'/checks'
const templates={
 PAIR:{title:'复合键匹配',first:'1111, -2111, -1111, -1111',retest:'2120, -1120, -2120, -2120, 1112, -1112',label:'订单与退款'},
 LIST:{title:'列表操作',first:'4, 7, 0',retest:'6, 3, 8, 0',label:'追加与弹出'},
 DICT:{title:'字典计数',first:'4, 7, 4, 4, 4',retest:'3, 2, 5, 3',label:'键的顺序'},
 JOIN:{title:'左连接行数',first:'1, 0, 2',retest:'0, 3, 0, 1',label:'右表匹配次数'},
 SUM:{title:'循环累加',first:'3, -2, 5',retest:'4, -1, 5',label:'循环输入'},
 POSITIVE:{title:'正数计数',first:'2, 0, -1, 3',retest:'0, -2, 1, 4, 2',label:'循环输入'},
 UNIQUE:{title:'集合去重',first:'1, 2, 1',retest:'4, 1, 4, 3',label:'列表元素'}
}
const templateOptions = (Object.keys(templates) as Type[]).map(id => ({ id, label:templates[id].title }))
const reports=ref<Report[]>([]),tasks=ref<LearningTask[]>([]),busy=ref(false),failed=ref(false)
const editing=ref(false),key=ref(''),taskId=ref<number>(),type=ref<Type>()
const first=ref(''),retest=ref(''),preview=ref<Preview>()
const lessons=computed(()=>props.rows.filter(r=>r.lesson.nodeId))
const selectedReport=ref(props.initialReport)
const filterNode=ref<number>(),state=ref('全部'),page=ref(1)
const stateOptions=['全部','作答中','已结束'].map(id=>({id,label:id}))
const current=computed(()=>reports.value.find(r=>r.preview.stamp===selectedReport.value))
const insights=computed(()=>{
  const r=current.value
  if(!r?.first.submitted)return
  const lines=contrast(r.learners,r.preview.draft.type)
  const diag=stepDiagnostics(r)
  const groups=confidenceGroups(r.learners)
  if(r.retest.submitted||lines.length||diag.lines.length||groups.length)return {lines,diag,groups}
})
const source=computed(()=>{
  const stamp=current.value?.sourceCheck
  return stamp?reports.value.find(r=>r.preview.stamp===stamp):undefined
})
const comparison=computed(()=>current.value && followUp(current.value,reports.value))
function reportTitle(r:Report){
  const typeTitle=templates[r.preview.draft.type].title
  return r.preview.title.endsWith(typeTitle)?r.preview.title:r.preview.title+' · '+typeTitle
}
const topics=computed(()=>[...new Map(reports.value.map(r=>[r.preview.nodeId,r.preview.node])).entries()])
const filtered=computed(()=>reports.value.filter(r=>
  (!filterNode.value||r.preview.nodeId===filterNode.value)&&(state.value==='全部'||!!r.closed===(state.value==='已结束'))))
watch([filterNode,state],()=>page.value=1)
watch(()=>filtered.value.length,n=>page.value=Math.max(1,Math.min(page.value,Math.ceil(n/5))))
const visibleReports=computed(()=>filtered.value.slice((page.value-1)*5,page.value*5))
const panel=ref<HTMLElement>()
let returnStamp:string|undefined
let listScroll=0
watch(()=>props.initialReport,v=>{returnStamp=undefined;selectedReport.value=v})
function scrollArea(){return panel.value?.closest<HTMLElement>('.prep-body')}
watch(page,()=>scrollArea()?.scrollTo({top:0}),{flush:'post'})
function openReport(r:Report){
  returnStamp=r.preview.stamp
  listScroll=scrollArea()?.scrollTop??0
  selectedReport.value=r.preview.stamp
}
watch(selectedReport,async stamp=>{
  await nextTick()
  const root=panel.value
  if(!root)return
  const row=Array.from(root.querySelectorAll<HTMLElement>('.report-row')).find(el=>el.dataset.stamp===returnStamp)
  const target=stamp?root.querySelector<HTMLElement>('.back-link'):row
  scrollArea()?.scrollTo({top:row?listScroll:0})
  const focusTarget=target??root
  focusTarget.focus({preventScroll:true})
  row?.scrollIntoView({block:'nearest'})
})
const ongoing=computed(()=>reports.value.filter(r=>!r.closed&&r.preview.nodeId===lesson.value?.nodeId&&r.preview.draft.type===type.value))
const lesson=computed(()=>lessons.value.find(r=>r.key===key.value)?.lesson)
const sources=computed(()=>tasks.value.filter(t=>{
  try{return t.classId===props.room && t.status!=='DRAFT' && JSON.parse(t.knowledgeNodeIdsJson).includes(lesson.value?.nodeId)}
  catch{return false}
}))
const stages={first:'首次作答',support:'提示后作答',retest:'独立复测'} as const
function pathRows(learners:Learner[]){
  return paths(learners).map(([path,people])=>({path,people,results:path.split(' → ')}))
}
const variants:Record<Type,string[][]>={
  PAIR:[['1123, -2123, -1123, -1123','2144, -1144, -2144, -2144, -2144']],
  LIST:[['8, 6, 0','2, 9, 7, 0']],
  DICT:[['2, 8, 2, 2, 2','4, 5, 6, 4']],
  JOIN:[['0, 2, 1, 0','3, 0, 2, 0'],['2, 0, 3','0, 1, 0, 4, 1']],
  SUM:[['5, -2, 3, 1','-2, 4, 1'],['2, 4, -3','1, -3, 4, 3']],
  UNIQUE:[['3, 2, 3, 4','5, 1, 5, 1'],['2, 3, 2','1, 4, 1, 3, 2']],
  POSITIVE:[['0, 4, -3','2, -1, 0, 1'],['3, -1, 0, 2, 1','-1, 0, 2']]
}
const used=computed(()=>seenInputs(reports.value,type.value??''))
const repeated=computed(()=>used.value.has(inputKey(numbers(retest.value))))
const review=computed(()=>used.value.has(inputKey(numbers(first.value))))
function resetNumbers(){
  const preset=type.value && templates[type.value]
  const options=preset && type.value?[[preset.first,preset.retest],...variants[type.value]]:[]
  const pair=options.find(pair=>pair.every(v=>!used.value.has(inputKey(numbers(v)))))
  first.value=pair?.[0]??''
  retest.value=pair?.[1]??''
}
function resetExercise(){
  taskId.value=undefined
  preview.value=undefined
  const title=lesson.value?.title??''
  const source=reports.value.find(r=>r.preview.stamp===lesson.value?.sourceCheck&&r.preview.nodeId===lesson.value?.nodeId)
  if(source){type.value=source.preview.draft.type;resetNumbers();return}
  const prior=reports.value.find(r=>r.preview.nodeId===lesson.value?.nodeId && r.retest.submitted)?.preview.draft.type
  if((title.startsWith('补讲 · ') || lesson.value?.note?.startsWith('依据 · ')) && prior){type.value=prior;resetNumbers();return}
  type.value=/复合键|多键/.test(title)?'PAIR':/列表操作|栈操作/.test(title)?'LIST':/字典计数|词频/.test(title)?'DICT':/左连接|表合并|连接键|left join/i.test(title)?'JOIN'
    :/正数计数|统计正数/.test(title)?'POSITIVE':/求和|累加/.test(title)?'SUM':/去重/.test(title)?'UNIQUE':undefined
  resetNumbers()
}
function start(){
  const selected=lessons.value.find(r=>r.key===props.initialLesson)
  key.value=selected?.key||lessons.value.find(r=>new Date(r.lesson.end).getTime()>Date.now())?.key||''
  resetExercise()
  editing.value=true
}
// Only open an editor for a lesson actually loaded in this class. No exercise is published here.
const ready=ref(false)
watch([()=>props.initialLesson,lessons,ready],([id,list,loaded])=>{
  if(!loaded || editing.value)return
  if(id && list.some(r=>r.key===id)) start()
},{immediate:true})
watch(key,resetExercise)
watch(type,resetNumbers)
watch([key,type,first,retest,taskId],()=>{preview.value=undefined},{flush:'sync'})
async function load(){
  busy.value=true
  invalidateClassEvidence(props.room)
  try{
    reports.value=(await get<Report[]>(api+'?classId='+props.room)).sort((a,b)=>b.opened.localeCompare(a.opened))
    failed.value=false;ready.value=true
  }catch{failed.value=true}finally{busy.value=false}
}
onMounted(()=>{
  void load()
  void getTasks({classId:props.room,page:1,pageSize:500}).then(r=>{tasks.value=r.data.records}).catch(()=>{})
})
function numbers(text:string){
  const fields=text.trim().split(/[,，]/).map(s=>s.trim())
  return fields.every(v=>/^-?\d{1,4}$/.test(v))?fields.map(Number):[]
}
async function verify(){
  const a=numbers(first.value),b=numbers(retest.value)
  if(!type.value)return ElMessage.warning('请选择适合本课的验题类型')
  if(!lesson.value || [a,b].some(v=>v.length<2||v.length>8))return ElMessage.warning('请选择课次，每组填入 2 至 8 个用逗号分隔的整数')
  busy.value=true
  try{
    preview.value=await post<Preview>(api+'/preview',{classId:props.room,lessonKey:key.value,revision:lesson.value.revision,
      type:type.value,first:a,retest:b,taskId:taskId.value})
  }finally{busy.value=false}
}
async function publish(){
  if(!preview.value?.distinguishable || busy.value || repeated.value)return
  busy.value=true
  try{
    const {stamp,draft}=preview.value
    const id=await post<string>(api,{stamp,draft})
    await load()
    const saved=reports.value.find(r=>r.preview.stamp===id)
    if(failed.value||!saved)return ElMessage.warning('已收到回执，请刷新核对练习状态')
    if(saved.closed)return ElMessage.warning('这组练习已结束，请更换数据后重新验题')
    state.value='全部';filterNode.value=undefined;page.value=1
    openReport(saved)
    listScroll=0
    editing.value=false
    ElMessage.success('课堂练习已开放，学生可从本班任务中心进入')
  }finally{busy.value=false}
}
async function reply(r:Report){
  const result=await ElMessageBox.prompt('完成复测后可看讲评。提前结束时，已参与的学生也可查看。','课堂讲评',{
    inputType:'textarea',inputValue:r.feedback||'',inputPlaceholder:'说明下一步怎么核对，或安排补讲的时间和内容',
    inputValidator:s=>!!s?.trim()&&s.length<=300 || '请填写 1 至 300 字',confirmButtonText:'发布讲评',cancelButtonText:'取消'
  }).catch(()=>null)
  if(!result)return
  busy.value=true
  try{
    await post(api+'/'+r.preview.stamp+'/feedback',{classId:props.room,text:result.value})
    ElMessage.success('讲评已保存')
    await load()
  }finally{busy.value=false}
}
async function close(r:Report){
  if(!await ElMessageBox.confirm('结束后不能再提交。已参与者可只读查看首题解析和讲评，未复测者不显示复测答案。','结束这次课堂练习？').then(()=>true,()=>false))return
  busy.value=true
  try{await post(api+'/'+r.preview.stamp+'/close?classId='+props.room,{});await load()}finally{busy.value=false}
}
</script>
<template>
  <section ref="panel" class="checks" tabindex="-1" aria-label="课堂反馈">
    <el-alert v-if="failed" title="未能获取最新反馈，请刷新" type="warning" :closable="false"/>
    <div v-if="!selectedReport" class="workspace-card report-list">
      <header class="toolbar">
        <div v-if="reports.length" class="tools filters">
          <SegmentedControl v-model="state" label="练习状态" variant="inline" :options="stateOptions"/>
          <el-select class="topic" clearable filterable v-model="filterNode" aria-label="按知识点筛选练习" placeholder="全部知识点">
            <el-option v-for="[id,label] in topics" :key="id" :label="label" :value="id"/>
          </el-select>
        </div>
        <div class="tools list-actions">
          <el-button :icon="Refresh" :loading="busy" @click="load">刷新</el-button>
          <el-button type="primary" :icon="Plus" @click="start" :disabled="!lessons.length || busy || failed">发起练习</el-button>
        </div>
      </header>
      <el-skeleton v-if="!ready && busy" :rows="3"/>
      <ListEmpty v-else-if="!filtered.length && !failed" :title="reports.length?'没有符合条件的练习':lessons.length?'暂无课堂练习':'请先在教学日程安排带有知识点的课次'"/>
      <template v-if="visibleReports.length">
        <div class="report-grid columns" aria-hidden="true">
          <span>练习</span><span>已作答 / 全班</span><span>复测答对 / 复测人数</span>
        </div>
        <button v-for="r in visibleReports" :key="r.preview.stamp" type="button" class="report-grid report-row"
          :data-stamp="r.preview.stamp" @click="openReport(r)">
          <span class="identity">
            <el-tag :type="r.closed?'info':'primary'" effect="light" size="small">{{r.closed?'已结束':'作答中'}}</el-tag>
            <strong>{{reportTitle(r)}}</strong>
            <small>{{r.preview.node}} · {{r.opened.slice(0,16).replace('T',' ')}}</small>
          </span>
          <span class="count"><span class="count-label">已作答</span><b>{{r.first.submitted}}</b> / {{r.enrolled}}</span>
          <span class="count"><span class="count-label">复测答对</span><template v-if="r.retest.submitted"><b>{{r.retest.correct}}</b> / {{r.retest.submitted}}</template><template v-else>—</template></span>
          <span class="view">查看详情</span>
        </button>
        <footer v-if="filtered.length>5">
          <small>共 {{filtered.length}} 次练习</small>
          <el-pagination small layout="prev,pager,next" :pager-count="5" :page-size="5" :total="filtered.length" v-model:current-page="page"/>
        </footer>
      </template>
    </div>
    <div v-else-if="!current" class="workspace-card report-list">
      <div class="toolbar">
        <el-button @click="selectedReport=undefined">查看全部练习</el-button>
        <el-button :icon="Refresh" :loading="busy" @click="load">刷新</el-button>
      </div>
      <el-skeleton v-if="busy" :rows="3"/>
      <ListEmpty v-else-if="!failed" title="未找到所选练习"/>
    </div>
    <article v-else :key="current.preview.stamp">
      <TaskDetailHeader compact class="workspace-card" :back-label="returnStamp?'返回列表':'查看全部练习'"
        @back="selectedReport=undefined" :title="reportTitle(current)" :status="current.closed?'已结束':'作答中'" :tone="current.closed?'closed':'primary'">
        <template #context>
          <span>{{current.preview.node}}</span>
          <span>{{current.opened.slice(0,16).replace('T',' ')}} 开放</span>
          <span v-if="current.preview.sourceTask">关联任务 · {{current.preview.sourceTask}} #{{current.preview.draft.taskId}}</span>
        </template>
        <template #actions>
          <div class="tools">
            <el-button :icon="Refresh" :loading="busy" @click="load">刷新</el-button>
            <el-button v-if="!current.closed" :disabled="busy" @click="close(current)">结束练习</el-button>
          </div>
        </template>
      </TaskDetailHeader>
      <div class="workspace-card report-body">
        <div class="toolbar">
          <div class="attendance">
            <span>已作答 <b>{{current.first.submitted}}</b> / {{current.enrolled}} 人</span>
            <span v-if="current.first.submitted && current.unanswered">未作答 <b>{{current.unanswered}}</b> 人</span>
            <span v-if="current.examples">想看例子 <b>{{current.examples}}</b> 人</span>
          </div>
          <div class="tools">
            <el-button v-if="current.retest.submitted" :disabled="busy||failed" @click="emit('reteach',current)">按本次复测补讲</el-button>
            <el-button type="primary" :plain="!!current.feedback" :disabled="busy" @click="reply(current)">{{current.feedback?'修改讲评':'发布讲评'}}</el-button>
          </div>
        </div>
        <div v-if="current.feedback" class="reply"><h4>课堂讲评</h4><p>{{current.feedback}}</p></div>
        <InfoPanel v-if="!current.first.submitted && current.learners.length">
          <template #title>未首答名单（{{current.unanswered}} 人）</template>
          {{current.learners.map(l=>l.name+' #'+l.studentId).join('、')}}
        </InfoPanel>
        <div v-if="current.first.submitted" class="stages">
          <section v-for="(label,k) in stages" :key="k">
            <h4>{{label}}</h4>
            <template v-if="current[k].submitted">
              <p><strong>{{current[k].correct}}</strong> / {{current[k].submitted}} 人答对</p>
              <small v-if="current[k].unsure">{{current[k].unsure}} 人没把握</small>
            </template>
            <p v-else>暂无作答</p>
          </section>
        </div>
        <small v-if="current.first.submitted && current.plannedStart && current.opened<current.plannedStart" class="note" :title="timing(current)">课前开放，首答不作为课后验证。</small>
        <small v-else-if="current.first.submitted && current.sourceCheck" class="note">{{timing(current)}}</small>
        <small v-if="current.learners.some(l=>[l.first,l.support,l.retest].some(m=>m&&!m.steps&&!m.outputRows))">含旧版仅数值记录，答对人数包含这些作答，不能据此验证过程。</small>
        <InfoPanel v-if="comparison">
          <template #title>上次复测 → 本次首答 · 同一批 {{comparison.count}} 人</template>
          <p>{{comparison.baseline}}。上次复测错误 {{comparison.missed}} 人，其中本次首答正确 {{comparison.improved}} 人。</p>
          <p v-if="comparison.improvedNames">上次错、本次首答对 · {{comparison.improvedNames}}</p>
          <p v-if="comparison.still">两次均错 · {{comparison.still}}</p>
          <p v-if="comparison.slipped">由对转错 · {{comparison.slipped}}</p>
          <p v-for="line in repeatedTrace(source,current)" :key="line">{{line}}</p>
          <p v-if="comparison.late">有 {{comparison.late}} 人在本次开放后才完成旧复测，该次记录未纳入对照。</p>
          <p v-if="source">关联补讲前练习：{{source.preview.title}}（上次复测 {{source.retest.correct}} / {{source.retest.submitted}} 人答对） <el-button data-intent="view" link type="primary" @click="selectedReport=source.preview.stamp">查看补讲前练习</el-button></p>
          <small>仅比较本次开放前完成上次复测、且本次已首答的学生。题目难度可能不同，不能据此认定补讲效果。</small>
        </InfoPanel>
        <InfoPanel v-else-if="source">
          <template #title>补讲前练习关联 · {{source.preview.title}}</template>
          <p>补讲前复测答对 {{source.retest.correct}} / {{source.retest.submitted}} 人。待学生完成本次首答后自动生成同人换题对照。 <el-button data-intent="view" link type="primary" @click="selectedReport=source.preview.stamp">查看补讲前练习</el-button></p>
        </InfoPanel>
        <div v-if="current.first.submitted" class="analysis" :class="{'paths-only':!insights}">
          <section class="paths">
            <h4>作答路径</h4>
            <div class="path-grid path-head" aria-hidden="true">
              <span>首答</span><span>提示后</span><span>复测</span><span>人数</span>
            </div>
            <InfoPanel v-for="{path,people,results} in pathRows(current.learners)" :key="path" class="path-item">
              <template #title>
                <span class="path-grid">
                  <span v-for="(label,i) in ['首答','提示后','复测']" :key="label">
                    <span class="sr-stage">{{label}}</span>
                    <span class="result" :data-result="results[i]">{{results[i] ?? '—'}}</span>
                  </span>
                  <strong>{{people.length}}<span class="sr-stage">人</span></strong>
                </span>
              </template>
              <section v-for="l in people" :key="l.studentId" class="learner">
                <b>{{l.name}} #{{l.studentId}}</b>
                <div v-for="(label,k) in stages" :key="k"><span>{{label}}</span>{{describe(l[k])}}</div>
              </section>
            </InfoPanel>
            <p v-if="!current.learners.length">暂无学生记录</p>
          </section>
          <section v-if="insights" class="insights">
            <div class="review-ref">
              <h4>讲评参考</h4>
              <p v-for="line in insights.lines" :key="line"><b>{{line}}</b></p>
              <p v-if="current.retest.submitted">{{focus(current)}}</p>
              <ul v-if="insights.diag.lines.length" class="diag-list" :aria-label="insights.diag.stage+'首偏步诊断'">
                <li v-for="line in insights.diag.lines" :key="line">{{insights.diag.stage}}首偏步 · {{line}}</li>
              </ul>
            </div>
            <InfoPanel v-for="group in insights.groups" :key="group.label" class="confidence">
              <template #title>{{group.label}} <b>{{group.people.length}} 人</b></template>
              {{group.people.map(l=>l.name+' #'+l.studentId).join('、')}}
            </InfoPanel>
          </section>
        </div>
        <InfoPanel><template #title>题目与反例</template>
          <p v-for="(q,i) in [current.preview.first,current.preview.retest]" :key="q.question">{{q.question}}<br>{{q.reasoning}} 常见误答 {{q.alternative}}，{{q.mistake}}<span v-if="current.preview.draft.type==='JOIN'">忽略重复匹配得 {{(i?current.preview.draft.retest:current.preview.draft.first).length}} 行。</span></p>
        </InfoPanel>
      </div>
    </article>
    <el-dialog v-model="editing" append-to-body title="发起课堂练习" class="editor-dialog" width="min(800px,95vw)" :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy">
      <div class="builder">
        <el-form class="editor-grid" label-position="top" :disabled="busy">
          <el-form-item label="本班课次"><el-select v-model="key" aria-label="本班课次">
            <el-option v-for="r in lessons" :key="r.key" :value="r.key" :label="r.lesson.start.slice(5,10)+' · '+r.lesson.title"/>
          </el-select></el-form-item>
          <el-form-item label="来源任务（可选）"><el-select v-model="taskId" clearable filterable aria-label="来源任务" placeholder="关联本班同知识点任务" no-data-text="没有同知识点的正式任务">
            <el-option v-for="t in sources" :key="t.id" :value="t.id" :label="t.taskTitle+' · #'+t.id"/>
          </el-select></el-form-item>
          <el-form-item class="editor-wide" label="反例验题类型"><SegmentedControl v-model="type" :disabled="busy" variant="inline" label="反例验题类型" :options="templateOptions" /></el-form-item>
          <template v-if="type">
          <el-form-item :label="'首题 · '+templates[type].label"><el-input v-model="first" maxlength="60" aria-label="首题数据"/></el-form-item>
          <el-form-item :label="'独立复测 · '+templates[type].label"><el-input v-model="retest" maxlength="60" aria-label="复测数据"/></el-form-item>
          </template>
        </el-form>
        <ContextNote v-if="lesson?.sourceCheck && new Date(lesson.start).getTime()>Date.now()">补讲尚未到计划时间。现在开放的首答不能当作补讲后的验证。</ContextNote>
        <ContextNote v-if="ongoing.length">该点还有 {{ongoing.length}} 次同类练习开放中。建议先结束上一轮。新题开放后的旧复测不参与本轮对照。</ContextNote>
        <p v-if="type==='PAIR'">首位 1 表示甲店、2 表示乙店，后三位是订单号。1111 表示甲店 111 下单，-2111 表示乙店 111 退款。请加入跨店同号和同一订单多笔退款。</p>
        <p v-if="type==='LIST'">正数追加到末尾，0 弹出末项。让末项区别于列表长度和从头删除后的末项。</p>
        <p v-if="type==='DICT'">穿插重复键，让最后一个键的次数区别于连续次数和字典键数。</p>
        <p v-if="type==='SUM'">每题至少三个数，包含正负数。让总和区别于末项、末两项之和及所有数的乘积。</p>
        <p v-if="type==='UNIQUE'">两题都需要不相邻的重复值，例如 1, 2, 1。</p>
        <p v-if="type==='POSITIVE'">每题都要有零、负数和大于 1 的正数，区分计数和求和。</p>
        <el-alert v-if="repeated" type="warning" :closable="false" title="本班已用过这组复测数据，学生可能看过解析。请换一组复测数据。"/>
        <el-alert v-if="review" type="warning" :closable="false" title="首题已用过，可用于回顾，本轮不做跨次首答对照。"/>
        <ContextNote v-if="type&&!first&&!retest">预设数据已用完，请自拟两组新数据。</ContextNote>
        <ContextNote v-if="lesson && new Date(lesson.end).getTime()<=Date.now()">所选课次已结束，开放后学生仍可立即作答。</ContextNote>
        <ContextNote v-if="!type">请选择适合本课的验题类型。验题后仍需手动开放练习。</ContextNote>
        <ContextNote v-else-if="!preview">每组填入 2 至 8 个整数，以逗号分隔。验题后可核对正确答案和常见误答。</ContextNote>
        <template v-else>
          <el-alert :closable="false" show-icon :type="preview.distinguishable?'success':'warning'"
            :title="preview.distinguishable?'两题通过预设错解检查，且复测答案已变化。':'两组数据仅调序、两题答案相同或无法区分预设错解。请更换数据。'"/>
          <div class="examples">
            <div v-for="(q,i) in [preview.first,preview.retest]" :key="i">
              <small>{{i?'独立复测':'首次作答'}} · {{preview.node}}</small>
              <h3>{{q.question}}</h3>
              <b>正确 {{q.expected}}</b>　<span>常见误答 {{q.alternative}}</span>
              <p>{{q.reasoning}}</p>
              <p v-if="preview.draft.type==='POSITIVE'">每题均需大于 1 的正数、负数和零，才能检验边界。</p>
              <p v-if="preview.draft.type==='JOIN'">漏留未匹配行得 {{q.alternative}} 行，忽略重复匹配得 {{(i?preview.draft.retest:preview.draft.first).length}} 行。请同时包含 0 和大于 1 的次数。</p>
            </div>
          </div>
          <dl class="guidance">
            <dt>常见误解</dt><dd>{{preview.first.mistake}}</dd>
            <dt>首次答错提示</dt><dd>{{preview.first.hint}}</dd>
          </dl>
        </template>
      </div>
      <template #footer>
        <small class="unscored" v-if="preview">课堂练习不计入成绩</small>
        <el-button :disabled="busy" @click="editing=false">取消</el-button>
        <el-button v-if="!preview" type="primary" :disabled="!type||repeated" :loading="busy" @click="verify">反例验题</el-button>
        <el-button v-else type="primary" :loading="busy" :disabled="repeated || !preview.distinguishable || reports.some(r=>r.preview.stamp===preview?.stamp)" @click="publish">
          {{reports.some(r=>r.preview.stamp===preview?.stamp)?'该练习已发起':'向本班开放练习'}}
        </el-button>
      </template>
    </el-dialog>
  </section>
</template>
<style scoped>
.checks{container-type:inline-size;font-variant-numeric:tabular-nums}
.report-list,.report-body{padding:18px 22px}
.toolbar,.tools,footer{display:flex;align-items:center;flex-wrap:wrap;gap:10px}
.toolbar{justify-content:space-between;margin-bottom:16px}
.tools .el-button{margin:0}
.list-actions{margin-left:auto}
.filters{display:grid;grid-template-columns:auto 208px}
.identity .el-tag--info{--el-tag-text-color:#566474}
.identity strong{text-wrap:pretty}
@media(min-width:761px) and (max-height:780px){
  .checks .report-list{padding-block:12px}
  .report-list .toolbar{margin-bottom:10px}
  .report-list .report-row{padding-block:9px}
  .report-list footer{padding-top:8px}
}
.report-grid{display:grid;grid-template-columns:minmax(0,1fr) 116px 162px 80px;align-items:center;gap:12px;padding:0 14px;text-align:center}
.columns{background:#f3f7f7;color:#40565f;font-size:13px;font-weight:600;border-radius:8px;min-height:38px}
.columns span:first-child{text-align:left}
.report-row{width:100%;border:0;background:transparent;color:#34474f;font:inherit;font-size:14px;cursor:pointer;padding-block:14px}
.report-row+.report-row{border-top:1px solid var(--rule)}
.report-row:hover,.report-row:focus-visible{background:#f3faf8}
.report-row:focus-visible{outline:2px solid var(--el-color-primary);outline-offset:-2px}
.identity{display:grid;grid-template-columns:auto minmax(0,1fr);align-items:center;gap:4px 10px;text-align:left;overflow-wrap:anywhere}
.identity strong{color:#20363e;font-size:15px;line-height:1.5}
.identity small{grid-column:2;color:var(--muted)}
.count{color:#637083;font-variant-numeric:tabular-nums}
.count b{color:#20363e;font-size:16px}
.count-label{position:absolute;clip-path:inset(50%);width:1px;height:1px;overflow:hidden}
.view{color:var(--ws-blue);font-weight:500;text-align:right}
footer{justify-content:flex-end;gap:18px;border-top:1px solid var(--rule);padding-top:14px}
article{display:grid;gap:14px;overflow-wrap:anywhere;grid-template-columns:minmax(0,1fr)}
article :deep(.title-row h1){text-wrap:balance}
article :deep(.status-chip.closed){color:#52616f;background:#f0f2f6}
.report-body > .info-panel{border-top:1px solid var(--rule);padding-top:6px;margin-bottom:0}
.stages{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));background:#f4f8f8;border-radius:10px;padding:14px 0;margin-bottom:10px}
.stages section{padding:0 18px}
.stages section+section{border-left:1px solid #dce6e5}
.stages strong{font-size:20px;color:#123b36}
.stages p{margin:2px 0 0;line-height:32px}
@container(max-width:780px){
  .report-list,.report-body{padding:14px}
  .report-grid{grid-template-columns:minmax(0,1fr) 90px 130px 66px;gap:8px;padding-inline:8px}
  .filters{grid-template-columns:auto 164px}
}
@container(max-width:660px){
  .columns{display:none}
  .report-row{grid-template-columns:auto 1fr auto;text-align:left;padding-inline:0;font-size:13px;border-top:1px solid var(--rule)}
  .identity{grid-column:1/-1}
  .identity small{grid-column:1/-1}
  .count-label{position:static;clip-path:none;width:auto;height:auto;margin-right:4px}
  .count b{font-size:14px}
  .stages{grid-template-columns:1fr;padding:4px 12px}
  .stages section{display:flex;align-items:center;flex-wrap:wrap;gap:0 8px;padding:6px 0}
  .stages section+section{border-left:0;border-top:1px solid #dce6e5}
  .stages p{margin:0 0 0 auto}
  .stages strong{font-size:16px}
}
@container(max-width:620px){
  .filters{display:flex;flex:1 1 190px}
  .topic{width:100%}
}
@container(max-width:474px){
  .toolbar>.tools{width:100%}
  .list-actions{justify-content:space-between}
  .report-body .tools .el-button{padding-inline:10px;font-size:13px}
  footer{justify-content:space-between;gap:6px}
}
@container(min-width:312px) and (max-width:474px){
  .report-list header:has(.filters){display:grid;grid-template-columns:minmax(0,1fr) auto auto;gap:8px}
  .report-list header:has(.filters) .tools{display:contents}
  .filters .segmented-control{grid-column:1/-1;justify-self:start}
  .filters .topic{grid-area:2/1/3/2}
  .list-actions .el-button{justify-self:end;padding-inline:7px;font-size:13px}
}
@container(max-width:340px){
  .report-row{grid-template-columns:1fr auto;gap:5px}
  .view{grid-area:2/2/4/3}
  .count{grid-column:1}
}

.attendance{display:flex;flex-wrap:wrap;gap:4px 20px;color:#516970;font-size:13px}
.attendance b,.path-grid strong{color:#20363e;font-size:15px}
.analysis{display:grid;grid-template-columns:minmax(0,1.55fr) minmax(280px,1fr);gap:24px;margin:18px 0;align-items:start}
.analysis.paths-only{grid-template-columns:1fr}
.report-body h4{font-size:15px;color:#20363e;margin:0;line-height:24px}
.paths{--action:64px;min-width:0}
.path-grid{display:grid;grid-template-columns:1fr 1.35fr 1fr .85fr;text-align:center;align-items:center}
.path-head{margin-top:10px;padding:7px var(--action) 7px 0;background:#f3f7f7;color:#40565f;font-size:13px;font-weight:600;border-radius:6px}
.path-item{margin:0;border-bottom:1px solid #edf0f5}
.path-item :deep(.info-toggle){gap:0;padding:0;min-height:40px;border-radius:5px}
.path-item :deep(.info-toggle > span:first-child){flex:1}
.path-item :deep(.action){width:var(--action);padding:0;background:none;text-align:center}
.path-item :deep(.info-toggle:is(:hover,[aria-expanded=true])){background:#f3faf8}
.path-item :deep(.info-content){max-height:clamp(160px,35vh,380px);overflow:auto;padding:0 12px;background:#f8fafb}
.sr-stage{position:absolute;width:1px;height:1px;overflow:hidden;clip-path:inset(50%)}
.result{color:#586b73}
.result:is([data-result="对"],[data-result="错"]){display:inline-block;min-width:36px;line-height:23px;font-weight:600;border-radius:6px;color:#116855;background:#e6f7f1}
.result[data-result="错"]{background:#fff0ed;color:#a93e31}
.learner{padding:10px 0;color:#34474f}
.learner+.learner{border-top:1px solid #dfe9e8}
.learner div{display:grid;grid-template-columns:76px 1fr;margin-top:4px}
.learner span{color:#586b73}
.insights{min-width:0;overflow-wrap:anywhere}
.confidence{border-top:1px solid #e1ebe9;padding-top:6px}
.confidence b{margin-left:6px;color:#20363e}
@container(max-width:700px){.analysis{grid-template-columns:1fr;gap:16px}}
@container(max-width:400px){
  .paths{--action:40px}
  .attendance{gap:4px 10px}
  .path-item :deep(.info-toggle){min-height:44px}
}
.guidance { display:grid; grid-template-columns:max-content minmax(0,1fr); gap:6px 14px; margin:0; line-height:1.6; font-size:13px }
.guidance dt { color:#637388 }
.guidance dd { margin:0; overflow-wrap:anywhere }
h3,p{margin:0}h3{font-size:16px;line-height:1.6;margin:4px 0 8px;color:#193c40}
small,p{color:#516970;font-size:14px;line-height:1.7}small{font-size:13px}p{margin:4px 0}
.reply{white-space:pre-line;overflow-wrap:anywhere;margin-top:12px}
.note{font-size:13px;color:#81592a}
.review-ref{margin-bottom:12px}
.review-ref p,.reply p{margin:8px 0;line-height:1.8}
.report-body .reply h4{color:#096d62}
.diag-list{margin:6px 0 0;padding-left:18px;color:#2c4d52;font-size:13px;line-height:1.65}
.examples{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:16px;margin:14px 0}
.examples>div{padding:15px;background:#f4f8f8;border-radius:8px}
.examples b{color:#007569}.examples span{color:#985620}
.unscored{margin-right:12px}
.builder .editor-grid{margin-bottom:var(--editor-gap)}
@media(max-width:620px){.examples{grid-template-columns:1fr}}
</style>
