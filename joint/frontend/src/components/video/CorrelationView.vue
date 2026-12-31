<script setup lang="ts">
import MetricProgress from '../shared/MetricProgress.vue'
import SegmentedControl from '../shared/SegmentedControl.vue'
import {computed,ref,watch} from 'vue'
import {ElMessage} from 'element-plus'
import type {EChartsOption} from 'echarts'
import {analysis,download,stamp,pct,clock,type Overview,type Point,type Result} from '../../api/videoStudy'
import { Download, DataAnalysis } from '@element-plus/icons-vue'
import RecordToolbar from '../teacher/RecordToolbar.vue'
import ContextNote from '../shared/ContextNote.vue'
import ChartFrame from './ChartFrame.vue'
const props=defineProps<{data:Overview}>()
const exams=props.data.exams
const examId=ref(exams[0]?.id),asset=ref<string>(),chapterId=ref<number>(),nodeId=ref<number>(),metric=ref('coverage')
const raw=ref<Result>(),loading=ref(false),error=ref(false),rerun=ref(0),dates=ref<[Date,Date]>(),open=ref(false),point=ref<Point>()
const names:Record<string,string>={coverage:'视频内容覆盖率（%）',completion:'视频完成率（%）',seconds:'有效播放（分钟）',repeated:'重复观看（分钟）',reviews:'复习会话（次）',node:'知识点片段覆盖率（%）',chapter:'章节内容覆盖率（%）'}
const nodes=computed(()=>[...new Map(props.data.videos.flatMap(v=>v.asset.markers.map(m=>[m.nodeId,m.name] as const))).entries()])
const query=computed(()=>({classId:props.data.classId,examId:examId.value,asset:asset.value,chapterId:chapterId.value,metric:metric.value,
 nodeId:metric.value==='node'?nodeId.value:undefined,since:dates.value?.[0].getTime(),until:dates.value?.[1].getTime()}))
