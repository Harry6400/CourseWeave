<script setup lang="ts">
import {computed,reactive,ref,watch,shallowRef,onMounted,onBeforeUnmount,useId} from 'vue'
import SegmentedControl from '../../shared/SegmentedControl.vue'
import {teaching,selectScope} from '../../../stores/teaching'
import {authState} from '../../../stores/authStorage'
import {getMastery,type MasteryDashboard} from '../../../api/mastery'
import {levels,masteryHelp,percentage} from '../../grades/mastery'
import MasteryDrill from '../../grades/MasteryDrill.vue'
import type {KnowledgeNodeRecord as Node,KnowledgeEdgeRecord as Edge} from '../../../api/knowledge'
import {relationNames,type Relation} from './graph'
import {explore,readingMap,routeLink,spineEdges,type Point,type Lens} from './network'

const props=defineProps<{nodes:Node[];courseNodes?:Node[];edges:Edge[];selected?:number;relations:Relation[];expanded?:boolean;preview?:boolean;refresh?:number;detailOpen?:boolean}>()
const emit=defineEmits<{select:[node?:Node];toggle:[relation:Relation];expand:[];details:[];chapter:[id:number]}>()
const diagnosis=defineModel<boolean>('diagnosis',{default:false})
const lens=ref<Lens>('all')
const global=ref(false)
const overview=computed(()=>props.nodes.length>24&&!props.selected&&!props.preview&&!global.value)
const chapters=computed(()=>{
  const catalog=teaching.course?.catalogNodes??[]
  return catalog.filter(c=>!c.parentId).map(c=>{
    const ids=new Set([c.id,...catalog.filter(s=>s.parentId===c.id).map(s=>s.id)])
    const nodes=props.nodes.filter(n=>n.catalogNodeId&&ids.has(n.catalogNodeId))
    return {...c,nodes}
  }).filter(c=>c.nodes.length)
})
const grouped=computed(()=>overview.value&&chapters.value.length>1)
watch(()=>props.nodes,()=>{global.value=false})
watch(()=>props.selected,id=>{
  if(!id)lens.value='all'
  else if(props.nodes.length>24&&!props.preview&&lens.value==='all')lens.value='near'
},{immediate:true})
const scope=computed(()=>explore(lens.value==='all'?props.nodes:props.courseNodes??props.nodes,props.edges,lens.value==='all'?undefined:props.selected,lens.value))
const narrow=ref(false)
const detailed=ref(false)
const visibleEdges=computed(()=>{
  const ids=new Set(scope.value.nodes.map(n=>n.id))
  return scope.value.edges.filter(e=>ids.has(e.sourceNodeId)&&ids.has(e.targetNodeId))
})
const dense=computed(()=>!grouped.value&&!props.preview&&lens.value==='all'&&props.relations.length===3&&
  props.nodes.length<=24&&visibleEdges.value.length>props.nodes.length)
const spine=computed(()=>dense.value?new Set(spineEdges(scope.value.nodes,visibleEdges.value).map(e=>e.id)):undefined)
const simple=computed(()=>dense.value&&!detailed.value)
const graph=computed(()=>{
  const nodes=grouped.value?[]:scope.value.nodes
  return reactive(readingMap(nodes,visibleEdges.value,lens.value==='near'?props.selected:undefined,lens.value,narrow.value,spine.value))
})
const strokes=computed(()=>{
  const {points}=graph.value
  const paths=simple.value?graph.value.paths.filter(p=>spine.value?.has(p.edge.id)):graph.value.paths
  const pairs=new Map<string,number>()
  for(const {source:a,target:b} of paths){
    const key=a.node.id+'-'+b.node.id
    pairs.set(key,(pairs.get(key)??0)+1)
  }
  return paths.map(({source:a,target:b,edge})=>{
    const parallel=(pairs.get(a.node.id+'-'+b.node.id)??0)>1
    const lane=parallel&&edge.relationType!=='RELATED'?(edge.relationType==='CONTAINS'?-1:1):0
    return {source:a,target:b,edge,path:routeLink(a,b,points,lane,narrow.value)}
  })
})
function roomLabel(name:string){
  const suffix=name.split(' · ').at(-1)
  return suffix&&teaching.classes.filter(c=>c.className.split(' · ').at(-1)===suffix).length===1?suffix:name
}
function chooseLens(value:Lens){
  lens.value=value
  if(value==='all')global.value=true
}
function choosePoint(node?:Node){
  if(node?.id===props.selected&&!props.preview){emit('select');return}
  emit('select',node)
}
const board=shallowRef<MasteryDashboard>(),drill=ref<number>(),loading=ref(false),failed=ref(false),retry=ref(0)
watch([diagnosis,()=>teaching.classId,()=>teaching.course?.id,retry,()=>props.refresh],async([active,id,course],_,cleanup)=>{
  let stale=false
  cleanup(()=>{stale=true})
  board.value=undefined
  drill.value=undefined
  failed.value=loading.value=false
  if(!active||!id)return
  loading.value=true
  try{
    const {data}=await getMastery({classId:id})
    if(data.classId!==id||data.courseId!==course||data.individual)throw Error()
    if(!stale)board.value=data
  }catch{if(!stale)failed.value=true}
  finally{if(!stale)loading.value=false}
},{immediate:true})
function changeClass(id:number){
  const room=teaching.classes.find(c=>c.id===id)
  if(room&&authState.user)selectScope(authState.user.id,room.semester,id)
}
const metrics=computed(()=>new Map(board.value?.nodes.map(n=>[n.id,n])))
const covered=computed(()=>props.nodes.filter(n=>metrics.value.get(n.id)?.stats.average!=null))
const weak=computed(()=>covered.value.filter(n=>metrics.value.get(n.id)?.stats.level==='WEAK')
  .sort((a,b)=>metrics.value.get(a.id)!.stats.average!-metrics.value.get(b.id)!.stats.average!))
