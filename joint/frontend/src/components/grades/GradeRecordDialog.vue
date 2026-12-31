<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { getRecord, type GradeRecord } from '../../api/gradebook'
import { errorText, type ReviewRef } from '../../api/gradeActions'
import QuestionStem from '../shared/QuestionStem.vue'
import QuestionPreview from '../shared/QuestionPreview.vue'
import { CircleCheckFilled, Right } from '@element-plus/icons-vue'
import { dateTime, states } from './gradeLabels'
const props=defineProps<{classId:number; revision:number}>()
const target=defineModel<(ReviewRef & {name:string})|null>({required:true})
const emit=defineEmits<{correct:[]; submissions:[]}>()
const open=computed({get:()=>!!target.value,set:v=>{if(!v)target.value=null}})
const record=ref<GradeRecord>()
const loading=ref(false),error=ref('')
let epoch=0
async function load(){
  const ticket=++epoch
  record.value=undefined
  error.value=''
  if(!target.value)return
  loading.value=true
  try{
    const data=await getRecord(props.classId,target.value.taskId,target.value.studentId)
    if(ticket===epoch) record.value=data
  }catch(e){if(ticket===epoch)error.value=errorText(e)}
  finally{if(ticket===epoch)loading.value=false}
}
watch([target,()=>props.revision,()=>props.classId],load,{immediate:true})

const checkin = computed(() => {
  const r = record.value
  if (r?.taskType !== 'CHECKIN' || !r.submittedAt) return
  return r.submittedAt.slice(0, 19).replace('T', ' ')
})

const timestamps = computed(() => {
  const r = record.value
  return [
    { label: '提交', time: checkin.value ? undefined : r?.submittedAt },
    { label: '批改', time: r?.gradedAt },
    { label: '发布', time: r?.publishedAt },
    { label: '最近更正', time: r?.correctedAt },
  ].filter(item => item.time)
})

const submission = computed(() => {
  const r = record.value
  const text = r?.text
  if (!text?.trim() || r?.questions?.length) return
  // Only suppress the generated receipt when it repeats the server timestamp.
  if (checkin.value) {
    const receipt = text.trim().replaceAll('/', '-').replace(/-(\d)(?=-| )/g, '-0$1')
    if (receipt === '已签到' || receipt === '已签到，签到时间：' + checkin.value) return
  }
  if (r?.taskType === 'READING') {
    try {
      const data = JSON.parse(text)
      const seconds = data?.readDurationSeconds
      if (Number.isSafeInteger(seconds) && seconds >= 0 && Object.keys(data).length === 1) {
        const minutes = Math.floor(seconds / 60)
        return { duration: (minutes ? minutes + ' 分 ' : '') + seconds % 60 + ' 秒' }
      }
    } catch { /* Reading submissions may also contain free text. */ }
  }
  return { content: text }
})
</script>

