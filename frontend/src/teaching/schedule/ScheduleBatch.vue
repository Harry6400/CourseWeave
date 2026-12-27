<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElButton, ElDialog, ElInputNumber } from 'element-plus'
import { ArrowRight } from '@element-plus/icons-vue'
import type { Lesson } from '../planning'
import { applySchedule, previewSchedule, type SchedulePreview, type ScheduleRequest, type ScheduleState } from '../api/schedule'
import ReviewNotes from './ReviewNotes.vue'
import { delayBy, sameLesson } from './calendar'

const props = defineProps<{
  mode: 'delay' | 'import'
  courseId: number
  classId: number
  className: string
  from: string
  version: number
  rows: Lesson[]
  scheduled: Lesson[]
  labels: Map<number, string>
  stale: boolean
}>()
const emit = defineEmits<{ applied: [state: ScheduleState, first: Lesson, count: number]; close: [] }>()
const open = ref(true)
const days = ref(7)
const picked = ref<number[]>([])
const checking = ref(false)
const saving = ref(false)
const busy = computed(() => checking.value || saving.value)
const error = ref('')
const plan = ref<SchedulePreview>()
const delaying = computed(() => props.mode === 'delay')
const validDelay = computed(() => !delaying.value || (Number.isSafeInteger(days.value) && days.value > 0 && days.value <= 365))
const options = computed(() => {
  const occupied = new Map(props.scheduled.map(row => [row.date + row.time, row]))
  return props.rows.map((row, i) => {
    const other = occupied.get(row.date + row.time)
    const issue = !props.labels.has(row.chapterId) ? '原章节已变更'
      : !delaying.value && other ? (sameLesson(row, other) ? '账号已有' : '与账号课次冲突') : ''
    return { row, i, issue, next: delaying.value && validDelay.value ? delayBy(row, days.value) : row }
  })
})
const available = computed(() => options.value.filter(item => !item.issue))
const selected = computed(() => available.value.filter(item => picked.value.includes(item.i)))
const command = computed<ScheduleRequest>(() => ({
  courseId: props.courseId, classId: props.classId, version: props.version,
  changes: selected.value.map(item => ({ before: delaying.value ? item.row : null, after: item.next })),
}))
const ready = computed(() => plan.value && !plan.value.conflicts.length)
watch([command, () => props.stale], () => { plan.value = undefined; error.value = '' }, { flush: 'sync' })

async function submit() {
  if (busy.value || props.stale || !validDelay.value || !selected.value.length || selected.value.length > 100) return
  const input = command.value
  const approved = plan.value
  error.value = ''
  try {
    if (!approved) {
      checking.value = true
      const result = await previewSchedule(input)
      if (input === command.value && !props.stale) plan.value = result
    } else if (!approved.conflicts.length) {
      saving.value = true
      const result = await applySchedule(input, approved.fingerprint)
      emit('applied', result, input.changes[0]!.after!, input.changes.length)
      open.value = false
    }
  } catch (e) {
    plan.value = undefined
    error.value = e instanceof Error && !('isAxiosError' in e) ? e.message :
      saving.value ? '未收到保存回执，请关闭并刷新日程后核对。' : '预览失败，请检查连接后重试。'
  } finally {
    checking.value = saving.value = false
  }
}
</script>

