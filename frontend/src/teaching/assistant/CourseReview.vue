<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ArrowRight, Refresh, Search } from '@element-plus/icons-vue'
import { audit, current, fileKey, locate, samplePath, sourceBundle } from './coverage'
import { download, roles, type Source, type Proposal } from './api'
import type { KnowledgeGraphData } from '../api/knowledge'

const model = defineModel<Proposal>({ required: true })
const props = defineProps<{ graph: KnowledgeGraphData; editable: boolean; approved: boolean }>()
const emit = defineEmits<{ construct: [file: File] }>()
const sources = computed(() => model.value.sources)
const report = computed(() => audit(sources.value))
const paths = computed(() => samplePath(props.graph))
const number = ref(0)
const row = ref(0)
const detail = ref<number>()
const match = ref('')
const page = ref(0)
const goalPage = ref(0)
const form = ref({ source: '教师补录', role: 'EXERCISE' as Source['role'], location: '', text: '' })
const start = Math.floor(Math.random() * 10000)
const ordinary = computed(() => report.value.ordinary[(start + number.value) % report.value.ordinary.length])
const pair = computed(() => paths.value[number.value % paths.value.length])
const section = computed(() => report.value.checks.find(item => item.goal.index === detail.value))
const files = computed(() => {
  const map = new Map<string, { name: string; fp: string; rows: Source[] }>()
  for (const s of sources.value) {
    const id = fileKey(s)
    if (!map.has(id)) map.set(id, { name: s.source, fp: id, rows: [] })
    map.get(id)!.rows.push(s)
  }
  return [...map.values()]
})
const matching = computed(() => sources.value.map((line, index) => ({line,index})).filter(({line}) =>
  [line.source, line.location, line.text, line.fingerprint, roles[line.role]].join(' ').toLowerCase().includes(match.value.toLowerCase())))
const chunk = computed(() => matching.value.slice(page.value * 12, page.value * 12 + 12))
const selected = computed(() => sources.value[row.value])
const fragment = ref<HTMLElement>()
watch(match, () => { page.value = 0 })
watch(() => report.value.goalCount, n => { if (goalPage.value * 10 >= n) goalPage.value = 0 })
function inspect(index: number) {
  row.value = index
  fragment.value?.focus({ preventScroll: true })
  fragment.value?.scrollIntoView({ block: 'nearest' })
}
function changeAll(list: Source[], event: Event) {
  const role = (event.target as HTMLSelectElement).value as Source['role']
  if (!Object.hasOwn(roles, role)) return
  list.forEach(line => { line.role = role })
  ;(event.target as HTMLSelectElement).value = ''
}
function add() {
  const f = form.value
  if (!f.source.trim() || !f.location.trim() || !f.text.trim() || /[/\\]/.test(f.source)) return
  sources.value.push({ ...f, fingerprint: '' })
  form.value = { ...f, location: '', text: '' }
  inspect(sources.value.length - 1)
}
function makeFile() {
  return new File([sourceBundle(sources.value)], '已核材料-' + props.graph.courseId + '.md', { type: 'text/markdown' })
}
</script>

