<script setup lang="ts">
import type { EChartsOption } from 'echarts'
import ContextNote from '../../components/shared/ContextNote.vue'
import RecordToolbar from '../../components/teacher/RecordToolbar.vue'
import { Download, VideoPlay, User, CircleCheck, DataLine, Clock } from '@element-plus/icons-vue'
import ListOverview from '../../components/shared/ListOverview.vue'
import ListEmpty from '../../components/shared/ListEmpty.vue'
import SegmentedControl from '../../components/shared/SegmentedControl.vue'
import WorkspaceHeading from '../../components/shared/WorkspaceHeading.vue'

import MetricProgress from '../../components/shared/MetricProgress.vue'
import {computed,ref,watch} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import {ElMessage} from 'element-plus'
import {teaching,scopedClasses} from '../../stores/teaching'
import {overview,pct,clock,stamp,download,type Overview,type Params} from '../../api/videoStudy'
import VideoDetail from '../../components/video/VideoDetail.vue'
import CorrelationView from '../../components/video/CorrelationView.vue'
import ChartFrame from '../../components/video/ChartFrame.vue'
import '../../components/video/study.css'
const route=useRoute(),router=useRouter()
const cid=computed(()=>teaching.classId || (scopedClasses.value.length===1?scopedClasses.value[0]?.id:undefined))
const tab=ref('videos'),data=ref<Overview>(),loading=ref(false),error=ref(false),reload=ref(0)
function selectView(view: string) {
  if (view === tab.value) return
  tab.value = view
  chapter.value = node.value = task.value = undefined
  q.value = ''
  dates.value = undefined
}
const body=ref<HTMLElement>()
const q=ref(''),chapter=ref<number>(),node=ref<number>(),page=ref(1),task=ref<number>(),order=ref(''),dates=ref<[Date,Date]>(),days=ref(30)
const key=computed(()=>String(route.query.asset||''))
const taskId=computed(()=>Number(route.query.taskId)||undefined)
const params=computed<Params>(()=>({classId:cid.value!,taskId:taskId.value||task.value,chapterId:chapter.value,nodeId:node.value,
  since:dates.value?.[0]?.getTime(),until:dates.value?.[1]?dates.value[1].getTime()+86400000:undefined}))
