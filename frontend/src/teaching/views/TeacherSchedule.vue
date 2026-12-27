<script setup lang="ts">
import { ElDatePicker, ElInput, ElTimePicker } from 'element-plus'
import TeachingSelect from '../components/TeachingSelect.vue'
import { useTeachingContext } from '../navigation/context'
import { computed, inject, onMounted, onUnmounted, ref, watch } from 'vue'
import { ArrowRight, Collection, Share, User, Clock, Plus, CopyDocument, ArrowLeft, EditPen, CircleCheck, Warning, Files, Guide } from '@element-plus/icons-vue'
import { getAllClasses, classCourseName, type TeachingClass } from '../api/classes'
import { catalogOf, compareMaterials, dateKey, lessonDesign, loadPlanning, weekOf, type Lesson } from '../planning'
import { applySchedule, loadSchedule, previewSchedule, type SchedulePreview, type ScheduleState } from '../api/schedule'
import { localRows, sameLesson, saveLocal } from '../schedule/calendar'
import ScheduleBatch from '../schedule/ScheduleBatch.vue'
import ReviewNotes from '../schedule/ReviewNotes.vue'
import { isPython } from '../course'
import { useTeachingChanges } from '../flow/changes'
import FindButton from '../navigation/FindButton.vue'
import { useRoute, useRouter } from 'vue-router'
import { useUserStore } from '../../stores/user'

// Allow a tall picker to move past its trigger on short and landscape screens.
const pickerOptions = {
  modifiers: [{ name: 'preventOverflow', options: { padding: 10, altAxis: true, tether: false } }],
}
// Opening the time picker scrolls both wheels to the existing time. Ignore
// those initial scroll events so they cannot overwrite a keystroke or paste.
const timePickerOptions: InstanceType<typeof ElTimePicker>['$props']['popperOptions'] = {
  modifiers: [...pickerOptions.modifiers, {
    name: 'ignoreInitialScroll',
    enabled: true,
    phase: 'write',
    effect({ state }) {
      const panel = state.elements.popper
      const ignore = (event: Event) => event.stopPropagation()
      const detach = () => panel.removeEventListener('scroll', ignore, true)
      panel.addEventListener('scroll', ignore, true)
      const frame = requestAnimationFrame(detach)
      return () => {
        cancelAnimationFrame(frame)
        detach()
      }
    },
  }],
}
const loading = ref(true)
const failed = ref(false)
const classes = ref<TeachingClass[]>([])
const snapshot = ref<Awaited<ReturnType<typeof loadPlanning>>>()
const unavailable = ref(false)
const stale = ref(false)
async function load() {
  loading.value = true
  failed.value = stale.value = false
  try {
    const [owned, schedule] = await Promise.all([getAllClasses(), loadSchedule()])
    classes.value = owned
    browserRows.value = localRows(key.value)
    revision.value = schedule?.version
    lessons.value = schedule?.lessons ?? browserRows.value
    const requestedCourse = Number(route.query.courseId)
    const roomHint = route.query.classId ?? route.query.lessonClass
    const requested = roomHint != null ? Number(roomHint) :
      classes.value.find(c => c.courseId === requestedCourse && c.status === 'OPEN')?.id || requestedCourse
    const invalid = (route.query.courseId !== undefined && !(requestedCourse > 0)) ||
      (roomHint !== undefined && !(requested > 0))
    selectDay(day.value, requested)
    if (invalid || (requested && !classes.value.some(c => c.id === requested && (!requestedCourse || c.courseId === requestedCourse)))) {
      activeId.value = 0
      slot.value = undefined
    }
    if (activeId.value && route.query.catalogNodeId !== undefined) {
      const chapter = Number(route.query.catalogNodeId)
      focusId.value = Number.isSafeInteger(chapter) && chapter > 0 ? chapter : -1
      slot.value = today.value.find(l => l.classId === activeId.value && l.chapterId === focusId.value && l.time === route.query.time)
    }
  } catch {
    failed.value = true
  } finally {
    loading.value = false
  }
}
const route = useRoute()
const router = useRouter()
const teacher = useUserStore()
const topbar = inject<string>('teacherTopbar', '')
const choices = computed(() => classes.value.filter(c => c.id === c.courseId))
const activeId = ref(0)
const current = computed(() => classes.value.find(c => c.id === activeId.value))
const anchor = computed(() => choices.value.find(c => c.id === current.value?.courseId))
const roster = computed(() => classes.value.filter(c => c.courseId === anchor.value?.id))
const python = computed(() => anchor.value && isPython(classCourseName(anchor.value)))
const brief = computed(() => ({ path: '/teacher/workbench', query: {
  view: 'overview', date: day.value, catalogNodeId: focus.value?.id, time: slot.value?.time, classId: python.value ? current.value?.id : undefined, scope: python.value ? undefined : 'all', lessonClass: python.value ? undefined : current.value?.id,
} }))
const reading = ref(false)
watch([anchor, loading], async ([course, pending], _, onCleanup) => {
  let live = true
  onCleanup(() => { live = false })
  snapshot.value = undefined
  unavailable.value = false
  reading.value = false
  if (!course || pending) return
  reading.value = true
  try {
    const data = await loadPlanning(course.id, roster.value)
    if (live) snapshot.value = data
  } catch {
    if (live) unavailable.value = true
  } finally {
    if (live) reading.value = false
  }
})
useTeachingChanges(changes => {
  if (changes.has('classes') || changes.has('materials') || changes.has('graph')) stale.value = true
})
const chapters = computed(() => {
  const data = snapshot.value
  return anchor.value ? compareMaterials(anchor.value, roster.value, data?.graph ?? [], data?.files ?? [], data?.versions ?? []) : []
})
const slot = ref<Lesson>()
const focusId = ref(0)
const focus = computed(() => focusId.value ? chapters.value.find(c => c.id === focusId.value) : chapters.value[0])
const missingChapter = computed(() => !!focusId.value && !focus.value)
const todayKey = ref(dateKey(new Date()))
const trusted = computed(() => !!snapshot.value && !stale.value && !reading.value)
const toast = inject<(message: string) => void>('showTeacherToast')
function chooseChapter(id: number) {
  focusId.value = id
  slot.value = undefined
}
function switchRoom(id: number) {
  // Keep the chapter when comparing parallel classes, without borrowing a timed lesson.
  if (roster.value.some(c => c.id === id) && focus.value) {
    activeId.value = id
    slot.value = today.value.find(l => l.classId === id && l.chapterId === focus.value?.id)
  } else selectDay(day.value, id)
}
const allTopics = ref(false)
watch([activeId, focusId], () => { allTopics.value = false })
const coverage = computed(() => focus.value?.cells.find(c => c.id === activeId.value))
const design = computed(() => {
  if (!trusted.value || !python.value || !anchor.value || !snapshot.value || !coverage.value ||
      current.value?.status !== 'OPEN') return
  return lessonDesign(anchor.value.id, current.value.id, snapshot.value.graphVersion, coverage.value.rows.map(r => r.point.id))
})
const missing = computed(() => coverage.value?.missing ?? [])
const status = computed(() => {
  if (missingChapter.value) return '原章节已变更，请重新选择'
  if (current.value?.status !== 'OPEN') return '已归档，仅供查阅'
  if (reading.value) return '正在核对资料…'
  if (!trusted.value) return '资料范围待核对'
  const cell = coverage.value
  if (!focus.value) return '先在课程目录中添加章节'
  if (!cell?.rows.length) return '尚未关联知识点'
  if (cell.unknown) return '有旧资料需要核对'
  return missing.value.length ? missing.value.length + ' 个知识点缺资料' : '本节资料齐全'
})
function chapterProgress(c: typeof chapters.value[number]) {
  const cell = c.cells.find(r => r.id === activeId.value)
  if (!trusted.value || !cell || cell.archived) return ''
  if (cell.unknown) return '待核对'
  return cell.rows.length ? (cell.rows.length - cell.missing.length) + ' / ' + cell.rows.length : '待关联'
}
const context = computed(() => ({ courseId: anchor.value?.id, classId: current.value?.id, catalogNodeId: focus.value?.id }))
const compare = computed(() => ({ name: 'teacher-compare', query: context.value }))
const catalog = computed(() => ({ path: '/teacher/courses/' + anchor.value?.id + '/catalog',
  query: { classId: current.value?.id, catalogNodeId: focus.value?.id } }))

