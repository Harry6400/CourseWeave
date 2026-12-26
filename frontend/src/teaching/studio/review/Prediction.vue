<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { pace, poll, questions, tally, type Notebook, type Round, type Timeline } from '../lesson'
import RecordBar from './RecordBar.vue'

const book = defineModel<Notebook>({ required: true })
const props = defineProps<{ topics: string[]; topic: string; count: number; active: boolean }>()
const emit = defineEmits<{ save: [] }>()
const date = () => new Date().toLocaleString()
const emptyVotes = () => ({ correct:0, wrong:0, unsure:0, extra:0, action:'', date:'' })
const newRound = (): Round => ({ topic:props.topic, task:book.value.draft.title, question:'', total:props.count, ...emptyVotes() })
const round = ref(newRound())
const stats = computed(() => poll(round.value))
const why = computed(() => {
  const answered = stats.value?.answered
  if (!answered) return ''
  if (answered/round.value.total < .6) return '已答不足应到的 60%。'
  if (round.value.correct/answered < .75) return '已答中正确不足 75%。'
  return round.value.extra ? '有人希望再听一个例子。' : '已答中正确达到 75%，没有举例请求。'
})
const seconds = ref(20), left = ref(0), raw = ref(''), message = ref('')
const copied = ref<string>(), previous = ref<Round>()
let timer: number | undefined
function stop() { window.clearInterval(timer); left.value = 0 }
function start() {
  stop()
  left.value = seconds.value
  const end = Date.now() + seconds.value * 1000
  timer = window.setInterval(() => {
    left.value = Math.max(0,Math.ceil((end-Date.now())/1000))
    if (!left.value) stop()
  }, 200)
}
onUnmounted(stop)
watch(() => props.active, active => { if (!active) stop() })
function importAnswers() {
  try {
    const { duplicates, ...data } = tally(raw.value)
    previous.value = { ...round.value }
    Object.assign(round.value,data)
    raw.value = ''
    message.value = '已按最后一次回答汇总，排除 '+duplicates+' 条重复记录。'
  } catch (e) { ElMessage.warning((e as Error).message) }
}
function reuse(r: Round) {
  stop()
  previous.value = { ...round.value }
  round.value = { ...r, ...emptyVotes() }
  message.value = '已带入题目与应到人数，准备新一轮。'
}
function undo() {
  if (!previous.value) return
  round.value = previous.value
  previous.value = undefined
  message.value = ''
}
watch(() => round.value.action, value => {
  if (value !== stats.value?.suggestion) copied.value = undefined
})
function useAdvice() {
  if (!stats.value) return
  if (copied.value != null) {
    round.value.action = copied.value
    copied.value = undefined
  } else {
    copied.value = round.value.action
    round.value.action = stats.value.suggestion
  }
}
watch([stats, () => round.value.topic, () => round.value.question], ([s], [old]) => {
  if (copied.value != null && round.value.action === old?.suggestion && old?.suggestion !== s?.suggestion) {
    round.value.action = copied.value
    copied.value = undefined
    message.value = '人数变化影响了建议，请重新核对教学决定。'
  }
})
function record() {
  if (!stats.value || !round.value.question.trim() || !round.value.topic || !round.value.action.trim()) return
  book.value.rounds.unshift({ ...round.value, date:date() })
  Object.assign(round.value,emptyVotes())
  previous.value = copied.value = undefined
  message.value = '已记录本轮。保留原题，直接填写下一轮人数即可对照。'
  stop()
  emit('save')
}
const fields = [['total','应到'],['correct','正确'],['wrong','错误'],['unsure','不确定'],['extra','其中需举例']] as const
const comparisons = computed(() => {
  const current = round.value
  if (!current.topic || !current.question.trim()) return []
  const rows: Round[] = stats.value?.answered ? [current] : []
  for (const saved of book.value.rounds) {
    if (saved.topic === current.topic && saved.task === current.task && saved.question.trim() === current.question.trim() && poll(saved))
      rows.push(saved)
    if (rows.length === 2) break
  }
  return rows.map((row,i) => ({ row, info:poll(row)!, label: row === current ? '本轮填写中' : i ? '上一轮' : '最近记录' }))
})
const delta = computed(() => {
  const [a,b] = comparisons.value
  if (!a?.info.answered || !b?.info.answered) return ''
  const change = Math.round(1000*(a.row.correct/a.info.answered - b.row.correct/b.info.answered))/10
  return change === 0 ? '两轮已答正确率持平' : '已答正确率'+(change>0?'上升 ':'下降 ')+Math.abs(change)+' 个百分点'
})
function newPlan(): Timeline {
  const prior = book.value.timeline[0]
  return { plan:prior?.plan??0, done:prior?.done??0, total:prior?.total??32, weeks:prior?.weeks??16, action:'', date:'' }
}
const plan = ref(newPlan())
const timeFields = [['total','学期课时'],['weeks','剩余周数'],['plan','计划已授'],['done','实际已授']] as const
function schedule() {
  if (!pace(plan.value) || !plan.value.action.trim()) return
  book.value.timeline.unshift({ ...plan.value, date:date() })
  plan.value.action = ''
  emit('save')
}
watch([book, () => book.value.draft, () => book.value.draft.title, () => props.topic], ([current],[prior]) => {
  stop()
  raw.value = message.value = ''
  previous.value = copied.value = undefined
  round.value = newRound()
  if (current !== prior) plan.value = newPlan()
})
</script>