const full=ref<Overview>()
watch(tab,()=>{ if(body.value) body.value.scrollTop=0 })
watch(()=>[cid.value,key.value,taskId.value],()=>{
 tab.value=route.query.mode==='analysis'?'analysis':'videos';q.value='';node.value=chapter.value=task.value=undefined;dates.value=undefined;page.value=1;full.value=data.value=undefined
},{immediate:true})
watch(()=>[params.value,key.value,reload.value],async(_,__,cleanup)=>{
 let live=true;cleanup(()=>{live=false})
 error.value=false;page.value=1
 if(!cid.value||key.value){loading.value=false;return}
 loading.value=true
 try{const r=await overview(params.value);if(live){data.value=r;if(!full.value)full.value=r}}
 catch{if(live){error.value=true;data.value=undefined}}finally{if(live)loading.value=false}
},{immediate:true})
const tasks=computed(()=>[...new Map(full.value?.videos.flatMap(v=>v.asset.tasks.map(t=>[t.id,t] as const))).values()])
const nodes=computed(()=>[...new Map(full.value?.videos.flatMap(v=>v.asset.nodes.map(t=>[t.id,t] as const))).values()])
const list=computed(()=>{
 const rows=data.value?.videos.filter(v=>v.asset.title.toLowerCase().includes(q.value.trim().toLowerCase()))||[]
 if(order.value)rows.sort((a,b)=>((a.stats.completion??-1)-(b.stats.completion??-1))*(order.value==='asc'?1:-1))
 return rows
})
function open(asset?:string){router.push({path:'/teacher/video-study',query:{classId:cid.value,asset,taskId:asset?(taskId.value||task.value):undefined}})}
function line(){
 const cutoff=dates.value?.[0]?.getTime()??Date.now()-days.value*86400000
 const end=dates.value?.[1]?.getTime()??Date.now()
 const trend=new Map(data.value?.trend.map(t=>[t.day,t]))
 const series=[]
 const at=new Date(cutoff);at.setHours(0,0,0,0)
 if(!dates.value)at.setDate(at.getDate()+1)
 for(;at.getTime()<=end&&series.length<366;at.setDate(at.getDate()+1)){
  const date=at.getFullYear()+'-'+String(at.getMonth()+1).padStart(2,'0')+'-'+String(at.getDate()).padStart(2,'0')
  series.push(trend.get(date)||{day:date,seconds:0,students:0,sessions:0,completed:0})
 }
 return series
}
const trend=computed(()=>line())
const trendConfig=computed<EChartsOption>(()=>{
 const rows=trend.value
 const axis={axisTick:{show:false},axisLine:{show:false},axisLabel:{color:'#65758a',fontSize:11},nameTextStyle:{color:'#65758a',fontSize:11}}
 const lines=[
   {name:'学习人数',key:'students',color:'#285fce'},
   {name:'会话数',key:'sessions',color:'#cb691c'},
   {name:'新增完成',key:'completed',color:'#8652c8'},
 ] as const
 return {
   tooltip:{trigger:'axis',confine:true,axisPointer:{type:'shadow',shadowStyle:{color:'rgba(75,111,163,.06)'}}},
   legend:{type:'plain',top:0,left:'center',itemWidth:14,itemHeight:8,itemGap:12,textStyle:{fontSize:12,color:'#43536a'}},
   grid:{left:42,right:38,top:62,bottom:28},
   media:[
     {query:{maxWidth:355},option:{grid:{top:84},legend:{width:180,itemGap:10}}},
     {option:{grid:{top:62},legend:{width:'auto',itemGap:12}}},
   ],
   xAxis:{...axis,type:'category',data:rows.map(d=>d.day.slice(5)),axisLabel:{...axis.axisLabel,hideOverlap:true,margin:12}},
   yAxis:[
     {...axis,type:'value',name:'分钟',splitNumber:4,splitLine:{lineStyle:{color:'#e6edf2',type:'dashed'}}},
     {...axis,type:'value',name:'人 / 次',splitNumber:4,minInterval:1,splitLine:{show:false}},
   ],
   series:[{
     name:'有效播放',type:'bar',barMaxWidth:32,barWidth:'52%',color:'#32ae9a',
     itemStyle:{borderRadius:[6,6,0,0],color:{type:'linear',x:0,y:0,x2:0,y2:1,
       colorStops:[{offset:0,color:'#29ac98'},{offset:1,color:'#b2e9de'}]}},
     tooltip:{valueFormatter:v=>v+' 分钟'},data:rows.map(t=>Number((t.seconds/60).toFixed(2))),
   },...lines.map(({name,key,color})=>({
     name,type:'line' as const,color,yAxisIndex:1,smooth:0.28,smoothMonotone:'x' as const,
     lineStyle:{width:2.4},symbol:'circle',showAllSymbol:true,
     itemStyle:{borderColor:'#fff',borderWidth:1.5},
     tooltip:{valueFormatter:(v:unknown)=>String(v)+(key==='sessions'?' 次':' 人')},
     data:rows.map(t=>({value:t[key],symbolSize:t[key]?7:0})),
   }))],
 }
})
const follow=ref(false),studentPage=ref(1),studentText=ref('')
const waiting=computed(()=>data.value?.outstanding.filter(r=>(r.person.number+' '+r.person.name).toLowerCase().includes(studentText.value.trim().toLowerCase()))??[])
watch([studentText,data],()=>studentPage.value=1)
watch(cid,()=>{follow.value=false;studentText.value=''})
const exporting=ref(false)
async function save(){
 if(exporting.value)return
 exporting.value=true
 try{await download(tab.value,{...params.value,keyword:q.value||undefined})}
 catch{ElMessage.error('导出失败，请重试')}finally{exporting.value=false}
}
const results = ref<HTMLElement>()
function changePage(next:number){
 page.value=next
 results.value?.scrollIntoView({block:'start'})
}
</script>
<template>
<main class="study-page" :class="{ 'study-index': cid && !key }">
  <template v-if="!cid">
    <WorkspaceHeading title="视频学习分析" />
    <el-empty description="请在顶部选择教学班" />
  </template>
  <VideoDetail v-else-if="key" :key="cid+key" :params="{classId:cid,asset:key,taskId}" @back="open()"/>
  <template v-else>
    <div ref="body" class="study-body" :aria-busy="loading">
    <div class="study-banner">
      <ListOverview v-loading="loading && !!data" title="视频学习分析" inline analytics :stats="[
        {label: !data || data.assigned===data.videos.length ? '视频资源' : '视频 · 已布置 ' + data.assigned, value:data?.videos.length ?? '—', icon:VideoPlay, tone:'blue'},
        {label:'平均完成率', value:pct(data?.meanCompletion), icon:CircleCheck, tone:'success'},
        {label:'平均覆盖率', value:pct(data?.meanCoverage), icon:DataLine, tone:'primary'},
        {label:'人均有效播放', value:data ? clock(data.meanSeconds || 0) : '—', icon:Clock, tone:'warning'},
        {label:'参与 / 班级人数', value:data?.active ?? '—', unit:data ? '/ ' + data.people + ' 人' : '', icon:User, tone:'primary'},
      ]" />
      <div class="analysis-tools">
        <SegmentedControl label="视频学习视图" :model-value="tab" @update:model-value="selectView"
          :options="[{id:'videos',label:'学习概览',short:'概览'}, {id:'chapters',label:'章节统计',short:'章节'}, {id:'analysis',label:'学习行为与成绩',short:'行为与成绩'}]" />
        <el-button data-intent="view" v-if="taskId" @click="open()">查看全部任务</el-button>
      </div>
    </div>
      <div v-if="tab!=='analysis'" class="vs-panel period">
        <el-date-picker v-model="dates" type="daterange" range-separator="至" start-placeholder="全部学习日期" end-placeholder="截止日期" />
        <el-button v-if="tab==='videos'" :disabled="!data || loading" @click="follow=true">未完成明细</el-button>
        <el-button data-intent="export" :icon="Download" :disabled="!data || loading" :loading="exporting" @click="save">导出{{tab==='chapters'?'章节统计':'视频统计'}}</el-button>
      </div>
    <el-skeleton v-if="loading && !data" animated :rows="7"/>
    <el-empty v-else-if="error" description="加载视频统计失败"><el-button @click="reload++">重试</el-button></el-empty>
    <template v-else-if="data">
      <CorrelationView v-if="tab==='analysis'" :data="full ?? data"/>
      <template v-else>
        <section v-if="tab==='chapters'" class="vs-panel chapters-panel">
          <h2>章节学习与考核</h2>
          <article v-for="c in data.chapters" :key="c.title" class="chapter-row">
            <div class="vs-head"><h3>{{c.title}}</h3><small>{{c.videos}} 个视频 · 已布置 {{c.assigned}} 个 · 有效播放 {{clock(c.seconds)}}</small></div>
            <div class="metrics">
              <MetricProgress tone="blue" label="内容覆盖率" :value="pct(c.coverage)" :percent="c.coverage"/>
              <MetricProgress label="完成率" :value="pct(c.completion)" :percent="c.completion"/>
              <MetricProgress tone="purple" label="考核掌握度" :value="pct(c.mastery)" :percent="c.mastery"/>
            </div>
          </article>
          <el-empty v-if="!data.chapters.length" description="暂无可统计章节"/>
        </section>
        <template v-else>
          <ListEmpty v-if="!full?.videos.length && !data.videos.length && !data.chapters.length && !trend.some(t=>t.students)"
            class="no-videos" title="当前范围暂无视频学习记录" />
          <div v-else v-loading="loading" class="vs-pair">
            <section class="vs-panel">
              <div class="vs-head"><h2>学习趋势</h2><SegmentedControl v-model="days" variant="inline" label="趋势周期" v-if="!dates" :options="[{id:7,label:'7 天'},{id:30,label:'30 天'}]" /></div>
              <ChartFrame class="trend-chart" v-if="trend.some(t=>t.students)" :options="trendConfig"/><el-empty v-else description="这段时间暂无学习记录" :image-size="80"/>
            </section>
            <section class="vs-panel">
              <div class="vs-head"><h2>章节视频完成率</h2><el-button data-intent="view" link type="primary" @click="tab='chapters'">查看章节</el-button></div>
              <div class="chapter-progress">
                <MetricProgress v-for="c in data.chapters" :key="c.title" :label="c.title" :value="pct(c.completion)" :percent="c.completion"/>
                <el-empty v-if="!data.chapters.length" description="未关联视频" :image-size="60"/>
              </div>
            </section>
          </div>
          <section v-if="full?.videos.length || data.videos.length || chapter || node || task" class="vs-panel">
            <div class="vs-head"><h2>视频完成情况</h2><el-popover placement="top-end" trigger="click" :width="290" title="视频统计口径">
                <template #reference><el-button link>统计说明</el-button></template>
                <div>完成率按全班应学人数计算，包含未观看的学生。平均完成率只统计已布置的视频。</div>
                <p>重复观看同一片段不增加覆盖率。人均有效播放按实际播放时间计算。</p>
              </el-popover></div>
            <RecordToolbar compact label="筛选视频" :active="[chapter,node,task].filter(Boolean).length">
              <el-input v-model="q" placeholder="搜索视频名称" clearable style="width:190px" @input="page=1"/>
              <el-select v-model="order" clearable placeholder="完成率排序"><el-option label="完成率从低到高" value="asc"/><el-option label="完成率从高到低" value="desc"/></el-select>
              <template #filters>
                <el-select v-model="chapter" aria-label="章节" clearable placeholder="全部章节"><el-option v-for="c in full?.chapters.filter(c=>c.id)" :key="c.id" :label="c.title" :value="c.id"/></el-select>
                <el-select v-model="node" aria-label="知识点" clearable placeholder="全部知识点"><el-option v-for="n in nodes" :key="n.id" :label="n.name" :value="n.id"/></el-select>
                <el-select v-if="!taskId" v-model="task" aria-label="视频任务" clearable placeholder="全部视频任务"><el-option v-for="t in tasks" :key="t.id" :label="t.title" :value="t.id"/></el-select>
                <el-button @click="chapter=node=task=undefined">重置范围</el-button>
              </template>
            </RecordToolbar>
            <div ref="results" class="video-list" v-loading="loading">
              <article v-for="row in list.slice((page-1)*10,page*10)" :key="row.asset.key" class="video-row">
                <div class="video-info">
                  <h3>{{row.asset.title}}</h3>
                  <small>{{row.asset.chapter}} · {{clock(row.asset.duration)}}</small>
                  <div class="topics"><span v-for="n in row.asset.nodes" :key="n.id">{{n.name}}</span></div>
                </div>
                <MetricProgress label="完成率" :value="pct(row.stats.completion)" :percent="row.stats.completion">
                  完成 {{row.stats.completed}} / {{row.stats.expected}} 人　学习中 {{row.stats.learning}}　未开始 {{row.stats.untouched}}
                </MetricProgress>
                <div class="watch-info">
                  <small>平均覆盖 {{pct(row.stats.average)}} · 人均播放 {{row.stats.meanSeconds==null?'—':clock(row.stats.meanSeconds)}}</small>
                  <el-button data-intent="view" link type="primary" @click="open(row.asset.key)">查看热力图</el-button>
                </div>
              </article>
              <el-empty v-if="!list.length" description="没有匹配的视频" :image-size="70"/>
            </div>
            <el-pagination v-if="list.length>10" :current-page="page" @current-change="changePage" :total="list.length" :page-size="10" layout="total,prev,pager,next"/>
          </section>
        </template>
      </template>
    </template>
    </div>
  </template>
  <el-dialog class="editor-dialog follow-dialog" v-model="follow" title="未完成明细" width="min(930px,94vw)" append-to-body destroy-on-close>
    <ContextNote>仅统计已布置且时长有效的视频，重复资源只计一次。覆盖率和剩余内容只看未达标视频。</ContextNote>
    <div class="follow-tools">
      <el-input v-model="studentText" clearable aria-label="姓名或学号" placeholder="姓名或学号"/>
      <span>未完成 <b>{{waiting.length}}</b> 人</span>
    </div>
    <el-table class="follow-table" max-height="50vh" scrollbar-always-on :data="waiting.slice((studentPage-1)*8,studentPage*8)" empty-text="暂无符合条件的记录">
      <el-table-column label="姓名 / 学号" fixed="left" min-width="138" show-overflow-tooltip>
        <template #default="{row}"><strong>{{row.person.name}}</strong><span class="sc-secondary student-number">{{row.person.number}}</span></template>
      </el-table-column>
      <el-table-column label="未完成数" width="92" align="center">
        <template #default="{row}"><span class="pending-count">{{row.count}}</span></template>
      </el-table-column>
      <el-table-column label="覆盖率" width="92"><template #default="{row}">{{pct(row.coverage)}}</template></el-table-column>
      <el-table-column label="剩余内容" width="92"><template #default="{row}">{{clock(row.remaining)}}</template></el-table-column>
      <el-table-column label="最近学习" min-width="179"><template #default="{row}">{{stamp(row.last)}}</template></el-table-column>
      <el-table-column label="最早截止" min-width="179"><template #default="{row}">{{row.deadline?.replace('T',' ')||'未设置'}}</template></el-table-column>
    </el-table>
    <el-pagination v-model:current-page="studentPage" :total="waiting.length" :page-size="8" layout="total,prev,pager,next"/>
  </el-dialog>
