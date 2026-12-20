<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { KnowledgeNodeRecord } from '../../api/knowledge'
import { dimensions, type Notebook } from '../lesson'
import { differentiate } from './differentiation'
import { downloadCard, guides, studentPage } from './cards'

const props = defineProps<{ book: Notebook; task: string; nodes: KnowledgeNodeRecord[] }>()
const emit = defineEmits<{ open: [panel: '学习证据' | '一周复测'] }>()
const topics = computed(() => [...new Set(props.book.observations
  .filter(r => r.task === props.task && r.topic.trim() && r.alias.trim() && r.facts.trim()).map(r => r.topic))])
const topic = ref('')
watch([() => props.book, () => props.task, topics], ([book, task, options], [prior, last]) => {
  if (book !== prior || task !== last || !options.includes(topic.value))
    topic.value = options.length === 1 ? options[0] : ''
}, { immediate: true })

const scope = computed(() => differentiate(props.book, props.nodes, props.task, topic.value))
const group = ref(''), first = ref(''), second = ref('')
const edits = ref(new Map<string, { action: number; proof: number }>())
const choices = computed(() => scope.value.students.filter(s => !group.value || s.group === group.value))
const primary = computed(() => choices.value.find(s => s.alias === first.value) ?? choices.value[0])
const others = computed(() => scope.value.students.filter(s => s !== primary.value))
const partner = computed(() => others.value.find(s => s.alias === second.value)
  ?? others.value.find(s => s.group !== primary.value?.group) ?? others.value[0])
const pair = computed(() => partner.value ? [primary.value, partner.value] : [primary.value])
const differences = computed(() => dimensions.filter((_, i) => primary.value.levels[i] !== partner.value.levels[i]))
watch(scope, () => {
  edits.value.clear()
  group.value = first.value = second.value = ''
}, { deep: true })

const choice = computed(() => edits.value.get(primary.value.alias)
  ?? { action: primary.value.focus, proof: primary.value.focus })
function revise(key: 'action' | 'proof', event: Event) {
  edits.value.set(primary.value.alias, { ...choice.value, [key]: (event.target as HTMLSelectElement).selectedIndex })
}
const page = computed(() => primary.value
  ? studentPage(topic.value, primary.value.focus, choice.value.action, choice.value.proof) : '')
const preview = ref<HTMLIFrameElement>()
const ready = ref(false)
watch(page, () => { ready.value = false })
function loaded(event: Event) {
  const frame = preview.value
  if (!frame || event.target !== frame) return
  frame.style.height = Math.max(240, frame.contentDocument?.body?.scrollHeight ?? 0) + 'px'
  ready.value = true
}
</script>