const current=computed(()=>metrics.value.get(props.selected??0))
function paint(p:Point){
  if(props.preview)return {color:p.node.status==='CONFIRMED'?'#118575':'#466dc5',ink:'#fff'}
  if(diagnosis.value)return levels[metrics.value.get(p.node.id)?.stats.level??'NONE']
  return {color:p.hub?'#087b70':['进阶','综合'].includes(p.node.difficulty??'')?'#7751bd':'#416ec5',ink:'#fff'}
}
const svg=ref<SVGSVGElement>(),scale=ref(1),x=ref(0),y=ref(0),hover=ref<number>()
const chapterStats=(nodes:Node[])=>{
  if(!board.value)return ''
  const valid=nodes.filter(n=>metrics.value.get(n.id)?.stats.valid)
  if(!valid.length)return '暂无成绩'
  return valid.filter(n=>metrics.value.get(n.id)?.stats.level==='WEAK').length+' 个低分点'
}
const active=computed(()=>hover.value??props.selected)
const adjacent=computed(()=>{
  const ids=new Set([active.value])
  for(const {source:a,target:b} of strokes.value){
    if(a.node.id===active.value)ids.add(b.node.id)
    if(b.node.id===active.value)ids.add(a.node.id)
  }
  return ids
})
function fit(focus=false){
  const el=svg.value
  if(!el||!el.clientWidth||!el.clientHeight)return
  narrow.value=el.clientWidth<520
  const points=graph.value.points
  if(!points.length)return
  const target=focus&&points.length>20&&points.find(p=>p.node.id===props.selected)
  const xs=points.map(p=>p.x),ys=points.map(p=>p.y)
  const l=Math.min(...xs),r=Math.max(...xs),t=Math.min(...ys),b=Math.max(...ys)
  scale.value=target?Math.min(1.15,el.clientWidth/360,el.clientHeight/290):Math.min(1.26,el.clientWidth/(r-l+175),el.clientHeight/(b-t+132))
  if(narrow.value&&points.length<=24&&lens.value!=='near')scale.value=Math.max(Math.min(.72,el.clientWidth/(r-l+150),el.clientHeight/(b-t+115)),scale.value)
  x.value=el.clientWidth/2-(target?target.x:(l+r)/2)*scale.value
  y.value=el.clientHeight/2-20*scale.value-(target?target.y:(t+b)/2)*scale.value
}
let observer:ResizeObserver
onMounted(()=>{
  observer=new ResizeObserver(()=>fit(!!props.selected))
  observer.observe(svg.value!)
})
onBeforeUnmount(()=>observer.disconnect())
watch([graph,()=>props.selected],()=>{hover.value=undefined;fit(!!props.selected)},{flush:'post'})
function zoom(k:number,px=svg.value!.clientWidth/2,py=svg.value!.clientHeight/2){
  const next=Math.max(.05,Math.min(3,scale.value*k))
  x.value=px-(px-x.value)*next/scale.value
  y.value=py-(py-y.value)*next/scale.value
  scale.value=next
}
let drag:{id:number;point?:Point;left:number;top:number;px:number;py:number;moved:boolean}|undefined
function start(e:PointerEvent,point?:Point){
  if(e.button||drag)return
  svg.value!.setPointerCapture(e.pointerId)
  drag={id:e.pointerId,point,left:point?.x??x.value,top:point?.y??y.value,px:e.clientX,py:e.clientY,moved:false}
}
function move(e:PointerEvent){
  if(!drag||drag.id!==e.pointerId)return
  const dx=e.clientX-drag.px,dy=e.clientY-drag.py
  if(!drag.moved&&Math.hypot(dx,dy)<4)return
  drag.moved=true
  if(drag.point){
    drag.point.x=drag.left+dx/scale.value
    drag.point.y=drag.top+dy/scale.value
  }else{x.value=drag.left+dx;y.value=drag.top+dy}
}
function end(e:PointerEvent){
  if(!drag||drag.id!==e.pointerId)return
  hover.value=undefined
  if(!drag.moved)choosePoint(drag.point?.node)
  drag=undefined
}
function focusPoint(p:Point){
  if(!svg.value||!document.activeElement?.matches(':focus-visible'))return
  const el=svg.value
  if(scale.value<.8)scale.value=.85
  x.value=el.clientWidth/2-p.x*scale.value
  y.value=el.clientHeight/2-p.y*scale.value
}
function lines(p:Point){
  const words=p.node.nodeName.match(/[a-zA-Z0-9_]+|./gu)??[]
  const rows:string[]=[]
  let line='',width=0
  for(const w of words){
    const size=/^[a-zA-Z0-9_]+$/.test(w)?w.length*.57:1
    if(line&&width+size>9.8){rows.push(line);line='';width=0}
    line+=w;width+=size
  }
  if(line)rows.push(line)
  return rows.length>3?[...rows.slice(0,2),rows[2]!.slice(0,8)+'…']:rows
}
function labelWidth(p:Point){
  return Math.min(168,Math.max(score(p)?84:50,...lines(p).map(l=>l.length*16+12)))
}
function score(p:Point){
  const stat=metrics.value.get(p.node.id)?.stats
  return stat?.average!=null?percentage(stat.average):''
}
const prefix='net-'+useId()+'-'
const colors:Record<string,string>={PREREQUISITE:'#158477',RELATED:'#808da5',CONTAINS:'#5271bc'}
</script>
<template>
  <section class="network" :class="{preview}">
    <div class="toolbar">
      <SegmentedControl label="网络着色" v-if="!preview" variant="inline" v-model="diagnosis" :options="[{id:false,label:'知识结构'},{id:true,label:'教学诊断'}]"/>
      <template v-if="diagnosis">
        <el-select :model-value="teaching.classId??undefined" placeholder="选择教学班" aria-label="诊断教学班" @change="changeClass">
          <el-option v-for="c in teaching.classes" :key="c.id" :value="c.id" :label="roomLabel(c.className)"/>
        </el-select>
        <span v-if="loading">读取学情中…</span>
        <button v-else-if="failed" @click="retry++">学情加载失败，重试</button>
        <template v-else-if="board">
          <span>{{covered.length}} / {{nodes.length}} 点有成绩</span>
          <button v-if="weak.length" @click="emit('select',weak[(weak.findIndex(n=>n.id===selected)+1)%weak.length])">定位低分点 ({{weak.length}})</button>
          <button v-if="current?.stats.valid" @click="drill=selected">查看答题证据</button>
        </template>
      </template>
      <span v-else-if="!preview">{{scope.nodes.length}} 个知识点 · {{visibleEdges.length}} 条关系</span>
      <span v-else>{{narrow?'拖动画布，点选查原文':'点击知识点查看原文'}}</span>
      <div class="tools">
        <button v-if="selected&&!preview&&!detailOpen" @click="emit('details')">展开详情</button>
        <button v-if="nodes.length>24&&!preview" @click="global=grouped;emit('select')">{{grouped?'展开全部节点':'按章节查看'}}</button>
        <template v-if="!grouped"><button title="缩小" aria-label="缩小网络" @click="zoom(.8)">−</button><button title="适应画布" aria-label="适应画布" @click="fit()">{{Math.round(scale*100)}}%</button><button aria-label="放大网络" @click="zoom(1.25)">＋</button></template>
        <button v-if="!preview" @click="emit('expand')">{{expanded?'退出全屏':'全屏'}}</button>
      </div>
    </div>
    <div class="stage" :class="{grouped}">
      <div v-if="grouped" class="chapters">
        <div class="tree">
          <div class="root">
            <strong>{{teaching.course?.courseName}}</strong>
            <span>{{chapters.length}} 章 · {{nodes.length}} 个知识点</span>
          </div>
          <div class="branch" v-for="side in [0,1]" :key="side">
            <button v-for="c in chapters.slice(side*Math.ceil(chapters.length/2),(side+1)*Math.ceil(chapters.length/2))" :key="c.id" @click="emit('chapter',c.id)">
              <span>{{c.title}}</span><small>{{diagnosis&&board?chapterStats(c.nodes):c.nodes.length+' 点'}}</small>
            </button>
          </div>
        </div>
      </div>
      <div class="lens" v-if="!preview&&!grouped">
        <SegmentedControl label="探索方式" variant="inline" :model-value="lens" @update:model-value="chooseLens"
          :options="[{id:'all',label:nodes.length>24?'全课图谱':'章节网络'},{id:'near',label:'局部探索',disabled:!selected},{id:'before',label:'先修路径',disabled:!selected}]"/>
        <button v-if="dense" class="density" :aria-pressed="detailed" @click="detailed=!detailed"
          title="主干优先显示每个知识点的一条先修关系，可随时查看全部连线">
          {{simple?'主干 '+strokes.length+' / '+visibleEdges.length+' · 展开全部':'全部 '+visibleEdges.length+' 条 · 只看主干'}}
        </button>
        <small v-else-if="!selected&&!narrow">选中知识点后可追溯先修</small>
        <small v-else-if="lens==='before'">{{graph.paths.length?'沿箭头查看前置知识':'当前筛选下没有先修关系'}}</small>
      </div>
      <span v-if="hover && scale<.7" class="hint">{{nodes.find(n=>n.id===hover)?.nodeName}}</span>
      <svg v-show="!grouped" ref="svg" aria-label="二维知识网络" @pointerdown="start($event)" @pointermove="move" @pointerup="end" @lostpointercapture="drag=undefined"
        @wheel.prevent="zoom(Math.exp(-Math.sign($event.deltaY)*.14),$event.offsetX,$event.offsetY)">
        <defs><marker v-for="(color,key) in colors" :key="key" :id="prefix+key" markerWidth="8" markerHeight="8" refX="7" refY="4" orient="auto"><path d="M0 1L7 4L0 7Z" :fill="color"/></marker></defs>
        <g :transform="'translate('+x+' '+y+') scale('+scale+')'">
          <path fill="none" v-for="{edge:e,source:a,target:b,path} in strokes" :key="e.id" :d="path" :data-edge="e.id" :stroke="colors[e.relationType]"
            :stroke-dasharray="e.relationType==='RELATED'?'6 5':undefined" :marker-end="e.relationType==='RELATED'?undefined:'url(#'+prefix+e.relationType+')'"
            :opacity="active&&lens!=='before'?(active===a.node.id||active===b.node.id?1:.17):simple ? .78 : .63" :stroke-width="active===a.node.id||active===b.node.id?2.3:1.65" stroke-linecap="round" >
            <title>{{a.node.nodeName}} · {{relationNames[e.relationType as Relation]}} · {{b.node.nodeName}}</title>
          </path>
          <g v-for="p in graph.points" :key="p.node.id" role="button" tabindex="0" :aria-label="p.node.nodeName" :data-network-id="p.node.id"
            :transform="'translate('+p.x+' '+p.y+')'" :opacity="!active||lens==='before'||adjacent.has(p.node.id)?1:.82"
            @pointerdown.stop.prevent="start($event,p)" @pointerenter="hover=p.node.id" @pointerleave="hover=undefined"
            @focus="focusPoint(p)" @keydown.enter.prevent="choosePoint(p.node)" @keydown.space.prevent="choosePoint(p.node)">
            <title>{{metrics.has(p.node.id)?masteryHelp(metrics.get(p.node.id)!,false):p.node.nodeName}}</title>
            <circle v-if="selected===p.node.id" :r="p.r+6" stroke="#2ea796" stroke-width="2" fill="#dbf6ef"/>
            <circle :r="p.r" :fill="diagnosis||selected===p.node.id?paint(p).color:'#fff'" :stroke="diagnosis?'#fff':paint(p).color" stroke-width="2"/>
            <g :stroke="diagnosis||selected===p.node.id?paint(p).ink:paint(p).color" stroke-width="1.8" fill="none" stroke-linejoin="round">
              <path d="M0 -6 Q-5 -9 -11 -7 V7 Q-5 5 0 8 Q5 5 11 7 V-7 Q5 -9 0 -6 V8"/>
            </g>
            <g v-if="graph.points.length<=24||scale>=.48||active===p.node.id||score(p)" :transform="'translate(0 '+(p.r+6)+')'">
              <rect :x="-labelWidth(p)/2" y="0" :width="labelWidth(p)" :height="lines(p).length*19+(score(p)?25:5)" rx="5" :fill="selected===p.node.id?'#dcf5f0':'#f9fcff'" fill-opacity="1"/>
              <text :fill="selected===p.node.id?'#086a60':'#203852'">
                <tspan v-for="(line,i) in lines(p)" :key="i" x="0" :y="i*19+16">{{line}}</tspan>
                <tspan v-if="score(p)" x="0" :y="lines(p).length*19+16" :fill="paint(p).ink==='#ffffff'?'#08695f':paint(p).ink">{{score(p)}}</tspan>
              </text>
            </g>
          </g>
        </g>
      </svg>
    </div>
      <div v-if="diagnosis && (selected||!covered.length)" class="note" role="status">
        <template v-if="current?.stats.valid">{{masteryHelp(current,false)}} · {{current.stats.taskCount}} 次考核{{current.singleTaskAlert?'，仅一次考核，建议复测':''}}</template>
        <template v-else-if="board">{{selected?'该点暂无成绩':covered.length?'颜色表示班级平均得分率，灰色表示暂无成绩':'当前范围暂无成绩，灰色不代表零分'}}</template>
        <template v-else>{{failed?'学情不可用':loading?'正在读取班级成绩':'请选择一个教学班'}}</template>
      </div>
    <div v-if="!grouped" class="legend">
      <button v-for="(name,key) in relationNames" :key="key" :aria-pressed="relations.includes(key)" @click="emit('toggle',key)">
        <b :style="{color:colors[key]}">{{key==='RELATED'?'┄':'→'}}</b> {{name}}
      </button>
      <div class="tones" v-if="diagnosis"><small>班级平均得分率</small><span v-for="level in levels" :key="level.title"><i :style="{background:level.color}"/>{{level.range||level.title}}</span></div>
      <div class="tones" v-else-if="preview"><span><i style="background:#108779"/>复用</span><span><i style="background:#486ec7"/>新增</span></div>
      <div class="tones" v-else><span><i style="background:#108779"/>连接 ≥ 5</span><span><i style="background:#7751bd"/>进阶 / 综合</span><span><i style="background:#486ec7"/>其他</span></div>
    </div>
    <MasteryDrill v-if="board&&drill" :data="board" :scope="{classId:board.classId}" :personal="false" :node-id="drill" @close="drill=undefined"/>
  </section>