</main>
</template>

<style scoped>
.study-page { container-type:inline-size }
.study-index { display:flex; flex-direction:column; flex:1; min-height:0; gap:14px }

.study-banner { display:grid; gap:14px; margin-bottom:14px; grid-template-columns:minmax(0,1fr) }
.analysis-tools,.period { display:flex; align-items:center; gap:10px; flex-wrap:wrap; justify-content:space-between; flex:none }
.study-body { flex:1; min-height:0; min-width:0; overflow:auto; scrollbar-gutter:stable }
.period { padding:14px 18px; justify-content:flex-end; margin-bottom:12px }
.period :deep(.el-date-editor) { flex:0 1 300px; min-width:0; margin-right:auto }
.period .el-button { margin:0 }
.record-toolbar { margin-bottom:12px }
.chapter-progress { max-height:245px; overflow:auto; overscroll-behavior:contain }
.chapter-progress > div { margin:17px 4px 22px 0 }
.chapters-panel h2 { margin-bottom:10px }
@container(max-width:680px) {
  .analysis-tools :deep(.segment-btn) { padding-inline:10px }
  .period :deep(.el-date-editor) { flex-basis:100% }
  .period { padding:12px }
}
@media(max-height:600px) {
  .study-banner { gap:8px; margin-bottom:8px }
  .period { padding-block:8px }
}
.period .el-button:last-child { min-width:138px }
@container(max-width:475px) {
  .period .el-button { padding-inline:9px; min-width:0 }
  .period .el-button:last-child { min-width:122px }
}