const chapterOptions = computed(() => chapters.value.map(c => ({ value: c.id, label: c.code ? c.code + '　' + c.titleBesideCode : c.title })))
const requestedDate = String(route.query.date || '')
const day = ref(/^\d{4}-\d{2}-\d{2}$/.test(requestedDate) && weekOf(requestedDate).includes(requestedDate)
  ? requestedDate : dateKey(new Date()))
const week = computed(() => weekOf(day.value))
const key = computed(() => 'courseweave:lessons:' + teacher.state.user?.id)
const revision = ref<number>()
const lessons = ref<Lesson[]>([])
const browserRows = ref<Lesson[]>([])
const local = computed(() => revision.value === undefined)
const batch = ref<'delay' | 'import'>()
const oldLessons = computed(() => browserRows.value.filter(row => row.classId === activeId.value))
const upcoming = computed(() => lessons.value.filter(row => row.classId === activeId.value && row.date >= day.value))
const labels = computed(() => new Map(chapters.value.map(ch => [ch.id, ch.title])))
const busy = ref(false)
const review = ref<SchedulePreview>()
const scheduledDates = computed(() => {
  const ids = new Set(classes.value.map(c => c.id))
  return new Set(lessons.value.filter(l => ids.has(l.classId)).map(l => l.date))
})
const lessonDay = (date: Date) => scheduledDates.value.has(dateKey(date)) ? 'has-lesson' : ''
const today = computed(() => lessons.value.filter(l => l.date === day.value && classes.value.some(c => c.id === l.classId))
  .sort((a,b) => a.time.localeCompare(b.time)))