</template>
<style scoped>
.network{position:absolute;inset:0;display:flex;flex-direction:column;container-type:inline-size;color:#425b64;font-size:13px}
.toolbar,.tools,.legend,.tones{display:flex;align-items:center;flex-wrap:wrap;gap:6px 12px}
.toolbar{border-bottom:1px solid var(--kg-line)}
.tools,.tones{margin-left:auto}
button{font:inherit;color:#08695f;background:none;border:none;border-radius:5px;cursor:pointer;padding:5px}
button:hover{background:#e8f6f3}
.tools button[aria-label],b{font-size:18px;line-height:16px}
.hint{position:absolute;z-index:1;left:8px;top:8px;max-width:90%;padding:6px 10px;background:white;border:1px solid #dbe6e6;border-radius:6px;pointer-events:none;overflow-wrap:anywhere}
.stage{position:relative;flex:1;min-height:0;background:radial-gradient(#dce7ed .75px,transparent .85px) 0 0/22px 22px,#f9fcff}
svg{position:absolute;inset:0;width:100%;height:100%;touch-action:none;cursor:grab;user-select:none}
svg:active{cursor:grabbing}
g[role]{cursor:pointer;outline:none}
g[role]:focus-visible circle,g[role]:hover circle{stroke:#087b70;stroke-width:3}
text{text-anchor:middle;font-size:16px;font-weight:600;pointer-events:none}
.note{padding:6px 10px;line-height:1.5;text-align:center;background:#f2f7f8;color:#415861;font-size:12px}
.legend{border-top:1px solid var(--kg-line)}
.legend button{color:inherit}
.legend button[aria-pressed=false]{opacity:.5;text-decoration:line-through}
i{display:inline-block;width:10px;height:10px;border-radius:50%;margin-right:5px}
@container(max-width:600px){.toolbar,.legend,.tones{gap:4px;padding:4px;font-size:12px}.tones,.tools{margin:auto}.toolbar .el-select{width:155px}.legend{justify-content:center}}
.lens{position:absolute;display:flex;align-items:center;gap:12px;z-index:1}
.lens :deep(.segment-btn:disabled){color:#788795;cursor:default}
.lens small,.chapters small{font-size:12px;color:#597384}
.chapters{position:absolute;inset:0;overflow:auto;overscroll-behavior:contain;display:grid;padding:22px}
.tree{margin:auto;width:100%;max-width:1120px;display:grid;grid-template-columns:1fr 22% 1fr;align-items:center;gap:5%}
.root{grid-column:2;grid-row:1;background:#087c71;border-radius:14px;padding:22px 12px;text-align:center;color:white;line-height:1.65;font-size:17px;box-shadow:0 6px 18px #0c786222}
.root strong{display:block;text-wrap:balance;overflow-wrap:anywhere}
.root span{margin-top:8px;display:block;font-size:13px;color:#d2f5ee}
.branch{display:grid;gap:14px;position:relative;grid-row:1;--line:#86bab8}
.branch:before{content:"";position:absolute;right:-16%;top:50%;width:8%;border-top:2px solid var(--line)}
.branch:last-child:before{left:-16%}
.branch button{display:flex;justify-content:space-between;align-items:center;gap:8px;text-align:left;font-size:14px;color:#214357;background:#fff;padding:12px;border:1px solid #cedee9;border-radius:9px;position:relative;min-height:48px}
.branch button:after{content:"";position:absolute;right:-9%;width:9%;height:calc(100% + 16px);border-right:2px solid var(--line);top:-8px;background:linear-gradient(var(--line),var(--line)) left center/100% 2px no-repeat}
.branch:last-child button:after{left:-9%;transform:scaleX(-1)}
.branch button:first-child:after{clip-path:inset(49% 0 0)}
.branch button:last-child:after{clip-path:inset(0 0 49%)}
.branch button small{white-space:nowrap;color:#087c71}
.branch button:hover{background:#e8f7f3;border-color:#16958a}
@container(max-width:750px){.tree{display:flex;flex-direction:column;gap:10px}.root,.branch{width:100%;gap:8px}.root{padding:10px}.branch:before,.branch button:after{display:none}.branch button{min-height:36px;padding:7px}}
@container(max-width:480px){.lens :deep(.segment-btn){padding-inline:7px}.lens small{display:none}}

.toolbar{padding:8px 12px;gap:7px 10px}
.toolbar .el-select{width:146px}
.tools{border:1px solid #e2e9ed;border-radius:8px;padding:2px;background:#fff;gap:0}
.tools button{min-height:27px;min-width:29px;color:#405663;font-variant-numeric:tabular-nums}
.tools button:last-child{padding-inline:10px}
.lens{left:14px;right:14px;top:10px;justify-content:space-between;pointer-events:none}
.lens>*{pointer-events:auto}
.lens .density{font-size:13px;background:white;border:1px solid #d6e3e6;color:#096d63;border-radius:8px;padding:7px 11px}
.lens .density:hover{background:#e9f6f4}
.lens :deep(.segmented-control){width:fit-content;background:#eaf0f4}
.network:not(.preview) svg{top:52px;height:calc(100% - 52px)}
.legend{padding:7px 12px;gap:5px 10px}
.tones small{font-size:12px}
.legend b{vertical-align:middle}
.legend button{display:flex;align-items:center;gap:5px}
@container(max-width:680px){.lens{left:6px;right:6px;gap:5px}.lens small,.tones small{display:none}.toolbar,.legend{padding:5px 7px;gap:4px}.toolbar .el-select{width:128px}}
@container(max-width:432px){.lens{align-items:flex-start;flex-direction:column}.lens .density{font-size:12px;padding:4px 7px}.stage:has(.density) svg{top:78px;height:calc(100% - 78px)}.legend{font-size:12px}.tones{justify-content:center}.network .toolbar .segmented-control{width:auto}}
</style>
