<script setup lang="ts">
import { qaReplies } from '../../components/shared/qaReplies'
import QaHeading from '../../components/shared/QaHeading.vue'
import { scopedClasses } from '../../stores/teaching'
const classLabel = (id: number) => {
  const cls = scopedClasses.value.find(item => item.id === id)
  return cls ? `${cls.className} · ${cls.semester}` : ''
}
import SegmentedControl from '../../components/shared/SegmentedControl.vue'
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ChatDotRound, VideoCamera, Calendar,
} from '@element-plus/icons-vue'
import {
  createQaMeeting,
  deleteQaMeeting,
  getQaQuestionDetail,
  getTeacherQaMeetings,
  getTeacherQaQuestions,
  sendQaMessage,
  updateQaQuestionStatus,
  type QaDetail,
  type QaMeeting,
  type QaQuestion,
  type QaQuestionStatus,
} from '../../api/qa'

const router = useRouter()
const loading = ref(false)
const loadFailed = ref(false)
const replying = ref(false)
const scheduling = ref(false)
const statusFilter = ref<QaQuestionStatus | ''>(router.currentRoute.value.query.status === 'OPEN' ? 'OPEN' : '')
const allQuestions = ref<QaQuestion[]>([])
const questions = computed(() => allQuestions.value.filter(q => !statusFilter.value || q.status === statusFilter.value))
const action = ref<'reply' | 'meeting'>('reply')
const reading = ref(false)
const list = ref<HTMLElement>()
const backButton = ref<HTMLButtonElement>()
const drafts = new Map<number, string>()
let selection = 0

function backToList() {
  reading.value = false
  nextTick(() => list.value?.querySelector<HTMLButtonElement>('.is-active')?.focus())
}
const selectedDetail = ref<QaDetail | null>(null)
const replies = computed(() => qaReplies(selectedDetail.value))
const replyContent = ref('')

const meetings = ref<QaMeeting[]>([])
const showMeetings = ref(false)
const meetingSections = computed(() => [
  { title: '预约与进行中', items: meetings.value.filter(m => m.status !== 'ENDED') },
  { title: '已结束', items: meetings.value.filter(m => m.status === 'ENDED') },
])
const meetingStatus = { SCHEDULED:'待开始', IN_PROGRESS:'进行中', ENDED:'已结束' }
const detailBusy = ref(false)
const detailError = ref(false)
let refreshId = 0
const requested = ref<number>()

const meetingForm = reactive({
  topic: '',
  description: '',
  scheduledAt: '',
})

const appointmentDrafts = new Map<number, typeof meetingForm>()

const stats = computed(() => ({
  open: allQuestions.value.filter((item) => item.status === 'OPEN').length,
  answered: allQuestions.value.filter((item) => item.status === 'ANSWERED').length,
  scheduled: meetings.value.filter(m => m.status !== 'ENDED').length,
}))

const statusText: Record<QaQuestionStatus, string> = {
  OPEN: '待回复',
  ANSWERED: '已回复',
  SCHEDULED: '已预约',
  COMPLETED: '已完成',
}

const statusMeta: Record<QaQuestionStatus, { class: string }> = {
  OPEN: { class: 'warning' },
  ANSWERED: { class: 'success' },
  SCHEDULED: { class: 'primary' },
  COMPLETED: { class: 'info' },
}

function formatTime(value?: string) {
  return value ? value.replace('T', ' ').slice(0, 16) : '暂无时间'
}

const statusOptions = computed(() => [
  {id:'' as const, label:'全部', count:allQuestions.value.length},
  ...(Object.keys(statusText) as QaQuestionStatus[]).map(id => ({
    id, label:statusText[id], count:allQuestions.value.filter(q => q.status === id).length,
  })),
])

function saveDraft() {
  const id = selectedDetail.value?.question.id
  if (id == null) return
  drafts.set(id, replyContent.value)
  appointmentDrafts.set(id, {...meetingForm})
}

async function syncSelection() {
  const match = questions.value.find(q => q.id === requested.value)
  const next = match ?? questions.value[0]
  if (!match) reading.value = false
  if (next) return selectQuestion(next)
  selection++
  saveDraft()
  requested.value = undefined
  selectedDetail.value = null
  detailBusy.value = detailError.value = false
}

function filterQuestions(status: QaQuestionStatus | '') {
  if (status === statusFilter.value) return
  statusFilter.value = status
  reading.value = false
  list.value?.querySelector('.scroll-body')?.scrollTo?.(0,0)
  void syncSelection()
}

