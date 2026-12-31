<script setup lang="ts">
import SegmentedControl from '../shared/SegmentedControl.vue'
import InfoPanel from '../shared/InfoPanel.vue'
import {computed, nextTick, onBeforeUnmount, ref, watch} from 'vue'
import {Document,Right,Clock,Calendar,Warning,Select} from '@element-plus/icons-vue'
import {ElMessage} from 'element-plus'
import {get,post,studio,type Lesson,type Row} from '../../api/teaching'
import type {CourseResource} from '../../api/resources'

interface Edition {
  from:string; to:string; notice:string
  unchanged:number; moved:number; changed:number; ambiguous:number; missing:number; added:number
  details:{status:string;from:string;to:string;original:string;replacement:string}[]
}
interface Plan {
  steps:{key:string;before:Lesson;after:Lesson;resource:string}[]
  edition?:Edition
  orderFix?:{requestedStart:string;prerequisite:string;dependent:string}
  conflicts:string[]; warnings:string[]
  tasks:{id:number;title:string;deadline:string;early:boolean;usesFile:boolean;status?:string}[]
}
interface Receipt {time:string;plan:Plan}
const props=defineProps<{room:number;rows:Row[];resources:CourseResource[]}>()
const emit=defineEmits<{saved:[rows:Row[]]}>()
const endpoint=studio+'/changes'
const visible=ref(false),busy=ref(false),failed=ref(false)
const keepOrder=ref(true),panel=ref<HTMLElement>()
const mode=ref('调课'),days=ref(1),direction=ref(1),selected=ref<string[]>([])
const source=ref<number>(),target=ref<number>()
const history=ref<Receipt[]>([]),preview=ref<{plan:Plan;stamp:string}>()
const plan=computed(()=>preview.value?.plan)
const edition=computed(()=>plan.value?.edition)
const changeSummary=computed(()=>{
  const e=edition.value
  if(!e)return ''
  if(!e.details.length&&!e.unchanged)return '需要人工核对'
  return [[e.changed,'处疑似改写'],[e.moved,'处移位'],[e.ambiguous,'处待核对'],[e.missing,'处未定位'],[e.added,'处未配对'],[e.unchanged,'处未变']]
    .filter(([n])=>n).map(([n,label])=>n+' '+label).join('　')
})
function splitDiff(text:string,other:string){
  if(!text||!other||text===other)return [text,'','']
  const a=Array.from(text),b=Array.from(other)
  let start=0,end=0
  const max=Math.min(a.length,b.length)
  while(start<max && a[start]===b[start])start++
  while(end<max-start && a[a.length-end-1]===b[b.length-end-1])end++
  // Highlight whole identifiers (mean → median), including insertions inside a name.
  const word=(c?:string)=>!!c && /[a-zA-Z0-9_]/.test(c)
  if(word(a[start])||word(b[start])){
    while(start && word(a[start-1]))start--
    while(end && word(a[a.length-end]))end--
  }
  return [a.slice(0,start).join(''),a.slice(start,a.length-end).join(''),a.slice(a.length-end).join('')]
}
const future=computed(()=>props.rows.filter(r=>Date.parse(r.lesson.start)>Date.now()))
const sources=computed(()=>{
  const count=new Map<number,number>()
  for(const {lesson:{resourceId:id}} of future.value)if(id)count.set(id,(count.get(id)??0)+1)
  return props.resources.filter(m=>count.has(m.id)).sort((a,b)=>count.get(b.id)!-count.get(a.id)!)
})
const targets=computed(()=>props.resources.filter(m=>m.id!==source.value))
const replacing=computed(()=>mode.value==='资料换版')
const options=computed(()=>future.value.filter(r=>!replacing.value || (source.value && r.lesson.resourceId===source.value)))
const input=computed(()=>({
  classId:props.room,
  rows:options.value.filter(r=>selected.value.includes(r.key)).map(r=>({key:r.key,revision:r.lesson.revision})),
  days:replacing.value?0:days.value*direction.value,
  keepOrder:!replacing.value && keepOrder.value,
  replacementId:replacing.value?target.value:null
}))
const valid=computed(()=>input.value.rows.length>0 && (replacing.value?!!target.value:!!days.value))
const time=(value:string)=>value.replace('T',' ').slice(0,16)
const when=(value:string)=>time(value).slice(5)
const openTasks=computed(()=>plan.value?.tasks.filter(t=>edition.value || !['CLOSED','GRADED'].includes(t.status??''))??[])
const closedCount=computed(()=>(plan.value?.tasks.length??0)-openTasks.value.length)
function inverse(a:Plan,b:Plan){
  return a.steps.length===b.steps.length && a.steps.every(x=>b.steps.some(y=>x.key===y.key &&
    x.before.start===y.after.start && x.before.end===y.after.end && x.after.start===y.before.start && x.after.end===y.before.end))
}
const lastPair=computed(()=>{
  const recent=history.value.filter(r=>!r.plan.edition)
  const prev=recent[0]?.plan
  if(!prev?.orderFix || prev.steps.length!==2)return
  let count=1
  while(recent[count]?.plan.orderFix && inverse(recent[count-1]!.plan,recent[count]!.plan))count++
  if(count%2===0)return
  if(!prev.steps.every(s=>Date.parse(s.before.start)>Date.now() && future.value.some(r=>r.key===s.key &&
    r.lesson.revision===s.after.revision && r.lesson.start===s.after.start && r.lesson.end===s.after.end)))return
  return prev
})
const restoring=computed(()=>!!lastPair.value && !!plan.value?.orderFix && inverse(plan.value,lastPair.value))
async function restore(){
  const prev=lastPair.value
  if(!prev)return
  const moved=prev.steps.find(s=>s.after.start===prev.orderFix?.requestedStart)
  const original=prev.steps.find(s=>!prev.steps.some(x=>x.after.start===s.before.start))
  if(!moved||!original)return
  const delta=(Date.parse(original.before.start.slice(0,10))-Date.parse(moved.after.start.slice(0,10)))/86400000
  selected.value=[moved.key];direction.value=Math.sign(delta);days.value=Math.abs(delta);keepOrder.value=true
  await nextTick()
  await run()
  if(plan.value && !restoring.value){
    preview.value=undefined
    ElMessage.warning('日程或先修关系已变化，请重新选择课次')
  }
}
const states:Record<string,string>={DRAFT:'草稿',PUBLISHED:'已发布',CLOSED:'已结束',GRADED:'已评分'}
const unchanged=computed(()=>options.value.filter(row=>!selected.value.includes(row.key)))
watch(plan,async()=>{
  await nextTick()
  if(panel.value?.parentElement)panel.value.parentElement.scrollTop=0
})
let epoch=0
onBeforeUnmount(()=>{epoch++})
watch(input,()=>{preview.value=undefined},{flush:'sync'})
watch(source,()=>{target.value=undefined;selected.value=[]})
watch(mode,()=>{
  selected.value=[];preview.value=undefined
  if(mode.value==='调整记录')void readHistory()
})
function open(){
  mode.value='调课';keepOrder.value=true;preview.value=undefined;days.value=1;direction.value=1;selected.value=[]
  source.value=sources.value[0]?.id;target.value=undefined
  visible.value=true;history.value=[];void readHistory(true)
}
async function readHistory(background=false){
  const id=++epoch
  failed.value=false;busy.value=!background
  try{
    const list=await get<Receipt[]>(endpoint+'?classId='+props.room)
    if(epoch===id)history.value=list
  }catch{failed.value=true}finally{if(epoch===id)busy.value=false}
}
async function refresh(){
  const id=epoch
  const rows=await get<Row[]>(studio+'/lessons?classId='+props.room)
  if(id===epoch)emit('saved',rows)
}
async function run(){
  if(!valid.value||busy.value)return
  const id=++epoch, change=input.value, ticket=preview.value
  busy.value=true
  try{
    if(!ticket){
      const result=await post<{plan:Plan;stamp:string}>(endpoint+'/preview',change)
      if(epoch===id && change===input.value)preview.value=result
      return
    }
    await post(endpoint+'/confirm',{change,stamp:ticket.stamp})
    if(id!==epoch)return
    visible.value=false
    ElMessage.success('已更新 '+ticket.plan.steps.length+' 个课次')
    await refresh().catch(()=>ElMessage.warning('调整已保存，请刷新查看最新日程'))
  }catch{
    preview.value=undefined
    await refresh().catch(()=>{})
  }finally{busy.value=false}
}
</script>