<template>
  <div class="review-section">
    <div class="ws-stats">
      <div><b>{{ report.goalCount }}</b> 本期目标</div>
      <div><b>{{ report.complete }}</b> 找到两类依据</div>
      <div :class="{ amber: report.goalCount > report.complete }"><b>{{ report.goalCount - report.complete }}</b> 仍有缺口</div>
      <div><b>{{ report.teasers.length }}</b> 预告或排除项</div>
    </div>
    <p class="ws-warn" v-if="report.plans.size > 1">本期大纲有多个版本。对照内容后，可将旧版改作历史参考。</p>
    <div v-if="report.oldOnly.length" class="ws-warn">
      历史材料单独提到的主题，暂不列为本期要求。
      <button class="ws-link" v-for="p in report.oldOnly.slice(0, 3)" :key="p.index" @click="inspect(p.index)">
        {{ p.line.text.slice(0, 45) }} <el-icon><ArrowRight/></el-icon>
      </button>
    </div>
    <template v-if="report.goalCount">
      <div class="ws-title"><h3>本期目标与依据</h3><small>点开查看讲解、验证及往年可复用的例子</small></div>
      <div class="goals">
        <div v-for="item in report.checks.slice(goalPage * 10, goalPage * 10 + 10)" :key="item.goal.index">
          <button class="goal" :aria-expanded="detail === item.goal.index"
                  @click="detail = detail === item.goal.index ? undefined : item.goal.index">
            <span>{{ item.goal.line.text }}</span><b :class="item.complete ? 'teal' : 'amber'">{{ item.status }}</b>
            <el-icon><ArrowRight/></el-icon>
          </button>
          <section v-if="section === item" class="basis">
            <button class="ws-link" @click="inspect(item.goal.index)">大纲原文 · {{ locate(item.goal.line) }}</button>
            <div v-for="group in [{label:'讲解',items:item.lecture},{label:'验证活动',items:item.exercise},
              {label:'可复用的旧材料',items:item.old},{label:'仅提及或预告',items:item.mentions}]" :key="group.label">
              <b>{{ group.label }}</b>
              <span v-if="!group.items.length">未找到</span>
              <button class="ws-link" v-for="example in group.items" :key="example.index" @click="inspect(example.index)">
                {{ locate(example.line) }}　{{ example.line.text.slice(0, 104) }}
              </button>
            </div>
          </section>
        </div>
      </div>
      <div class="ws-actions" v-if="report.goalCount > 10">
        <button class="ws-link" :disabled="!goalPage" @click="goalPage--">上一页</button>
        第 {{ goalPage + 1 }} 页
        <button class="ws-link" :disabled="(goalPage+1)*10 >= report.goalCount" @click="goalPage++">下一页</button>
      </div>
      <p class="ws-help">按本期大纲的非标题段落逐项比对，采用 Python 术语、别名和原句匹配，每类最多展示 8 条。预告、单列代码和只出现术语的片段不计入。命中需再核对含义。</p>
    </template>
    <p v-else class="ws-help">将写有目标的材料标为「本期大纲」，每条目标单独一段，便可对照讲解与验证活动。</p>
    <div class="ws-title"><h3>本轮抽查</h3><button class="ws-link" @click="number++"><el-icon><Refresh/></el-icon> 换一组</button></div>
    <div class="sample">
      <div>
        <b>先修关系</b>
        <template v-if="pair">
          <p>{{ pair.source.nodeName }} → {{ pair.target.nodeName }}</p>
          <p class="amber" v-if="pair.questionable">先用未分组的两张小表验证。逐笔左连接无需先聚合，可考虑改为相关。</p>
          <span>从起点可到达 {{ pair.downstream }} 个点。没有学过起点，能否完成后一步？</span>
          <router-link class="ws-link" :to="{path:'/teacher/knowledge-graph',query:{courseId:graph.courseId,nodeId:pair.source.id}}" target="_blank">核对图谱</router-link>
        </template>
        <span v-else>暂无已确认先修关系。</span>
      </div>
      <div>
        <b>跨来源</b>
        <button v-if="report.differing" class="ws-link" @click="detail=report.differing.goal.index;goalPage=Math.floor(report.checks.indexOf(report.differing)/10);inspect(detail)">
          {{ report.differing.goal.line.text.slice(0, 68) }}
        </button>
        <span v-else>未找到分属两份材料的讲解与验证。</span>
        <b>普通片段</b>
        <button v-if="ordinary" class="ws-link" @click="inspect(ordinary.index)">{{ locate(ordinary.line) }}</button>
        <span v-else>暂无可抽查正文。</span>
      </div>
    </div>

    <div class="source-view" ref="fragment" tabindex="-1" v-if="selected">
      <div class="ws-title"><b>{{ locate(selected) }}</b>
        <select v-if="editable" v-model="selected.role" aria-label="当前片段用途">
          <option v-for="(label,k) in roles" :key="k" :value="k">{{ label }}</option>
        </select>
        <small v-else>{{ roles[selected.role] }}</small>
      </div>
      <p>{{ selected.text }}</p>
      <small>原始摘录只读。修改用途只影响当前草稿，未改动原文件。</small>
    </div>
    <details class="ws-details" :open="!sources.length">
      <summary>{{ files.length }} 份材料 · {{ sources.length }} 条片段　{{ editable ? '核对来源与用途' : '查看来源' }}</summary>
      <div class="file" v-for="f in files" :key="f.fp">
        <span>{{ f.name }} <small>{{ f.fp.slice(0, 8) }} · {{ f.rows.length }} 条</small></span>
        <small>{{ [...new Set(f.rows.map(r => roles[r.role]))].join('、') }}</small>
        <select v-if="editable" :aria-label="'批量指定用途 '+f.name" value="" @change="changeAll(f.rows,$event)">
          <option value="" disabled>整份改为…</option>
          <option v-for="(label,k) in roles" :key="k" :value="k">{{ label }}</option>
        </select>
      </div>
      <el-input v-model="match" clearable :prefix-icon="Search" aria-label="搜索片段" placeholder="查原句、文件名或版本指纹" />
      <button v-for="p in chunk" :key="p.index" class="source-row" :aria-pressed="row===p.index" @click="inspect(p.index)">
        <span>{{ roles[p.line.role] }} · {{ p.line.location }}</span>{{ p.line.text.slice(0, 66) }}
      </button>
      <div class="ws-actions">
        <button class="ws-link" :disabled="!page" @click="page--">上一页</button> 共 {{ matching.length }} 条
        <button class="ws-link" :disabled="(page+1)*12 >= matching.length" @click="page++">下一页</button>
      </div>
      <div v-if="editable" class="new-line">
        <h3>补充一条教学材料</h3>
        <div class="ws-grid">
          <label>来源文件名<el-input v-model="form.source" maxlength="160" /></label>
          <label>原文位置<el-input v-model="form.location" maxlength="100" placeholder="第 4 页或第 8 行" /></label>
        </div>
        <label>正文摘录<el-input type="textarea" :rows="3" v-model="form.text" maxlength="24000" /></label>
        <div class="ws-actions">
          <select v-model="form.role" aria-label="补充材料的用途"><option v-for="(label,k) in roles" :key="k" :value="k">{{ label }}</option></select>
          <el-button :disabled="!form.source.trim() || /[/\\]/.test(form.source) || !form.location.trim() || !form.text.trim() || sources.length>=2000" @click="add">加入本稿</el-button>
        </div>
      </div>
    </details>
    <div v-if="approved && sources.some(current)" class="ws-inset">
      <b>用 {{ sources.filter(current).length }} 条本期片段构图</b>
      <p>已排除历史参考、暂缓和预告。合并稿每行一条，段号按合并稿计算，行首保留原始出处。默认在本地提取，发送给模型须另行确认。</p>
      <div class="ws-actions">
        <el-button @click="download(makeFile().name,makeFile())">下载合并稿</el-button>
        <el-button type="primary" @click="emit('construct',makeFile())">预览图谱候选</el-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.goals { border-block: 1px solid var(--line) }
