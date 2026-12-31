<script setup lang="ts">
import { useRouter } from 'vue-router'
import SegmentedControl from '../../shared/SegmentedControl.vue'
import EvidenceBoard from '../../teaching/EvidenceBoard.vue'
import SourceExcerpt from '../../shared/SourceExcerpt.vue'
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Close, Right, ArrowDown } from '@element-plus/icons-vue'
import http from '../../../api/request'
import { getKnowledgeAssociations, type KnowledgeAssociations, type KnowledgeNodeRecord as Node } from '../../../api/knowledge'
import { useCourseKnowledge, chapterTitle } from '../../../stores/knowledgeHub'
import { teaching } from '../../../stores/teaching'
import { neighbors, statusNames } from './graph'

import {get,studio,type Import} from '../../../api/teaching'
const sources=ref<Import[]>([])
const router=useRouter()
function plan(){
  const classId=teaching.classId
  if(!classId)return
  void router.push({path:'/teacher/assistant',query:{tab:'today',classId,planNode:props.node.id}})
}
const props = defineProps<{ node: Node; busy: boolean }>()
const emit = defineEmits<{
  close: []; select: [node: Node]; edit: []; manage: []; disable: []; remove: []
  jump: [type: keyof KnowledgeAssociations]
}>()
const { edges, counts, byId } = useCourseKnowledge()
const relationLabels = { parent: '父级', children: '子级', before: '前置', after: '后续', related: '相关' }
const relations = computed(() => {
  const groups = neighbors(props.node.id, edges.value)
  const rows = new Map<number, { node: Node; labels: string[] }>()
  for (const key of Object.keys(relationLabels) as (keyof typeof relationLabels)[]) {
    for (const id of new Set(groups[key])) {
      const node = byId.value.get(id)
      if (!node) continue
      const row = rows.get(id) ?? { node, labels: [] }
      row.labels.push(relationLabels[key])
      rows.set(id, row)
    }
  }
  return [...rows.values()]
})
const labels = { questions: '关联题目', resources: '教学资源', tasks: '学习任务', papers: '关联试卷' }
const destinations = { questions: '题库', resources: '资源库', tasks: '任务中心', papers: '试卷库' }
const categories = (Object.keys(labels) as (keyof KnowledgeAssociations)[]).map(id => ({ id, label: labels[id].slice(-2) }))
const roomName = computed(() => teaching.classes.find(c => c.id === teaching.classId)?.className)
const canPlan = computed(() => props.node.status === 'CONFIRMED' && !!props.node.catalogNodeId)
const panel = ref<HTMLElement>()
const body = ref<HTMLElement>()
onMounted(() => {
  const el = panel.value
  if (el && el.getBoundingClientRect().bottom > window.innerHeight) el.scrollIntoView({block:'nearest'})
})
const sourcesLoading = ref(false)
const sourcesFailed = ref(false)
let sourceRequest = 0
async function loadSources() {
  const ticket = ++sourceRequest
  sources.value = []
  sourcesLoading.value = true
  sourcesFailed.value = false
  try {
    const data = await get<Import[]>(studio+'/sources')
    if (ticket === sourceRequest) sources.value = data
  } catch {
    if (ticket === sourceRequest) sourcesFailed.value = true
  } finally {
    if (ticket === sourceRequest) sourcesLoading.value = false
  }
}
const references=computed(()=>sources.value.flatMap(r=>r.sources.filter(s=>s.nodeId===props.node.id).map(s=>({...s,filename:r.filename,ticket:r.ticket,mine:r.mine,shared:r.shared}))))
type SharedBatch={id:number;ticket:string;filename:string;nodes:string[]}
const shared=ref<SharedBatch[]>([]),cursor=ref<number>(),listing=ref(false),sharesLoading=ref(false),sharesFailed=ref(false)
async function loadShares(){
  if(sharesLoading.value)return
  listing.value=true
  sharesLoading.value=true
  sharesFailed.value=false
  try{
    const page=await get<{items:SharedBatch[];nextBefore?:number}>(studio+'/shared-sources'+(cursor.value?'?before='+cursor.value:''))
    shared.value=cursor.value?[...shared.value,...page.items]:page.items
    cursor.value=page.nextBefore
  }catch{sharesFailed.value=true}finally{sharesLoading.value=false}
}
async function revokeShare(ticket?:string){
  if(!ticket)return
  if(!await ElMessageBox.confirm('撤回后，同课程其他教师将不再看到该批课件的出处摘录，本人记录保留。','撤回出处共享？').then(()=>true,()=>false))return
  await http.delete(studio+'/sources/'+encodeURIComponent(ticket)+'/share')
  sources.value=sources.value.map(r=>r.ticket===ticket?{...r,shared:false}:r)
  shared.value=shared.value.filter(r=>r.ticket!==ticket)
  ElMessage.success('已撤回共享')
}
const tab = ref('overview')
const tabs = computed(() => [
  { id: 'overview', label: '概览' },
  { id: 'usage', label: '关联内容' },
  ...(props.node.status === 'CONFIRMED' ? [{ id: 'evidence', label: '学情' }] : []),
  { id: 'sources', label: '出处', count: references.value.length || undefined },
])
function moreAction(action: string) {
  if (!teaching.course?.canEdit || props.busy) return
  if (action === 'disable' && props.node.status !== 'DISABLED') emit('disable')
  if (action === 'remove') emit('remove')
}