<template>
  <el-dialog class="editor-dialog grade-record" v-model="open" :title="(target?.name || '')+' · 任务成绩详情'"
    :width="record?.questions?.length || submission?.content ? 'min(780px,94vw)' : 'min(600px,94vw)'" append-to-body align-center>
    <el-skeleton v-if="loading" animated :rows="3"/>
    <el-result v-else-if="error" :title="error" icon="warning"><template #extra><el-button @click="load">重试</el-button></template></el-result>
    <div v-else-if="record" class="detail">
      <header class="overview">
        <h2>{{ record.taskTitle }}</h2>
        <span class="status" :class="record.status">{{ states[record.status] }}</span>
        <span class="score" v-if="record.score != null"><b>{{ record.score }}</b> / {{ record.totalScore }} 分</span>
        <span class="score" v-else>满分 {{ record.totalScore }} 分</span>
      </header>
      <div v-if="checkin" class="checkin">
        <strong><el-icon><CircleCheckFilled /></el-icon>已签到</strong>
        <time :datetime="record.submittedAt">{{ checkin }}</time>
      </div>
      <div v-if="timestamps.length || submission?.duration" class="dates">
        <span v-if="submission?.duration">阅读时长 <strong>{{ submission.duration }}</strong></span>
        <span v-for="item in timestamps" :key="item.label">{{ item.label }} <time :datetime="item.time">{{ dateTime(item.time) }}</time></span>
      </div>
      <section v-if="submission?.content" class="submission">
        <h3>学生提交内容</h3>
        <QuestionStem :stem="submission.content"/>
      </section>
      <div v-if="record.knowledgeNodeNames?.length" class="topics">
        <span>关联知识点</span>
        <ul><li v-for="(name,i) in record.knowledgeNodeNames" :key="i">{{ name }}</li></ul>
      </div>
      <section v-if="record.comment?.trim()" class="feedback">
        <h3>教师评语</h3>
        <QuestionStem :stem="record.comment"/>
      </section>
      <article v-for="(q,i) in record.questions" :key="q.questionId">
        <header>
          <h3>第 {{ i+1 }} 题</h3>
          <span v-if="q.knowledgeNodeNames?.length" class="question-topics">{{ q.knowledgeNodeNames.join('、') }}</span>
          <strong class="points" v-if="q.score != null">{{ q.score }} / {{ q.maxScore }} 分</strong>
          <span class="points" v-else>满分 {{ q.maxScore }} 分</span>
        </header>
        <QuestionPreview :stem="q.stem" :options="q.options" :response="q.answer || '未作答'" :comment="q.comment?.trim() || undefined" />
      </article>
    </div>
    <template #footer>
      <el-button @click="open=false">关闭</el-button>
      <el-button v-if="record" type="primary" :data-intent="record.published ? 'view' : undefined" @click="emit('submissions')">
        {{ record.published ? '查看原始提交' : '前往批改' }}<el-icon class="el-icon--right"><Right /></el-icon>
      </el-button>
      <el-button data-intent="edit" v-if="record?.published && record.sourceId && record.score != null" type="primary" @click="emit('correct')">更正成绩</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.detail { display:grid; grid-template-columns:minmax(0,1fr); gap:var(--editor-gap); color:#20363e; font-size:14px; line-height:1.6; font-variant-numeric:tabular-nums }
header,.checkin,.dates,.topics,ul { display:flex; flex-wrap:wrap; align-items:center; gap:8px 12px }
h2,h3 { margin:0; line-height:1.5 }
h2 { font-size:17px; min-width:0 }
h3 { font-size:14px }
.status { font-size:13px; font-weight:600; padding:2px 8px; border-radius:6px; color:#52616f; background:#f0f2f6 }
.status:is(.PENDING,.READY,.UNKNOWN) { color:#8c4c00; background:#fff7e8 }
.status:is(.PUBLISHED,.CORRECTED,.ONGOING,.IN_PROGRESS) { color:#077466; background:#eaf7f4 }
.status:is(.MISSING,.ABSENT) { color:#b23434; background:#ffece8 }
.score,.points { margin-left:auto; white-space:nowrap; color:#526570 }
.score b { font-size:22px; line-height:1; color:#07685d }
.checkin { justify-content:space-between; padding:12px 14px; border-radius:8px; background:#eaf7f4; color:#116855 }
.checkin strong { display:flex; align-items:center; gap:8px; font-size:15px }
.checkin .el-icon { font-size:18px }
.checkin time { font-weight:600 }
.topics,.dates,.question-topics { font-size:13px; color:#607380 }
.topics { align-items:baseline }
ul { list-style:none; padding:0; margin:0; flex:1; min-width:min(100%,180px); gap:6px }
li { padding:2px 8px; border-radius:5px; background:#f2f5f8; color:#40565f }
.dates { column-gap:18px }
.dates strong { color:#08665e }
.dates time { color:#40565f; margin-left:4px }
.submission,.feedback { padding:12px 14px; background:#f6f8fa; border-radius:8px; color:#34474f }
.feedback { background:#f0f8f6 }
.feedback h3 { color:#08665e }
section h3,article header { margin-bottom:6px }
article { border-top:var(--editor-rule); padding-top:var(--editor-gap) }
article strong { color:#08665e }
@container editor (max-width:460px) {
  .overview h2 { flex-basis:100% }
  .topics { display:grid }
  .checkin { padding:10px }
  .checkin time { font-size:13px }
}
</style>