.goals > div+div { border-top: 1px solid var(--line) }
.goal, .source-row { display:flex; gap:12px; align-items:center; text-align:left; width:100%; padding:12px 6px; line-height:1.6; color:var(--ink) }
.goal span { flex:1; overflow-wrap:anywhere }
.goal b { font-size:12px; font-weight:550 }
.goal:hover, .source-row:hover, .source-row[aria-pressed=true] { background:var(--wash) }
.goal[aria-expanded=true] i { transform:rotate(90deg) }
.basis { padding:12px 14px; background:var(--wash); display:grid; gap:10px; font-size:13px }
.basis div { display:grid; gap:4px }
.basis span, .sample span { color:var(--muted) }
.sample { background:#f5f8fe; padding:14px; display:grid; grid-template-columns: 1fr 1fr; gap:18px; border-radius:8px; line-height:1.65; font-size:13px }
.sample >div, .new-line { display:grid; align-content:start; gap:7px }
.sample p,.source-view p { margin:0 }
.source-view { border-left:3px solid var(--blue); padding:4px 12px 7px; margin-block:16px; background:var(--soft); scroll-margin:88px }
.source-view p { white-space:pre-wrap; overflow-wrap:anywhere; line-height:1.75; padding-block:8px; max-height:260px; overflow:auto }
.file { display:flex; flex-wrap:wrap; gap:10px; align-items:center; padding:9px 0; font-size:13px }
.file span { flex:1; min-width:130px; overflow-wrap:anywhere }
.source-row { font-size:13px; border-bottom:1px solid var(--line); padding-block:8px; overflow-wrap:anywhere }
.source-row span { color:var(--muted); min-width:105px }
.new-line { padding-block:12px; gap:14px }
@container (max-width:540px){.sample { grid-template-columns:1fr }.goal{gap:7px}.goal b { max-width:5em }}
</style>
