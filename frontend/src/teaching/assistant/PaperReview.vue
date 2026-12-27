<script setup lang="ts">
import { computed, ref } from 'vue'
import { ArrowDown, Plus, Search } from '@element-plus/icons-vue'
import { questionTypes, type Proposal, type Question } from './api'
import { blankQuestion, summarize } from './review'
import type { KnowledgeNodeRecord } from '../api/knowledge'
import Topics from './Topics.vue'
const model = defineModel<Proposal>({ required: true })
const props = defineProps<{ nodes: Pick<KnowledgeNodeRecord,'id'|'nodeName'>[]; editable: boolean }>()
const valid = computed(() => new Set(props.nodes.map(n => n.id)))
const result = computed(() => summarize(model.value.questions, valid.value))
const active = ref(-1)
const filter = ref<'all' | 'chosen' | 'problems'>('all')
const search = ref('')
const visible = computed(() => {
  const group = filter.value === 'chosen' ? result.value.chosen : filter.value === 'problems' ? result.value.unresolved : result.value.items
  return group.filter(({ q, issues }) =>
    [q.stem,q.source,...issues].join(' ').toLowerCase().includes(search.value.trim().toLowerCase()))
})
function chooseReady() {
  for (const item of result.value.items) if (item.ready) item.q.selected = true
}
function jump(index: number) {
  filter.value = 'all'
  active.value = index
  search.value = ''
  requestAnimationFrame(() => document.getElementById('candidate-'+index)?.scrollIntoView({block:'nearest'}))
}
function add() {
  model.value.questions.push(blankQuestion())
  jump(model.value.questions.length - 1)
}
function drop(index: number) {
  model.value.questions.splice(index, 1)
  active.value = -1
}
function updateKind(q: Question) {
  if (['SINGLE','MULTIPLE'].includes(q.type) && !q.options.length) q.options = ['','']
}
</script>

