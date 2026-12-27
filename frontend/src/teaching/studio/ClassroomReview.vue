<script setup lang="ts">
import TeachingSelect from '../components/TeachingSelect.vue'
import { computed, ref, watch } from 'vue'
import ReviewWorkspace from './review/ReviewWorkspace.vue'
import Prediction from './review/Prediction.vue'
import ErrorGroups from './review/ErrorGroups.vue'
import FollowUp from './review/FollowUp.vue'
import type { ClassroomChange } from './review/classroomSave'
import PeerPractice from './review/PeerPractice.vue'
import Differentiation from './feedback/Differentiation.vue'
import { useObservationEntry } from './review/useObservationEntry'
import type { KnowledgeNodeRecord } from '../api/knowledge'
import { latestForTopic, linkedLessons, type LessonTarget } from './linkedLessons'
import { dimensions, criteria, feedback, type Notebook } from './lesson'
const book=defineModel<Notebook>({required:true})
const props=defineProps<{
  nodes:KnowledgeNodeRecord[]
  count:number
  startInEvidence?:boolean
  startInRetests?:boolean
  startInObservations?:boolean
  evidenceTarget?:LessonTarget
}>()
const emit=defineEmits<{save:[change:ClassroomChange]}>()
const choices=computed(()=>props.nodes.map(n=>n.nodeName))
const panel=ref(props.startInObservations ? '学习证据' :
  props.startInRetests ? '一周复测' : props.startInEvidence ? '证据汇总' : '预测与进度')
const topic=computed(()=>props.nodes.find(n=>book.value.draft.knowledgeNodeIds.includes(n.id))?.nodeName||'')
const filter=ref('')
const related=computed(()=>linkedLessons(book.value,props.nodes,props.evidenceTarget))
const linked=ref(!!props.startInRetests || !!props.startInObservations)
const selectedTask=ref('')
const task=computed(()=>{
  const {tasks}=related.value
  if(tasks.length===1) return tasks[0]
  return tasks.includes(selectedTask.value) ? selectedTask.value : ''
})
watch(panel,()=>{linked.value=false})
const context=computed(()=>linked.value && panel.value==='学习证据'
  ? { task: task.value, topic: related.value.topic || '' }
  : { task: book.value.draft.title, topic: topic.value })
const { obs, edit, pendingObservation, focus, remove, revise, clear, observe } =
  useObservationEntry(book, context, change => emit('save',change))