const need=computed(()=>metric.value==='node'&&!nodeId.value?'请选择已有时间标注的知识点':metric.value==='chapter'&&!chapterId.value?'请选择章节':'')
watch(metric,v=>{if(v==='node')nodeId.value=nodes.value[0]?.[0];if(v==='chapter')chapterId.value=props.data.chapters.find(c=>c.id)?.id})
const filterCount=computed(()=>Number(!!asset.value)+Number(!!dates.value)+Number(metric.value!=='chapter' && !!chapterId.value))
function resetRange(){
  asset.value=dates.value=undefined
  if(metric.value!=='chapter')chapterId.value=undefined
}
const groupView=ref('groups')
let initial=true
watch([query,rerun],async(_,__,cleanup)=>{
 let live=true;cleanup(()=>{live=false})
 raw.value=undefined;open.value=false;loading.value=false;error.value=false
 if(!examId.value||need.value)return
 loading.value=true
 try{
  const r=await analysis(query.value)
  if(live){
    if(initial&&!r.points.length&&exams.length>1){initial=false;examId.value=exams[1]?.id;return}
    initial=false;raw.value=r
    if(!r.quadrants.length)groupView.value='groups'
  }
 }catch{if(live)error.value=true}finally{if(live)loading.value=false}
},{immediate:true})
// Keep identical scores at their measured coordinates, with all learners selectable.
const clusters=computed(()=>{
 const values=new Map<string,Point[]>()
 for(const p of raw.value?.points??[]){
  const key=p.x+','+p.score
  const bucket=values.get(key)
  if(bucket)bucket.push(p)
  else values.set(key,[p])
 }
 return [...values.values()]
})
const members=ref<Point[]>([])
const zoom=ref(false)
const chart=computed<EChartsOption>(()=>{
 const d=raw.value!
 const x=d.points.map(t=>t.x),lo=Math.min(...x),hi=Math.max(...x),{slope,intercept}=d.stats
 return {
  grid:{left:40,right:20,bottom:zoom.value?84:55,top:36},
  textStyle:{color:'#5f6c80'},
  xAxis:{type:'value',name:names[d.metric],nameLocation:'middle',nameGap:30,min:0,max:names[d.metric]?.includes('%')?100:undefined,splitNumber:5,axisLine:{show:false},splitLine:{lineStyle:{color:'#edf1f4'}}},
  yAxis:{type:'value',name:['chapter','node'].includes(d.metric)?'考核掌握度（%）':'考试成绩（百分制）',nameLocation:'end',nameTextStyle:{align:'left'},min:0,max:100,splitLine:{lineStyle:{type:"dashed",color:"#dfe7ec"}}},
  dataZoom:zoom.value?[{type:'slider',height:16,bottom:6,xAxisIndex:0,showDataShadow:false,borderColor:'#dce7e6',fillerColor:'#dff2ee',handleStyle:{borderColor:'#087e70'}}]:[],
  tooltip:{renderMode:'richText',confine:true,formatter:args=>{
    if(Array.isArray(args))return ''
    const group=clusters.value[args.dataIndex]
    if(group && group.length>1)return [group.length+' 人 · 点击切换学生',names[d.metric]+' '+group[0]!.x,'考核 '+group[0]!.score].join('\n')
    const p=group?.[0]
    return p?[p.person.name+'　'+p.person.number,names[d.metric]+' '+p.x,'有效播放 '+clock(p.seconds)+'　重复 '+clock(p.repeated),
      '覆盖率 '+pct(p.coverage)+'　考核 '+p.score+(p.questions?' · '+p.questions+' 题':'')].join('\n'):''
  }},
  series:[{type:'scatter',z:4,clip:false,
    data:clusters.value.map(group=>({
      value:[group[0]!.x,group[0]!.score],symbolSize:group.length===1?11:Math.min(32,16+2*Math.sqrt(group.length)),
      label:{show:group.length>1,formatter:String(group.length),color:'#fff',fontSize:11}
    })),itemStyle:{opacity:.94,color:'#087e70',borderWidth:1.5,borderColor:'#fff'}},
    ...(slope!=null&&intercept!=null?[{type:'line' as const,silent:true,symbol:'none',data:[[lo,lo*slope+intercept],[hi,hi*slope+intercept]],lineStyle:{type:'dashed' as const,color:'#a97042'},tooltip:{show:false}}]:[])]
 }
})
const groups=computed(()=>groupView.value==='groups'?raw.value?.groups:raw.value?.quadrants)
function pick(index:number){
 members.value=clusters.value[index]??[]
 point.value=members.value[0]
 open.value=!!point.value
}
async function save(){try{await download('analysis',query.value)}catch{ElMessage.error('导出失败，请重试')}}
</script>
<template>
<section class="vs-panel correlation-toolbar">
 <RecordToolbar compact label="筛选考前记录" :active="filterCount">
  <el-select v-model="examId" aria-label="选择考试" filterable placeholder="已发布的独立考试">
    <el-option v-for="e in exams" :key="e.id" :label="e.title" :value="e.id"/>
  </el-select>
  <el-select v-model="metric" aria-label="学习指标">
    <el-option v-for="(label,k) in names" :key="k" :label="label" :value="k"/>
  </el-select>
  <el-select v-if="metric==='node'" v-model="nodeId" aria-label="知识点" placeholder="知识点" filterable>
    <el-option v-for="[id,label] in nodes" :key="id" :label="label" :value="id"/>
  </el-select>
  <el-select v-if="metric==='chapter'" v-model="chapterId" aria-label="分析章节" placeholder="请选择章节" filterable>
    <el-option v-for="c in data.chapters.filter(c=>c.id)" :key="c.id" :value="c.id" :label="c.title"/>
  </el-select>
  <template #actions>
    <el-button data-intent="export" :icon="Download" :disabled="!raw?.points.length" @click="save">导出分析</el-button>
  </template>
  <template #filters>
    <el-select v-if="metric!=='chapter'" v-model="chapterId" clearable filterable aria-label="限定章节" placeholder="全部章节">
      <el-option v-for="c in data.chapters.filter(c=>c.id)" :key="c.id" :value="c.id" :label="c.title"/>
    </el-select>
    <el-select v-model="asset" clearable filterable aria-label="限定视频" placeholder="全部已布置视频">
      <el-option v-for="v in data.videos.filter(v=>v.asset.tasks.length)" :key="v.asset.key" :value="v.asset.key" :label="v.asset.title"/>
    </el-select>
    <el-date-picker v-model="dates" type="datetimerange" start-placeholder="全部考前记录" end-placeholder="考试开始前"/>
    <el-button @click="resetRange">重置范围</el-button>
  </template>
 </RecordToolbar>