<template>
  <section class="sheet">
    <div class="lead">
      <h2>课堂预测</h2>
      <p>先独立预测，再根据回答决定是否补讲。同题再投一次，看看全班的回答如何变化。</p>
    </div>
    <div class="duo">
      <div class="flow">
        <div class="fields">
          <label class="field">知识点
            <el-select popper-class="teaching-options" :show-arrow="false" v-model="round.topic" aria-label="预测知识点" filterable placeholder="选择知识点">
              <el-option v-for="n in topics" :key="n" :value="n"/>
            </el-select>
          </label>
          <label class="field">作业或活动（选填）<el-input v-model="round.task" placeholder="关联任务或课堂活动"/></label>
        </div>
        <div class="field">
          <div class="spread">预测题
            <el-button link type="primary" :disabled="!round.topic || !!round.question.trim()" @click="round.question=questions(round.topic).split('\n')[0].replace('预测 · ','')">填入示例题</el-button>
          </div>
          <el-input v-model="round.question" aria-label="预测题" type="textarea" :rows="2" placeholder="只按日期连接，结果会多出几行？"/>
        </div>
        <div class="tools">
          <el-input-number v-model="seconds" :disabled="!!left" controls-position="right" :min="5" :max="300" :value-on-clear="20" :precision="0" aria-label="思考秒数" style="width:110px"/>
          <span>秒</span>
          <el-button @click="left?stop():start()">{{ left?'停止倒计时':'开始思考' }}</el-button>
          <strong v-if="left" role="timer" class="count">{{ left }} 秒</strong>
        </div>
        <div v-if="left" class="guide">{{ round.question }}<progress aria-label="剩余思考时间" :value="left" :max="seconds"/></div>
        <div>
          <h3>本轮人数</h3>
          <small>需举例是已答人数中的一部分，不重复计数。</small>
        </div>
        <div class="counts">
          <label v-for="[k,name] in fields" :key="k" class="field">{{ name }}
            <el-input-number v-model="round[k]" controls-position="right" :value-on-clear="0" :min="0" :precision="0" :aria-label="name"/>
          </label>
        </div>
        <details>
          <summary>从匿名回答汇总人数</summary>
          <el-input v-model="raw" aria-label="匿名回答" type="textarea" :rows="3" placeholder="每行一条，例如 A01,正确,举例 或 B02,不确定"/>
          <p class="soft">同一代号只取最后一次回答，汇总后清空原文。</p>
          <el-button :disabled="!raw.trim()" @click="importAnswers">按代号去重并填入</el-button>
        </details>
        <div v-if="message" role="status" class="soft">{{ message }}
          <el-button v-if="previous" link type="primary" @click="undo">恢复填入前的本轮</el-button>
        </div>
      </div>
      <div class="flow">
        <h3>本轮反馈</h3>
        <template v-if="stats">
          <div class="spread" aria-live="polite">
            <span>已答 <b class="count">{{ stats.answered }}</b> / {{ round.total }} 人</span>
            <span>已答正确率 <b class="count">{{ stats.rate }}</b></span>
          </div>
          <div v-for="{row,info,label} in comparisons" :key="label">
            <div class="spread"><b>{{ label }}</b><small>答对 {{ row.correct }} / 已答 {{ info.answered }} · {{ info.rate }}</small></div>
            <RecordBar :label="label+'，应到 '+row.total+' 人'" :parts="[['正确',row.correct],['错误',row.wrong],['不确定',row.unsure],['未答',info.absent]]"/>
          </div>
          <div v-if="delta" class="guide">{{ delta }}<br><small>每轮按实际回答人数计算，无法据此判断个人变化。</small></div>
          <div v-else-if="!comparisons.length" class="blank">填写知识点、题目和回答人数后显示分布。保存后再投同一题，可对照最近两轮。</div>
          <small v-else>同一作业、知识点和题目，最近两轮均有人回答时显示变化。</small>
          <div v-if="stats.answered" class="guide">
            {{ stats.suggestion }} <el-button link type="primary" @click="useAdvice">{{ copied!=null?'撤销采用':'采用建议' }}</el-button>
            <p class="soft">{{ why }}</p>
          </div>
          <small v-else>当前还没有回答。若到时仍无人作答，可记录本轮安排。</small>
        </template>
        <div v-else role="alert" class="caution">请核对应到人数。正确、错误与不确定的合计不能超过应到，需举例不能超过已答。</div>
        <label class="field">教学决定
          <el-input v-model="round.action" type="textarea" :rows="2" placeholder="例如何时补讲，是否同题再投"/>
        </label>
        <div class="tools">
          <el-button type="primary" :disabled="!stats||!round.topic||!round.question.trim()||!round.action.trim()" @click="record">保存本轮，准备再投</el-button>
          <small v-if="!round.topic || !round.question.trim() || !round.action.trim()">需填写知识点、题目和决定</small>
        </div>
      </div>
    </div>
    <details v-if="book.rounds.length" class="section-rule">
      <summary>最近的课堂预测 · {{ Math.min(book.rounds.length,5) }} 轮</summary>
      <div v-for="(r,i) in book.rounds.slice(0,5)" :key="i" class="line">
        <div class="spread"><strong>{{ r.topic }} · {{ r.question }}</strong><el-button link type="primary" @click="reuse(r)">再投这道题</el-button></div>
        <small>{{ r.date }} · 答对 {{ r.correct }} / 已答 {{ poll(r)?.answered }} · {{ r.action }}</small>
      </div>
    </details>
    <details class="section-rule">
      <summary>本班教学进度　<small>{{ book.timeline.length ? '最近一次已授 '+book.timeline[0].done+' / '+book.timeline[0].total+' 课时' : '对照计划，安排剩余课时' }}</small></summary>
      <div class="duo">
        <div class="fields">
          <label v-for="[k,name] in timeFields" :key="k" class="field">{{ name }}
            <el-input-number v-model="plan[k]" controls-position="right" :value-on-clear="0" :min="0" :precision="0" :aria-label="name"/>
          </label>
        </div>
        <div class="flow">
          <template v-if="pace(plan)">
            <div v-for="(k,i) in (['plan','done'] as const)" :key="k">
              {{ i?'实际已授':'计划已授' }} {{ plan[k] }} / {{ plan.total }} 课时
              <progress :aria-label="i?'实际进度':'计划进度'" :value="plan[k]" :max="plan.total"/>
            </div>
            <div class="guide">{{ pace(plan) }} <el-button link type="primary" :disabled="!!plan.action" @click="plan.action=pace(plan)">采用</el-button></div>
          </template>
          <div v-else class="caution">请核对总课时、已授课时与剩余周数。</div>
          <label class="field">下一课安排<el-input type="textarea" v-model="plan.action" placeholder="保留什么、推迟什么，或维持原计划"/></label>
          <div><el-button :disabled="!pace(plan)||!plan.action.trim()" type="primary" @click="schedule">记录安排</el-button></div>
        </div>
      </div>
      <div class="line" v-for="(p,i) in book.timeline.slice(0,5)" :key="i">
        <small>{{ p.date }} · 总 {{ p.total }} 课时 · 计划 {{ p.plan }} · 已授 {{ p.done }}</small><br>{{ p.action }}
      </div>
    </details>
  </section>
</template>

<style scoped>
.counts{display:grid;gap:10px;grid-template-columns:repeat(auto-fit,minmax(min(112px,100%),1fr))}
.records{margin-top:8px}
</style>
