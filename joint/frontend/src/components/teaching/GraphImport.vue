<script setup lang="ts">
import SegmentedControl from '../shared/SegmentedControl.vue'
import KnowledgeNetwork from '../teacher/knowledge/KnowledgeNetwork.vue'
import {relationNames,type Relation} from '../teacher/knowledge/graph'
import SourceExcerpt from '../shared/SourceExcerpt.vue'
import { ref,computed,watch,nextTick } from 'vue'
import { useRoute,useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { UploadFilled, Delete, Plus, Right, MagicStick } from '@element-plus/icons-vue'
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
const picks=ref<(Candidate & {use:boolean;existingId?:number;chapterId?:number})[]>([])
const candidates=ref<Link[]>([])
const links=computed(()=>{
  const codes=new Set(chosen.value.map(n=>n.code))
  return candidates.value.filter(e=>(!e.from||codes.has(e.from))&&(!e.to||codes.has(e.to)))
})
function existingLink(link:Link){
  const id=(code:string)=>picks.value.find(n=>n.code===code)?.existingId
  return edges.value.some(e=>e.sourceNodeId===id(link.from)&&e.targetNodeId===id(link.to)&&e.relationType===link.type)
}
const chosen=computed(()=>picks.value.filter(n=>n.use))
const previewPoint=ref<number>()
const compare=ref<Link>()
const original=(code:string)=>picks.value.find(x=>x.code===code)?.evidence
const tab=ref<'map'|'nodes'|'links'>('map')
const failure=ref('')
const materials=ref<File[]>([])
const reviewing=computed(()=>!!ticket.value)
const missing=computed(()=>chosen.value.filter(n=>!n.existingId&&!n.chapterId))
const activeLinks=computed(()=>links.value.filter(l=>l.from===example.value?.code||l.to===example.value?.code))
const caption=(code:string)=>{
  const n=picks.value.find(x=>x.code===code)
  return confirmed.value.find(x=>x.id===n?.existingId)?.nodeName||n?.name||'未选择'
}
function inspectPoint(code:string){
  previewPoint.value=picks.value.findIndex(n=>n.code===code)+1
  setTab('map')
}
function setTab(value:typeof tab.value){
  tab.value=value
  compare.value=undefined
  void nextTick(()=>document.querySelector('.cw-import .el-dialog__body')?.scrollTo(0,0))
}
function selectFirst(){
  previewPoint.value=picks.value.findIndex(n=>n.use)+1
  setTab('map')
}
function matched(n:typeof picks.value[number]){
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
  nodeName:confirmed.value.find(x=>x.id===n.existingId)?.nodeName||n.name,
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
function reset(){compare.value=undefined;tab.value='map';omitted.value=0;failure.value='';previewPoint.value=undefined;types.value=Object.keys(relationNames) as Relation[];shareSources.value=false;ticket.value='';picks.value=[];candidates.value=[]}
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
    picks.value=result.preview.nodes.map(n=>({...n,use:!n.warning,existingId:n.reuse,chapterId:chapter.value}))
    candidates.value=result.preview.edges
    selectFirst()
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
  if(chosen.value.some(n=>!n.name.trim()||(!n.existingId&&!n.chapterId)))return ElMessage.warning('请核对名称和所属章节')
  const codes=new Set(chosen.value.map(n=>n.code))
  if(links.value.some(l=>!codes.has(l.from)||!codes.has(l.to)||l.from===l.to))return ElMessage.warning('请修正或移除失效的关系')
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
  <el-dialog v-model="open" class="cw-import editor-dialog" :width="reviewing?'min(1240px,96vw)':'min(780px,95vw)'"
    :title="reviewing?'核对知识图谱':'从课件构图'" :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy" align-center append-to-body>
    <div class="import-body" v-loading="busy" :element-loading-text="report&&ai?'正在提取知识点并核对原文…':'正在读取课件…'">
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
        <div class="spread"><div><b>{{file?.name}}</b>
          <p class="source-label">{{method+(report&&report.batches.length>1?(batch<0?' · 全文':' · 第 '+(batch+1)+' 批'):'')}}　复用 {{reusedCount}}　新增 {{chosen.length-reusedCount}}　关系 {{links.length}}</p></div>
          <SegmentedControl variant="inline" label="审核内容" :model-value="tab" @update:model-value="setTab"
            :options="[{id:'map',label:'图谱预览'},{id:'nodes',label:'知识点',count:picks.length},{id:'links',label:'关系',count:links.length}]"/>
        </div>
        <el-alert v-if="omitted||flaggedCount" type="warning" :closable="false" :title="'未匹配原文 '+omitted+' 项已排除，疑似代码符号 '+flaggedCount+' 项请在知识点中核对'"/>
        <div v-if="tab==='map'" class="review">
          <div class="draft-network">
            <KnowledgeNetwork v-if="chosen.length" preview :nodes="draftNodes" :edges="draftEdges" :selected="example?.use?previewPoint:undefined" :relations="types"
              @toggle="t=>types=types.includes(t)?types.filter(k=>k!==t):[...types,t]" @select="previewPoint=$event?.id"/>
            <el-empty v-else description="请在知识点中勾选要查看的内容"/>
          </div>
          <aside v-if="example?.use" :key="example.code">
            <div class="topic-heading"><h3>{{caption(example.code)}}</h3>
              <el-tag round effect="plain" :type="matched(example)?'success':'primary'">{{matched(example)?'复用已有点':'新增候选'}}</el-tag>
            </div>
            <p>{{example.description}}</p>
            <SourceExcerpt :label="'课件原文 · '+example.evidence.location" :term="example.name" :text="example.evidence.text"/>
            <div class="spread"><b>相连知识点 · {{activeLinks.length}}</b>
              <el-button link type="primary" @click="setTab('links')">核对关系 →</el-button>
            </div>
            <button type="button" class="linked" v-for="(l,i) in activeLinks" :key="i" @click="inspectPoint(l.from===example.code?l.to:l.from)">
              <span>{{caption(l.from)}}</span><em>{{names[l.type]}}</em><span>{{caption(l.to)}}</span>
            </button>
          </aside>
          <aside v-else>选择图中节点，查看课件原文与相关关系。</aside>
        </div>
        <template v-else-if="tab==='nodes'">
          <div class="spread"><span>为新增点统一选择章节，也可逐项调整。</span>
            <el-select v-model="chapter" placeholder="统一设置新增点的章节" filterable style="width:265px">
              <el-option v-for="c in catalog" :key="c.id" :label="c.title" :value="c.id"/>
            </el-select>
          </div>
        <article v-for="n in picks" :key="n.code">
          <div class="line">
            <el-checkbox v-model="n.use" :aria-label="'选用'+n.name"/>
            <el-input v-model="n.name" :disabled="!n.use||matched(n)" maxlength="128" aria-label="名称"/>
            <el-select v-model="n.existingId" filterable clearable placeholder="新增知识点" aria-label="复用已有点">
              <el-option v-for="k in confirmed" :key="k.id" :label="k.nodeName" :value="k.id"/>
            </el-select>
            <el-select v-if="!n.existingId" v-model="n.chapterId" filterable placeholder="所属章节" aria-label="所属章节">
              <el-option v-for="c in catalog" :key="c.id" :label="c.title" :value="c.id"/>
            </el-select><el-tag v-else-if="n.existingId">复用 · 不改原点</el-tag>
          </div>
          <div v-if="n.warning" class="flag-row">
            <el-tag class="flag-tag" type="warning" effect="light" size="small" disable-transitions>{{n.warning}}</el-tag>
            <small>默认不勾选；确认为独立知识点后再勾选并核对名称</small>
          </div>
          <el-input v-if="n.use&&!matched(n)" v-model="n.description" type="textarea" autosize maxlength="1000" placeholder="知识点说明"/>
          <SourceExcerpt :term="n.name" :label="n.evidence.location" :text="n.evidence.text" />
        </article>

        </template>
        <template v-else>
        <small v-if="!ai && file?.name.toLowerCase().endsWith('.md')">本地仅读取原文明确标注的「先修关系：甲 → 乙」，两端须对应唯一候选。箭头从先学指向后学，请逐条核对。</small>
        <div class="spread"><b>知识关系 · {{links.length}}</b><el-button :icon="Plus" :disabled="chosen.length<2" @click="candidates.push({from:'',to:'',type:'PREREQUISITE'})">添加关系</el-button></div>
        <small v-if="candidates.length>links.length">另有 {{candidates.length-links.length}} 条关系涉及未选知识点，重新勾选后可核对。</small>
        <small v-if="links.length">其中 {{links.filter(existingLink).length}} 条与当前课程图谱一致。其他为候选，请核对方向。</small>
        <div class="pair" v-for="(e,i) in links" :key="i"><div class="edge">
          <el-select v-model="e.from" aria-label="起点"><el-option v-for="n in chosen" :key="n.code" :value="n.code" :label="confirmed.find(x=>x.id===n.existingId)?.nodeName||n.name"/></el-select>
          <el-select v-model="e.type" aria-label="关系类型"><el-option v-for="(label,id) in names" :key="id" :value="id" :label="label"/></el-select>
          <el-icon><Right/></el-icon>
          <el-select v-model="e.to" aria-label="终点"><el-option v-for="n in chosen" :key="n.code" :value="n.code" :label="confirmed.find(x=>x.id===n.existingId)?.nodeName||n.name"/></el-select>
          <el-button link type="primary" :disabled="!e.to||!e.from" @click="compare=compare===e?undefined:e">{{compare===e?'收起原文':'对照原文'}}</el-button>
          <el-button text :icon="Delete" aria-label="移除关系" @click="candidates.splice(candidates.indexOf(e),1)"/>
          </div>
          <div v-if="compare===e" class="evidence-pair">
            <SourceExcerpt v-for="(code,side) in [e.from,e.to]" :key="side" :label="caption(code)+' · '+original(code)?.location" :term="caption(code)" :text="original(code)?.text"/>
          </div>
        </div>

        </template>
      </template>
    </div>
    <template #footer>
      <template v-if="!reviewing">
        <el-button :disabled="busy" @click="open=false;clearFile()">取消</el-button>
        <el-button data-intent="ai" v-if="report" type="primary" :disabled="busy" @click="extract">{{ai?'开始 AI 提取':'生成本地候选'}}</el-button>
      </template>
      <template v-else>
        <el-checkbox class="source-sharing" v-if="teaching.course?.canEdit" v-model="shareSources" :disabled="busy">向本课程任课教师共享选中点的文件名、位置和原文摘录</el-checkbox>
        <el-button :disabled="busy" @click="reset">重新提取</el-button>
        <el-button data-intent="export" v-if="!teaching.course?.canEdit" type="primary" :disabled="busy||!chosen.length" @click="exportSuggestions">导出建议给课程维护教师</el-button>
        <el-button v-else-if="missing.length" type="primary" @click="setTab('nodes')">选择章节（{{missing.length}}）</el-button>
        <el-button v-else type="primary" :disabled="busy||!chosen.length" @click="save">确认采用 {{chosen.length}} 个知识点</el-button>
      </template>
    </template>
  </el-dialog>
</template>
<style scoped>
.draft-network{position:relative;min-height:360px;--kg-line:#dfe8e8;border:1px solid var(--kg-line);border-radius:8px;overflow:hidden}
.source-sharing{height:auto;white-space:normal;align-items:flex-start}.source-sharing :deep(.el-checkbox__label){white-space:normal;line-height:1.45}
.methods{display:grid;gap:6px;line-height:1.6}
.methods .el-radio-group{gap:5px 20px}.methods .el-radio{margin:0}
.import-body{grid-template-columns:minmax(0,1fr);overflow-wrap:anywhere;display:grid;gap:14px;color:#1e3e41}
.spread,.matches,.edge,.line,.flag-row{display:flex;align-items:center;gap:10px;min-width:0}.spread{justify-content:space-between;flex-wrap:wrap}.flag-row{flex-wrap:wrap}.flag-tag{color:#8c4c00;background:#fff7e8;border-color:#f0d29c;font-weight:600}
.matches{flex-wrap:wrap}.edge .el-select:nth-child(2){max-width:122px}article{display:grid;gap:12px;border-bottom:1px solid #e2ebea;padding:4px 0 16px}
h3{margin:8px 0}small,span{color:#607579}
@media(max-width:650px){.line,.edge{display:grid;grid-template-columns:auto minmax(0,1fr)}.line .el-select,.line .el-tag{grid-column:2}.edge{grid-template-columns:minmax(0,1fr) auto}.edge .el-select{grid-column:1}.edge>.el-icon{display:none}.edge button{grid-column:2;grid-row:2}.edge .el-select:nth-child(2){max-width:none}}

p{margin:0;line-height:1.65}
.materials{display:grid;gap:6px}
.material{display:grid;grid-template-columns:minmax(0,1fr) auto;align-items:center;gap:8px;border-top:1px solid #e3eaec;padding-top:6px}
.material .el-button.is-link{justify-content:flex-start;white-space:normal;text-align:left;line-height:1.5}
.material :deep(.el-button span){min-width:0;overflow-wrap:anywhere;color:inherit}
.linked em{color:#077568;font-style:normal}
.review{display:grid;grid-template-columns:minmax(0,1fr) clamp(270px,25vw,340px);gap:18px;height:clamp(400px,62vh,660px)}
aside{overflow:auto;min-height:0;padding:3px 12px 12px 0;line-height:1.65;scrollbar-width:thin}
aside h3{font-size:20px;line-height:1.35}
aside .source-excerpt{margin:18px 0;padding-block:15px;border-block:1px solid #e5ecef;font-size:14px}
.linked{display:grid;grid-template-columns:1fr auto 1fr;align-items:center;gap:8px;overflow-wrap:anywhere;width:100%;padding:12px 0;font-size:14px;border:0;border-bottom:1px solid #e6edef;background:white;color:#274b55;text-align:left;cursor:pointer}
.linked:hover{background:#edf8f7}
aside .el-button{margin:0}
.edge .el-select{min-width:0}
@container editor (max-width:780px){.review{height:auto;grid-template-columns:1fr}.draft-network{height:410px}aside{padding:0}.edge{flex-wrap:wrap}.edge .el-select{width:100%}}
.evidence-pair{display:grid;grid-template-columns:1fr 1fr;margin-top:10px;border-block:1px solid #e5ecef;padding:10px 0;gap:22px}
@container editor (max-width:650px){.evidence-pair{grid-template-columns:1fr}.edge .el-button:last-child{grid-row:2}.edge .el-button:not(:last-child){grid-row:3}}

.topic-heading{display:flex;align-items:center;justify-content:space-between;gap:10px;margin-bottom:10px}
.topic-heading h3{margin:0;min-width:0;font-size:19px}
.topic-heading .el-tag{flex:none}
aside p{font-size:14px;line-height:1.75;color:#435667}
.linked em{font-size:12px;font-weight:600}
.linked span{color:#304859}
.linked span:last-child{text-align:right}
.methods{padding-top:14px;border-top:1px solid #e3eaec}
.source-label{font-size:13px;margin-top:6px;color:#526774;line-height:1.6;font-variant-numeric:tabular-nums}
.line :deep(.el-input),.line :deep(.el-select){min-width:0}
@container editor (max-width:650px){.review{gap:14px}.edge .el-button{margin:0}.linked{font-size:13px}}
.explain{margin-top:10px;font-size:14px;line-height:1.7;color:#425966}
.explain summary{cursor:pointer;color:#08695f;font-weight:600}
.explain ol{padding-left:22px;margin:8px 0}
</style>