const category = ref<keyof KnowledgeAssociations>('questions')
const records = ref<KnowledgeAssociations>()
const loading = ref(false)
const failed = ref(false)
let request = 0
async function load() {
  const ticket = ++request
  failed.value = false
  loading.value = true
  records.value = undefined
  try {
    const { data } = await getKnowledgeAssociations(props.node.id)
    if (request === ticket) records.value = data
  } catch {
    if (request === ticket) failed.value = true
  } finally {
    if (request === ticket) loading.value = false
  }
}
watch(() => props.node, (node, previous) => {
  if (node.id !== previous?.id) {
    tab.value = 'overview'
    void loadSources()
    category.value = 'questions'
  }
  if (tab.value === 'evidence' && node.status !== 'CONFIRMED') tab.value = 'overview'
  void load()
}, { immediate: true })
watch([tab, category, () => props.node.id], () => {
  if (body.value) body.value.scrollTop = 0
}, { flush: 'post' })
</script>

<template>
  <aside ref="panel" class="node-detail" aria-label="知识点详情">
    <header>
      <div class="heading">
        <h2>{{ node.nodeName }}</h2>
        <el-tag size="small" :type="node.status==='CONFIRMED'?'primary':node.status==='DRAFT'?'warning':'info'">
          {{ statusNames[node.status] }}
        </el-tag>
        <el-button text circle :icon="Close" aria-label="收起详情" title="收起详情" @click="emit('close')" />
      </div>
      <p class="meta">{{ [node.nodeCode, node.difficulty, node.catalogNodeId ? chapterTitle(node.catalogNodeId) : '待补充章节'].filter(Boolean).join(' · ') }}</p>
      <SegmentedControl v-model="tab" variant="panel" label="知识点详情切换" :options="tabs" />
    </header>
    <div ref="body" class="detail-body">
      <template v-if="tab==='overview'">
        <p v-if="node.description" class="description">{{ node.description }}</p>
        <section>
          <div class="section-title">
            <h3>知识关系</h3>
            <el-button v-if="teaching.course?.canEdit" data-intent="view" link @click="emit('manage')">管理关系</el-button>
          </div>
          <button v-for="row in relations" :key="row.node.id" type="button" class="relation"
            :title="row.node.nodeCode" @click="emit('select', row.node)">
            <span>{{ row.node.nodeName }}</span>
            <span class="roles"><span v-for="role in row.labels" :key="role">{{ role }}</span></span>
            <el-icon aria-hidden="true"><Right /></el-icon>
          </button>
          <p v-if="!relations.length" role="status">暂无知识关系</p>
        </section>
        <section class="shortcuts">
          <h3>关联内容</h3>
          <div class="counts" aria-label="教学关联统计">
            <button v-for="item in categories" :key="item.id" type="button" :data-jump="item.id"
              :title="'前往' + labels[item.id]" @click="emit('jump', item.id)">
              <b>{{ records?.[item.id].length ?? counts[node.id]?.[item.id] ?? '—' }}</b>{{ item.label }}
            </button>
          </div>
        </section>
      </template>
      <section v-else-if="tab==='usage'">
        <SegmentedControl v-model="category" variant="panel" label="关联内容类型" :options="categories" />
        <p v-if="failed" role="alert">关联内容加载失败 <el-button link type="primary" @click="load">重试</el-button></p>
        <p v-else-if="loading" role="status">正在加载关联内容…</p>
        <template v-else>
          <div class="section-title">
            <h3>{{ labels[category] }} · {{ records?.[category].length ?? 0 }}</h3>
            <el-button link data-intent="view" @click="emit('jump', category)">前往{{ destinations[category] }}<el-icon><Right /></el-icon></el-button>
          </div>
          <p v-if="!records?.[category].length" role="status">暂无{{ labels[category] }}</p>
          <button v-for="item in records?.[category]" :key="item.kind + '-' + item.id" class="item" type="button" @click="emit('jump', category)">
            {{ item.title || labels[category] + ' #' + item.id }}
          </button>
        </template>
      </section>
      <section v-else-if="tab==='evidence'">
        <template v-if="teaching.classId">
          <h3>{{ roomName || '当前教学班' }}</h3>
          <EvidenceBoard sidebar :key="node.id" :room="teaching.classId" :node="node.id"/>
        </template>
        <p v-else role="status">请先选择教学班</p>
      </section>
      <section v-else>
        <div class="section-title">
          <h3>课件出处</h3>
          <el-button v-if="!listing" link data-intent="view" @click="loadShares">管理共享出处</el-button>
        </div>
        <section v-if="listing" aria-label="本课程我共享的出处">
          <div class="section-title">
            <b>我共享的课件出处</b>
            <el-button link :disabled="sharesLoading" @click="listing=false;cursor=undefined;shared=[]">关闭</el-button>
          </div>
          <div v-for="batch in shared" :key="batch.id" class="source-item">
            <b>{{batch.filename}}</b> · 批次 {{batch.id}}
            <p>{{batch.nodes.join('、')}}</p>
            <el-button link type="primary" :disabled="sharesLoading" @click="revokeShare(batch.ticket)">撤回本批共享</el-button>
          </div>
          <p v-if="!shared.length&&!cursor&&!sharesFailed&&!sharesLoading" role="status">暂无共享记录</p>
          <el-button v-if="cursor||sharesFailed||sharesLoading" link :loading="sharesLoading" @click="loadShares">{{sharesFailed?'加载失败，重试':'查看更早批次'}}</el-button>
        </section>
        <p v-if="sourcesLoading" role="status">正在加载出处…</p>
        <p v-else-if="sourcesFailed" role="alert">出处加载失败 <el-button link type="primary" @click="loadSources">重试</el-button></p>
        <p v-else-if="!references.length" role="status">暂无课件出处</p>
        <div v-for="(item,i) in references" :key="i" class="source-item">
          <SourceExcerpt :label="[item.filename,item.source.location].filter(Boolean).join(' · ')" :text="item.source.text" :term="node.nodeName" />
          <el-button v-if="item.mine && item.shared && item.ticket" link type="primary" size="small" @click="revokeShare(item.ticket)">撤回共享</el-button>
        </div>
      </section>
    </div>
    <footer v-if="teaching.course?.canEdit || canPlan">
      <el-button v-if="canPlan" type="primary" :disabled="!teaching.classId" @click="plan">{{ teaching.classId?'用此知识点备课':'请先选班再备课' }}</el-button>
      <template v-if="teaching.course?.canEdit">
        <el-button @click="emit('edit')">编辑知识点</el-button>
        <el-dropdown trigger="click" placement="top-end" :disabled="busy" @command="moreAction">
          <el-button text :disabled="busy">更多<el-icon><ArrowDown /></el-icon></el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item v-if="node.status !== 'DISABLED'" command="disable">停用</el-dropdown-item>
              <el-dropdown-item command="remove"><span class="remove">删除</span></el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </template>
    </footer>
  </aside>