const lessonName = (lesson: Lesson) => {
  const cls = classes.value.find(c => c.id === lesson.classId)
  const source = choices.value.find(c => c.id === cls?.courseId)
  return catalogOf(source).find(c => c.id === lesson.chapterId)?.title ?? '原章节已变更'
}
const editing = ref(false)
const removing = ref(false)
const original = ref<Lesson>()
const draft = ref<Lesson>({ date: '', time: '', classId: 0, chapterId: 0, room: '' })
const warning = ref('')
function selectDay(date: string, classId?: number) {
  if (!date || !weekOf(date).includes(date)) return
  day.value = date
  const next = classId ? today.value.find(l => l.classId === classId) : today.value[0]
  const keep = !classId && !slot.value && !!current.value
  if (next) return selectLesson(next)
  slot.value = undefined
  activeId.value = classes.value.find(c => c.id === classId)?.id ?? current.value?.id
    ?? classes.value.find(c => c.status === 'OPEN')?.id ?? classes.value[0]?.id ?? 0
  if (!keep) focusId.value = 0
}
function selectLesson(lesson: Lesson) {
  activeId.value = lesson.classId
  slot.value = lesson
  focusId.value = lesson.chapterId
}
function selectCourse(id: number) {
  selectDay(day.value, classes.value.find(c => c.courseId === id && c.status === 'OPEN')?.id ?? id)
}
function shiftWeek(offset: number) {
  const d = new Date(day.value + 'T12:00:00')
  d.setDate(d.getDate() + offset)
  selectDay(dateKey(d))
}
function openEditor(existing?: Lesson, remove = false) {
  original.value = existing
  removing.value = remove
  draft.value = existing ? { ...existing } : {
    date: day.value, time: '08:30', classId: activeId.value, chapterId: focus.value?.id ?? 0, room: '',
  }
  warning.value = ''
  review.value = undefined
  editing.value = true
}
watch(draft, () => { review.value = undefined; warning.value = '' }, { deep: true, flush: 'sync' })

function accept(state: ScheduleState) {
  lessons.value = state.lessons
  revision.value = state.version
  try {
    // Notify sibling tabs without copying lesson content, teacher IDs from other sessions or credentials.
    localStorage.setItem(key.value + ':revision', String(state.version))
  } catch { /* Cross-tab notices are optional. The server enforces the version. */ }
}

function afterBatch(state: ScheduleState, first: Lesson, count: number) {
  accept(state)
  day.value = first.date
  selectLesson(first)
  toast?.((batch.value === 'import' ? '已导入 ' : '已顺延 ') + count + ' 节课')
}

async function save(remove = false) {
  if (busy.value) return
  const entry = { ...draft.value }
  if (!teacher.state.user || !current.value || !anchor.value || entry.classId !== current.value.id || stale.value) {
    warning.value = '课程或班级已变化，请重新核对后再试。'
    return
  }
  if (!remove && (!entry.date || !weekOf(entry.date).includes(entry.date) || !/^([01]\d|2[0-3]):[0-5]\d$/.test(entry.time))) {
    warning.value = '请填写有效的日期和开始时间。'
    return
  }
  if (!remove && (current.value.status !== 'OPEN' || !chapters.value.some(c => c.id === entry.chapterId))) {
    warning.value = '班级或章节已变化，请刷新后重新选择。'
    return
  }
  const before = original.value
  if (!remove && before && sameLesson(before, entry)) {
    editing.value = false
    return
  }
  const change = { before: before ?? null, after: remove ? null : entry }
  warning.value = ''
  busy.value = true
  try {
    if (revision.value === undefined) {
      browserRows.value = saveLocal(key.value, change, new Set(classes.value.map(c => c.id)))
      lessons.value = browserRows.value
    } else {
      const request = { courseId: anchor.value.id, classId: entry.classId, version: revision.value, changes: [change] }
      const plan = review.value ?? await previewSchedule(request)
      if (stale.value || !sameLesson(entry, draft.value)) {
        warning.value = '日程或输入已变化，请重新核对。'
        return
      }
      if (plan.conflicts.length || (plan.cautionCount && !review.value)) {
        review.value = plan
        return
      }
      accept(await applySchedule(request, plan.fingerprint))
    }
    editing.value = false
    toast?.((remove ? '已移除课次' : before ? '课次已更新' : '课次已保存') + (local.value ? '（仅本机）' : '（教师账号）'))
    if (remove) selectDay(day.value, activeId.value)
    else { day.value = entry.date; selectLesson(entry) }
  } catch (e) {
    review.value = undefined
    warning.value = e instanceof Error && !('isAxiosError' in e) ? e.message : '未收到保存回执，请关闭并刷新日程后核对。'
  } finally { busy.value = false }
}
watch([day, activeId, focusId, slot], () => {
  if (loading.value || !current.value || route.name !== 'teacher-workbench') return
  void router.replace({ query: { view: 'schedule', courseId: anchor.value?.id, date: day.value,
    classId: python.value ? activeId.value : undefined, lessonClass: python.value ? undefined : activeId.value,
    catalogNodeId: focusId.value || focus.value?.id, time: slot.value?.time } })
})
function refreshSchedule(event: StorageEvent) {
  if (event.key === key.value + ':revision' && revision.value !== undefined && Number(event.newValue) > revision.value) {
    stale.value = true
  }
  if (event.key !== key.value) return
  browserRows.value = localRows(key.value)
  if (!local.value) {
    if (batch.value === 'import') stale.value = true
    return
  }
  lessons.value = browserRows.value
  const prior = slot.value
  if (prior && !today.value.some(l => sameLesson(l, prior))) selectDay(day.value, activeId.value)
}
onMounted(() => {
  window.addEventListener('storage', refreshSchedule)
  void load()
})
onUnmounted(() => window.removeEventListener('storage', refreshSchedule))
useTeachingContext(() => current.value && anchor.value && !loading.value ? {
  courseId: anchor.value.id, python: !!python.value, classId: current.value.id, catalogNodeId: focus.value?.id,
  date: day.value, time: slot.value?.time,
} : undefined)
</script>

