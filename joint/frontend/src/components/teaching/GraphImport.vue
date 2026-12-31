<script setup lang="ts">
import SegmentedControl from '../shared/SegmentedControl.vue'
import KnowledgeNetwork from '../teacher/knowledge/KnowledgeNetwork.vue'
import {relationNames,type Relation} from '../teacher/knowledge/graph'
import SourceExcerpt from '../shared/SourceExcerpt.vue'
import { ref,computed,watch,nextTick } from 'vue'
import { useRoute,useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { UploadFilled, Delete, Plus, Right, MagicStick, ArrowLeft, ArrowRight, Document } from '@element-plus/icons-vue'
import { teaching } from '../../stores/teaching'
import { useCourseKnowledge } from '../../stores/knowledgeHub'
import { inspect,post,studio,type Candidate,type Inspection,type Link,type Preview } from '../../api/teaching'
const {confirmed,refreshKnowledge,edges}=useCourseKnowledge()
const file=ref<File>(), report=ref<Inspection>(), batch=ref(0),focus=ref(''),engine=ref<'course'|'rules'>('rules'),open=ref(false),busy=ref(false)
const route=useRoute(),router=useRouter()
watch(()=>route.query.action,action=>{
  if(action!=='import')return
  open.value=true
  const query={...route.query}
  delete query.action
  void router.replace({path:route.path,query,hash:route.hash})
},{immediate:true})
const ai=computed(()=>engine.value!=='rules')
const shareSources=ref(false)
const ticket=ref(''),method=ref(''),omitted=ref(0),chapter=ref<number>()
type PickNode=Candidate & {use:boolean;sourceName:string;existingId?:number;chapterId?:number}
const picks=ref<PickNode[]>([])
const reviewPane=ref<HTMLElement>()
const detailOpen=ref(false)
const byId=computed(()=>new Map(confirmed.value.map(n=>[n.id,n])))
function chapterLabel(n:PickNode){
  const id=n.existingId?byId.value.get(n.existingId)?.catalogNodeId:n.chapterId
  return catalog.value.find(c=>c.id===id)?.title || (n.existingId?'整门课程':'待选章节')
}
const byCode=computed(()=>new Map(picks.value.map(n=>[n.code,n])))
const candidates=ref<Link[]>([])
const links=computed(()=>{
  const codes=new Set(chosen.value.map(n=>n.code))
  return candidates.value.filter(e=>(!e.from||codes.has(e.from))&&(!e.to||codes.has(e.to)))
})
function existingLink(link:Link){
  const id=(code:string)=>byCode.value.get(code)?.existingId
  return edges.value.some(e=>e.sourceNodeId===id(link.from)&&e.targetNodeId===id(link.to)&&e.relationType===link.type)
}
const chosen=computed(()=>picks.value.filter(n=>n.use))
const previewPoint=ref<number>()
const compare=ref<Link>()
const tab=ref<'map'|'nodes'|'links'>('map')
const failure=ref('')
const materials=ref<File[]>([])
const reviewing=computed(()=>!!ticket.value)
const missing=computed(()=>chosen.value.filter(n=>!n.existingId&&!n.chapterId))
const activeLinks=computed(()=>links.value.filter(l=>l.from===example.value?.code||l.to===example.value?.code))
const caption=(code:string)=>{
  const n=byCode.value.get(code)
  return (n?.existingId && byId.value.get(n.existingId)?.nodeName)||n?.name||(n?'未命名':'未选择')
}
function revealSelection(focus=false){
  void nextTick(()=>{
    const pane=reviewPane.value
    const row=pane?.querySelector<HTMLElement>('[aria-current="true"]')
    const back=pane?.querySelector<HTMLElement>('aside .back')
    if(focus)row?.focus({preventScroll:true})
    else if(detailOpen.value && back?.offsetWidth)back.focus({preventScroll:true})
    row?.scrollIntoView?.({block:'nearest'})
    pane?.querySelector('aside')?.scrollTo?.(0,0)
  })
}
function setTab(value:typeof tab.value){
  tab.value=value
  detailOpen.value=false
  if(value==='map' && !example.value?.use)previewPoint.value=picks.value.findIndex(n=>n.use)+1
  if(value==='nodes' && !example.value && picks.value.length)previewPoint.value=1
  if(value==='links' && (!compare.value || !links.value.includes(compare.value)))compare.value=links.value[0]
  revealSelection()
}
function showPoint(id?:number){
  previewPoint.value=id
  detailOpen.value=!!id
  revealSelection()
}
function inspectPoint(code:string){
  showPoint(picks.value.findIndex(n=>n.code===code)+1)
}
function editPoint(n:PickNode){
  setTab('nodes')
  inspectPoint(n.code)
}
function showLink(link:Link){
  compare.value=link
  detailOpen.value=true
  revealSelection()
}
function reviewLinks(){
  setTab('links')
  if(activeLinks.value[0])showLink(activeLinks.value[0])
}
function addLink(){
  candidates.value.push({from:'',to:'',type:'PREREQUISITE'})
  showLink(candidates.value[candidates.value.length-1]!)
}
function removeLink(link:Link){
  const index=links.value.indexOf(link)
  candidates.value.splice(candidates.value.indexOf(link),1)
  compare.value=links.value[index]??links.value[index-1]
  backToList()
}
function backToList(){
  detailOpen.value=false
  revealSelection(true)
}
function matched(n:PickNode){
  return !!n.existingId
}
const reusedCount=computed(()=>chosen.value.filter(matched).length)
function returnToMaterials(){
  reset()
  report.value=undefined
  file.value=undefined
  focus.value=''
  chapter.value=undefined
}
function clearFile(){
  returnToMaterials()
  materials.value=[]
}
function selectMaterial(f:{raw?:File}){
  if(!f.raw||busy.value)return
  const item=f.raw
  failure.value=''
  materials.value.push(item)
  // Element Plus 依次回调同一轮选取的文件。单份直接预检，多份由教师选择。
  void nextTick(()=>{
    if(materials.value.length===1&&materials.value[0]===item)void choose(item)
  })
}

const types=ref(Object.keys(relationNames) as Relation[])
const draftNodes=computed(()=>chosen.value.map(n=>({
  id:picks.value.indexOf(n)+1,courseId:teaching.course?.id??0,level:0,
  nodeName:caption(n.code),
  status:matched(n)?'CONFIRMED' as const:'DRAFT' as const
})))
const draftEdges=computed(()=>{
  const ids=new Map(picks.value.map((n,i)=>[n.code,i+1]))
  return links.value.filter(e=>types.value.includes(e.type as Relation)&&e.from&&e.to&&e.from!==e.to)
    .map((e,i)=>({id:i,sourceNodeId:ids.get(e.from)??0,targetNodeId:ids.get(e.to)??0,relationType:e.type}))
})
const example=computed(()=>previewPoint.value?picks.value[previewPoint.value-1]:undefined)
const flaggedCount=computed(()=>picks.value.filter(n=>n.warning).length)
const catalog=computed(()=>teaching.course?.catalogNodes||[])
const names:Record<string,string>={PREREQUISITE:'先修于',RELATED:'相关',CONTAINS:'包含'}
function reset(){detailOpen.value=false;compare.value=undefined;tab.value='map';omitted.value=0;failure.value='';previewPoint.value=undefined;types.value=Object.keys(relationNames) as Relation[];shareSources.value=false;ticket.value='';picks.value=[];candidates.value=[]}
watch(ai,enabled=>{if(enabled&&batch.value<0)batch.value=0})
watch(chapter,id=>picks.value.forEach(n=>n.chapterId=id))
async function choose(item:File){
  if(busy.value)return
  file.value=item;report.value=undefined;reset();batch.value=0;busy.value=true
  try{
    const info=await inspect(item)
    report.value=info
    engine.value=info.courseConfigured || info.difyConfigured?'course':'rules'
    focus.value=''
    chapter.value=undefined
  }catch{failure.value='课件预检失败，请检查文件格式和正文后重试。'}
  finally{busy.value=false}
}
async function extract(){
  if(!file.value||busy.value)return
  failure.value=''
  const data=new FormData()
  data.append('file',file.value);data.append('batch',String(batch.value));data.append('ai',String(ai.value));data.append('engine','auto');data.append('focus',focus.value)
  busy.value=true
  try{
    const result=await post<Preview>(studio+'/preview',data)
    ticket.value=result.ticket;method.value=ai.value?'AI 提取':'本地提取';omitted.value=result.preview.omitted
    // 首个命中可能只是示例末尾的 print，不能用它替整批新点选章。
    const reused=new Set(result.preview.nodes.map(n=>n.reuse).filter(Boolean))
    const chapters=new Set(confirmed.value.filter(n=>reused.has(n.id)).map(n=>n.catalogNodeId))
    chapter.value=chapters.size===1?[...chapters][0]??undefined:undefined
    picks.value=result.preview.nodes.map(n=>({...n,sourceName:n.name,use:!n.warning,existingId:n.reuse,chapterId:chapter.value}))
    candidates.value=result.preview.edges
    setTab('map')
  }catch{failure.value='提取未完成。请检查材料或改用本地提取，课程图谱未更改。'}
  finally{busy.value=false}
}
function exportSuggestions(){
  const rows=chosen.value.map(n=>({name:n.name,chapterId:n.chapterId,existingId:n.existingId,description:n.description,evidence:n.evidence,code:n.code}))
  const content=JSON.stringify({file:file.value?.name,nodes:rows,edges:links.value.filter(e=>rows.some(n=>n.code===e.from)&&rows.some(n=>n.code===e.to))},null,2)
  const a=document.createElement('a')
  a.href=URL.createObjectURL(new Blob([content],{type:'application/json'}))
  a.download='知识点建议.json';a.click();setTimeout(()=>URL.revokeObjectURL(a.href),1000)
}
function openReview(){
  open.value=true
  if(reviewing.value)setTab('map')
}
async function save(){
  if(!ticket.value||!chosen.value.length||busy.value)return
  const incomplete=chosen.value.find(n=>!n.name.trim()||(!n.existingId&&!n.chapterId))
  if(incomplete){
    editPoint(incomplete)
    return ElMessage.warning('请核对名称和所属章节')
  }
  const codes=new Set(chosen.value.map(n=>n.code))
  const invalid=links.value.find(l=>!codes.has(l.from)||!codes.has(l.to)||l.from===l.to)
  if(invalid){
    setTab('links')
    showLink(invalid)
    return ElMessage.warning('请修正或移除失效的关系')
  }
  busy.value=true
  try{
    await post(studio+'/confirm',{ticket:ticket.value,shareSources:shareSources.value,nodes:chosen.value.map(({name,code,description,existingId,chapterId})=>({name,code,description,existingId,chapterId})),edges:links.value})
    await refreshKnowledge()
    ElMessage.success('已更新图谱，选中节点可查看原文')
    if(report.value&&batch.value>=0&&batch.value+1<report.value.batches.length){
      reset()
      batch.value++
    }
    else {
      materials.value=materials.value.filter(item=>item!==file.value)
      returnToMaterials()
      if(!materials.value.length)open.value=false
    }
  }finally{busy.value=false}
}
</script>
<template>
  <el-button :icon="MagicStick" type="primary" @click="openReview">{{reviewing?'继续核对':'从课件构图'}}</el-button>
  <el-dialog v-model="open" class="cw-import editor-dialog" :class="{'multi-view-editor':reviewing}" :width="reviewing?'min(1240px,96vw)':'min(780px,95vw)'"
    :title="reviewing?'核对知识图谱':'从课件构图'" :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy" align-center append-to-body>
    <div class="import-body" :class="{reviewing}" v-loading="busy" :element-loading-text="report&&ai?'正在提取知识点并核对原文…':'正在读取课件…'">
      <el-alert v-if="failure" type="error" :closable="false" :title="failure"/>
      <template v-if="!reviewing">
        <template v-if="!report">
          <p>可一次选择多份课件，逐份提取知识点和关系。核对原文后再写入课程。</p>
          <el-upload drag multiple :disabled="busy" :auto-upload="false" :show-file-list="false" :on-change="selectMaterial" accept=".pdf,.pptx,.docx,.txt,.md,.py,.csv,.srt,.vtt">
            <el-icon size="34" color="var(--el-color-primary)"><UploadFilled/></el-icon>
            <h3>拖入课件或点击选择</h3>
            <span>PDF、PPTX、Word、Markdown、Python、CSV、文本或字幕 · 每份 20 MB 以内</span>
          </el-upload>
          <section v-if="materials.length" class="materials">
            <b>已选课件（{{materials.length}}）</b>
            <div v-for="(item,i) in materials" :key="i" class="material">
              <el-button link type="primary" :disabled="busy" @click="choose(item)">{{item.name}}</el-button>
              <el-button text :icon="Delete" :aria-label="'移除'+item.name" :disabled="busy" @click="materials.splice(i,1)" />
            </div>
          </section>
        </template>
        <template v-else>
          <div class="spread"><b>{{file?.name}}</b><el-button text :disabled="busy" @click="materials.length>1?returnToMaterials():clearFile()">{{materials.length>1?'返回课件列表':'更换材料'}}</el-button></div>
          <el-select v-model="batch" aria-label="处理批次" v-if="report.batches.length>1">
            <el-option v-if="!ai" :value="-1" label="全文合并核对（本地）"/>
            <el-option v-for="(b,i) in report.batches" :key="i" :value="i" :label="'第 '+(i+1)+' 批 · '+b.first+' 至 '+b.last"/>
          </el-select>
          <SourceExcerpt label="课件摘录" :text="report.batches[Math.max(0,batch)]?.excerpt" />
          <div class="matches" v-if="report.matches.length">课程术语初筛 <el-tag v-for="m in report.matches" :key="m.id">{{m.name}}</el-tag></div>
          <section class="methods">
            <b>提取方式</b>
            <el-radio-group v-model="engine" aria-label="提取方式">
              <el-radio v-if="report.courseConfigured || report.difyConfigured" value="course">AI 提取</el-radio>
              <el-radio value="rules">本地提取</el-radio>
            </el-radio-group>
            <small v-if="ai">本批正文、命中的课程术语和教学侧重将发送至教学服务。核对原文、包含和先修关系后再决定是否保存。</small>
            <small v-else>本地按标题和正文匹配，可选全文合并。先修关系来自课程图谱或原文明确声明，需核对后采用。</small>
          </section>
          <el-input v-if="ai" v-model="focus" maxlength="500" placeholder="教学侧重（选填），例如分开提取左连接与一对多匹配"/>
          <details v-if="ai" class="explain">
            <summary>从材料到图谱，系统做了什么？</summary>
            <ol>
              <li>按段落或页码拆分正文，从本课程筛选相关术语。</li>
              <li>模型按本批材料提取最多 10 个候选点，给出解释、包含关系和先修方向。</li>
              <li>系统回查原文，排除找不到出处的候选点，唯一同名点建议复用。</li>
              <li>教师核对关系和章节。确认采用后才更新课程图谱。</li>
            </ol>
          </details>
        </template>
      </template>
      <template v-else>
        <div class="review-header">
          <div class="file-info">
            <div class="file-title"><el-icon><Document/></el-icon><b :title="file?.name">{{file?.name}}</b></div>
            <div class="counts">
              <span>{{method}}<template v-if="report && report.batches.length>1"> · {{batch<0?'全文':'第 '+(batch+1)+' 批'}}</template></span>
              <span class="reuse">复用 {{reusedCount}}</span>
              <span class="new">新增 {{chosen.length-reusedCount}}</span>
            </div>
          </div>
          <SegmentedControl variant="inline" label="审核内容" :model-value="tab" @update:model-value="setTab"
            :options="[{id:'map',label:'图谱预览'},{id:'nodes',label:'知识点',count:picks.length},{id:'links',label:'关系',count:links.length}]"/>
        </div>
        <div v-if="omitted||flaggedCount" class="notice" role="status">
          <span v-if="omitted">{{omitted}} 项未匹配原文，已排除</span>
          <span v-if="flaggedCount">{{flaggedCount}} 项疑似代码符号，请核对</span>
        </div>
        <div ref="reviewPane" class="review" :class="[tab,{'detail-open':detailOpen}]">
          <template v-if="tab==='map'">
            <div class="draft-network">
              <KnowledgeNetwork v-if="chosen.length" preview :nodes="draftNodes" :edges="draftEdges" :selected="example?.use?previewPoint:undefined" :relations="types"
                @toggle="t=>types=types.includes(t)?types.filter(k=>k!==t):[...types,t]" @select="showPoint($event?.id)"/>
              <el-empty v-else description="请在知识点中勾选要查看的内容" :image-size="58"/>
            </div>
            <aside v-if="example?.use" :key="example.code">
              <el-button class="back" link :icon="ArrowLeft" @click="backToList">返回图谱</el-button>
              <div class="spread">
                <span class="kind" :class="matched(example)?'reuse':'new'">{{matched(example)?'复用':'新增'}}</span>
                <el-button link data-intent="edit" @click="editPoint(example)">调整知识点</el-button>
              </div>
              <h3>{{caption(example.code)}}</h3>
              <small>{{chapterLabel(example)}}</small>
              <p v-if="example.description">{{example.description}}</p>
              <SourceExcerpt :label="'课件原文 · '+example.evidence.location" :term="example.sourceName" :text="example.evidence.text"/>
              <div class="spread section-heading">
                <b>关联关系 · {{activeLinks.length}}</b>
                <el-button link data-intent="view" @click="reviewLinks">核对关系</el-button>
              </div>
              <button type="button" class="linked" v-for="(l,i) in activeLinks" :key="i" @click="inspectPoint(l.from===example.code?l.to:l.from)">
                <span>{{caption(l.from)}}</span><em>{{names[l.type]}}</em><span>{{caption(l.to)}}</span>
              </button>
            </aside>
            <aside v-else class="empty">选择知识点查看课件原文</aside>
          </template>
          <template v-else-if="tab==='nodes'">
            <section class="directory">
              <div class="spread tools">
                <b>已选 {{chosen.length}} / {{picks.length}}</b>
                <div v-if="picks.some(n=>!matched(n))" class="bulk">
                  <span>新增点批量选章</span>
                  <el-select v-model="chapter" placeholder="选择章节" aria-label="统一设置新增点的章节" filterable>
                    <el-option v-for="c in catalog" :key="c.id" :label="c.title" :value="c.id"/>
                  </el-select>
                </div>
              </div>
              <div class="list" aria-label="候选知识点">
                <div class="node-cols labels" aria-hidden="true"><span>知识点</span><span>方式</span><span class="chapter">所属章节</span><span>出处</span></div>
                <div v-for="(n,i) in picks" :key="n.code" class="node-row" :class="{current:example===n,excluded:!n.use}">
                  <el-checkbox v-model="n.use" :aria-label="'选用'+caption(n.code)"/>
                  <button type="button" class="node-cols" :aria-current="example===n" @click="showPoint(i+1)">
                    <span class="topic">{{caption(n.code)}}<small v-if="n.warning" class="warning">{{n.warning}}</small></span>
                    <span class="kind" :class="matched(n)?'reuse':'new'">{{matched(n)?'复用':'新增'}}</span>
                    <span class="chapter" :class="{warning:n.use&&!matched(n)&&!n.chapterId}">{{chapterLabel(n)}}</span>
                    <span class="location">{{n.evidence.location}}</span>
                    <el-icon><ArrowRight/></el-icon>
                  </button>
                </div>
                <el-empty v-if="!picks.length" description="没有可核对的知识点" :image-size="52"/>
              </div>
            </section>
            <aside v-if="example" :key="example.code">
              <div class="spread section-heading">
                <el-button class="back" link :icon="ArrowLeft" @click="backToList">返回清单</el-button>
                <b class="desktop">知识点详情</b>
                <el-button v-if="example.use" link data-intent="view" @click="setTab('map')">图中定位</el-button>
                <el-button v-else link type="primary" @click="example.use=true">选用此项</el-button>
              </div>
              <p v-if="example.warning" class="warning">{{example.warning}}，请确认是否为独立知识点。</p>
              <div class="field">
                <b>采用方式</b>
                <el-select :model-value="example.existingId||0" filterable :disabled="!example.use" aria-label="采用方式"
                  @change="example.existingId=$event||undefined">
                  <el-option :value="0" label="新增知识点"/>
                  <el-option-group label="复用已有知识点">
                    <el-option v-for="k in confirmed" :key="k.id" :label="'复用 · '+k.nodeName" :value="k.id"/>
                  </el-option-group>
                </el-select>
                <small v-if="matched(example)">{{chapterLabel(example)}} · 保留已有知识点内容</small>
              </div>
              <template v-if="!matched(example)">
                <div class="fields">
                  <div class="field">
                    <b>知识点名称</b>
                    <el-input v-model="example.name" :disabled="!example.use" maxlength="128" aria-label="名称"/>
                  </div>
                  <div class="field">
                    <b :class="{warning:example.use&&!example.chapterId}">所属章节</b>
                    <el-select v-model="example.chapterId" :disabled="!example.use" filterable placeholder="选择章节" aria-label="所属章节">
                      <el-option v-for="c in catalog" :key="c.id" :label="c.title" :value="c.id"/>
                    </el-select>
                  </div>
                </div>
                <div class="field">
                  <b>知识点说明</b>
                  <el-input v-model="example.description" :disabled="!example.use" type="textarea" :autosize="{minRows:2,maxRows:5}" maxlength="1000" aria-label="知识点说明" placeholder="知识点说明"/>
                </div>
              </template>
              <SourceExcerpt :term="example.sourceName" :label="'课件原文 · '+example.evidence.location" :text="example.evidence.text"/>
            </aside>
            <aside v-else class="empty">暂无知识点</aside>
          </template>
          <template v-else>
            <section class="directory">
              <div class="spread tools">
                <b>知识关系 · {{links.length}}</b>
                <el-button :icon="Plus" :disabled="chosen.length<2" @click="addLink">添加关系</el-button>
              </div>
              <small v-if="candidates.length>links.length">涉及未选知识点的 {{candidates.length-links.length}} 条关系已隐藏</small>
              <div class="list" aria-label="知识关系">
                <div class="relation labels" aria-hidden="true"><span>起点</span><span>关系</span><span>终点</span><span>状态</span></div>
                <button v-for="(e,i) in links" :key="i" type="button" class="relation" :class="{current:compare===e}" :aria-current="compare===e" @click="showLink(e)">
                  <span class="topic">{{caption(e.from)}}</span>
                  <em>{{names[e.type]}}<el-icon v-if="e.type!=='RELATED'"><Right/></el-icon></em>
                  <span class="topic">{{caption(e.to)}}</span>
                  <span v-if="!e.from||!e.to||e.from===e.to" class="warning">待完善</span>
                  <span v-else-if="existingLink(e)" class="kind reuse">已有</span>
                  <span v-else class="kind new">候选</span>
                  <el-icon><ArrowRight/></el-icon>
                </button>
                <el-empty v-if="!links.length" description="暂无关系" :image-size="52"/>
              </div>
            </section>
            <aside v-if="compare">
              <div class="spread section-heading">
                <el-button class="back" link :icon="ArrowLeft" @click="backToList">返回清单</el-button>
                <b class="desktop">关系详情</b>
                <el-button link type="danger" :icon="Delete" @click="removeLink(compare)">移除关系</el-button>
              </div>
              <div class="field">
                <b>起点</b>
                <el-select v-model="compare.from" filterable aria-label="起点" placeholder="选择起点">
                  <el-option v-for="n in chosen" :key="n.code" :value="n.code" :label="caption(n.code)"/>
                </el-select>
              </div>
              <div class="field">
                <b>关系类型</b>
                <SegmentedControl variant="inline" label="关系类型" v-model="compare.type"
                  :options="Object.entries(names).map(([id,label])=>({id,label}))"/>
              </div>
              <div class="field">
                <b>终点</b>
                <el-select v-model="compare.to" filterable aria-label="终点" placeholder="选择终点">
                  <el-option v-for="n in chosen" :key="n.code" :value="n.code" :label="caption(n.code)"/>
                </el-select>
              </div>
              <small v-if="compare.type==='PREREQUISITE'">先修方向为先学起点，再学终点。</small>
              <small v-if="compare.from && compare.from===compare.to" class="warning">起点与终点不能相同</small>
              <template v-for="(code,side) in [compare.from,compare.to]" :key="side">
                <SourceExcerpt v-if="code" :label="caption(code)+' · '+byCode.get(code)?.evidence.location" :term="byCode.get(code)?.sourceName" :text="byCode.get(code)?.evidence.text"/>
              </template>
            </aside>
            <aside v-else class="empty">选择关系对照课件原文</aside>
          </template>
        </div>
      </template>
    </div>
    <template #footer>
      <template v-if="!reviewing">
        <el-button :disabled="busy" @click="open=false;clearFile()">取消</el-button>
        <el-button data-intent="ai" v-if="report" type="primary" :disabled="busy" @click="extract">{{ai?'开始 AI 提取':'生成本地候选'}}</el-button>
      </template>
      <template v-else>
        <el-checkbox class="source-sharing" v-if="teaching.course?.canEdit" v-model="shareSources" :disabled="busy">向本课教师共享文件名、位置和原文摘录</el-checkbox>
        <el-button :disabled="busy" @click="reset">重新提取</el-button>
        <el-button data-intent="export" v-if="!teaching.course?.canEdit" type="primary" :disabled="busy||!chosen.length" @click="exportSuggestions">导出建议给课程维护教师</el-button>
        <el-button v-else-if="missing.length" type="primary" @click="editPoint(missing[0]!)">选择章节（{{missing.length}}）</el-button>
        <el-button v-else type="primary" :disabled="busy||!chosen.length" @click="save">确认采用 {{chosen.length}} 个知识点</el-button>
      </template>
    </template>
  </el-dialog>
</template>
<style scoped>
.import-body { display:grid; grid-template-columns:minmax(0,1fr); gap:14px; color:#20363e; overflow-wrap:anywhere; font-size:14px }
.spread,.matches,.review-header,.bulk,.file-title,.counts,.notice { display:flex; align-items:center; gap:10px; min-width:0 }
.spread,.matches,.notice { flex-wrap:wrap }
.spread,.review-header { justify-content:space-between }
p { margin:0; line-height:1.65 }
small { font-size:13px; color:#607380; line-height:1.55 }
h3 { margin:8px 0 }
.materials { display:grid; gap:6px }
.material { display:grid; grid-template-columns:minmax(0,1fr) auto; align-items:center; gap:8px; border-top:1px solid #e3eaec; padding-top:6px }
.material .el-button.is-link { justify-content:flex-start; white-space:normal; text-align:left; line-height:1.5 }
.material :deep(.el-button span) { min-width:0; overflow-wrap:anywhere; color:inherit }
.methods { display:grid; gap:6px; line-height:1.6; padding-top:14px; border-top:1px solid #e3eaec }
.methods .el-radio-group { gap:5px 20px }
.methods .el-radio { margin:0 }
.explain { margin-top:10px; font-size:14px; line-height:1.7; color:#425966 }
.explain summary { cursor:pointer; color:#08695f; font-weight:600 }
.explain ol { padding-left:22px; margin:8px 0 }
.source-sharing { margin-right:auto; height:auto; white-space:normal; align-items:flex-start; text-align:left }
.source-sharing :deep(.el-checkbox__label) { white-space:normal; font-size:13px; line-height:1.45; font-weight:400 }
.reviewing { display:flex; flex-direction:column; height:100%; min-height:0; font-variant-numeric:tabular-nums }
.file-info { min-width:0 }
.file-title { gap:7px; font-size:15px }
.file-title .el-icon { flex:none; color:var(--el-color-primary); font-size:17px }
.file-title b { text-overflow:ellipsis; white-space:nowrap; overflow:hidden }
.counts { color:#607380; font-size:13px; margin-top:5px; gap:15px }
.counts .reuse,.counts .new { display:flex; align-items:center; gap:5px; font-weight:500 }
.counts .reuse::before,.counts .new::before { content:''; background:currentColor; width:7px; height:7px; border-radius:50% }
.review-header .segmented-control { flex:none }
.notice { padding:6px 10px; border-radius:6px; font-size:13px; background:var(--ws-amber-soft); color:var(--ws-amber) }
.review { flex:1; min-height:0; display:grid; grid-template-columns:minmax(0,1.45fr) minmax(340px,1fr); grid-template-rows:minmax(0,1fr); gap:20px }
.review.map { grid-template-columns:minmax(0,1fr) clamp(300px,29vw,370px) }
.draft-network { position:relative; --kg-line:#dfe8e8; border:1px solid var(--kg-line); border-radius:10px; overflow:hidden }
.directory { display:flex; flex-direction:column; min-height:0; min-width:0; gap:10px }
.tools { min-height:36px; font-size:14px }
.bulk { color:#526570; font-size:13px; gap:8px }
.bulk .el-select { width:clamp(165px,19vw,245px) }
.list,aside { min-height:0; overflow:auto; overscroll-behavior:contain; scrollbar-width:thin; scrollbar-color:#bdcfcc transparent }
.list { --indent:46px }
.list button,.linked { color:inherit; border:0; appearance:none; background:none; width:100%; cursor:pointer; text-align:left; font:inherit; line-height:1.5; overflow-wrap:anywhere }
.list button:focus-visible,.linked:focus-visible { outline:2px solid var(--el-color-primary); outline-offset:-2px }
.node-cols,.relation { scroll-margin-top:40px }
.node-row { display:flex; align-items:center }
.node-row .el-checkbox { flex:none; justify-content:center; width:var(--indent); margin:0 }
.node-cols,.relation { display:grid; align-items:center; gap:8px; min-width:0; padding:10px 12px 10px 0; min-height:54px }
.node-cols { grid-template-columns:minmax(0,1.35fr) 50px minmax(0,1fr) minmax(52px,.52fr) 13px }
.relation { padding-left:14px; grid-template-columns:minmax(0,1fr) 68px minmax(0,1fr) 48px 13px }
.labels { position:sticky; top:0; z-index:2; min-height:38px; background:#f3f7f7; border-radius:7px; font-size:13px; color:#40565f; font-weight:600 }
.node-cols.labels { padding-left:var(--indent) }
.node-row,.relation:not(.labels),.linked { border-bottom:1px solid #edf0f5 }
.node-row:hover,.relation:not(.labels):hover,.linked:hover { background:#f5faf9 }
.list .current { background:#eaf6f3; box-shadow:inset 3px 0 var(--el-color-primary) }
.topic { font-weight:600 }
.current .topic,.current button>.el-icon { color:var(--el-color-primary-dark-2) }
.excluded .topic,.excluded .chapter { color:#74828c; font-weight:400 }
.topic small { display:block; font-size:12px }
.kind { justify-self:start; padding:2px 8px; border-radius:5px; font-size:12px; line-height:1.5; font-weight:600; white-space:nowrap }
.reuse { color:#07695e }
.new { color:var(--ws-blue) }
.kind.reuse { background:#daf1ec }
.kind.new { background:var(--ws-blue-soft) }
button .chapter,.location { color:#526570; font-size:13px }
.list button>.el-icon { color:#758792; justify-self:end }
.warning,.excluded .warning { color:var(--ws-amber); font-size:13px }
aside { padding:8px 6px 14px 20px; border-left:1px solid #e2eaec; font-size:14px; line-height:1.6; container-type:inline-size }
aside .el-button { margin:0 }
aside .back { display:none }
aside h3 { font-size:19px; margin:12px 0 2px; line-height:1.4 }
aside p { margin-top:10px; color:#435667 }
.section-heading { font-size:15px; min-height:24px }
.field { display:grid; gap:5px; margin-top:14px; min-width:0 }
.field b { font-size:13px; color:#40565f }
.field b.warning { color:var(--ws-amber) }
.fields { display:grid; grid-template-columns:1fr 1fr; gap:10px }
@container (max-width:370px) { .fields { grid-template-columns:minmax(0,1fr); gap:0 } }
aside .source-excerpt { margin:16px 0; padding:13px 15px; border-radius:8px; background:#f5f8fa; line-height:1.75 }
.linked { display:grid; grid-template-columns:minmax(0,1fr) auto minmax(0,1fr); gap:8px; align-items:center; padding:11px 0 }
.linked span:last-child { text-align:right }
em { display:inline-flex; align-items:center; gap:3px; font-style:normal; color:#087367; font-size:13px; font-weight:600 }
.empty { display:grid; place-content:center; color:#697c85 }
@container editor (max-width:980px) {
  .review { gap:14px }
  aside { padding-left:14px }
  .node-cols { grid-template-columns:minmax(0,1fr) 55px minmax(55px,.45fr) 13px }
  .node-cols .chapter { display:none }
}
@container editor (max-width:740px) {
  .review,.review.map { grid-template-columns:minmax(0,1fr) }
  .review:not(.detail-open)>aside,.review.detail-open>:first-child,aside .desktop { display:none }
  aside { padding:2px 0; border:0 }
  aside .back { display:inline-flex }
  .list { --indent:36px }
  .review-header { flex-wrap:wrap }
  .review-header .segmented-control { max-width:100% }
  .bulk .el-select { width:180px }
}
@container editor (max-width:540px) {
  .review-header { gap:10px }
  .file-info { display:flex; flex-direction:column; gap:4px; max-width:100% }
  .counts { margin-top:0 }
  .reviewing { gap:10px }
  .review-header .segmented-control { width:100%; justify-content:space-between }
  .review-header :deep(.segment-btn) { padding-inline:6px; gap:4px }
  .tools { gap:6px; font-size:13px }
  .bulk { flex:1 1 198px; justify-content:flex-end; gap:6px }
  .bulk span { flex:none; font-size:12px }
  .bulk .el-select { flex:1; min-width:0; max-width:180px }
  .node-cols,.relation { font-size:13px; gap:5px; padding-right:6px }
  .node-cols { grid-template-columns:minmax(0,1fr) 43px minmax(44px,.44fr) 12px }
  .relation { padding-left:6px; grid-template-columns:minmax(0,1fr) 57px minmax(0,1fr) 41px 10px }
  .relation .kind,.node-cols .kind { padding-inline:6px }
  .relation em { font-size:12px }
  .notice { gap:4px }
}
@media(min-width:800px) and (max-height:780px) {
  .node-cols:not(.labels),.relation:not(.labels) { min-height:42px; padding-block:7px }
}
@media(max-height:560px) {
  .reviewing { gap:8px; min-height:215px }
  .file-info { display:flex; align-items:center; gap:10px }
  .counts { margin-top:0; flex:none; gap:8px }
  .node-cols,.relation { min-height:40px; padding-block:6px }
  .labels { min-height:30px }
  .directory { gap:6px }
}
</style>