</template>

<style scoped>
.node-detail { display:flex; flex-direction:column; min-width:0; min-height:0; background:white; border-left:1px solid var(--kg-line); font-size:14px; color:#20363e; container-type:size; max-height:calc(100dvh - 56px) }
header { padding:14px 16px 0 }
.heading,.section-title,footer,.roles { display:flex; align-items:center; gap:8px }
.heading .el-button { margin-left:auto; flex:none }
h2 { margin:0; font-size:18px; line-height:1.4; overflow-wrap:anywhere; max-height:4.2em; overflow:auto; text-wrap:balance }
h3 { margin:0; font-size:14px; line-height:22px }
p { margin:0; line-height:1.65; overflow-wrap:anywhere }
.meta { margin:3px 0 13px; color:#586b73; font-size:12px }
.detail-body { flex:1; min-height:0; overflow:auto; padding:16px; overflow-wrap:anywhere; overscroll-behavior:contain }
.description { color:#3b515e; text-wrap:pretty }
.detail-body>section+section,.description+section,.segmented-control+.section-title { margin-top:18px }
.section-title { justify-content:space-between; flex-wrap:wrap }
.section-title .el-button { font-size:13px; margin:0; min-height:24px }
:where(button:not(.el-button)) { color:var(--ws-blue); border:0; background:transparent; font-size:13px; overflow-wrap:anywhere }
.relation,.item { width:100%; padding:10px 0; text-align:left; line-height:1.6; border-bottom:1px solid #edf0f5 }
.relation { display:grid; grid-template-columns:minmax(0,1fr) fit-content(46%) auto; align-items:center; gap:8px }
.relation:hover,.item:hover { text-decoration:underline; text-underline-offset:3px }
.roles { gap:4px; flex-wrap:wrap; justify-content:flex-end }
.roles span { padding:2px 6px; color:#485b6c; font-size:12px; background:#f0f3f6; border-radius:5px }
.counts { display:grid; grid-template-columns:repeat(4,minmax(0,1fr)); margin-top:10px; background:#f4f8f8; border-radius:10px }
.counts button { display:grid; gap:4px; padding:10px 0; border-radius:8px; font-variant-numeric:tabular-nums }
.counts button:hover { background:#e4f2ee }
.counts b { font-size:18px; color:#20363e }
.source-item { padding:10px 0; border-bottom:1px solid var(--kg-line) }
[role=alert],[role=status] { color:#586b73; font-size:13px; padding:10px 0 }
footer { padding:12px 14px; border-top:1px solid var(--kg-line); flex-wrap:wrap; gap:6px }
footer .el-button { padding-inline:8px; margin:0; font-size:13px }
footer>.el-button { flex:1 }
footer .el-dropdown .el-button { padding-inline:4px }
.remove { color:var(--ws-red) }
@container(max-width:300px){
  header,.detail-body,footer { padding-inline:10px }
  footer .el-button { padding-inline:5px }
}
@container(max-height:470px){
  header { padding-top:8px }
  .meta { margin:0 0 7px }
  .detail-body { padding-block:9px }
  .detail-body>section+section,.description+section,.segmented-control+.section-title { margin-top:10px }
  .relation { padding-block:6px }
  .counts { margin-top:5px }
  .counts button { padding-block:7px; gap:2px }
  footer { padding-block:8px }
}
@container(max-height:380px){
  .shortcuts h3 { display:none }
  .item { padding-block:6px }
  .detail-body { padding-block:6px }
  .heading h2 { font-size:16px; max-height:2.8em }
  .meta { max-height:3.3em; overflow:auto }
}
</style>