<template>
  <section class="feedback" aria-label="分层反馈">
    <div class="tools">
      <h2>同题对读</h2>
      <label v-if="topics.length">知识点
        <select v-model="topic" aria-label="反馈知识点">
          <option disabled value="">选择知识点</option>
          <option v-for="item in topics" :value="item" :key="item">{{ item }}</option>
        </select>
      </label>
      <el-button link type="primary" @click="emit('open','学习证据')">查看学习证据</el-button>
      <el-button link type="primary" @click="emit('open','一周复测')">去一周复测</el-button>
    </div>
    <p v-if="!book.observations.length || (task && !topics.length)" role="status">请先记录本班这份作业的知识点、代号和具体表现。</p>
    <p v-else-if="!task || !topic" role="status">请选择一份作业和一个知识点，避免混合不同练习的证据。</p>
    <p v-else-if="scope.conflict" class="note warning" role="alert">作业设计或图谱知识点重名，请先核对名称与对应的观察。</p>
    <template v-else-if="primary">
      <p>只看本班当前记录。帮助方式不参与分组，有辅助时的展示不能确认独立完成。</p>
      <div class="filters" role="group" aria-label="按主要练习需求筛选制卡对象">
        <button type="button" :aria-pressed="!group" @click="group=''">全部 {{ scope.students.length }} 人</button>
        <button v-for="[name,count] in scope.groups" :key="name" type="button" :aria-pressed="group===name"
          @click="group=name">{{ name }} · {{ count }} 人</button>
      </div>
      <details>
        <summary>分组依据</summary>
        <p>作业与知识点按原名匹配，每个代号取最近新增的有效观察，只关联该条复测。更正保留原顺序，请核对代号和课次。</p>
        <p>先区分补测与待核实，再看独立复测。原观察按下表顺序先选需练习项，再看待核实项。独立通过只确认本次变式。题对只在单点设计、题型与代号一致时提示核实，不计入一周复测。</p>
      </details>
      <table>
        <caption>本班教师对读 · {{ task }} · {{ topic }}
          <div v-if="partner" aria-live="polite">
            {{ differences.length ? '原观察有差异的维度 · '+differences.join('、') : '原观察五项记录相同，请再核对事实与独立复测。' }}
          </div>
        </caption>
        <thead><tr>
          <th scope="col">观察依据</th>
          <th scope="col">
            <label>制卡对象
              <select aria-label="制卡对象" :value="primary.alias" @change="first=($event.target as HTMLSelectElement).value">
                <option v-for="s in choices" :key="s.alias" :value="s.alias">{{ s.alias }}</option>
              </select>
            </label>
          </th>
          <th v-if="partner" scope="col">
            <label>对读对象
              <select aria-label="对读对象" :value="partner.alias" @change="second=($event.target as HTMLSelectElement).value">
                <option v-for="s in others" :key="s.alias" :value="s.alias">{{ s.alias }}</option>
              </select>
            </label>
          </th>
        </tr></thead>
        <tbody>
          <tr><th scope="row">原观察</th><td v-for="s in pair" :key="s.alias">
            <b>{{ s.row.help || '尚未说明' }}</b> <small>{{ s.row.date }}</small><div>{{ s.row.facts }}</div>
          </td></tr>
          <tr v-for="(name,i) in dimensions" :key="name" :class="{ difference:partner && primary.levels[i]!==partner.levels[i] }">
            <th scope="row">{{ name }}</th>
            <td v-for="s in pair" :key="s.alias">{{ s.levels[i] }}</td>
          </tr>
          <tr v-if="pair.some(s=>s.comparison)"><th scope="row">题对旁证</th>
            <td v-for="s in pair" :key="s.alias">{{ s.comparison || '暂无可对照题对' }}</td>
          </tr>
          <tr><th scope="row">一周复测</th><td v-for="s in pair" :key="s.alias">
            <b>{{ s.status }}</b> <small>{{ s.test?.date || s.test?.due }}</small>
            <details v-if="s.test"><summary>核对变式</summary>
              <p>题目 · {{ s.test.variant.trim() || '待填写' }}</p>
              <p>记录 · {{ s.test.evidence.trim() || '暂无' }}</p>
            </details>
          </td></tr>
          <tr><th scope="row">下一步</th><td v-for="s in pair" :key="s.alias">
            <b>{{ s.group }}</b><div>{{ s.reason }}</div>
          </td></tr>
        </tbody>
      </table>
      <p v-if="!partner">当前只有一个代号，可先单独制卡。有第二份同题同点观察后即可对读。</p>
      <div class="split">
        <div>
          <h3>教师口试 · {{ primary.alias }}</h3>
          <div class="note">撤去示例与提示后问学生<br>{{ guides[primary.focus].oral }}<br>核实 · {{ guides[primary.focus].verify }}</div>
          <h3>核改给 {{ primary.alias }} 的一句建议</h3>
          <label v-for="key in (['action','proof'] as const)" :key="key" class="fragment">
            {{ key==='action' ? '练习动作' : '验证方式' }}
            <select :value="choice[key]" @change="revise(key,$event)">
              <option v-for="(item,i) in guides" :key="i" :value="i">{{ item[key] }}</option>
            </select>
          </label>
          <el-button link type="primary" :disabled="!edits.has(primary.alias)" @click="edits.delete(primary.alias)">还原建议</el-button>
          <p>修改只在本页暂存。切班、离开工具或证据变化时清空。请核对预览后单独交给学生。</p>
        </div>
        <div>
          <h3>匿名预览 · 仅此一张</h3>
          <iframe ref="preview" :key="page" :srcdoc="page" title="匿名练习卡预览" sandbox="allow-same-origin allow-modals" @load="loaded"/>
          <div class="tools">
            <el-button type="primary" :disabled="!ready" @click="preview?.contentWindow?.print()">打印本张</el-button>
            <el-button @click="downloadCard(page)">导出本张 HTML</el-button>
            <small>不自动发布</small>
          </div>
        </div>
      </div>
    </template>
  </section>
</template>

<style scoped>
.feedback{font-size:14px;line-height:1.6;overflow-wrap:anywhere}
.feedback h2,.feedback h3{margin:0}
.feedback h3{margin-bottom:10px}
.feedback .tools label{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
select,.filters button{font:inherit;max-width:100%;border:1px solid #b8ccf5;border-radius:6px;background:#fff;padding:5px 10px;color:var(--blue-dark);cursor:pointer}
select{min-width:0;text-overflow:ellipsis}
.filters{display:flex;gap:6px;flex-wrap:wrap;margin:12px 0}
.filters [aria-pressed=true]{background:var(--blue);border-color:var(--blue);color:white}
summary{color:var(--blue);cursor:pointer;font-size:13px}
table{table-layout:fixed;border-collapse:collapse;width:100%;font-size:13px;margin:12px 0 18px}
caption{text-align:left;color:var(--muted);padding-bottom:6px}
th,td{border-bottom:1px solid #dce7fc;text-align:left;padding:6px 10px;vertical-align:top;white-space:pre-line}
th:first-child{width:7em}
thead{background:var(--soft)}
th select{margin-left:8px;max-width:60%}
td b{color:var(--blue)}
.difference{background:var(--soft);font-weight:600}
.fragment{display:block;margin-bottom:10px}
.fragment select{display:block;margin-top:4px;width:100%}
iframe{box-sizing:border-box;width:100%;height:260px;border:1px solid #b8ccf5;border-radius:10px;margin-bottom:8px}
.feedback .split>*{min-width:0}
@container (max-width:650px){
  th,td{padding:6px 4px}
  th:first-child{width:4.2em}
  th select{display:block;max-width:100%;width:100%;margin:4px 0 0;padding:5px 2px}
}
</style>