<template>
  <ElDialog v-model="open" width="642px" class="schedule-batch" :close-on-click-modal="false"
    :close-on-press-escape="!busy" :show-close="!busy"
    :title="delaying ? '顺延本班课次' : '导入本机课次'" @closed="emit('close')">
    <div class="batch">
      <p><b>{{ className }}</b>　{{ delaying ? '列出 ' + from + ' 起的课次，只顺延勾选的课次。' : '只将勾选的本机课次加入账号，保留浏览器原记录。' }}</p>
      <div class="controls">
        <div v-if="delaying" class="days">顺延
          <ElInputNumber v-model="days" :min="1" :max="365" :step="1" step-strictly size="small" :disabled="busy" aria-label="顺延天数" name="delayDays" /> 天
        </div>
        <span>已选 {{ selected.length }} / {{ rows.length }} 节</span>
        <button type="button" v-if="available.length" :disabled="busy" @click="picked = selected.length ? [] : available.slice(0, 100).map(row => row.i)">
          {{ selected.length ? '清空选择' : available.length > 100 ? '选前 100 节' : '全选可用课次' }}
        </button>
      </div>
      <div class="candidates" role="group" aria-label="选择本班课次">
        <label v-for="item in options" :key="item.i" :class="{ selected: picked.includes(item.i), invalid: item.issue }">
          <input type="checkbox" name="lessons" v-model="picked" :value="item.i" :disabled="!!item.issue || busy" />
          <span class="lesson"><b>{{ labels.get(item.row.chapterId) ?? '旧章节 ' + item.row.chapterId }}</b>
            <span class="stamp">{{ item.row.date }} {{ item.row.time }}<span v-if="item.row.room">　{{ item.row.room }}</span></span>
          </span>
          <span class="issue" v-if="item.issue">{{ item.issue }}</span>
          <span class="target" v-else-if="delaying && picked.includes(item.i) && validDelay">
            <el-icon aria-hidden="true"><ArrowRight /></el-icon>{{ item.next.date }} {{ item.next.time }}
          </span>
          <span v-else-if="delaying">保持原时间</span>
        </label>
      </div>
      <p v-if="stale" role="alert">课程或日程已变化，请关闭并重新核对。</p>
      <p v-else-if="error" role="alert">{{ error }}</p>
      <p v-else-if="!validDelay" role="alert">请输入 1 到 365 之间的整天数。</p>
      <p v-else-if="selected.length > 100" role="alert">单次最多可选 100 节，请分批核对。</p>
      <ReviewNotes v-else-if="plan" :plan="plan" />
      <p class="note">按教师账号核对相同开课时间。课时长度需另行核对。不会通知学生或更改作业截止时间和资料范围。</p>
    </div>
    <template #footer>
      <ElButton :disabled="busy" @click="open = false">取消</ElButton>
      <ElButton type="primary" :loading="busy"
        :disabled="stale || !validDelay || !selected.length || selected.length > 100 || !!plan?.conflicts.length"
        @click="submit">
        {{ checking ? '核对中…' : saving ? '正在保存…' : ready ? (delaying ? '确认顺延' : '确认导入') + ' ' + selected.length + ' 节' : '预览变更' }}
      </ElButton>
    </template>
  </ElDialog>
</template>

<style scoped>
.batch { display: grid; gap: 14px; line-height: 1.65; font-size: 14px; min-width: 0; color: var(--ink); overflow-wrap: anywhere; }
p { margin: 0; }
b { font-weight: 600; }
.controls, .days, .target { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; }
.controls { font-size: 13px; color: var(--muted); gap: 12px; }
.days { margin-right: auto; color: var(--ink); }
.days .el-input-number { width: 112px; }
.days :deep(.el-input__wrapper) { min-height: 34px; }
.controls button { color: var(--blue); border: 0; background: transparent; padding: 6px 0; }
.controls button:hover { color: var(--blue-dark); text-decoration: underline; }
.candidates { border: 1px solid var(--line); border-radius: 10px; overflow-y: auto; max-height: min(324px, 38dvh); overscroll-behavior: contain; }
.candidates label { display: grid; grid-template-columns: auto minmax(0, 1fr) auto; gap: 4px 12px; align-items: center; padding: 12px; cursor: pointer; color: var(--muted); font-size: 13px; content-visibility: auto; contain-intrinsic-size: 68px; }
.candidates label + label { border-top: 1px solid var(--line); }
.candidates label:hover { background: var(--wash); }
.candidates label.selected { background: var(--soft); }
.candidates label.invalid { cursor: default; }
.candidates input { margin: 0; width: 17px; height: 17px; accent-color: var(--blue); }
.lesson b { font-size: 14px; color: var(--ink); }
.stamp { display: block; overflow-wrap: anywhere; }
.target { color: var(--blue-dark); font-weight: 600; }
.issue { color: #78420a; }
.note { color: var(--muted); font-size: 13px; }
[role=alert] { color: #962c31; }
@media (max-width: 560px) {
  .candidates label { grid-template-columns: auto minmax(0, 1fr); padding: 10px; }
  .candidates label > span:last-child:not(.lesson) { grid-column: 2; }
  .controls { gap: 6px 12px; }
}
</style>
<style>
.schedule-batch.el-dialog { padding: clamp(16px, 3vw, 24px); margin-top: 5dvh; margin-bottom: 5dvh; max-height: 90dvh; display: flex; flex-direction: column; }
.schedule-batch .el-dialog__body { overflow-y: auto; overscroll-behavior: contain; }
.schedule-batch .el-dialog__footer { display: flex; justify-content: flex-end; gap: 10px; }
.schedule-batch .el-dialog__footer .el-button { margin: 0; }
</style>