async function loadData() {
  const request = ++refreshId
  loadFailed.value=false
  loading.value = true
  try {
    const [questionRes, meetingRes] = await Promise.all([
      getTeacherQaQuestions(),
      getTeacherQaMeetings(),
    ])
    if (request !== refreshId) return
    const visible = new Set(scopedClasses.value.map(cls => cls.id))
    allQuestions.value = questionRes.data.filter(item => visible.has(item.classId))
    meetings.value = meetingRes.data.filter(item => visible.has(item.classId))
    await syncSelection()
  } catch {
    if (request === refreshId) loadFailed.value=true
  } finally {
    if (request === refreshId) loading.value = false
  }
}

async function selectQuestion(question: QaQuestion, fromList = false) {
  const ticket = ++selection
  requested.value = question.id
  detailBusy.value = true
  detailError.value = false
  if (selectedDetail.value?.question.id !== question.id) {
    saveDraft()
    selectedDetail.value = null
    action.value = 'reply'
  }
  if (fromList) {
    reading.value = true
    nextTick(() => backButton.value?.focus())
  }
  try {
    const res = await getQaQuestionDetail(question.id)
    if (ticket !== selection) return
    saveDraft()
    replyContent.value = drafts.get(question.id) ?? ''
    selectedDetail.value = res.data
    Object.assign(meetingForm, appointmentDrafts.get(question.id) ?? {
      topic: question.title + '答疑', description:'', scheduledAt:'',
    })
  } catch {
    if (ticket === selection) detailError.value = true
  } finally {
    if (ticket === selection) detailBusy.value = false
  }
}

async function submitReply() {
  if (!selectedDetail.value || !replyContent.value.trim()) {
    ElMessage.warning('请先选择问题并填写回复内容')
    return
  }
  const { question } = selectedDetail.value
  const sent = replyContent.value
  replying.value = true
  try {
    await sendQaMessage(question.id, sent.trim())
    if (drafts.get(question.id) === sent) drafts.delete(question.id)
    if (selectedDetail.value?.question.id === question.id && replyContent.value === sent) replyContent.value = ''
    ElMessage.success('回复已发送')
    if (question.status === 'OPEN') await updateQaQuestionStatus(question.id, 'ANSWERED')
    await loadData()
  } finally {
    replying.value = false
  }
}

async function submitMeeting() {
  if (!selectedDetail.value || !meetingForm.topic.trim() || !meetingForm.scheduledAt) {
    ElMessage.warning('请填写会议主题和预约时间')
    return
  }
  const { question } = selectedDetail.value
  scheduling.value = true
  try {
    await createQaMeeting(question.id, {
      topic: meetingForm.topic.trim(),
      description: meetingForm.description.trim(),
      scheduledAt: meetingForm.scheduledAt,
    })
    appointmentDrafts.delete(question.id)
    if (selectedDetail.value?.question.id === question.id) {
      Object.assign(meetingForm, {topic: question.title + '答疑', description:'', scheduledAt:''})
      action.value = 'reply'
    }
    ElMessage.success('预约已发送给学生')
    await loadData()
  } finally {
    scheduling.value = false
  }
}

async function completeQuestion(question: QaQuestion) {
  try {
    await updateQaQuestionStatus(question.id, 'COMPLETED')
    ElMessage.success('问题已标记为已完成')
    await loadData()
  } catch {
    ElMessage.error('操作失败')
  }
}

async function removeMeeting(meeting: QaMeeting) {
  try {
    await ElMessageBox.confirm(
      `确定删除“${meeting.topic}”这条答疑记录吗？删除后将无法恢复。`,
      '删除答疑记录',
      {
        type: 'warning',
        confirmButtonText: '删除',
        cancelButtonText: '取消',
      },
    )

    await deleteQaMeeting(meeting.id)
    ElMessage.success('答疑记录已删除')
    await loadData()

  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error('删除失败')
    }
  }
}

function enterMeeting(meetingId: number) {
  router.push(`/teacher/qa/meetings/${meetingId}`)
}

onMounted(loadData)
</script>