<template>
  <div class="overview" v-loading="loading">
    <el-result v-if="failed" icon="warning" title="教学日程加载失败">
      <template #extra><el-button @click="load">重新加载</el-button></template>
    </el-result>
    <template v-else-if="!loading">
      <Teleport v-if="topbar" :to="topbar">
        <div class="context" v-if="anchor && current">
          <TeachingSelect label="选择课程" :model-value="anchor.id" @change="selectCourse"
            :options="choices.map(c => ({ value: c.id, label: classCourseName(c) }))" />
          <TeachingSelect label="选择教学班" :model-value="activeId" @change="switchRoom"
            :options="roster.map(c => ({ value: c.id, label: c.className + (c.status === 'OPEN' ? '' : ' · 已归档') }))" />
        </div>
        <span v-else>教师工作台</span>
      </Teleport>
      <header>
        <div class="title">
          <h1 class="page-title">教学日程</h1>
          <FindButton :ordinary="!python" :course-id="anchor?.id" :class-id="current?.status === 'OPEN' ? current.id : undefined" />
          <RouterLink class="brief" :to="brief">课程概览 <el-icon><ArrowRight /></el-icon></RouterLink>
        </div>
        <div class="date">
          <ElDatePicker type="date" aria-label="选择日期" :model-value="day" :editable="false"
            value-format="YYYY-MM-DD" format="M 月 D 日，ddd" placement="bottom-end" :fallback-placements="['top-end', 'bottom-start']" :clearable="false" :cell-class-name="lessonDay"
            :popper-options="pickerOptions" :show-arrow="false" popper-class="teaching-calendar" @update:model-value="selectDay($event)" />
        </div>
      </header>
      <div class="refresh" role="status" v-if="stale || unavailable">
        {{ stale ? '其他页面更新了日程或课程数据。' : '未能核对图谱或资料的发布范围。' }}
        <button @click="load">重新核对</button>
      </div>
      <div class="cols" v-if="current && anchor">
        <div>
          <div class="cover" :class="{ selectable: chapters.length }">
            <div class="eyeline"><el-icon><Clock /></el-icon>
              {{ slot ? slot.time + (slot.room ? '　·　' + slot.room : '') : (current.semester || '课程目录') + '　·　自由备课' }}
            </div>
            <h2 :key="focus?.id" aria-live="polite">{{ missingChapter ? '原章节已变更' : focus?.title || classCourseName(anchor) }}</h2>
            <p>{{ focus?.code && (!slot || slot.chapterId === focus.id) ? '第 ' + focus.code + ' ' + (focus.parentId ? '节' : '章') + '　/　' : '' }}{{ current.className }}</p>
            <TeachingSelect v-if="chapters.length" class="compact-chapter" label="选择备课章节" placeholder="请选择章节"
              :model-value="focus?.id" :options="chapterOptions" @change="chooseChapter" />
            <div class="actions">
              <RouterLink v-if="design" :to="design" title="选择本节知识点，带入本班教学设计"><el-icon><EditPen /></el-icon>按本节备课</RouterLink>
              <RouterLink v-else :to="catalog"><el-icon><EditPen /></el-icon>{{ current.status !== 'OPEN' ? '查看目录' : focus ? '进入备课' : '编排目录' }}</RouterLink>
              <RouterLink :to="compare"><el-icon><CopyDocument /></el-icon>班级对照</RouterLink>
            </div>
          </div>
          <section class="panel reading" aria-label="本节资料">
            <h2>本节资料 <RouterLink :to="compare">核对各班资料 <el-icon><ArrowRight /></el-icon></RouterLink></h2>
            <div class="summary" role="status">
              <el-icon v-if="trusted && coverage?.rows.length && !missing.length && !coverage.unknown && !coverage.archived" class="ok"><CircleCheck /></el-icon>
              <el-icon v-else><Files /></el-icon>
              <b>{{ status }}</b>
              <span v-if="trusted && coverage?.rows.length && !coverage.archived && !coverage.unknown">{{ coverage.rows.length - missing.length }} / {{ coverage.rows.length }} 已关联资料</span>
            </div>
            <div v-if="trusted && coverage?.rows.length && !coverage.archived" class="topics" :class="{ compact: coverage.rows.length > 4 }">
              <RouterLink v-for="row in allTopics ? coverage.rows : coverage.rows.slice(0,4)" :key="row.point.id"
                :aria-label="row.point.nodeName + (row.files.length ? '，有 ' + row.files.length + ' 份资料' : coverage.unknown ? '，待核对' : '，去补充资料')"
                :class="{ gap: !row.files.length }" :to="{ ...compare, query: { ...context, nodeId: row.point.id } }">
                <el-icon><CircleCheck v-if="row.files.length"/><Warning v-else /></el-icon>
                <span>{{ row.point.nodeName }}</span>
                <small v-if="row.files.length || coverage.rows.length <= 4">{{ row.files.length ? row.files.length + ' 份' : coverage.unknown ? '核对' : '去补充' }}</small>
              </RouterLink>
              <button v-if="coverage.rows.length > 4" :aria-expanded="allTopics" @click="allTopics = !allTopics">
                {{ allTopics ? '收起' : '其余 ' + (coverage.rows.length - 4) + ' 项' }} <el-icon><ArrowRight /></el-icon>
              </button>
            </div>
            <RouterLink v-else-if="trusted && current.status === 'OPEN'" :to="catalog" class="setup">
              {{ focus ? '去目录关联知识点' : '打开课程目录' }} <el-icon><ArrowRight /></el-icon>
            </RouterLink>
          </section>
          <section class="panel quick">
            <h2>备课工具</h2>
            <div class="tools">
              <RouterLink v-if="python && current.status === 'OPEN'" class="task" :to="{ path: '/teacher/studio', query: { classId: current.id } }">
                <el-icon><EditPen /></el-icon><span><b>教学设计</b><small>教案、观察与复测</small></span>
              </RouterLink>
              <RouterLink v-if="python && current.status === 'OPEN'" class="task" :to="{ path: '/teacher/planner', query: { classId: current.id } }">
                <el-icon><Guide /></el-icon><span><b>路径规划</b><small>从先修关系排课时</small></span>
              </RouterLink>
              <RouterLink class="task" :to="{ name: 'teacher-knowledge-graph', query: { courseId: anchor.id, classId: python && current.status === 'OPEN' ? current.id : undefined, lessonClass: !python ? current.id : undefined } }">
                <el-icon><Share /></el-icon><span><b>知识图谱</b><small>{{ trusted && snapshot ? snapshot.graph.filter(n => n.status === 'CONFIRMED').length + ' 个已确认节点' : '梳理先修关系' }}</small></span>
              </RouterLink>
              <RouterLink class="task" :to="{ name: 'teacher-students', query: { classId: current.id } }">
                <el-icon><User /></el-icon><span><b>课堂名单</b><small>{{ current.studentCount == null ? '人数待核对' : '本班 ' + current.studentCount + ' 人' }}</small></span>
              </RouterLink>
            </div>
          </section>
        </div>
        <div>
          <div class="panel">
            <h2>本周课次
              <span class="month"><button v-if="todayKey !== day" class="today" @click="selectDay(todayKey)">今天</button><button aria-label="上一周" @click="shiftWeek(-7)"><el-icon><ArrowLeft /></el-icon></button>
                {{ day.slice(0,4) }} 年 {{ Number(day.slice(5,7)) }} 月
                <button aria-label="下一周" @click="shiftWeek(7)"><el-icon><ArrowRight /></el-icon></button></span>
            </h2>
            <div class="week">
              <button v-for="(d,i) in week" :key="d" :aria-current="d === todayKey ? 'date' : undefined" :aria-label="d"  :aria-pressed="day === d" @click="selectDay(d)">
                {{ '一二三四五六日'[i] }}<strong>{{ Number(d.slice(-2)) }}</strong>
                <i v-if="lessons.some(l => l.date === d && classes.some(c => c.id === l.classId))" />
              </button>
            </div>
            <div class="local-note" v-if="local" role="status">账号日程暂不可用，仅显示和修改此浏览器的课次。<button @click="load">重新连接</button></div>
            <p v-if="!today.length">{{ local ? '本机当天没有课次' : '当天没有课次' }}，可直接选章节备课。</p>
            <div class="slot" v-for="lesson in today" :key="lesson.time + '-' + lesson.classId">
              <button @click="selectLesson(lesson)" :aria-pressed="slot?.time === lesson.time && slot?.classId === lesson.classId">
                {{ lesson.time }} <b>{{ classes.find(c => c.id === lesson.classId)?.className }}<small>{{ lessonName(lesson) }}</small></b>
              </button>
              <button v-if="lesson.classId === activeId && current.status === 'OPEN'" @click="openEditor(lesson)">编辑</button>
              <button v-if="lesson.classId === activeId" @click="openEditor(lesson,true)">移除</button>
            </div>
            <div class="plan">
              <button v-if="focus && current.status === 'OPEN'" @click="openEditor()"><el-icon><Plus /></el-icon>安排课次</button>
              <RouterLink v-else :to="catalog">查看课程目录</RouterLink>
              <button v-if="!local && upcoming.length && current.status === 'OPEN'" @click="batch = 'delay'">顺延本班课次</button>
              <button v-if="!local && oldLessons.length && current.status === 'OPEN'" @click="batch = 'import'">本机记录（{{ oldLessons.length }}）</button>
              <small v-if="local">仅保存在本机浏览器</small>
              <button v-else class="reload" @click="load" title="重新读取教师账号的全部日程">刷新日程</button>
            </div>
          </div>
          <div class="panel">
            <h2>课程目录 <RouterLink :to="catalog">编辑目录</RouterLink></h2>
            <p v-if="!chapters.length">添加章节后即可安排课次。</p>
            <div class="chapter-label" v-if="trusted && chapters.length && current.status === 'OPEN'">授课内容<span>已配资料 / 关联知识点</span></div>
            <div class="chapters">
              <button v-for="c in chapters" :key="c.id" :class="{ sub: c.parentId }" :aria-pressed="focus?.id === c.id"
                @click="chooseChapter(c.id)"><span>{{ c.code }}</span><b>{{ c.titleBesideCode }}</b><small :aria-label="'资料覆盖 ' + chapterProgress(c)">{{ chapterProgress(c) }}</small></button>
            </div>
          </div>
        </div>
      </div>
      <el-empty v-else-if="choices.length" description="原教学班已不可用，请重新选择。">
        <TeachingSelect label="重新选择教学班" placeholder="选择教学班" @change="selectDay(day, $event)"
          :options="classes.map(c => ({ value: c.id, label: classCourseName(c) + ' · ' + c.className }))" />
      </el-empty>
      <section v-else class="panel welcome">
        <el-icon><Collection /></el-icon>
        <h2>开设第一门课程</h2>
        <p>先填写课程信息和首个教学班。之后可以继续添加班级，共用一份课程目录和知识图谱。</p>
        <el-button type="primary" @click="router.push('/teacher/courses?action=create')">开设课程</el-button>
        <ol><li>编排章节，或从大纲导入</li><li>核对知识点和先修关系</li><li>上传讲义，选择开放班级</li></ol>
      </section>
      <ScheduleBatch v-if="batch && current && anchor && revision !== undefined" :mode="batch"
        :course-id="anchor.id" :class-id="activeId" :class-name="current.className" :version="revision" :from="day"
        :rows="batch === 'import' ? oldLessons : upcoming" :scheduled="lessons" :labels="labels"
        :stale="stale" @applied="afterBatch" @close="batch = undefined" />
      <el-dialog v-model="editing" :close-on-press-escape="!busy" :show-close="!busy" :title="removing ? '移除课次' : original ? '编辑课次' : '安排课次'" class="lesson-dialog" width="470px" :close-on-click-modal="false">
        <p>{{ current?.className }} · {{ local ? '仅保存在本机浏览器' : '保存至教师账号' }}，不会通知学生。</p>
        <form v-if="!removing" @submit.prevent="save()" class="lesson-form">
          <div class="field">
            <span>章节</span>
            <TeachingSelect label="章节" :disabled="busy" v-model="draft.chapterId" :options="chapterOptions" />
          </div>
          <div class="field">
            <span>日期</span>
            <ElDatePicker v-model="draft.date" :disabled="busy" aria-label="课次日期" type="date" :clearable="false"
              value-format="YYYY-MM-DD" format="YYYY-MM-DD" :popper-options="pickerOptions" :show-arrow="false" popper-class="teaching-calendar" />
          </div>
          <div class="field">
            <span>开始时间</span>
            <ElTimePicker v-model="draft.time" :disabled="busy" aria-label="开始时间" :clearable="false"
              format="HH:mm" value-format="HH:mm" :popper-options="timePickerOptions" :show-arrow="false" popper-class="teaching-time" />
          </div>
          <div class="field">
            <span>教室</span>
            <ElInput v-model.trim="draft.room" :disabled="busy" aria-label="教室" name="room" autocomplete="off" maxlength="40" placeholder="选填" />
          </div>
          <ReviewNotes v-if="review" :plan="review" />
          <p role="alert" v-if="warning">{{ warning }}</p>
          <div class="lesson-actions">
            <el-button :disabled="busy" @click="editing = false">取消</el-button>
            <el-button type="primary" native-type="submit" :loading="busy" :disabled="!!review?.conflicts.length">{{ review?.cautionCount ? '核对后保存' : '保存课次' }}</el-button>
          </div>
        </form>
        <template v-else>
          <p>确定移除 {{ draft.date }} {{ draft.time }} 的课次吗？</p>
          <ReviewNotes v-if="review" :plan="review" />
          <p role="alert" v-if="warning">{{ warning }}</p>
          <div class="lesson-actions">
            <el-button :disabled="busy" @click="editing = false">取消</el-button>
            <el-button type="danger" :loading="busy" @click="save(true)">{{ review?.cautionCount ? '核对后移除' : '确认移除' }}</el-button>
          </div>
        </template>
      </el-dialog>
    </template>
  </div>