.study-index .study-body { padding-bottom:2px }
.video-row,.metrics { display:grid; gap:24px; align-items:center }
.video-row { grid-template-columns:minmax(0,1.1fr) minmax(240px,1fr) auto }
.video-row,.chapter-row { border-top:1px solid #edf0f5; padding:18px 0 }
.video-row:last-child,.chapter-row:last-child { padding-bottom:0 }
.video-row h3,.chapter-row h3 { margin:0 0 3px; font-size:15px; line-height:1.5; overflow-wrap:anywhere }
.metrics { grid-template-columns:repeat(3,minmax(0,1fr)) }
.watch-info,.topics { display:flex; gap:6px; flex-wrap:wrap }
.watch-info { flex-direction:column; align-items:flex-end }
.topics { margin-top:6px }
.topics span { color:#456375; background:#f1f5f8; padding:3px 7px; border-radius:5px; font-size:12px; overflow-wrap:anywhere }
.trend-chart { height:238px }
.follow-tools { display:flex; align-items:center; justify-content:space-between; flex-wrap:wrap; gap:8px; margin:14px 0; color:#5f6c80 }
.follow-tools .el-input { flex:0 1 220px }
.follow-table { --el-table-header-bg-color:#f4f7fa; --el-table-header-text-color:#46576c }
.follow-table .student-number { white-space:nowrap; font-variant-numeric:tabular-nums; line-height:1.45; text-overflow:ellipsis; overflow:hidden }
.pending-count { display:inline-block; min-width:28px; font-weight:600; color:var(--ws-amber); background:var(--ws-amber-soft); border-radius:7px }
.follow-table + .el-pagination { justify-content:flex-end; margin-top:12px; flex-wrap:wrap }
@container(max-width:820px) {
  .video-row { grid-template-columns:1fr 1fr; gap:12px }
  .watch-info { grid-column:1/-1; flex-direction:row; justify-content:space-between; align-items:center }
}
@container(max-width:580px) {
  .video-row,.metrics { grid-template-columns:100%; gap:10px }
}
</style>