<template>
  <section class="wenshu-qa-container" v-loading="loading">

    <!-- ============ 1. 顶部数据看板 ============ -->
    <el-result v-if="loadFailed" icon="warning" title="答疑数据读取失败" sub-title="请检查当前账号的教学班权限或稍后重试">
      <template #extra><el-button @click="loadData">重新加载</el-button></template>
    </el-result>
    <template v-else>
    <QaHeading :stats="stats" @refresh="loadData">
      <el-button :icon="VideoCamera" link type="primary" @click="showMeetings=true">
        {{stats.scheduled ? '答疑会议 · ' + stats.scheduled + ' 场未结束' : '会议记录（' + meetings.length + '）'}}
      </el-button>
    </QaHeading>

    <div class="qa-tools">
      <SegmentedControl variant="inline" label="提问状态" :model-value="statusFilter"
        :options="statusOptions" @update:model-value="filterQuestions"/>
    </div>
    <el-dialog v-model="showMeetings" class="editor-dialog" title="答疑会议记录" width="620px" align-center>
      <el-empty v-if="!meetings.length" description="暂无会议记录"/>
      <section v-for="section in meetingSections" :key="section.title" v-show="section.items.length" class="meeting-group">
        <h3>{{section.title}} · {{section.items.length}}</h3>
        <article v-for="m in section.items" :key="m.id" class="meeting-item">
          <div><strong>{{m.topic}}</strong><small>{{m.studentName}} · 预约时间 {{formatTime(m.scheduledAt)}} · {{meetingStatus[m.status]}}</small></div>
          <el-button v-if="m.status!=='ENDED'" type="primary" link @click="enterMeeting(m.id)">进入会议</el-button>
          <el-button v-if="m.status!=='IN_PROGRESS'" link type="danger" @click="removeMeeting(m)">删除记录</el-button>
        </article>
      </section>
    </el-dialog>
    <div class="qa-main-grid" :class="{ reading }">
      <article ref="list" class="modern-card panel-col question-col">
        <div class="card-title"><el-icon><ChatDotRound /></el-icon><h2>学生提问</h2><small>{{questions.length}} 条</small></div>
        <div class="panel-body scroll-body">
          <div class="question-list">
            <button type="button"
              v-for="question in questions"
              :key="question.id"
              class="question-item"
              :class="{ 'is-active': requested === question.id }"
              :aria-pressed="requested === question.id"
              :disabled="replying || scheduling"
              @click="selectQuestion(question, true)"
            >
              <div class="q-item-header">
                <span class="status-chip small" :class="statusMeta[question.status].class">
                  {{ statusText[question.status] }}
                </span>
                <span class="q-time">{{ formatTime(question.updatedAt || question.createdAt) }}</span>
              </div>
              <strong class="q-title">{{ question.title }}</strong>
              <span class="q-course">{{ question.studentName || `学生 ${question.studentId}` }}<template v-if="scopedClasses.length>1"> · {{ classLabel(question.classId) }}</template></span>
            </button>

            <div v-if="questions.length === 0" class="empty-hint">
              {{ statusFilter ? '没有符合条件的提问' : '暂无学生提问' }}
              <div v-if="statusFilter"><el-button data-intent="view" link type="primary" @click="filterQuestions('')">查看全部提问</el-button></div>
            </div>
          </div>
        </div>
      </article>

      <!-- 中间：问题详情 & 消息记录 -->
      <article class="modern-card panel-col detail-col" :aria-busy="detailBusy">
        <button ref="backButton" type="button" class="back" @click="backToList">‹ 返回提问列表</button>
        <el-skeleton v-if="detailBusy" :rows="3" class="detail-header-box"/>
        <el-empty v-else-if="detailError" description="提问加载失败"><el-button @click="syncSelection">重试</el-button></el-empty>
        <div class="thread scroll-body" v-else-if="selectedDetail" :key="'question-' + selectedDetail.question.id">

          <!-- 详情头部 -->
          <div class="detail-header-box">
            <div class="detail-title-row">
              <h2 class="detail-title">{{ selectedDetail.question.title }}</h2>
              <span class="status-chip" :class="statusMeta[selectedDetail.question.status].class">
                {{ statusText[selectedDetail.question.status] }}
              </span>
            </div>
            <span class="detail-meta">{{ selectedDetail.question.studentName || `学生 ${selectedDetail.question.studentId}` }} · {{ classLabel(selectedDetail.question.classId) }} · {{ formatTime(selectedDetail.question.createdAt) }}</span>
            <div class="question-bubble">
              <p>{{ selectedDetail.question.content }}</p>
            </div>
          </div>

          <div v-if="selectedDetail.meeting" class="meeting-item">
            <el-icon><Calendar /></el-icon>
            <div>{{selectedDetail.meeting.topic}} · {{meetingStatus[selectedDetail.meeting.status]}}
              <small>预约时间 {{formatTime(selectedDetail.meeting.scheduledAt)}}</small>
            </div>
            <el-button v-if="selectedDetail.meeting.status!=='ENDED'" link type="primary" @click="enterMeeting(selectedDetail.meeting.id)">进入答疑室</el-button>
            <el-button data-intent="view" v-else link @click="showMeetings=true">会议记录</el-button>
          </div>
          <div v-if="replies.length" class="messages-area">
            <div
              v-for="message in replies"
              :key="message.id"
              class="msg-bubble"
              :class="message.senderType === 'TEACHER' ? 'teacher' : 'student'"
            >
              <div class="msg-sender">
                {{ message.senderType === 'TEACHER' ? '我的回复' : '学生追问' }}
              </div>
              <div class="msg-content"><p>{{ message.content }}</p></div>
            </div>
          </div>
          <section class="action-col">
            <div class="action-head">
              <SegmentedControl v-model="action" variant="inline" label="处理方式" :options="[
                { id: 'reply', label: '文字回复' }, { id: 'meeting', label: '预约视频答疑' }
              ]" />
              <el-button v-if="selectedDetail.question.status !== 'COMPLETED'" class="complete-btn" type="primary" link
                @click="completeQuestion(selectedDetail.question)">标记为已完成</el-button>
            </div>
            <!-- 回复区 -->
            <div v-show="action === 'reply'" class="reply-section">
              <el-input
                v-model="replyContent"
                type="textarea"
                :rows="3"
                class="modern-textarea"
                aria-label="文字回复" placeholder="输入回复内容..."
              />
              <button class="primary-btn reply-btn" :disabled="replying || !replyContent.trim()" @click="submitReply">
                {{ replying ? '发送中...' : '发送回复' }}
              </button>
            </div>

            <div v-show="action === 'meeting'" class="meeting-section">
              <el-input
                v-model="meetingForm.topic"
                class="modern-input"
                placeholder="会议主题（自动填充）"
              />
              <el-date-picker
                v-model="meetingForm.scheduledAt"
                class="modern-datepicker"
                type="datetime"
                value-format="YYYY-MM-DDTHH:mm:ss"
                placeholder="选择预约时间"
              />
              <el-input
                v-model="meetingForm.description"
                type="textarea"
                :rows="2"
                class="modern-textarea"
                placeholder="会议说明（可选）"
              />
              <button class="primary-btn primary-outline" :disabled="scheduling" @click="submitMeeting">
                {{ scheduling ? '预约中...' : '发送预约' }}
              </button>
            </div>

          </section>
        </div>
        <el-empty v-else :image-size="78" :description="statusFilter ? '暂无' + statusText[statusFilter] + '的提问' : '暂无提问详情'"/>
      </article>
    </div>
    </template>
  </section>