</section>
<el-skeleton v-if="loading" animated :rows="6"/>
<el-empty v-else-if="error" description="无法分析，请检查考试及时间范围"><el-button @click="rerun++">重试</el-button></el-empty>
<el-empty v-else-if="!raw" :description="need||'暂无已发布且具备开始时间的独立考试'"/>
<template v-else>
 <section class="vs-panel">
  <div class="vs-head"><h2>{{raw.exam}}</h2><small>{{raw.since?stamp(raw.since)+' 至 ': '统计至 '}}{{stamp(raw.until)}}（不含）</small></div>
  <div v-if="!raw.points.length" class="sample-summary">
    <div class="sample-title">
      <el-icon><DataAnalysis/></el-icon>
      <strong>暂无符合条件的学生</strong>
      <span>有效样本 0 / {{raw.total}} 人</span>
    </div>
    <p>相关系数不可计算。{{raw.stats.message || '没有可用于分析的考前记录。'}}</p>
    <dl v-if="Object.keys(raw.excluded).length">
      <div v-for="(n,k) in raw.excluded" :key="k"><dt>{{k}}</dt><dd>{{n}} 人</dd></div>
    </dl>
  </div>
  <div v-else class="vs-pair">
    <div class="plot">
      <ChartFrame :options="chart" @pick="pick"/>
      <div class="plot-help"><small>圆点内为人数，点击查看学生记录</small>
        <el-button type="primary" link :aria-pressed="zoom" @click="zoom=!zoom">{{zoom?'还原范围':'缩放横轴'}}</el-button>
      </div>
    </div>
    <div class="summary">
      <div class="summary-title">关联分析 <strong>{{raw.stats.message}}</strong></div>
      <div class="coefficients">
        <div>Pearson r<b>{{raw.stats.pearson?.toFixed(4)??'不可计算'}}</b></div>
        <div>Spearman ρ<b>{{raw.stats.spearman?.toFixed(4)??'—'}}</b></div>
      </div>
      <dl>
        <div><dt>有效样本</dt><dd>{{raw.points.length}} / {{raw.total}} 人</dd></div>
        <div><dt>学习指标均值</dt><dd>{{raw.stats.meanX??'—'}}{{raw.stats.meanX==null?'':names[raw.metric]?.match(/（(.+)）/)?.[1]}}</dd></div>
        <div><dt>考核平均分</dt><dd>{{raw.stats.meanY??'—'}}</dd></div>
      </dl>
      <small v-if="raw.total>raw.points.length">排除 {{raw.total-raw.points.length}} 人　<span v-for="(n,k) in raw.excluded" :key="k">{{k}} {{n}} 人　</span></small>
    </div>
  </div>
  <ContextNote v-if="raw.points.length">仅统计考前观看记录。<template v-if="raw.stats.slope!=null">虚线为拟合趋势。</template>相关性不能证明因果关系。</ContextNote>
 </section>
 <section v-if="raw.points.length" class="vs-panel">
  <div class="vs-head"><h2>覆盖率分组与成绩</h2><SegmentedControl v-model="groupView" variant="inline" label="成绩分组" :options="[{id:'groups',label:'覆盖区间'},{id:'quadrants',label:'中位数交叉分组',disabled:!raw.quadrants.length}]" /></div>
  <small v-if="groupView==='quadrants'">中位数为覆盖率 {{pct(raw.stats.medianCoverage)}}、成绩 {{raw.stats.medianScore}}。相等时归入高组。</small>
  <div class="bands">
    <article v-for="g in groups" :key="g.label">
      <div class="band-title"><strong>{{g.label}}</strong><small :class="{few:g.count>0&&g.count<3}">{{g.count?g.count+' 人':'无样本'}}{{g.count&&g.count<3?' · 样本少':''}}</small></div>
      <MetricProgress label="均分" :value="g.mean??'—'" :percent="g.mean"/>
      <dl>
        <div><dt>中位数</dt><dd>{{g.median??'—'}}</dd></div>
        <div><dt>及格率</dt><dd>{{pct(g.passRate)}}</dd></div>
        <div><dt>平均播放</dt><dd>{{g.seconds==null?'—':clock(g.seconds)}}</dd></div>
      </dl>
    </article>
  </div>
 </section>
 <el-dialog class="editor-dialog" v-model="open" width="465px" title="考前学习与成绩">
   <div v-if="point" class="stat">
    <header v-if="members.length>1">
     <small>同一位置共 {{members.length}} 人</small>
     <el-select style="width:100%" aria-label="切换同一位置的学生" :model-value="point.person.id" @change="(id:number)=>point=members.find(p=>p.person.id===id)">
      <el-option v-for="p in members" :key="p.person.id" :value="p.person.id" :label="p.person.name+' · '+p.person.number"/>
    </el-select>
    </header>
    <h3 v-else>{{point.person.name}}　{{point.person.number}}</h3><p>{{raw.exam}}</p>
    <div>考核得分 <strong>{{point.score}}</strong></div><div>内容覆盖率 <b>{{pct(point.coverage)}}</b></div><div>完成率 <b>{{pct(point.completion)}}</b></div>
    <div>有效播放 <b>{{clock(point.seconds)}}</b></div><div>重复观看 <b>{{clock(point.repeated)}}</b></div><div>复习会话 <b>{{point.reviews}} 次</b></div>
    <router-link :to="{path:'/teacher/grades',query:{classId:data.classId,taskId:raw.examId,studentId:point.person.id,tab:'tasks'}}">查看考核记录</router-link>
   </div>
 </el-dialog>