const rows=computed(()=>{
  if(linked.value) return task.value && related.value.topic
    ? latestForTopic(book.value.observations,task.value,related.value.topic) : []
  return book.value.observations.filter(r=>!filter.value||r.task===filter.value)
})
const limit=ref(20)
const shown=computed(()=>rows.value.slice(0,limit.value).map(row=>({
  row, advice:feedback(dimensions.map((_,i)=>row.levels[i]??'待核实'))
})))
watch([filter,book],()=>{limit.value=20})
const tasks=computed(()=>new Set([
  book.value.draft.title,...book.value.designs.map(d=>d.title),
  ...book.value.observations.map(o=>o.task), ...book.value.practice.teams.map(t=>t.task)
].filter(Boolean)))
const evidenceNote=ref('')
watch([panel,()=>props.evidenceTarget], ([value,target]) => {
  evidenceNote.value=''
  if(value==='分层反馈' && !filter.value) {
    const observed=new Set(book.value.observations.map(r=>r.task).filter(t=>t.trim()))
    if(observed.size===1) filter.value=[...observed][0]
  }
  if (value!=='证据汇总' || filter.value) return
  if (target?.problem) {
    evidenceNote.value=target.problem
    return
  }
  if (target?.id) {
    const { matches:candidates, tasks:titles, topic:name }=related.value
    if (candidates.length===1 && titles.length===1) {
      filter.value=titles[0]
    } else {
      evidenceNote.value=candidates.length ?
        '「'+name+'」关联多份作业或存在同名课次，请先选择本次要查看的作业。' :
        '暂未找到当前图谱中与「'+name+'」关联的课次，请核对教学设计。'
    }
    return
  }
  if (tasks.value.size===1) filter.value=[...tasks.value][0]
}, { immediate:true })
watch([book,()=>book.value.draft,()=>book.value.draft.title,topic],()=>{filter.value=''})
function openSummary(){
  filter.value ||= rows.value[0]?.task || ''
  panel.value='证据汇总'
}
function showRetests(){
  linked.value=false
  filter.value=book.value.draft.title
  panel.value='一周复测'
}
function resumeObservation(){
  panel.value='学习证据'
  focus()
}
function selectPanel(name: '预测与进度' | '分层反馈' | '错因分组' | '同伴编程') {
  panel.value = name
}
defineExpose({showRetests,pendingObservation,resumeObservation,openSummary,selectPanel})
function record(){
  const title=observe()
  if(title)filter.value=title
}
</script>
<template>
  <ReviewWorkspace v-model="panel" label="课堂工具" :items="['预测与进度','学习证据','分层反馈','错因分组','一周复测','同伴编程','证据汇总']">
    <template v-if="panel!=='预测与进度' && !linked" #actions>
      <el-select popper-class="teaching-options" :show-arrow="false" v-model="filter" clearable filterable aria-label="课堂作业" :placeholder="panel==='分层反馈'?'选择一份作业':'全部作业'" style="width:min(240px,100%)">
        <el-option v-for="t in tasks" :key="t" :value="t"/>
      </el-select>
    </template>
    <Prediction v-show="panel==='预测与进度'" v-model="book" :topic="topic" :topics="choices" :count="count" :active="panel==='预测与进度'" @save="emit('save',{kind:'prediction'})"/>
    <section v-if="panel!=='预测与进度'" class="sheet">
    <div v-if="linked" class="note" role="status">
      <p v-if="evidenceTarget?.problem">{{ evidenceTarget.problem }}</p>
      <template v-else>
        <b>{{ related.topic }} · 只看每位学生在本作业的最新观察</b>
        <p v-if="!related.matches.length">本班当前图谱没有关联课次，请先核对教学设计。</p>
        <p v-else-if="related.tasks.length !== related.matches.length">同名或未命名的记录无法自动核对，请检查课次标题与知识点名称。</p>
        <label v-if="related.tasks.length > 1">选择关联作业
          <TeachingSelect v-model="selectedTask" label="选择关联作业" :disabled="pendingObservation || !!edit"
            :options="[{ value: '', label: '请选择' }, ...related.tasks.map(value => ({ value, label: value }))]" />
        </label>
        <p v-else-if="task">作业 · {{ task }}</p>
      </template>
      <el-button link type="primary" @click="linked=false">{{ panel==='学习证据' ? '查看本班全部观察' : '查看本班全部复测' }}</el-button>
    </div>
    <div v-if="panel==='证据汇总' && !filter && evidenceNote" class="note warning" role="status">{{ evidenceNote }}</div>
    <slot v-if="panel==='证据汇总'" name="summary" :task="filter||''"/>
    <Differentiation v-else-if="panel==='分层反馈'" :book="book" :task="filter||''" :nodes="nodes" @open="panel=$event"/>
    <ErrorGroups v-else-if="panel==='错因分组'" :rows="rows" @save="emit('save',{kind:'observations'})"/>
    <template v-else-if="panel==='一周复测'">
      <FollowUp v-if="!linked || task" v-model="book.practice.retests" :rows="rows" @save="emit('save',$event)"/>
    </template>
    <PeerPractice v-else-if="panel==='同伴编程'" v-model="book.practice.teams" :rows="rows" :task="filter||''" @save="emit('save',{kind:'teams'})"/>
    <template v-else-if="!linked || task">
      <div class="lead">
        <h2 ref="heading" tabindex="-1">{{ edit?'更正本次观察':'记录学习证据' }}</h2>
        <p>同一份作业得到相同输出时，再听学生解释关键步骤、构造测试、独立换题。帮助方式只作背景记录。</p>
      </div>
      <div class="duo">
        <div class="flow">
          <div class="fields">
            <label class="field">作业<el-input v-model="obs.task" :readonly="linked" placeholder="作业标题"/></label>
            <label class="field">知识点<el-select popper-class="teaching-options" :show-arrow="false" v-model="obs.topic" :disabled="linked" aria-label="观察知识点" filterable placeholder="选择知识点"><el-option v-for="n in choices" :key="n" :value="n"/></el-select></label>
            <label class="field">班内代号<el-input v-model="obs.alias" maxlength="32" placeholder="学生代号，如 A07"/></label>
            <label class="field">观察条件
              <el-select popper-class="teaching-options" :show-arrow="false" v-model="obs.help" aria-label="观察条件"><el-option v-for="h in ['尚未说明','独立作答','AI 解释报错','AI 给出思路','AI 提供代码','撤去提示后复测']" :key="h" :value="h"/></el-select>
            </label>
          </div>
          <label class="field">实际表现（脱敏）
            <el-input v-model="obs.facts" type="textarea" :rows="4" placeholder="例如，能口述两个键的作用，但只测试了无重复数据。"/>
          </label>
          <div class="guide" aria-live="polite">
            <b>下一步追问</b><p>{{ feedback(obs.levels).teacher }}</p>
            <b>给学生的练习</b><p>{{ feedback(obs.levels).student }}</p>
          </div>
          <small>复测请新增证据，保留原观察。批量安排请去“一周复测”。</small>
        </div>
        <div>
          <h3>五项表现</h3>
          <small>只记录已见事实，没有证据的项目保留待核实。</small>
          <div v-for="(name,i) in dimensions" :key="name" class="line criterion">
            <div><strong>{{ name }}</strong><br><small>{{ criteria[i] }}</small></div>
            <el-radio-group v-model="obs.levels[i]" :aria-label="name" size="small">
              <el-radio-button v-for="l in ['待核实','需练习','已展示']" :key="l" :value="l">{{ l }}</el-radio-button>
            </el-radio-group>
          </div>
        </div>
      </div>
      <div class="tools section-rule">
        <el-button type="primary" :disabled="![obs.task,obs.topic,obs.alias,obs.facts].every(v=>v.trim())" @click="record">{{ edit?'保存更正':'记录本次证据' }}</el-button>
        <el-button @click="clear">{{ edit?'取消更正':'清空表单' }}</el-button>
        <small>需填写作业、知识点、代号和实际表现</small>
      </div>
      <div class="spread section-rule">
        <h3>观察记录 · {{ rows.length }} 条</h3>
        <div v-if="rows.length" class="tools">
          <el-button link type="primary" @click="panel='分层反馈'">同题对读与制卡</el-button>
          <el-button link type="primary" @click="openSummary">去汇总，查看下一课建议</el-button>
        </div>
      </div>
      <p v-if="!rows.length">记录第一份表现后，可安排换题验证，或为一位学生单独制卡。</p>
      <div v-for="({row:r,advice},i) in shown" :key="r.id||i" class="line">
        <div class="spread">
          <b>{{ r.alias }} · {{ r.topic }}</b>
          <small>{{ r.task }} · {{ r.help }} · {{ r.date }}</small>
        </div>
        <div>{{ r.facts }}</div>
        <details>
          <summary>{{ advice.weak.length?'需练习 · '+advice.weak.join('、'):advice.missing.length?'待核实 · '+advice.missing.join('、'):'五项均已展示' }}</summary>
          <div class="tools"><span v-for="(name,j) in dimensions" :key="name">{{ name }} · {{ r.levels[j]||'待核实' }}</span></div>
          <p>教 · {{ advice.teacher }}<br>练 · {{ advice.student }}</p>
          <div class="tools">
            <el-button link type="primary" :disabled="pendingObservation" @click="revise(r)">更正</el-button>
            <el-popconfirm title="删除这条观察及关联的复测记录？" @confirm="remove(r)"><template #reference><el-button link type="danger" :disabled="pendingObservation && edit===r">删除</el-button></template></el-popconfirm>
          </div>
        </details>
      </div>
      <el-button v-if="rows.length>limit" link type="primary" @click="limit+=20">再显示 {{ Math.min(rows.length-limit,20) }} 条记录</el-button>
    </template>
    </section>
  </ReviewWorkspace>
</template>
<style scoped>
.criterion{display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:6px 12px}
.criterion .el-radio-group{max-width:100%;flex-wrap:wrap}
.criterion :deep(.el-radio-button__inner){padding:7px 10px}
</style>