<template>
  <el-button data-intent="edit" @click="open">调课与换版</el-button>
  <el-dialog v-model="visible" append-to-body title="调课与换版" class="editor-dialog planner-editor" width="min(824px,95vw)"
    :show-close="!busy" :close-on-click-modal="false" :close-on-press-escape="!busy" destroy-on-close>
    <div ref="panel" class="planner">
      <SegmentedControl v-model="mode" label="调整类型" variant="panel" :disabled="busy" :options="[
        {id:'调课',label:'调课',icon:Calendar}, {id:'资料换版',label:'资料换版',icon:Document}, {id:'调整记录',label:'调整记录',icon:Clock}
      ]" />
      <section v-if="mode==='调整记录'" v-loading="busy">
        <el-button v-if="failed" @click="readHistory()">重新读取记录</el-button>
        <p v-else-if="!history.length">本班暂无调整记录</p>
        <article v-for="entry in history" :key="entry.time">
          <strong>{{time(entry.time)}} · {{entry.plan.edition?'资料换版':entry.plan.orderFix?'按先修顺序调课':'调课'}}</strong>
          <p v-if="entry.plan.edition">{{entry.plan.edition.from}} → {{entry.plan.edition.to}}</p>
          <p v-for="s in entry.plan.steps" :key="s.key">{{s.before.title}}　{{time(s.before.start)}} <span v-if="!entry.plan.edition">→ {{time(s.after.start)}}</span></p>
        </article>
      </section>
      <section v-else-if="!plan">
        <div v-if="replacing" class="pair">
          <label>当前资料<el-select v-model="source" filterable placeholder="选择课次已用资料" :disabled="busy">
            <el-option v-for="m in sources" :key="m.id" :value="m.id" :label="m.resourceTitle"/>
          </el-select></label>
          <label>替换为<el-select v-model="target" filterable placeholder="选择本班新版资料" :disabled="busy">
            <el-option v-for="m in targets" :key="m.id" :value="m.id" :label="m.resourceTitle"/>
          </el-select></label>
        </div>
        <div v-else class="shift">
          <el-select v-model="direction" aria-label="调课方向" style="width:98px" :disabled="busy">
            <el-option label="顺延" :value="1"/><el-option label="提前" :value="-1"/>
          </el-select>
          <el-input-number v-model="days" :min="1" :max="366" :precision="0" aria-label="调整天数" :disabled="busy"/>天
          <small>{{keepOrder?'时段不变，按先修关系分配内容':'仅移动所选课次'}}</small>
          <el-button v-if="lastPair" data-intent="edit" class="restore" :disabled="busy" @click="restore">恢复上次调课</el-button>
        </div>
        <el-checkbox v-if="!replacing" v-model="keepOrder" :disabled="busy" class="keep-order">按先修顺序自动安排相邻两节课</el-checkbox>
        <p v-else>仅更换勾选课次使用的资料。<router-link to="/teacher/resources?action=upload">上传新版资料</router-link></p>
        <header class="impact">
          <h3>{{replacing?'引用当前资料的课次':'选择课次'}}<span>已选 {{selected.length}} / {{options.length}} 节</span></h3>
          <el-button v-if="replacing && options.length>1" text type="primary" :disabled="busy" @click="selected=unchanged.length?options.map(r=>r.key):[]">{{unchanged.length?'全选':'取消全选'}}</el-button>
        </header>
        <el-checkbox-group v-model="selected" :disabled="busy" :max="100">
          <el-checkbox v-for="r in options" :key="r.key" :value="r.key">
            <span>{{ time(r.lesson.start) }} – {{r.lesson.end.slice(11,16)}}</span>{{r.lesson.title}}
          </el-checkbox>
        </el-checkbox-group>
        <p v-if="!options.length">{{replacing?'暂无引用该资料的未来课次':'本班暂无可调整的未来课次'}}</p>
      </section>
      <section v-else aria-live="polite">
        <el-alert v-for="msg in plan.conflicts" :key="msg" type="error" :title="msg" :closable="false" show-icon/>
        <el-alert v-for="msg in plan.warnings" :key="msg" type="warning" :title="msg" :closable="false" show-icon/>
        <div v-if="restoring" class="solution restored">
          <el-icon><Select/></el-icon>
          <div><strong>两节课将恢复原来的时间和顺序</strong><p>先修关系仍然满足，其他课次不变。</p></div>
        </div>
        <div v-else-if="plan.orderFix" class="solution">
          <el-icon><Warning/></el-icon>
          <div><strong>直接{{direction===1?'顺延':'提前'}} {{days}} 天会颠倒先修顺序</strong>
            <p>建议先讲「{{plan.orderFix.prerequisite}}」，再讲「{{plan.orderFix.dependent}}」。讲义和备课笔记随内容一起调整。</p>
          </div>
        </div>
        <header class="impact">
          <h3>{{edition?'将使用新版的课次':restoring?'恢复后的授课顺序':plan.orderFix?'建议授课顺序':'时间变更'}}<span>{{plan.steps.length}} 节课</span></h3>
          <small v-if="!edition && !plan.conflicts.length && !plan.warnings.length" class="ok"><el-icon><Select/></el-icon>{{plan.orderFix?'已保留先修顺序':'未发现时间或先修冲突'}}</small>
        </header>
        <div v-for="(s,i) in plan.steps" :key="s.key" class="schedule">
          <strong><span v-if="plan.orderFix" class="index">{{i+1}}</span>{{s.before.title}}</strong>
          <span v-if="edition">{{time(s.before.start)}}</span>
          <span v-else-if="s.before.start.slice(0,4)!==s.after.start.slice(0,4)" class="dates years">{{time(s.before.start)}} <el-icon><Right/></el-icon> <b>{{time(s.after.start)}}</b></span>
          <span v-else class="dates">{{when(s.before.start)}} <el-icon><Right/></el-icon> <b>{{when(s.after.start)}}</b></span>
        </div>
        <p v-if="edition && unchanged.length">保留原版的课次：{{unchanged.map(r=>r.lesson.title).join('、')}}</p>
        <template v-if="openTasks.length">
          <h3>关联任务<span>{{openTasks.length}} 项</span></h3>
          <div v-for="t in openTasks" :key="t.id" class="task">
            <div><strong>{{t.title}}</strong><small v-if="t.status">{{states[t.status]||t.status}}</small></div>
            <div><small>{{t.deadline?time(t.deadline)+' 截止':'无截止时间'}}</small>
              <b v-if="t.early && !edition" class="warn">早于下课时间</b>
              <b v-if="edition" :class="{warn:t.usesFile}">{{t.usesFile?'仍用原版':'仅关联知识点'}}</b>
            </div>
          </div>
        </template>
        <p class="scope-note">{{openTasks.length?'任务内容和截止时间不变。':closedCount?'没有需要调整的任务。':'没有关联任务。'}}<template v-if="closedCount">{{closedCount}} 项已结束的任务不受影响。</template>{{edition?'原文件保留。':plan.orderFix?'确认后将同时更新两节课。':'仅调整所选课次的上课日期。'}}</p>
        <template v-if="edition">
          <header class="impact diff-title"><h3>讲义正文对比</h3><p>{{changeSummary}}</p></header>
          <div class="versions">
            <div><small>当前资料</small><strong>{{edition.from}}</strong></div>
            <el-icon><Right/></el-icon>
            <div><small>替换为</small><strong>{{edition.to}}</strong></div>
          </div>
          <article class="diff" v-for="(line,i) in edition.details" :key="i">
            <div class="diff-head">
              <strong>{{line.from||line.to}}<template v-if="line.to&&line.from&&line.to!==line.from"> → {{line.to}}</template></strong>
              <span>{{line.status}}</span>
            </div>
            <div class="pair">
              <div v-for="(text,index) in [line.original,line.replacement]" :key="index">
                <small>{{index?'新版':'原版'}}</small>
                <template v-if="text">
                  <span v-for="(part,k) in splitDiff(text,index?line.original:line.replacement)" :key="k" :class="{marked:k===1}">{{part}}</span>
                </template>
                <template v-else>{{line.status==='位置变动'?'正文一致，仅位置变化':'没有可对照的节选'}}</template>
              </div>
            </div>
          </article>
          <InfoPanel v-if="edition.notice && edition.notice.startsWith('各页') && !edition.notice.includes('12 项')">
            <template #title>各页开头的统一变化</template>
            <p>{{edition.notice}}</p>
          </InfoPanel>
          <el-alert v-else-if="edition.notice" :title="edition.notice" type="warning" :closable="false"/>
        </template>
      </section>
    </div>
    <template #footer>
      <el-button v-if="!plan" :disabled="busy" @click="visible=false">关闭</el-button>
      <el-button data-intent="edit" v-if="plan" :disabled="busy" @click="preview=undefined">返回修改</el-button>
      <el-button v-if="mode!=='调整记录'" type="primary" :loading="busy" :disabled="!valid || !!plan?.conflicts.length" @click="run">
        {{plan?(edition?'确认换版':restoring?'确认恢复':plan.orderFix?'确认调整两节课':'确认调课'):'预览影响'}}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.planner{color:#253f47;line-height:1.65;overflow-wrap:anywhere}
section{padding-top:16px}
h3{font-size:15px;margin:16px 0 6px;color:#183b40}
h3 span{font-size:13px;font-weight:400;color:#536b74;margin-left:10px}
header.impact{display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:4px;margin:16px 0 4px}
header.impact:first-child{margin-top:0}
header.impact h3{margin:0}
.planner :deep(.el-alert){margin-bottom:8px}
.planner :deep(.el-alert--warning .el-alert__title){color:#89500b}
.planner :deep(.el-checkbox__label){white-space:normal;line-height:1.6;overflow-wrap:anywhere}
.keep-order{margin-top:8px}
.solution{display:flex;align-items:flex-start;gap:10px;color:#814708;background:#fff6e8;border-radius:8px;padding:12px 14px}
.solution.restored,.solution.restored p{color:#006d5d;background:#ebf8f3}
.restore{margin-left:auto}
.dates.years{flex-wrap:wrap}
.solution .el-icon{font-size:18px;margin-top:2px;flex:none}
.solution p{margin:2px 0 0;color:#72502d}
.ok,.dates,.task,.task>div,.schedule strong{display:flex;align-items:center;gap:8px}
.ok{color:#006d5d;gap:4px}
.dates{white-space:nowrap;font-variant-numeric:tabular-nums}
.task,.task>div{flex-wrap:wrap}
.task,.schedule{justify-content:space-between;border-bottom:1px solid #e2ebea;padding:10px 0}
.task b,.task small{font-size:12px}
.index{display:inline-grid;place-items:center;flex:none;background:#e5f5f0;color:#006c5a;font-size:12px;border-radius:50%;width:22px;height:22px}
.scope-note{margin-top:12px}
.diff-title{border-top:1px solid #e2ebea;padding-top:14px}
.diff-title p{color:#096b5e}

.shift,.schedule{display:flex;align-items:center;flex-wrap:wrap;gap:10px}

.pair{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:14px}
label{font-weight:600;min-width:0}.el-select{margin-top:4px}.shift .el-select{margin:0}
small,p,.el-checkbox span{color:#536b74;font-size:13px}p{margin:6px 0}
a,b,article strong{color:#006f61}
.el-checkbox-group .el-checkbox{display:flex;min-height:46px;height:auto;border-top:1px solid #e1e9e8;margin:0;padding:6px 0;white-space:normal}
.el-checkbox span{display:inline-block;margin-right:18px;font-variant-numeric:tabular-nums}
article{padding:12px 16px;background:#f3f8f7;border-radius:8px;margin:12px 0}
article small{display:block;margin:4px 0}article .pair>div+div{border-left:1px solid #d5e3e2;padding-left:14px}

.versions{display:flex;align-items:center}
.schedule{color:#526870}
.schedule strong,.task strong{color:#203d42;font-weight:500}
.versions{background:#f3f7f6;border-radius:9px;padding:12px 16px;gap:22px}
.versions div{flex:1;min-width:0}.versions small{display:block;font-size:12px;margin-bottom:2px}
.versions .el-icon{color:#527772;font-size:18px}.versions div:last-child{color:#026b5e}
.diff{padding:0;background:white;border:1px solid #d9e5e3;margin:16px 0 10px;overflow:hidden}
.diff-head{display:flex;align-items:center;justify-content:space-between;padding:8px 16px;gap:12px;border-bottom:1px solid #e2eae9;background:#fafcfb}
.diff-head strong{color:#203d42}.diff-head span,.warn{font-size:13px;color:#955114}
.diff .pair{gap:0;line-height:1.85;color:#465f65}
.diff .pair>div{padding:10px 16px 15px}
.diff small{margin:0 0 4px;font-weight:600;color:#41575c}
.diff .pair>div+div small{color:#006e5e}
.marked{background:#ffeedc;color:#833e13;box-decoration-break:clone}
.pair>div+div .marked{background:#cef2e5;color:#005547}


@media(max-width:600px){
 .pair{grid-template-columns:minmax(0,1fr)}
 .schedule,.task{gap:4px}.shift{gap:6px}.shift .el-input-number{width:122px}
 .planner :deep(.segment-btn){padding-inline:4px;font-size:13px}
 .planner :deep(.segment-btn .el-icon){display:none}
 .dates{font-size:13px;gap:5px}
 .el-checkbox span{display:block}
 .diff .pair>div+div{border:0;border-top:1px solid #e2ebe9}
 .versions{flex-direction:column;align-items:flex-start;gap:6px}
 .versions .el-icon{display:none}
}
</style>