</template>
<style scoped>
.wenshu-qa-container {
  --primary-color:var(--el-color-primary);
  --text-main:#1d2531; --text-secondary:#5f6c80;
  --success-color:#087d69; --warning-color:#a85508;
  --border-light:#e8eef3; --bg-white:#fff;
  display:flex; flex-direction:column; gap:14px; flex:1; min-height:0;
}
.qa-tools,.card-title,.action-head,.meeting-item { display:flex; align-items:center; flex-wrap:wrap; gap:10px }
.qa-tools,.action-head { justify-content:space-between }
.qa-main-grid { display:grid; grid-template-columns:minmax(260px,32%) minmax(0,1fr); gap:16px; flex:1 0 300px; min-height:0 }
.panel-col { min-width:0; min-height:0; display:flex; flex-direction:column; overflow:hidden; overflow-wrap:anywhere }
.scroll-body { overflow-y:auto; min-height:0; flex:1; scrollbar-gutter:stable }
.card-title { padding:18px 18px 12px; gap:8px }
.card-title h2,.meeting-group h3 { font-size:16px; margin:0 }
.card-title small { color:var(--text-secondary); margin-left:auto }
.question-list { padding:0 10px 10px; display:grid; gap:4px }
.question-item { display:grid; gap:5px; width:100%; padding:13px; text-align:left; font:inherit; border:1px solid transparent; border-radius:11px; background:white; cursor:pointer; overflow-wrap:anywhere }
.question-item:hover { background:#f6f8fa }
.question-item.is-active { background:#e9f6f3; border-color:#bcdfd9 }
.q-item-header { display:flex; align-items:center; justify-content:space-between; flex-wrap:wrap; gap:6px }
.q-course,.q-time { font-size:12px; color:var(--text-secondary) }
.q-title { font-size:14px; line-height:1.5; color:var(--text-main) }
.empty-hint { padding:32px 0; text-align:center; color:var(--text-secondary); font-size:14px; line-height:2.2 }
.status-chip { padding:4px 8px; font-size:12px; font-weight:600; border-radius:6px; flex:none }
.status-chip.success { background: #E6FFF7; color: var(--success-color); }
.status-chip.warning { background: #FFF7E8; color: var(--warning-color); }
.status-chip.primary { background: #edf7f5; color: var(--primary-color); }
.status-chip.info { background: #e2eaea; color: var(--text-secondary); }

.detail-title-row { display: flex; justify-content: space-between; align-items: flex-start; gap: 12px; margin-bottom: 6px; }
.detail-title { margin: 0; font-size: 18px; font-weight: 700; color: var(--text-main); line-height: 1.4; }
.detail-meta { font-size: 12px; color: var(--text-secondary); display: block; margin-bottom: 14px; }

.question-bubble {
  background: #edf7f5; padding: 14px; border-radius: 14px; border-top-left-radius: 4px;
}
.question-bubble p { margin: 0; font-size: 14px; color: var(--text-main); line-height: 1.6; white-space: pre-wrap; }

.messages-area { padding: 20px; display: flex; flex-direction: column; gap: 16px; }
.msg-bubble { display: flex; flex-direction: column; max-width: 92%; }
.msg-bubble.teacher { align-self: flex-end; align-items: flex-end; }
.msg-bubble.student { align-self: flex-start; }

.msg-sender { font-size: 12px; font-weight: 600; margin-bottom: 4px; }
.teacher .msg-sender { color: var(--primary-color); }
.student .msg-sender { color: var(--text-secondary); }

.msg-content { padding: 12px 16px; border-radius: 14px; font-size: 14px; line-height: 1.6; }
.teacher .msg-content { background: #edf7f5; color: var(--text-main); border-top-right-radius: 4px; }
.student .msg-content { background: #F7F8FA; color: var(--text-main); border-top-left-radius: 4px; }
.msg-content p { margin: 0; white-space: pre-wrap; }


.thread { display:flex; flex-direction:column; padding:22px; font-size:14px }
.thread>* { flex-shrink:0 }
.messages-area { padding:18px 0 }
.action-col { margin-top:auto; padding-top:20px }
.action-head { padding:16px 0 12px; border-top:1px solid var(--border-light) }
.reply-section,.meeting-section { display:grid; gap:12px; grid-template-columns:minmax(0,1fr) }
.meeting-section .modern-datepicker { width:100% }
.primary-btn { justify-self:end; padding:10px 24px; border:0; border-radius:9px; color:white; background:var(--primary-color); cursor:pointer; font-size:14px; font-weight:600 }
.primary-btn:hover { background:var(--el-color-primary-dark-2) }
.primary-btn:disabled { opacity:.55; cursor:not-allowed }
.meeting-group { margin-bottom:16px }
.meeting-item { padding:12px 0; border-bottom:1px solid #e9eef1; overflow-wrap:anywhere }
.meeting-item>div { flex:1 1 180px }
.meeting-item small { display:block; color:#5f6c80; margin-top:4px }
.back { display:none }
@media(max-width:768px) {
  .qa-main-grid { grid-template-columns:minmax(0,1fr); grid-template-rows:minmax(0,1fr) }
  .reading .question-col,.qa-main-grid:not(.reading) .detail-col { display:none }
  .back { display:block; color:var(--primary-color); background:white; border:0; padding:12px 16px 0; text-align:left }
  .thread { padding:16px }
  .qa-tools { gap:6px }
  .qa-tools :deep(.segmented-control) { width:100% }
  .qa-tools :deep(.segment-btn) { padding:7px 3px; flex:auto }
  .wenshu-qa-container .qa-dashboard { padding:12px; gap:6px }
  .qa-dashboard :deep(.action-btn) { padding:6px 8px }
  .qa-dashboard .el-button { font-size:12px }
}
@media(max-width:520px) {
  .qa-tools :deep(em) { display:none }
  .qa-tools :deep(.segment-btn) { font-size:12px }
}
@media(max-height:550px) {
  .wenshu-qa-container { gap:8px }
  .wenshu-qa-container .qa-dashboard { padding-block:8px }
  .qa-main-grid { flex-basis:180px }
}
.detail-col>.el-empty { margin:auto }
.detail-col>.el-skeleton { padding:24px; box-sizing:border-box }
.meeting-group { max-height:32dvh; overflow:auto }
</style>
