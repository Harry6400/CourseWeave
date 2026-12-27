<script setup lang="ts">
import { computed, ref, shallowRef, watch, onBeforeUnmount } from 'vue'
import ReviewWorkspace from './review/ReviewWorkspace.vue'
import RecordBar from './review/RecordBar.vue'
import { ElMessage } from 'element-plus'
import type { CourseResource } from '../api/resources'
import type { KnowledgeNodeRecord } from '../api/knowledge'
import { downloadJson, type studio } from '../api/studio'
import { coverage, type Notebook, type Update } from './lesson'
const props=defineProps<{nodes:KnowledgeNodeRecord[];files:CourseResource[];api:ReturnType<typeof studio>}>()
const book=defineModel<Notebook>({required:true})
const emit=defineEmits<{save:[]}>()
const page=ref('自学来源对照')
const targets=ref<number[]>([...book.value.draft.knowledgeNodeIds])
const selected=computed(()=>props.nodes.filter(n=>targets.value.includes(n.id)))
const source=ref(''), note=ref(''), decisions=ref<Record<number,string>>({})
const snapshot=computed(()=>{
  const names=(status?:string)=>selected.value.filter(n=>!status||decisions.value[n.id]===status).map(n=>n.nodeName)
  return coverage(names(),names('已涉及'),names('未涉及'))
})
const related=computed(()=>{
  const files=new Map<number,string[]>()
  for(const file of props.files){
    try {
      const ids=JSON.parse(file.knowledgeNodeIdsJson||'[]')
      if(Array.isArray(ids)) for(const id of new Set(ids))files.set(id,[...(files.get(id)??[]),file.resourceTitle])
    } catch { /* Ignore legacy unlinked materials. */ }
  }
  return files
})
const observations=computed(()=>{
  const counts=new Map<string,number>()
  for(const r of book.value.observations)counts.set(r.topic,(counts.get(r.topic)||0)+1)
  return counts
})
const suggestion=computed(()=>{
  const {missing,unknown}=snapshot.value
  return [missing.length?'补讲「'+missing.join('、')+'」，请学生独立构造一个反例。':'',
    unknown.length?'核对「'+unknown.join('、')+'」的原始出处，再请学生口述关键一步。':''
  ].filter(Boolean).join('')||'更换一个输入条件，让学生独立解释并测试结果。'
})
const canCheck=computed(()=>!!selected.value.length && !!source.value.trim() && !!note.value.trim())
const generated=ref(''), changed=ref(false)
function draftNote(){
  generated.value=note.value?'':suggestion.value
  note.value=generated.value
  changed.value=false
}
watch(suggestion,()=>{
  if(generated.value && note.value===generated.value){
    note.value=generated.value=''
    changed.value=true
  }
})
watch(note,value=>{
  if(value!==generated.value)generated.value=''
  if(value)changed.value=false
})
function template(){
  downloadJson('Python自学调查',{goal:book.value.draft.goal,source:'资料名称与出处',topics:selected.value.map(n=>({nodeId:n.id,name:n.nodeName,
    coverage:'已涉及 / 未涉及 / 无法判断',evidence:'写下一个能解释或仍有疑问的例子，注明页码或时间点'})),privacy:'请勿填写姓名、学号或聊天原文'})
}
function check(){
  if(!selected.value.length||!source.value.trim()||!note.value.trim())return ElMessage.warning('请选择目标并补全来源和补教安排')
  book.value.surveys.unshift({...snapshot.value,date:new Date().toLocaleString(),source:source.value,note:note.value})
  decisions.value={};note.value='';source.value='';changed.value=false
  emit('save')
}
const project=ref('pandas'), loading=ref(false)
type Release=Pick<Update,'title'|'url'|'published'>
const items=ref<Release[]>([])
const news=ref(''), prior=ref<Release>()
let request=0
async function fetchNews(){
  const id=++request
  loading.value=true
  items.value=[]
  news.value=''
  try{
    const result=(await props.api.releases(project.value)).data
    if(id!==request)return
    items.value=result
    if(!result.length)news.value='暂未找到版本记录，可手动添加。'
  }catch{
    if(id===request)news.value='暂时无法获取发布记录。可重试，或直接填写已核实的来源。'
  }finally{if(id===request)loading.value=false}
}
function fill(item:Release){
  const {title,url,published}=draft.value
  prior.value={title,url,published}
  Object.assign(draft.value,{title:item.title,url:item.url,published:item.published})
}
function undoFill(){
  if(prior.value)Object.assign(draft.value,prior.value)
  prior.value=undefined
}
function empty():Update{return {title:'',url:'',topic:'',published:'',note:'',chapter:'',version:''}}
const draft=ref<Update>(empty())
function link(url:string) {
  try {const u=new URL(url);return u.protocol==='https:'&&!u.username&&!u.password?u.href:undefined}catch{return undefined}
}
const canApprove=computed(()=>Object.values(draft.value).every(v=>v?.trim()) && !!link(draft.value.url))
function approve(){
  if(!canApprove.value)return
  book.value.updates.unshift({...draft.value})
  draft.value=empty()
  prior.value=undefined
  emit('save')
}
const removed=shallowRef<{page:string;restore:()=>void}>()
function remove<T>(list:T[],index:number){
  const row=list.splice(index,1)[0]
  removed.value={page:page.value,restore:()=>{ list.splice(index,0,row); removed.value=undefined; emit('save') }}
  emit('save')
}
watch([book,()=>book.value.draft],([current],[old])=>{
  targets.value=[...current.draft.knowledgeNodeIds]
  decisions.value={}
  generated.value=''
  changed.value=false
  source.value=note.value=''
  if(current!==old){
    request++
    loading.value=false
    items.value=[]
    news.value=''
    prior.value=removed.value=undefined
    draft.value=empty()
  }
})
onBeforeUnmount(()=>request++)
</script>
<template>
  <ReviewWorkspace v-model="page" label="自学与课程更新" :items="['自学来源对照','课程更新审核']">
    <template #actions>
      <span v-if="removed?.page===page" role="status">已移除一条记录 <el-button link type="primary" @click="removed.restore">撤销移除</el-button></span>
      <small v-else>本班已留存 {{ page==='自学来源对照'?book.surveys.length+' 次对照':book.updates.length+' 条更新' }}</small>
    </template>
    <section v-if="page==='自学来源对照'" class="sheet">
      <div class="lead">
        <h2>学生自学后，课堂还要补什么？</h2>
        <p>选择目标可导出匿名问卷。回收后按同一个来源逐项核对，课堂上再请学生独立解释。</p>
      </div>
      <div class="duo">
        <div class="flow">
          <label class="field">核对的学习目标
            <el-select popper-class="teaching-options" :show-arrow="false" v-model="targets" multiple filterable aria-label="自学目标" placeholder="选择学习目标" collapse-tags collapse-tags-tooltip :max-collapse-tags="3">
              <el-option v-for="n in nodes" :key="n.id" :label="n.nodeName" :value="n.id"/>
            </el-select>
          </label>
          <div class="spread"><small>从本班任务设计带入，可增减</small><el-button :disabled="!selected.length" @click="template">导出问卷 JSON</el-button></div>
          <label class="field">自学来源与出处<el-input v-model="source" placeholder="如课程视频第 3 讲，04:10–08:30"/></label>
          <div v-if="!selected.length" class="blank">{{ nodes.length?'先选一个或多个目标，将显示本班关联材料和观察条数。':'当前没有可选目标，请先在知识图谱确认知识点。' }}</div>
          <div v-else class="topic-list">
            <div class="line" v-for="n in selected" :key="n.id">
              <div class="spread"><strong>{{ n.nodeName }}</strong><small>本班观察 {{ observations.get(n.nodeName)||0 }} 条</small></div>
              <p class="soft">关联材料 · {{ related.get(n.id)?.join('、')||'暂无明确关联' }}</p>
              <el-radio-group v-model="decisions[n.id]" :aria-label="n.nodeName+'的覆盖情况'" size="small">
                <el-radio-button v-for="v in ['已涉及','未涉及','无法判断']" :key="v" :value="v">{{ v }}</el-radio-button>
              </el-radio-group>
            </div>
          </div>
        </div>
        <div class="flow">
          <div><h3>来源覆盖情况</h3><small>按所选目标计数。未选择结果或无法判断的目标都列入待核对。</small></div>
          <template v-if="selected.length">
            <RecordBar label="自学覆盖情况" :parts="[['已涉及',snapshot.covered.length],['未涉及',snapshot.missing.length],['待核对',snapshot.unknown.length]]"/>
            <div aria-live="polite" :class="snapshot.missing.length?'caution':'guide'">
              <b>明确缺项</b><p>{{ snapshot.missing.join('、')||'暂无明确缺项' }}</p>
              <b>仍需核对</b><p>{{ snapshot.unknown.join('、')||'已逐项核对' }}</p>
            </div>
          </template>
          <div class="field">
            <div class="spread">补讲或复测安排
              <el-button link type="primary" :disabled="!selected.length || !!note && !generated" @click="draftNote">{{ generated?'撤销填入':'按当前缺项起草' }}</el-button>
            </div>
            <el-input type="textarea" aria-label="补讲或复测安排" v-model="note" :rows="4" placeholder="补充学生解释的证据，写明课堂要补讲或复测什么。"/>
            <small v-if="changed" role="status">覆盖结果有变化，请按当前缺项重新起草。</small>
          </div>
          <div class="tools"><el-button type="primary" :disabled="!canCheck" @click="check">确认本次对照</el-button>
            <small v-if="!canCheck">需选目标并补全来源和安排</small>
          </div>
        </div>
      </div>
      <div v-if="book.surveys.length" class="section-rule">
        <h3>本班自学对照 · {{ book.surveys.length }} 次</h3>
        <details v-for="(s,i) in book.surveys" :key="s.date+i" class="line">
          <summary>{{ s.source }} · 缺 {{ s.missing.length }} 项 · 待核对 {{ s.unknown.length }} 项　{{ s.date }}</summary>
          <p>已涉及 {{ s.covered.join('、')||'无' }} · 缺项 {{ s.missing.join('、')||'无' }} · 待核对 {{ s.unknown.join('、')||'无' }}</p>
          {{ s.note }} <el-button link @click="remove(book.surveys,i)">移除</el-button>
        </details>
      </div>
    </section>
    <section v-else class="sheet">
      <div class="lead">
        <h2>课程更新审核</h2>
        <p>核对新旧版本在本课环境中的运行差异。确认后写入本班备课，保留原课件。</p>
      </div>
      <div class="duo">
        <div class="flow">
          <h3>核实外部来源</h3>
          <div class="tools">
            <el-select popper-class="teaching-options" :show-arrow="false" style="width:155px" v-model="project" aria-label="PyPI 项目" :disabled="loading" @change="items=[];news=''">
              <el-option v-for="p in ['pandas','numpy','matplotlib','scikit-learn']" :key="p" :value="p"/>
            </el-select>
            <el-button :loading="loading" @click="fetchNews">查找发布记录</el-button>
          </div>
          <small>点击查找才会查询 PyPI，只传项目名。也可直接填写官方文档、论文或版本说明。</small>
          <p role="status" v-if="news">{{ news }}</p>
          <div v-if="items.length" class="releases">
            <div class="line spread" v-for="item in items" :key="item.url">
              <a :href="link(item.url)" target="_blank" rel="noopener noreferrer">{{ item.title }}</a>
              <small>{{ item.published }}</small>
              <el-button type="primary" link @click="fill(item)">带入审核</el-button>
            </div>
          </div>
          <div v-if="prior" class="guide" role="status">已带入来源和日期，请重新核对教学安排。
            <el-button link type="primary" @click="undoFill">撤销带入</el-button>
          </div>
          <label class="field">标题<el-input v-model="draft.title" placeholder="资料或发布记录标题"/></label>
          <label class="field">原始链接<el-input v-model="draft.url" placeholder="https://"/></label>
          <small v-if="draft.url && !link(draft.url)" role="alert" class="hold">请使用不带账户或密码的 HTTPS 链接。</small>
          <label class="field">发布日期<el-date-picker popper-class="teaching-calendar" type="date" value-format="YYYY-MM-DD" aria-label="发布日期" v-model="draft.published"/></label>
        </div>
        <div class="flow">
          <h3>对本课的影响</h3>
          <div class="fields">
            <label class="field">应用章节<el-input v-model="draft.chapter" placeholder="章节名称"/></label>
            <label class="field">关联知识点<el-select popper-class="teaching-options" :show-arrow="false" v-model="draft.topic" aria-label="更新知识点" filterable placeholder="选择知识点"><el-option v-for="n in nodes" :key="n.id" :value="n.nodeName"/></el-select></label>
          </div>
          <label class="field">适用环境<el-input v-model="draft.version" placeholder="实验环境与包版本"/></label>
          <label class="field">实际复现与教学安排
            <el-input type="textarea" v-model="draft.note" :rows="5" placeholder="已复核哪个例子？旧版与新版有何差异，准备怎样讲？"/>
          </label>
          <div class="tools">
            <el-button type="primary" :disabled="!canApprove" @click="approve">已核实，加入本班备课</el-button>
            <small v-if="!canApprove">需补齐来源及本课影响</small>
          </div>
        </div>
      </div>
      <div v-if="book.updates.length" class="section-rule">
        <h3>已核实的更新 · {{ book.updates.length }} 条</h3>
        <div v-for="(item,i) in book.updates" :key="item.url+i" class="line">
          <a :href="link(item.url)" target="_blank" rel="noopener noreferrer">{{ item.title }}</a> · {{ item.published }}
          <p>{{ item.chapter }} · {{ item.topic }} · {{ item.version }}</p>{{ item.note }}
          <el-button link @click="remove(book.updates,i)">移除</el-button>
        </div>
      </div>
    </section>
  </ReviewWorkspace>
</template>
<style scoped>
.releases,.topic-list{max-height:390px;overflow:auto;padding:0 6px 2px 2px}
.releases .line,.topic-list .line{padding:10px 0}
.topic-list .el-radio-group{max-width:100%;flex-wrap:wrap}
</style>
