<script setup lang="ts">
import { computed, inject, onMounted, onUnmounted, ref, watch } from 'vue'
import { ArrowRight, Collection, Share, User, Calendar, Clock, Plus, CopyDocument, ArrowLeft, EditPen } from '@element-plus/icons-vue'
import { getAllClasses, classCourseName, type TeachingClass } from '../api/classes'
import { catalogOf, compareMaterials, dateKey, loadPlanning, readLessons, weekOf, type Lesson } from '../planning'
import { isPython } from '../course'
import { useTeachingChanges } from '../flow/changes'
import FindButton from '../navigation/FindButton.vue'
import { useRoute, useRouter } from 'vue-router'
import { useUserStore } from '../../stores/user'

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
    classes.value = await getAllClasses()
    const requested = Number(route.query.classId ?? route.query.lessonClass)
    selectDay(day.value, requested)
    if (requested && !classes.value.some(c => c.id === requested)) {
      activeId.value = 0
      slot.value = undefined
    }
    if (Number(route.query.catalogNodeId)) {
      focusId.value = Number(route.query.catalogNodeId)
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
  view: 'overview', classId: python.value ? current.value?.id : undefined, scope: python.value ? undefined : 'all', lessonClass: python.value ? undefined : current.value?.id,
} }))
const reading = ref(false)
watch([anchor, loading], async ([course, pending], _, onCleanup) => {
  let live = true
  onCleanup(() => { live = false })
  snapshot.value = undefined
  unavailable.value = false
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
const focus = computed(() => chapters.value.find(c => c.id === focusId.value) ?? (slot.value ? undefined : chapters.value[0]))
const coverage = computed(() => focus.value?.cells.find(c => c.id === activeId.value))
const taskTitle = computed(() => {
  const cell = coverage.value
  if (reading.value) return '正在核对资料…'
  if (current.value?.status !== 'OPEN') return '查看归档资料'
  if (!snapshot.value || stale.value) return '核对章节资料'
  if (!cell?.rows.length) return '整理章节知识点'
  if (cell.unknown) return '核对旧资料关联'
  return cell.missing.length ? '补充' + cell.missing[0]?.nodeName + '资料' : '查看本节资料'
})
const context = computed(() => ({ courseId: anchor.value?.id, classId: current.value?.id, catalogNodeId: focus.value?.id }))
const compare = computed(() => ({ name: 'teacher-compare', query: context.value }))
const catalog = computed(() => ({ path: '/teacher/courses/' + anchor.value?.id + '/catalog',
  query: { classId: current.value?.id, catalogNodeId: focus.value?.id } }))

const requestedDate = String(route.query.date || '')
const day = ref(/^\d{4}-\d{2}-\d{2}$/.test(requestedDate) && weekOf(requestedDate).includes(requestedDate)
  ? requestedDate : dateKey(new Date()))
const week = computed(() => weekOf(day.value))
const key = computed(() => 'courseweave:lessons:' + teacher.state.user?.id)
const lessons = ref<Lesson[]>(readLessons(key.value))
const today = computed(() => lessons.value.filter(l => l.date === day.value && classes.value.some(c => c.id === l.classId))
  .sort((a,b) => a.time.localeCompare(b.time)))
const lessonName = (lesson: Lesson) => {
  const cls = classes.value.find(c => c.id === lesson.classId)
  const source = choices.value.find(c => c.id === cls?.courseId)
  return catalogOf(source).find(c => c.id === lesson.chapterId)?.title ?? '原章节已变更'
}
const editing = ref(false)
const removing = ref(false)
const draft = ref<Lesson>({ date: '', time: '', classId: 0, chapterId: 0, room: '' })
const warning = ref('')
function selectDay(date: string, classId?: number) {
  if (!date || !weekOf(date).includes(date)) return
  day.value = date
  const next = classId ? today.value.find(l => l.classId === classId) : today.value[0]
  if (next) return selectLesson(next)
  slot.value = undefined
  activeId.value = classes.value.find(c => c.id === classId)?.id ?? current.value?.id
    ?? classes.value.find(c => c.status === 'OPEN')?.id ?? classes.value[0]?.id ?? 0
  focusId.value = 0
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
function openEditor(existing?: Lesson) {
  removing.value = !!existing
  draft.value = existing ? { ...existing } : {
    date: day.value, time: '08:30', classId: activeId.value, chapterId: focus.value?.id ?? 0, room: '',
  }
  warning.value = ''
  editing.value = true
}
function save(remove = false) {
  const entry = draft.value
  if (!teacher.state.user || !current.value || entry.classId !== current.value.id) return
  if (!remove && (current.value.status !== 'OPEN' || !chapters.value.some(c => c.id === entry.chapterId))) {
    warning.value = '班级或章节已变化，请刷新后重新选择。'
    return
  }
  const all = readLessons(key.value)
  const same = (l: Lesson) => l.date === entry.date && l.time === entry.time && l.classId === entry.classId
  if (!remove && all.some(same)) {
    warning.value = '本班在这个时间已有课次，请选择其他时间。'
    return
  }
  const result = remove ? all.filter(l => !same(l)) : [...all, { ...entry }]
  try {
    localStorage.setItem(key.value, JSON.stringify(result))
    lessons.value = result
    editing.value = false
    if (remove) selectDay(day.value, activeId.value)
    else { day.value = entry.date; selectLesson({ ...entry }) }
  } catch { warning.value = '浏览器未能保存课次，请检查本地存储空间。' }
}
watch([day, activeId, focusId, slot], () => {
  if (loading.value || !current.value || route.name !== 'teacher-workbench') return
  void router.replace({ query: { view: 'schedule', date: day.value,
    classId: python.value ? activeId.value : undefined, lessonClass: python.value ? undefined : activeId.value,
    catalogNodeId: focus.value?.id, time: slot.value?.time } })
})
function refreshSchedule(event: StorageEvent) {
  if (event.key !== key.value) return
  lessons.value = readLessons(key.value)
  if (slot.value) selectDay(day.value, activeId.value)
}
onMounted(() => {
  window.addEventListener('storage', refreshSchedule)
  void load()
})
onUnmounted(() => window.removeEventListener('storage', refreshSchedule))
</script>

<template>
  <div class="overview" v-loading="loading">
    <el-result v-if="failed" icon="warning" title="课程概览加载失败">
      <template #extra><el-button @click="load">重新加载</el-button></template>
    </el-result>
    <template v-else-if="!loading">
      <Teleport v-if="topbar" :to="topbar">
        <div class="context" v-if="anchor && current">
          <select aria-label="选择课程" :value="anchor.id" @change="selectCourse(Number(($event.target as HTMLSelectElement).value))">
            <option v-for="c in choices" :key="c.id" :value="c.id">{{ classCourseName(c) }}</option>
          </select>
          <select aria-label="选择教学班" :value="activeId" @change="selectDay(day,Number(($event.target as HTMLSelectElement).value))">
            <option v-for="c in roster" :key="c.id" :value="c.id">{{ c.className }}{{ c.status === 'OPEN' ? '' : ' · 已归档' }}</option>
          </select>
        </div>
        <span v-else>教师工作台</span>
      </Teleport>
      <header>
        <div class="title">
          <h1 class="page-title">教学日程</h1>
          <FindButton :ordinary="!python" :course-id="anchor?.id" :class-id="current?.status === 'OPEN' ? current.id : undefined" />
          <RouterLink class="brief" :to="brief">课程概览 <el-icon><ArrowRight /></el-icon></RouterLink>
        </div>
        <label class="date"><el-icon><Calendar /></el-icon>{{ Number(day.slice(5,7)) }} 月 {{ Number(day.slice(-2)) }} 日，周{{ '一二三四五六日'[week.indexOf(day)] }}
          <input aria-label="选择日期" type="date" :value="day" @change="selectDay(($event.target as HTMLInputElement).value)">
        </label>
      </header>
      <div class="refresh" role="status" v-if="stale || unavailable">
        {{ stale ? '其他页面更新了课程数据。' : '未能核对图谱或资料的发布范围。' }}
        <button @click="load">重新核对</button>
      </div>
      <div class="cols" v-if="current && anchor">
        <div>
          <div class="cover">
            <div class="eyeline"><el-icon><Clock /></el-icon>
              {{ slot ? slot.time + (slot.room ? '　·　' + slot.room : '') : (current.semester || '课程目录') + '　·　自由备课' }}
            </div>
            <h2>{{ slot && slot.chapterId !== focus?.id ? '原章节已变更' : focus?.title || classCourseName(anchor) }}</h2>
            <p>{{ focus?.code && (!slot || slot.chapterId === focus.id) ? '第 ' + focus.code + ' ' + (focus.parentId ? '节' : '章') + '　/　' : '' }}{{ current.className }}</p>
            <div class="actions">
              <RouterLink :to="catalog"><el-icon><EditPen /></el-icon>进入备课</RouterLink>
              <RouterLink :to="compare"><el-icon><CopyDocument /></el-icon>班级对照</RouterLink>
            </div>
          </div>
          <div class="panel">
            <h2>上课前 <RouterLink :to="compare">核对各班资料</RouterLink></h2>
            <RouterLink class="task" :to="current.status !== 'OPEN' || !snapshot || stale || coverage?.rows.length ? compare : catalog">
              <el-icon><CopyDocument /></el-icon>
              <span><b aria-live="polite">{{ taskTitle }}</b>
                <small>{{ current.className }} · {{ current.status !== 'OPEN' ? '班级已归档，仅供查阅' : !snapshot || stale ? '进入班级对照查看最新情况' : coverage?.rows.length ? (coverage.rows.length - coverage.missing.length) + ' / ' + coverage.rows.length + ' 个知识点有资料' : '在目录里确认本节知识点' }}</small></span>
              <em v-if="current.status === 'OPEN' && (!snapshot || stale || coverage?.missing.length || coverage?.unknown)">待核对</em><el-icon v-else><ArrowRight /></el-icon>
            </RouterLink>
            <RouterLink v-if="python && current.status === 'OPEN'" class="task" :to="{ path: '/teacher/studio', query: { classId: current.id } }">
              <el-icon><EditPen /></el-icon><span><b>教学设计</b><small>本班教案、课堂观察与课后复测</small></span>
              <el-icon><ArrowRight /></el-icon>
            </RouterLink>
            <RouterLink class="task" :to="{ name: 'teacher-knowledge-graph', query: { courseId: anchor.id, classId: python ? current.id : undefined } }">
              <el-icon><Share /></el-icon><span><b>梳理知识图谱</b><small>{{ classCourseName(anchor) }} · {{ snapshot ? snapshot.graph.filter(n => n.status === 'CONFIRMED').length + ' 个已确认知识点' : '课程知识点' }}</small></span>
              <el-icon><ArrowRight /></el-icon>
            </RouterLink>
            <RouterLink class="task" :to="{ name: 'teacher-students', query: { classId: current.id } }">
              <el-icon><User /></el-icon><span><b>核对课堂名单</b><small>{{ current.className }} · {{ current.studentCount == null ? '人数待核对' : current.studentCount + ' 人' }}</small></span>
              <el-icon><ArrowRight /></el-icon>
            </RouterLink>
          </div>
        </div>
        <div>
          <div class="panel">
            <h2>本周课次
              <span class="month"><button aria-label="上一周" @click="shiftWeek(-7)"><el-icon><ArrowLeft /></el-icon></button>
                {{ day.slice(0,4) }} 年 {{ Number(day.slice(5,7)) }} 月
                <button aria-label="下一周" @click="shiftWeek(7)"><el-icon><ArrowRight /></el-icon></button></span>
            </h2>
            <div class="week">
              <button v-for="(d,i) in week" :key="d" :aria-label="d" :aria-pressed="day === d" @click="selectDay(d)">
                {{ '一二三四五六日'[i] }}<strong>{{ Number(d.slice(-2)) }}</strong>
                <i v-if="lessons.some(l => l.date === d && classes.some(c => c.id === l.classId))" />
              </button>
            </div>
            <p v-if="!today.length">当天尚未安排课次，可直接从目录备课。</p>
            <div class="slot" v-for="lesson in today" :key="lesson.time + '-' + lesson.classId">
              <button @click="selectLesson(lesson)" :aria-pressed="slot?.time === lesson.time && slot?.classId === lesson.classId">
                {{ lesson.time }} <b>{{ classes.find(c => c.id === lesson.classId)?.className }}<small>{{ lessonName(lesson) }}</small></b>
              </button>
              <button v-if="lesson.classId === activeId" @click="openEditor(lesson)">移除</button>
            </div>
            <div class="plan">
              <button v-if="focus && current.status === 'OPEN'" @click="openEditor()"><el-icon><Plus /></el-icon>安排课次</button>
              <RouterLink v-else :to="catalog">查看课程目录</RouterLink>
              <small>仅保存在本机浏览器</small>
            </div>
          </div>
          <div class="panel">
            <h2>课程目录 <RouterLink :to="catalog">编辑目录</RouterLink></h2>
            <p v-if="!chapters.length">添加章节后即可安排课次。</p>
            <div class="chapters">
              <button v-for="c in chapters" :key="c.id" :class="{ sub: c.parentId }" :aria-pressed="focus?.id === c.id"
                @click="focusId = c.id; slot = undefined"><el-icon><Collection /></el-icon>{{ c.code }}　{{ c.title }}</button>
            </div>
          </div>
        </div>
      </div>
      <el-empty v-else-if="choices.length" description="原教学班已不可用，请重新选择。">
        <select aria-label="重新选择教学班" @change="selectDay(day, Number(($event.target as HTMLSelectElement).value))">
          <option disabled selected>选择教学班</option>
          <option v-for="c in classes" :key="c.id" :value="c.id">{{ classCourseName(c) }} · {{ c.className }}</option>
        </select>
      </el-empty>
      <el-empty v-else description="开设第一门课程，开始安排教学">
        <el-button type="primary" @click="router.push('/teacher/courses?action=create')">开设课程</el-button>
      </el-empty>
      <el-dialog v-model="editing" :title="removing ? '移除课次' : '安排课次'" width="430px">
        <p>{{ current?.className }} · 仅保存在本机浏览器，不会通知学生。</p>
        <form v-if="!removing" @submit.prevent="save()" class="lesson-form">
          <label>章节<select v-model="draft.chapterId" required><option v-for="c in chapters" :key="c.id" :value="c.id">{{ c.code }}　{{ c.title }}</option></select></label>
          <label>日期<input type="date" v-model="draft.date" required></label>
          <label>开始时间<input type="time" v-model="draft.time" required></label>
          <label>教室<input v-model.trim="draft.room" name="room" autocomplete="off" maxlength="40" placeholder="选填"></label>
          <p role="alert" v-if="warning">{{ warning }}</p>
          <el-button type="primary" native-type="submit">保存课次</el-button>
        </form>
        <template v-else>
          <p>确定移除 {{ draft.date }} {{ draft.time }} 的课次吗？</p>
          <p role="alert" v-if="warning">{{ warning }}</p>
          <el-button @click="editing = false">取消</el-button><el-button type="danger" @click="save(true)">确认移除</el-button>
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
header, h2, .context, .plan, .slot { justify-content: space-between; }
button:where(:not(.el-button)), a { color: var(--blue); font-size: 13px; text-decoration: none; border: 0; background: none; padding: 0; cursor: pointer; }
button:where(:not(.el-button)):hover, a:hover { color: var(--blue-dark); text-decoration: underline; }
.context select, .date, .lesson-form :is(select,input) {
  border-radius: 7px; padding: 8px 12px; cursor: pointer; font-weight: 500;
  font-size: 14px; color: var(--ink); border: 1px solid var(--line); background: white;
}
.context select { min-width: 0; max-width: 47%; text-overflow: ellipsis; }
.context select:first-child { border-color: transparent; font-size: 16px; font-weight: 600; padding-left: 0; }
.date { position: relative; }
.date:focus-within { outline: 2px solid var(--blue); }
.date input { position: absolute; inset: 0; width: 100%; opacity: 0; cursor: pointer; }
.date input::-webkit-calendar-picker-indicator { position: absolute; inset: 0; width: 100%; height: 100%; cursor: pointer; }
h1, h2, p { margin: 0; }
h2 { font-size: 18px; font-weight: 600; margin-bottom: 12px; }
h2 a { font-weight: 500; }
small, .month, p { font-size: 13px; font-weight: 400; color: var(--muted); line-height: 1.65; }
.cols { display: grid; grid-template-columns: minmax(0, 1.62fr) minmax(330px, 1fr); align-items: start; gap: 22px; margin-top: 20px; }
.cols > * { min-width: 0; }
.cover, .panel { border-radius: 13px; }
.cover { padding: 30px 5%; color: white; background: var(--blue) url(/tables.svg) no-repeat 102% center / 49% auto; }
.cover h2 { font-size: clamp(24px,2.1vw,33px); margin: 15px 0 3px; max-width: 56%; line-height: 1.4; }
.cover p, .eyeline { color: #edf3ff; font-size: 14px; max-width: 53%; }
.actions { margin-top: 27px; flex-wrap: wrap; }
.actions a { padding: 10px 16px; color: white; border-radius: 7px; font-size: 14px; border: 1px solid #ffffff80; font-weight: 600; }
.actions a:first-child { color: var(--blue); background: white; }
.actions a:hover { background: var(--soft); color: var(--blue-dark); text-decoration: none; }
.panel { padding: 22px 24px 14px; background: white; border: 1px solid var(--line); }
div.panel + .panel, .cover + .panel { margin-top: 20px; }
.panel p { margin: 18px 0; }
.task { font-size: 14px; color: var(--ink); padding: 16px 0; gap: 13px; }
.task + .task, .plan { border-top: 1px solid var(--line); }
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
.plan { padding: 14px 0 4px; flex-wrap: wrap; }
.slot { padding-bottom: 14px; }
.slot b { border-left: 3px solid var(--line); padding-left: 12px; text-align: left; }
.slot button[aria-pressed=false] { color: var(--muted); }
.slot button[aria-pressed=true] b { border-color: var(--blue); }
.chapters { max-height: 212px; overflow: auto; }
.chapters button { width: 100%; text-align: left; padding: 12px; font-size: 14px; color: var(--ink); border-radius: 7px; }
.chapters .sub { padding-left: 32px; font-size: 13px; color: var(--muted); }
.chapters button[aria-pressed=true] { color: var(--blue); background: var(--soft); font-weight: 600; }
.lesson-form { margin-top: 20px; display: grid; gap: 14px; }
.lesson-form label { display: grid; grid-template-columns: 72px minmax(0,1fr); align-items: center; }
.lesson-form p { color: #b22a34; }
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
  .date { font-size: 13px; padding: 8px; }
}
@media (max-width: 620px) {
  .title { width: 100%; }
  .title .brief { margin-left: auto; }
  .context select, .context select:first-child { font-size: 13px; padding: 6px 0; }
}
</style>