</template>

<style scoped>
.overview { padding: var(--page-pad); min-height: 300px; overflow-wrap: anywhere; }
header, .title { flex-wrap: wrap; }
.title .brief { margin-left: 6px; gap: 3px; }
.refresh { padding: 12px; background: #fff6e7; color: #814a12; margin-top: 16px; border-radius: 8px; }
header, .title, .refresh, h2, .context, .plan, .slot, .task, .month, .date, .actions, a, button, .eyeline {
  display: flex; align-items: center; gap: 9px;
}
header, h2, .plan, .slot { justify-content: space-between; }
button:where(:not(.el-button)), a { color: var(--blue); font-size: 13px; text-decoration: none; border: 0; background: none; padding: 0; cursor: pointer; }
button:where(:not(.el-button)):hover, a:hover { color: var(--blue-dark); text-decoration: underline; }
.context { min-width: 0; gap: 12px; max-width: 100%; }
.context .teaching-select:first-child { --picker-width: 276px; flex: 0 1 276px; }
.context .teaching-select:last-child { --picker-width: 192px; flex: 0 1 192px; }
.context :deep(.el-select__placeholder) { color: var(--ink); font-weight: 600; }
.date :deep(.el-date-editor.el-input) { width: 179px; }
.date :deep(.el-input__wrapper), .lesson-form :deep(.el-input__wrapper) {
  border-radius: 8px; padding: 3px 12px; min-height: 38px; box-shadow: inset 0 0 0 1px #bdceec;
}
.date :deep(.el-input__wrapper:hover), .lesson-form :deep(.el-input__wrapper:hover) { box-shadow: inset 0 0 0 1px #829ede; }
.date :deep(.el-input__inner) { color: var(--ink); cursor: pointer; font-weight: 600; }
.date :deep(.el-input__icon), .lesson-form :deep(.el-input__icon) { color: #59729c; font-size: 16px; }
h1, h2, p { margin: 0; }
h2 { font-size: 18px; font-weight: 600; margin-bottom: 12px; }
h2 a { font-weight: 500; }
small, .month, p { font-size: 13px; font-weight: 400; color: var(--muted); line-height: 1.65; }
.cols { display: grid; grid-template-columns: minmax(0, 1.62fr) minmax(330px, 1fr); align-items: start; gap: 22px; margin-top: 20px; }
.cols > * { min-width: 0; }
.cover, .panel { border-radius: 13px; }
.cover { padding: 25px 5%; color: white; background: var(--blue) url(/tables.svg) no-repeat 98% center / 43% auto; }
.cover h2 { font-size: clamp(24px,2.1vw,33px); margin: 15px 0 3px; max-width: 56%; line-height: 1.4; }
.cover p, .eyeline { color: #edf3ff; font-size: 14px; max-width: 53%; }
.actions { margin-top: 22px; flex-wrap: wrap; }
.actions a { padding: 10px 16px; color: white; border-radius: 7px; font-size: 14px; border: 1px solid #ffffff80; font-weight: 600; }
.actions a:first-child { color: var(--blue); background: white; }
.actions a:hover { background: var(--soft); color: var(--blue-dark); text-decoration: none; }
.panel { padding: 22px 24px 14px; background: white; border: 1px solid var(--line); }
 .panel + .panel, .cover + .panel { margin-top: 20px; }
.panel p { margin: 18px 0; }
.task { font-size: 14px; color: var(--ink); padding: 12px; gap: 12px; border-radius: 9px; }
.plan { border-top: 1px solid var(--line); }
.task span { flex: 1; min-width: 0; }
.task:hover { color: var(--blue); text-decoration: none; }
.task b { font-weight: 600; }
.task small, .slot small { display: block; margin-top: 4px; }
.task > .el-icon:first-child { color: var(--blue); background: var(--soft); padding: 9px; font-size: 18px; border-radius: 9px; box-sizing: content-box; }
em { color: #8b4d11; font-size: 12px; font-style: normal; background: #fff3db; border-radius: 5px; padding: 4px 7px; }
.week { display: grid; grid-template-columns: repeat(7,1fr); margin: 14px 0; }
.week button { position: relative; flex-direction: column; padding: 8px 0 13px; font-size: 13px; border-radius: 7px; color: var(--muted); gap: 5px; }
.week button:hover, .chapters button:hover { text-decoration: none; background: var(--soft); }
.week strong { font-size: 16px; color: var(--ink); }
.week button[aria-pressed=true] { color: white; background: var(--blue); }
.week button[aria-pressed=true] strong { color: white; }
.week i { position: absolute; bottom: 5px; width: 4px; height: 4px; border-radius: 50%; background: currentColor; }
.month button { padding: 5px; color: var(--muted); }
.plan { padding: 10px 0 0; flex-wrap: wrap; gap: 3px 14px; }
.plan button { min-height: 34px; }
.plan .reload { color: var(--muted); margin-left: auto; }
.local-note { padding: 10px 12px; margin-bottom: 14px; font-size: 13px; color: #78420a; background: #fff6e7; border-radius: 8px; line-height: 1.7; }
.local-note button { display: inline-flex; }
.lesson-dialog [role=alert] { color: #962c31; }
.slot { padding-bottom: 14px; }
.slot b { border-left: 3px solid var(--line); padding-left: 12px; text-align: left; }
.slot button[aria-pressed=false] { color: var(--muted); }
.slot button[aria-pressed=true] b { border-color: var(--blue); }
.chapters { max-height: 268px; overflow: auto; scrollbar-width: thin; }
.chapters button { width: 100%; text-align: left; padding: 11px 12px; font-size: 14px; color: var(--ink); border-radius: 7px; }
.chapters .sub { padding-left: 32px; font-size: 13px; color: var(--muted); }
.chapters button[aria-pressed=true] { color: var(--blue); background: var(--soft); font-weight: 600; }
.lesson-form { margin-top: 22px; display: grid; gap: 16px; }
.lesson-form .field { display: grid; grid-template-columns: 72px minmax(0,1fr); gap: 10px; align-items: center; }
.lesson-form .field > span { font-weight: 500; color: var(--ink); }
.lesson-form .field :deep(.el-date-editor), .lesson-form .field .teaching-select { width: 100%; min-width: 0; }
.lesson-actions { display: flex; gap: 12px; justify-content: flex-end; margin-top: 6px; flex-wrap: wrap; }
.lesson-actions .el-button { margin: 0; min-height: 38px; }
.teaching-select.compact-chapter { display: none; }
.summary, .topics, .topics a, .chapter-label { display: flex; align-items: center; gap: 8px; }
.summary { flex-wrap: wrap; padding: 4px 0; }
.summary b { font-weight: 500; }
.summary .el-icon { font-size: 18px; color: var(--blue); }
.summary .ok { color: #187962; }
.summary span, .chapter-label { margin-left: auto; font-size: 13px; color: var(--muted); }
.topics { margin: 14px 0 5px; flex-wrap: wrap; padding: 4px; margin-inline: -4px; }
.topics a { padding: 8px 12px; border-radius: 7px; color: #136650; background: #edf8f4; border: 1px solid #cceadd; font-size: 14px; max-width: 100%; }
.topics .gap { color: #8a4a0c; background: #fff7e8; border-color: #f3d9a9; }
.topics .gap span { overflow-wrap: anywhere; }
.topics.compact .gap { background: #fff; color: var(--ink); border-color: var(--line); }
.topics.compact .gap .el-icon { color: #a25c13; }
.topics button { padding: 10px 7px; gap: 4px; }
.topics button i { transform: rotate(90deg); }
.topics button[aria-expanded=true] i { transform: rotate(-90deg); }
.topics small { color: inherit; border-left: 1px solid #17254426; padding-left: 9px; white-space: nowrap; }
.topics a:hover, .task:hover { text-decoration: none; background: var(--soft); color: var(--blue); border-color: #bdcff8; }
.setup { padding: 12px 0 6px; }
.tools { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); margin: 0 -10px; gap: 4px; }
.quick h2 { margin-bottom: 6px; }
.chapter-label { justify-content: space-between; padding: 4px 10px 10px; border-bottom: 1px solid var(--line); margin-bottom: 6px; }
.chapters button b { font-weight: inherit; flex: 1; }
.chapters button small { white-space: nowrap; color: inherit; }
.chapters button:focus-visible, .topics a:focus-visible { outline-offset: -3px; }
.chapters button span { color: var(--muted); min-width: 16px; }
.week [aria-current=date][aria-pressed=false] strong, .month .today { color: var(--blue); }
.slot button:first-child { flex: 1; }
.slot button:not(:first-child) { padding: 6px 4px; flex-shrink: 0; }
.welcome { max-width: 730px; margin: 40px auto; padding: clamp(20px,5vw,56px); }
.welcome > i { font-size: 32px; color: var(--blue); margin-bottom: 18px; }
.welcome h2 { font-size: 24px; }
.welcome p, .welcome ol { font-size: 15px; line-height: 1.8; }
.welcome ol { border-top: 1px solid var(--line); padding: 18px 0 0 21px; margin: 26px 0 0; color: var(--muted); }
@media (prefers-reduced-motion: no-preference) {
  .cover h2 { animation: focus-in .17s ease-out; }
  .week button, .week strong, .chapters button, .topics a, .task, .actions a { transition: background-color .14s, color .12s, transform .12s; }
  .actions a:active, .topics a:active, .week button:active { transform: scale(.975); }
  @keyframes focus-in { from { opacity: .5; transform: translateY(3px); } }
}
@container (max-width: 980px) {
  .cols { grid-template-columns: minmax(0, 1fr) minmax(294px, .78fr); gap: 14px; }
  .panel { padding: 18px 16px 12px; }
  .cover { background-size: 43%; }
  .cover h2 { max-width: 64%; }
}
@container (max-width: 785px) {
  .cols { grid-template-columns: minmax(0,1fr); }
  .cover { padding: 22px; }
  .cover h2 { font-size: 23px; max-width: 65%; }
  .cover p, .eyeline { font-size: 13px; max-width: 68%; }
  .cover { background-size: 38%; background-position: 104% 46%; }
  .actions a { padding: 9px 12px; }
  .date { margin-left: auto; }
}
@container (max-width: 785px) {
  .teaching-select.compact-chapter { display: block; margin-top: 15px; width: 65%; }
  .compact-chapter :deep(.el-select__wrapper) { background-color: #163f9f; box-shadow: inset 0 0 0 1px #ffffff99; }
  .compact-chapter :deep(.el-select__wrapper:focus-within) { outline-color: white; }
  .compact-chapter :deep(:is(.el-select__placeholder, .el-select__caret, input, .el-select__prefix)) { color: white; }
  .cols { margin-top: 14px; }
  .cover.selectable h2 { display: none; }
  .cover p { margin-top: 6px; }
  .actions { margin-top: 16px; }
}
@container (max-width: 540px) {
  .summary span { width: 100%; margin-left: 26px; }
  .chapter-label { font-size: 12px; }
  .task { padding: 8px; align-items: start; gap: 8px; }
  .task > .el-icon:first-child { padding: 5px; }
  .tools small { font-size: 12px; }
  .month { gap: 4px; }
  .month button { padding: 7px 4px; }
}
@media (max-width: 620px) {
  .title .brief { margin-left: 0; }
  .context { gap: 8px; }
  .context .teaching-select:first-child, .context .teaching-select:last-child { flex: 1 1 50%; }
  .context :deep(.el-select__wrapper) { padding-inline: 8px; font-size: 13px; }
  .topics.compact a { padding-inline: 9px; }
  .lesson-form .field { grid-template-columns: minmax(0,1fr); gap: 6px; }
  .lesson-form { gap: 13px; }
  .lesson-actions .el-button { flex: 1; }
}
@media (max-width: 370px) {
  .title { width: 100%; }
  .title .brief { margin-left: auto; }
}
</style>

<style>
.lesson-dialog.el-dialog { padding: clamp(16px, 3vw, 24px); margin-top: min(13vh, 112px); }
.lesson-dialog .el-dialog__header { padding-bottom: 12px; }
@media (max-height: 650px) { .lesson-dialog.el-dialog { margin-top: 4vh; } }
</style>
