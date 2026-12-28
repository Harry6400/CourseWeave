<script setup lang="ts">
import { ref,computed,watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { UploadFilled, Delete, Plus, Right, MagicStick } from '@element-plus/icons-vue'
import { teaching } from '../../stores/teaching'
import { useCourseKnowledge } from '../../stores/knowledgeHub'
import { inspect,post,studio,type Candidate,type Inspection,type Link,type Preview } from '../../api/teaching'
const {confirmed,refreshKnowledge}=useCourseKnowledge()
const file=ref<File>(), report=ref<Inspection>(), batch=ref(0),focus=ref(''),engine=ref<'local'|'course'|'rules'|'dify'>('rules'),open=ref(useRoute().query.action==='import'),busy=ref(false)
const ai=computed(()=>engine.value!=='rules')
const ticket=ref(''),method=ref(''),omitted=ref(0),chapter=ref<number>()
const picks=ref<(Candidate & {use:boolean;existingId?:number;chapterId?:number})[]>([])
const links=ref<Link[]>([])
const chosen=computed(()=>picks.value.filter(n=>n.use))
const catalog=computed(()=>teaching.course?.catalogNodes||[])
const names:Record<string,string>={PREREQUISITE:'先修于',RELATED:'相关',CONTAINS:'包含'}
function reset(){ticket.value='';picks.value=[];links.value=[]}
watch(chapter,id=>picks.value.forEach(n=>n.chapterId=id))
async function choose(f:{raw?:File}){
  if(!f.raw)return
  file.value=f.raw;report.value=undefined;reset();batch.value=0;busy.value=true
  try{
    const info=await inspect(f.raw)
    report.value=info
    engine.value=info.localModel?'local':'rules'
    focus.value=''
    chapter.value=confirmed.value.find(n=>n.id===info.matches[0]?.id)?.catalogNodeId??undefined
  }finally{busy.value=false}
}
async function extract(){
  if(!file.value||busy.value)return
  const data=new FormData()
  data.append('file',file.value);data.append('batch',String(batch.value));data.append('ai',String(ai.value));data.append('engine',ai.value?engine.value:'auto');data.append('focus',focus.value)
  busy.value=true
  try{
    const result=await post<Preview>(studio+'/preview',data)
    ticket.value=result.ticket;method.value=result.preview.method;omitted.value=result.preview.omitted
    picks.value=result.preview.nodes.map(n=>({...n,use:true,existingId:n.reuse,chapterId:chapter.value}))
    links.value=result.preview.edges
    document.querySelector('.cw-import .import-body')?.scrollTo(0,0)
  }finally{busy.value=false}
}
function exportSuggestions(){
  const rows=chosen.value.map(n=>({name:n.name,chapterId:n.chapterId,existingId:n.existingId,description:n.description,evidence:n.evidence,code:n.code}))
  const content=JSON.stringify({file:file.value?.name,nodes:rows,edges:links.value.filter(e=>rows.some(n=>n.code===e.from)&&rows.some(n=>n.code===e.to))},null,2)
  const a=document.createElement('a')
  a.href=URL.createObjectURL(new Blob([content],{type:'application/json'}))
  a.download='知识点建议.json';a.click();setTimeout(()=>URL.revokeObjectURL(a.href),1000)
}
async function save(){
  if(!chosen.value.length||busy.value)return
  if(chosen.value.some(n=>!n.name.trim()||(!n.existingId&&!n.chapterId)))return ElMessage.warning('请核对名称和所属章节')
  const codes=new Set(chosen.value.map(n=>n.code))
  if(links.value.some(l=>!codes.has(l.from)||!codes.has(l.to)||l.from===l.to))return ElMessage.warning('请修正或移除失效的关系')
  busy.value=true
  try{
    await post(studio+'/confirm',{ticket:ticket.value,nodes:chosen.value.map(({name,code,description,existingId,chapterId})=>({name,code,description,existingId,chapterId})),edges:links.value})
    await refreshKnowledge()
    ElMessage.success('已更新图谱，选中节点可查看原文')
    reset()
    if(report.value&&batch.value+1<report.value.batches.length)batch.value++
    else {open.value=false;file.value=undefined;report.value=undefined}
  }finally{busy.value=false}
}
</script>
<template>
  <el-button :icon="MagicStick" type="primary" @click="open=true">{{ticket?'继续核对':'从课件构图'}}</el-button>
  <el-dialog v-model="open" class="cw-import" width="min(920px,95vw)" top="5vh" :title="ticket?'核对知识点与关系':'从课件构图'" :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy" append-to-body>
    <div class="import-body" v-loading="busy" :element-loading-text="ai&&report?'正在提取知识点和关系…':'正在处理材料…'">
      <template v-if="!ticket">
        <el-upload drag :auto-upload="false" :show-file-list="false" :on-change="choose" accept=".pdf,.pptx,.docx,.txt,.md,.py,.csv,.srt,.vtt">
          <el-icon size="32" color="var(--el-color-primary)"><UploadFilled/></el-icon>
          <h3>{{file?.name||'拖入课件或点击选择'}}</h3>
          <span>PDF、PPTX、Word、文本或字幕 · 20 MB 以内</span>
        </el-upload>
        <template v-if="report">
          <div class="spread"><b>核对原文</b><el-select v-model="batch" aria-label="处理批次" style="width:225px">
            <el-option v-for="(b,i) in report.batches" :key="i" :value="i" :label="'第 '+(i+1)+' 批 · '+b.first+' 至 '+b.last"/>
          </el-select></div>
          <blockquote>{{report.batches[batch]?.excerpt}}</blockquote>
          <div class="matches" v-if="report.matches.length">已有关联候选 <el-tag v-for="m in report.matches" :key="m.id">{{m.name}}</el-tag></div>
          <section class="methods">
            <b>提取方式</b>
            <el-radio-group v-model="engine" aria-label="提取方式">
              <el-radio v-if="report.localModel" value="local">本机 Qwen</el-radio>
              <el-radio v-if="report.difyConfigured" value="dify">Dify 工作流</el-radio>
              <el-radio v-if="!report.localModel&&!report.difyConfigured && report.courseConfigured!==false" value="course">课程模型</el-radio>
              <el-radio value="rules">本地提取</el-radio>
            </el-radio-group>
            <small v-if="engine==='dify'">仅将本批正文和教学侧重交给已配置的 Dify 工作流。请确认材料可用于该服务。提取后仍需核对原文和先修关系。</small>
            <small v-else-if="engine==='local'">仅调用本机模型。确认采用前，图谱保持原样。</small>
            <small v-else-if="engine==='course'">本批正文将发送到课程配置的模型服务。</small>
            <small v-else>按小标题和已有知识点匹配，不调用模型。</small>
          </section>
          <el-input v-if="ai" v-model="focus" maxlength="500" placeholder="教学侧重（选填），例如分开提取左连接与一对多匹配"/>

        </template>
      </template>
      <template v-else>
        <div class="spread"><div><b>{{file?.name}}</b><div class="source-label">{{method}} · 第 {{batch+1}} 批 · 选中 {{chosen.length}} / {{picks.length}} 个知识点</div></div><el-select v-model="chapter" placeholder="统一设置新增点的章节" filterable style="width:265px">
          <el-option v-for="c in catalog" :key="c.id" :label="c.title" :value="c.id"/>
        </el-select></div>
        <el-alert v-if="omitted" type="warning" :closable="false" :title="omitted+' 项未在原文中找到，已排除'"/>
        <article v-for="n in picks" :key="n.code">
          <div class="line">
            <el-checkbox v-model="n.use" :aria-label="'选用'+n.name"/>
            <el-input v-model="n.name" :disabled="!n.use||!!n.existingId" maxlength="128" aria-label="名称"/>
            <el-select v-model="n.existingId" filterable clearable placeholder="新增知识点" aria-label="复用已有点">
              <el-option v-for="k in confirmed" :key="k.id" :label="k.nodeName" :value="k.id"/>
            </el-select>
            <el-select v-if="!n.existingId" v-model="n.chapterId" filterable placeholder="所属章节" aria-label="所属章节">
              <el-option v-for="c in catalog" :key="c.id" :label="c.title" :value="c.id"/>
            </el-select><el-tag v-else>复用 · 不改原点</el-tag>
          </div>
          <el-input v-if="n.use&&!n.existingId" v-model="n.description" type="textarea" autosize maxlength="1000" placeholder="知识点说明"/>
          <blockquote>{{n.evidence.location}}　{{n.evidence.text}}</blockquote>
        </article>
        <div class="spread"><b>知识关系 · {{links.length}}</b><el-button :icon="Plus" :disabled="chosen.length<2" @click="links.push({from:'',to:'',type:'PREREQUISITE'})">添加关系</el-button></div>
        <div class="edge" v-for="(e,i) in links" :key="i">
          <el-select v-model="e.from" aria-label="起点"><el-option v-for="n in chosen" :key="n.code" :value="n.code" :label="confirmed.find(x=>x.id===n.existingId)?.nodeName||n.name"/></el-select>
          <el-select v-model="e.type" aria-label="关系类型"><el-option v-for="(label,id) in names" :key="id" :value="id" :label="label"/></el-select>
          <el-icon><Right/></el-icon>
          <el-select v-model="e.to" aria-label="终点"><el-option v-for="n in chosen" :key="n.code" :value="n.code" :label="confirmed.find(x=>x.id===n.existingId)?.nodeName||n.name"/></el-select>
          <el-button text :icon="Delete" aria-label="移除关系" @click="links.splice(i,1)"/>
        </div>
      </template>
    </div>
    <template #footer>
      <el-button :disabled="busy" @click="ticket?reset():open=false">{{ticket?'重新提取':'取消'}}</el-button>
      <el-button v-if="ticket&&!teaching.course?.canEdit" type="primary" :disabled="busy||!chosen.length" @click="exportSuggestions">导出建议给课程维护教师</el-button>
      <el-button v-else-if="ticket" type="primary" :disabled="busy||!chosen.length" @click="save">确认采用 {{chosen.length}} 个知识点</el-button>
      <el-button v-else type="primary" :disabled="busy||!report" @click="extract">{{ai?'开始 AI 提取':'生成本地候选'}}</el-button>
    </template>
  </el-dialog>
</template>
<style scoped>
.methods{display:grid;gap:6px;padding:14px 16px;background:#f3f8f7;border:1px solid #dae9e5;border-radius:8px;line-height:1.6}
.methods .el-radio-group{gap:5px 20px}.methods .el-radio{margin:0}
.source-label{color:var(--el-color-primary);font-size:13px;margin-top:6px}
.import-body{grid-template-columns:minmax(0,1fr);overflow-wrap:anywhere;max-height:67vh;overflow:auto;padding:0 8px;display:grid;gap:14px;color:#1e3e41}
.spread,.matches,.edge,.line{display:flex;align-items:center;gap:10px;min-width:0}.spread{justify-content:space-between;flex-wrap:wrap}
.matches{flex-wrap:wrap}.edge .el-select:nth-child(2){max-width:122px}article{display:grid;gap:9px;border-bottom:1px solid #e2ebea;padding-bottom:14px}
h3{margin:8px 0}small,span{color:#607579}blockquote{margin:0;background:#f2f8f7;color:#405f60;padding:10px 14px;line-height:1.6;border-left:3px solid #60a79f;overflow-wrap:anywhere}
@media(max-width:650px){.line,.edge{display:grid;grid-template-columns:auto minmax(0,1fr)}.line .el-select,.line .el-tag{grid-column:2}.edge{grid-template-columns:minmax(0,1fr) auto}.edge .el-select{grid-column:1}.edge>.el-icon{display:none}.edge button{grid-column:2;grid-row:2}.edge .el-select:nth-child(2){max-width:none}}
</style>