</template>
</template>
<style scoped>
.correlation-toolbar { padding:14px 18px; margin-bottom:12px }
.correlation-toolbar :deep(.table-toolbar > .el-button:last-child) { min-width:138px; margin-left:0 }
@container(max-width:475px) {
  .correlation-toolbar :deep(.table-toolbar > .el-button:last-child) { margin-left:auto; min-width:122px }
}
.correlation-toolbar :deep(.el-date-editor) { flex:2 1 320px; max-width:100%; min-width:0 }
.sample-summary { border-top:1px solid #e8eef1; padding:18px 0 4px }
.sample-title,.sample-summary dl,.sample-summary dl div { display:flex; align-items:center; gap:10px; flex-wrap:wrap }
.sample-title .el-icon { font-size:20px; color:var(--el-color-primary) }
.sample-title strong { font-size:16px }
.sample-title span { margin-left:auto; font-variant-numeric:tabular-nums }
.sample-summary p { margin:6px 0 16px 30px; color:#637083 }
.sample-summary dl { margin:0; gap:12px 30px; background:#f6f8fa; padding:12px 16px; border-radius:9px }
.sample-summary dt { color:#52626e }
.sample-summary dd { margin:0; font-weight:600 }
.context-note { margin-top:12px }
@container(max-width:680px){.correlation-toolbar { padding:12px }}
@media(max-height:600px){.correlation-toolbar { padding-block:8px }}

.stat{background:#f4f8f8;padding:16px 22px;border-radius:7px}.stat>div:not(.el-select){display:flex;align-items:center;justify-content:space-between;line-height:34px}
.stat h3{font-size:15px;margin:4px 0 11px}.stat strong{font-size:22px;color:#087e70}.stat p{margin:12px 0;color:#075f5a}.stat a{color:#008479}

.plot { min-width:0; text-align:center }
.plot-help { display:flex; gap:6px; align-items:center; flex-wrap:wrap; justify-content:center }
.summary { padding:20px; background:#f6f9fa; border-radius:14px; align-self:center }
.summary-title,.band-title,dl>div { display:flex; justify-content:space-between; gap:6px; flex-wrap:wrap; align-items:baseline }
.summary-title { font-weight:600; font-size:15px }
.summary-title strong { font-size:13px; color:#087267 }
.coefficients { display:grid; grid-template-columns:1fr 1fr; gap:12px; margin:18px 0 10px; border-bottom:1px solid #e4ebee; padding-bottom:14px; color:#5f6c80; font-size:13px }
.coefficients b { display:block; margin-top:4px; color:#20363e; font-size:21px }
.summary dl,.bands dl { margin:0; font-size:13px; color:#5f6c80; line-height:2 }
.summary dd,.bands dd { margin:0; font-weight:600; color:#293b4a }
.bands { display:grid; grid-template-columns:repeat(auto-fit,minmax(min(100%,150px),1fr)); gap:22px; margin-top:18px }
.band-title { margin-bottom:12px }
.band-title .few { color:#9b570b }
@container(max-width:540px) {
  .bands { grid-template-columns:100%; gap:14px }
  .bands article { border-top:1px solid #edf0f5; padding-top:12px }
  .bands dl { display:flex; flex-wrap:wrap; column-gap:12px }
}
</style>