<template>
  <div class="review-section">
    <div class="ws-stats">
      <div><b>{{ result.chosen.length }} / {{ model.questions.length }}</b> 已选题目</div>
      <div><b>{{ result.total }}</b> 分</div>
      <div :class="{ amber: result.estimate > (model.minutes||0) }">
        <template v-if="result.estimate || !result.unknown"><b>{{ result.estimate }}</b> 分钟估时 </template>
        <small v-if="result.unknown">{{ result.estimate?'另有 ':'' }}{{ result.unknown }} 题未估时</small>
      </div>
      <label>限时
        <el-input-number v-model="model.minutes" :min="1" :max="300" :precision="0" :controls="false"
                         size="small" :disabled="!editable" aria-label="测验限时" /> 分钟
      </label>
    </div>
    <p class="ws-warn" v-if="model.minutes && result.estimate > model.minutes">已选题目超过测验限时，请调整后再采用。</p>
    <div class="ws-title">
      <div class="ws-actions" aria-label="题目筛选" role="group">
        <button class="ws-tab" :aria-pressed="filter==='all'" @click="filter='all'">全部 {{ result.items.length }}</button>
        <button class="ws-tab" :aria-pressed="filter==='problems'" @click="filter='problems'">需比对 {{ result.unresolved.length }}</button>
        <button class="ws-tab" :aria-pressed="filter==='chosen'" @click="filter='chosen'">入选 {{ result.chosen.length }}</button>
      </div>
      <div class="ws-actions" v-if="editable">
        <button class="ws-link" @click="chooseReady">勾选无提示题</button>
        <button class="ws-link" @click="add" :disabled="model.questions.length>=100"><el-icon><Plus/></el-icon>添题</button>
      </div>
    </div>
    <el-input size="small" v-model="search" :prefix-icon="Search" clearable aria-label="检索题目" placeholder="查题干、文件名、冲突或缺图" />
    <div class="question-list">
      <div class="question" v-for="{index,q,issues,others,conflict} in visible" :key="index" :id="'candidate-'+index">
        <div class="head">
          <input type="checkbox" :aria-label="'选用第'+(index+1)+'题'" v-model="q.selected" :disabled="!editable || (!q.selected && !!issues.length)" />
          <button class="row" :aria-expanded="active===index" @click="active=active===index ? -1 : index">
            <b>{{ String(index+1).padStart(2,'0') }}</b>
            <span>
              <strong>{{ q.stem || '新题目' }}</strong>
              <small>{{ questionTypes[q.type] }} · {{ q.source || '待补充来源' }}
                <template v-if="q.estimatedMinutes"> · 约 {{ q.estimatedMinutes }} 分钟</template></small>
              <span class="amber" v-if="issues.length || others.length">
                {{ issues.join('、') || (conflict ? '同题不同答案，请对照原件' : '存在重复版本，请择一') }}
              </span>
            </span>
            <span class="mark">{{ q.points ?? 0 }} 分</span>
            <el-icon><ArrowDown/></el-icon>
          </button>
        </div>
        <section v-if="active===index" class="details">
          <template v-if="others.length">
            <div v-for="n in others" class="variant" :key="n">
              <button class="ws-link" @click="jump(n)">对照第 {{ n+1 }} 题</button>
              <span>{{ model.questions[n]?.source }} · 答案 {{ model.questions[n]?.answer || '未提供' }}</span>
              <span v-if="model.questions[n]?.options.length">{{ model.questions[n]!.options.join(' / ') }}</span>
            </div>
          </template>
          <div class="ws-grid trio">
            <label>题型
              <select v-model="q.type" :disabled="!editable" @change="updateKind(q)">
                <option v-for="(name,k) in questionTypes" :key="k" :value="k">{{ name }}</option>
              </select>
            </label>
            <label>分值<el-input-number v-model="q.points" :min="0" :max="1000" :precision="2" :disabled="!editable" controls-position="right" /></label>
            <label>预计分钟<el-input-number v-model="q.estimatedMinutes" :min="1" :max="300" :precision="0" :disabled="!editable" controls-position="right" placeholder="未估时"/></label>
          </div>
          <label>题干<el-input type="textarea" v-model="q.stem" :rows="2" maxlength="6000" :readonly="!editable" /></label>
          <div v-if="q.options.length || ['SINGLE','MULTIPLE'].includes(q.type)">
            <div class="option" v-for="(_,n) in q.options" :key="n">
              <b>{{ 'ABCDEFGHIJ'[n] }}</b>
              <el-input v-model="q.options[n]" :readonly="!editable" :aria-label="'选项'+'ABCDEFGHIJ'[n]" maxlength="1000" />
              <button v-if="editable" class="ws-link" @click="q.options.splice(n,1);q.answer=''">移除</button>
            </div>
            <button v-if="editable && q.options.length<10" class="ws-link" @click="q.options.push('')">增加选项</button>
          </div>
          <div class="ws-grid">
            <label>参考答案<el-input type="textarea" v-model="q.answer" maxlength="4000" :readonly="!editable" /></label>
            <label>核对依据<el-input type="textarea" v-model="q.analysis" maxlength="4000" :readonly="!editable" /></label>
          </div>
          <label>正式知识点<Topics v-model="q.knowledgeNodeIds" :nodes="nodes" :disabled="!editable"/></label>
          <label>题目来源<el-input v-model="q.source" maxlength="240" :readonly="!editable"/></label>
          <div class="ws-actions" v-if="editable">
            <el-button v-if="q.reviewNote" @click="q.reviewNote=''">已对照原件，清除该题提示</el-button>
            <button class="ws-link" v-if="!q.reviewNote && !q.selected && !issues.length" @click="q.selected=true">选用本题</button>
            <button v-if="model.questions.length>1 && !q.selected && !q.stem" class="ws-link danger" @click="drop(index)">移除空题</button>
          </div>
        </section>
      </div>
      <p v-if="!visible.length" class="ws-help">当前筛选下没有题目。</p>
    </div>
    <p class="ws-help">同一题干只能选择一版。图片、公式、原题解析和答案需回到题源核实。交接包只包含已勾选的题目。</p>
  </div>
</template>

<style scoped>
.question-list { margin-top:12px; border-top:1px solid var(--line) }
.question { border-bottom:1px solid var(--line); scroll-margin:70px }
.head, .row, .variant, .option { display:flex; align-items:center; gap:10px }
.head:hover { background:var(--wash) }
.head > input { flex-shrink:0; width:16px; height:16px; accent-color:var(--blue) }
.row { text-align:left; padding-block:13px; color:var(--ink); flex:1; min-width:0; align-items:flex-start }
.row[aria-expanded=true] i { transform:rotate(180deg) }
.row > span:nth-child(2) { flex:1; display:grid; gap:4px; overflow-wrap:anywhere }
.row > b, .mark { font-size:13px; color:var(--muted); font-variant-numeric:tabular-nums }
.row strong { font-size:14px; line-height:1.6; font-weight:550; white-space:pre-line }
.row i { margin-top:4px }
.amber { font-size:13px }
.mark { white-space:nowrap }
.details { background:var(--wash); display:grid; gap:12px; padding:16px; border-radius:10px; margin-bottom:12px }
.variant { flex-wrap:wrap; background:#fff8e7; padding:8px 12px; border-radius:6px; font-size:13px; overflow-wrap:anywhere }
.option { margin-bottom:8px }
.option button { white-space:nowrap }
.ws-stats label { display:flex; align-items:center; gap:6px }
.ws-stats .el-input-number { width:54px }
.trio { grid-template-columns:repeat(3,minmax(0,1fr)) }
.details .el-input-number { width:100% }
@container (max-width:510px){.trio { grid-template-columns:1fr }.head, .row { gap:6px }.mark { display:none }.details { padding:10px }}
</style>
