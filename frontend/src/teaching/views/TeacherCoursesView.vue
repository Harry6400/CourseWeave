<script setup lang="ts">
import { useTeachingContext } from '../navigation/context'
import { computed, inject, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowRight, Collection, Download, Edit, Plus, School, Upload, User } from '@element-plus/icons-vue'
import type { UploadFile } from 'element-plus'
import { useUserStore } from '../../stores/user'
import { classCourseName, createClass, updateClass, type TeachingClass } from '../api/classes'
import { uploadFile } from '../api/resources'
import { getFoundationOptions } from '../api/foundation'
import TeachingPageHeader from '../components/TeachingPageHeader.vue'
import CourseReadiness from '../management/CourseReadiness.vue'
import { publishTeachingChange } from '../flow/changes'
import { COURSE_NAME, isPython } from '../course'
import { courseInfo, exportSheet, readRooms, roomLabel, roomStatus } from '../management/data'
import CourseDirectory from '../management/CourseDirectory.vue'

const route = useRoute()
const router = useRouter()
const teacher = useUserStore()
const toast = inject<(message: string) => void>('showTeacherToast')
const allRooms = ref<TeachingClass[]>([])
const courses = computed(() => allRooms.value.filter(room => room.courseId === room.id))
const selected = ref(route.query?.courseId === undefined ? undefined : Number(route.query.courseId))
const roomFocus = ref(route.query?.classId === undefined ? undefined : Number(route.query.classId))
function chooseCourse(id: number) {
  selected.value = id
  roomFocus.value = undefined
  coverBroken.value = false
  void router.replace({ query: { courseId: id } })
}
const course = computed(() => selected.value !== undefined
  ? courses.value.find(item => item.id === selected.value)
  : courses.value.find(item => isPython(classCourseName(item))) ?? courses.value[0])
const title = computed(() => course.value ? classCourseName(course.value) : COURSE_NAME)
const rooms = computed(() => allRooms.value.filter(room => room.courseId === course.value?.id))
const creating = ref(false)
const info = computed(() => course.value ? courseInfo(course.value) : {})
const opened = computed(() => rooms.value.filter((room) => room.status === 'OPEN'))
const chosenRoom = computed(() => opened.value.find(r => r.id === roomFocus.value))
const staleRoom = computed(() => roomFocus.value !== undefined && !chosenRoom.value)
function chooseRoom(id: number) {
  roomFocus.value = id
  void router.replace({ query: { courseId: course.value?.id, classId: id } })
}
const preview = computed(() => [...opened.value, ...rooms.value.filter((r) => r.status !== 'OPEN')].slice(0, 6))
const largest = computed(() => Math.max(1, ...rooms.value.map((room) => room.studentCount ?? 0)))
const departments = ref<string[]>([])
const loading = ref(true)
const error = ref('')
const visible = ref(false)
const saving = ref(false)
const issue = ref('')
const cover = ref<File>()
const previewUrl = ref('')
const coverBroken = ref(false)
const metadata = computed(() => [
  ['课程编号', info.value.courseCode],
  ['授课教师', info.value.teacher || course.value?.teacherName],
  ['开课院系', info.value.department],
  ['考核方式', info.value.examType],
  ['学分', info.value.credit],
  ['学时', info.value.hours],
  ['先修课程', info.value.prerequisite],
  ['教材', info.value.textbook],
])
const today = new Date()
const academicYear = today.getFullYear() - Number(today.getMonth() < 7)
const terms = Array.from({ length: 16 }, (_, index) => {
  const year = academicYear + 1 - Math.floor(index / 2)
  return year + '-' + (year + 1) + '学年' + (index % 2 ? '秋季' : '春季') + '学期'
})
const form = reactive({
  courseName: '', className: '', semester: '', courseCode: '', teacher: '', department: '', credit: '', hours: '',
  examType: '', textbook: '', prerequisite: '', courseDescription: '',
})

async function load() {
  loading.value = true
  error.value = ''
  try {
    allRooms.value = await readRooms(true)
    coverBroken.value = false
  } catch {
    error.value = '课程信息加载失败，请重新加载。'
  } finally {
    loading.value = false
  }
  openRequested()
}
function openRequested() {
  if (route.query.action !== 'create' || loading.value || error.value) return
  openForm(true)
  const { action, ...query } = route.query
  void router.replace({ path: route.path, query })
}
watch(() => route.query.action, openRequested)
onMounted(() => {
  void load()
  void getFoundationOptions().then(({ data }) => {
    departments.value = [...new Set([...(data.colleges || []), ...(data.teacherDepartments || [])])]
  }).catch(() => { departments.value = [] })
})
function resetCover() {
  if (previewUrl.value) URL.revokeObjectURL(previewUrl.value)
  previewUrl.value = ''
  cover.value = undefined
}
onUnmounted(resetCover)
function chooseCover(file: UploadFile) {
  if (!file.raw) return
  if (!/\.(png|gif|jpe?g)$/i.test(file.name)) {
    issue.value = '请选择 JPG、PNG 或 GIF 图片。'
    return
  }
  resetCover()
  issue.value = ''
  cover.value = file.raw
  previewUrl.value = URL.createObjectURL(file.raw)
}
function openForm(create = !course.value) {
  creating.value = create
  resetCover()
  issue.value = ''
  const value = create ? {} as Record<string,unknown> : info.value
  Object.assign(form, {
    courseName: create ? (courses.value.some(c => isPython(classCourseName(c))) ? '' : COURSE_NAME) : title.value,
    className: create ? '一班' : course.value?.className,
    semester: course.value?.semester || terms[today.getMonth() < 7 ? 2 : 3],
    courseCode: String(value.courseCode ?? ''),
    teacher: String(value.teacher || course.value?.teacherName || teacher.state.user?.realName || teacher.state.user?.username || ''),
    department: String(value.department ?? ''), credit: String(value.credit ?? ''), hours: String(value.hours ?? 48),
    examType: String(value.examType || '考查'), textbook: String(value.textbook ?? ''),
    prerequisite: String(value.prerequisite ?? ''), courseDescription: String(value.description || value.courseDescription || ''),
  })
  visible.value = true
}
async function save() {
  if (saving.value) return
  if (!form.courseName.trim() || !form.courseCode.trim() || !form.teacher.trim() || !form.semester.trim() || (creating.value && !form.className.trim())) {
    issue.value = '请填写课程名称、编号、教师、学期和首个教学班名称。'
    return
  }
  if (![form.credit, form.hours].every((item) => Number.isSafeInteger(Number(item)) && Number(item) > 0)) {
    issue.value = '学分和学时需要填写正整数。'
    return
  }
  saving.value = true
  issue.value = ''
  try {
    const { className, ...details } = form
    const courseName = isPython(details.courseName) ? COURSE_NAME : details.courseName.trim()
    if (creating.value && courses.value.some(c => classCourseName(c) === courseName)) {
      issue.value = '已有同名课程，请前往教学班管理添加班级。'
      return
    }
    const payload = {
      ...details, courseName, courseCode: details.courseCode.trim(), teacher: details.teacher.trim(),
      credit: Number(form.credit), hours: Number(form.hours),
      coverUrl: cover.value ? (await uploadFile(cover.value)).data.fileUrl : undefined,
    }
    const editing = creating.value ? undefined : course.value
    if (editing) await updateClass(editing.id, payload)
    else chooseCourse((await createClass({ ...payload, className: className.trim() })).data.id)
    publishTeachingChange('classes')
    visible.value = false
    toast?.(editing ? '课程信息已保存' : '课程和首个教学班已创建')
    await load()
  } catch (e) {
    issue.value = e instanceof Error ? e.message : '保存失败，填写的内容已保留，请核对后重试。'
  } finally {
    saving.value = false
  }
}
function exportCourse() {
  exportSheet('课程信息', [
    ['课程名称', '学期', ...metadata.value.map(([label]) => String(label)), '教学班'],
    [title.value, course.value?.semester ?? '', ...metadata.value.map(([, value]) => String(value ?? '')), rooms.value.map(roomLabel).join('、')],
  ])
}
useTeachingContext(() => course.value && !error.value
  ? { courseId: course.value.id, python: isPython(title.value), classId: chosenRoom.value?.id } : undefined)
</script>

<template>
  <div class="teaching-page manage-view course-page">
    <TeachingPageHeader title="课程管理" :ordinary="!isPython(title)" :class-id="chosenRoom?.id" description="同一门课共用目录和图谱，各班分别管理名单与资料。" :course-id="course?.id" :loading="loading" :error="error" @retry="load">
      <template v-if="course && !error && !loading">
        <el-button :icon="Plus" @click="openForm(true)">开设课程</el-button>
        <el-button :icon="Download" @click="exportCourse">导出课程信息</el-button>
        <el-button type="primary" :icon="Edit" @click="openForm()">编辑课程</el-button>
      </template>
    </TeachingPageHeader>
    <el-skeleton v-if="loading" :rows="7" animated />
    <template v-else-if="!error">
      <section v-if="!course && courses.length" class="surface empty-state">
        <h2>原课程已不可用</h2>
        <p>请从当前账号的课程中重新选择。</p>
        <el-select popper-class="teaching-options" :show-arrow="false" aria-label="重新选择课程" placeholder="选择课程" @change="chooseCourse($event)">
          <el-option v-for="item in courses" :key="item.id" :value="item.id" :label="classCourseName(item) + ' #' + item.id" />
        </el-select>
      </section>
      <section v-else-if="!course" class="surface empty-state">
        <el-icon><Collection /></el-icon>
        <h2>{{ COURSE_NAME }}</h2>
        <p>填写课程信息，同时创建第一个教学班。其他班级可以共用课程目录和知识图谱，分别管理名单和教案。</p>
        <el-button type="primary" :icon="Plus" @click="openForm()">开设课程</el-button>
      </section>
      <template v-else>
        <CourseDirectory v-if="courses.length > 1" :rooms="allRooms" :current="course.id"
          @select="chooseCourse($event)" />
        <section class="surface course-summary">
          <img v-if="info.coverUrl && !coverBroken" :src="String(info.coverUrl)" alt="课程封面" @error="coverBroken = true" />
          <div v-else class="course-mark" aria-hidden="true"><el-icon><Collection /></el-icon></div>
          <div class="identity">
            <span class="term">{{ course.semester || '未设置学期' }}</span>
            <h2>{{ title }}</h2>
            <el-select popper-class="teaching-options" :show-arrow="false" v-if="courses.length > 1" aria-label="切换课程" :model-value="course.id" filterable
              @change="chooseCourse($event)">
              <el-option v-for="item in courses" :key="item.id" :value="item.id" :label="classCourseName(item) + ' · #' + item.id" />
            </el-select>
            <p v-if="info.description || info.courseDescription" class="subtext">{{ info.description || info.courseDescription }}</p>
          </div>
          <div class="course-links">
            <RouterLink :to="{ path: '/teacher/compare', query: { courseId: course.id, classId: chosenRoom?.id } }">班级对照</RouterLink>
          </div>
        </section>
        <section v-if="staleRoom" class="surface inline-notice" role="status">
          原教学班已变更或不属于本课，请重新选择。
          <el-button type="primary" link @click="chooseCourse(course.id)">查看本课的开放班级</el-button>
        </section>
        <CourseReadiness v-else :key="course.id" :initial-room="chosenRoom?.id" @room="chooseRoom" :rooms="rooms" :id="course.id" :metadata="metadata" :catalog="info.catalogNodes" @edit="openForm"/>
        <div class="course-columns">
          <section class="surface profile">
            <h2><el-icon><School /></el-icon>课程信息</h2>
            <dl class="detail-grid">
              <div v-for="[label,value] in metadata" :key="String(label)">
                <dt>{{ label }}</dt>
                <dd>{{ value || '未填写' }}</dd>
              </div>
            </dl>
          </section>
          <section class="surface cohort">
            <div class="panel-heading">
              <h2><el-icon><User /></el-icon>教学班</h2>
              <RouterLink :to="'/teacher/courses/' + course.id + '/classes'" class="quiet-link">管理教学班 <el-icon><ArrowRight /></el-icon></RouterLink>
            </div>
            <div class="subtext">开放 {{ opened.length }} / {{ rooms.length }} 个班 · 人数按各班名单统计</div>
            <div v-for="room in preview" :key="room.id" class="cohort-row">
              <div>
                <b>{{ roomLabel(room) }}</b>
                <small>{{ room.studentCount == null ? '人数待核对' : room.studentCount + ' 人' }}</small>
                <progress v-if="room.studentCount != null" :value="room.studentCount" :max="largest"
                  :aria-label="roomLabel(room) + ' 班级人数'" :aria-valuetext="room.studentCount + ' 人'"></progress>
              </div>
              <RouterLink v-if="room.status === 'OPEN' && isPython(title)" class="quiet-link" :to="{path:'/teacher/studio',query:{classId:room.id}}">
                本班备课 <el-icon><ArrowRight /></el-icon>
              </RouterLink>
              <span v-else class="pill">{{ roomStatus(room.status) }}</span>
            </div>
            <RouterLink v-if="rooms.length > preview.length" class="quiet-link" :to="'/teacher/courses/' + course.id + '/classes'">查看全部 {{ rooms.length }} 个教学班</RouterLink>
            <p v-if="!opened.length" class="subtext">前往教学班管理新建一个开放班，再为本班备课。</p>
          </section>
        </div>
      </template>
    </template>
    <el-dialog v-model="visible" :title="creating ? '开设课程' : '编辑课程'" width="min(740px,94vw)" :close-on-click-modal="false"
      :show-close="!saving" :close-on-press-escape="!saving" @closed="resetCover">
      <div class="inline-notice">
        <strong>{{ creating ? '新增课程' : title }}</strong>
        <p v-if="creating">首次开课会同时创建一个教学班，后续可在「管理教学班」继续添加。</p>
      </div>
      <el-form :disabled="saving" label-position="top" @submit.prevent="save">
        <el-form-item label="课程名称" required>
          <el-input v-model="form.courseName" :disabled="!creating && isPython(title)" maxlength="128" />
        </el-form-item>
        <el-form-item v-if="creating" label="首个教学班名称" required>
          <el-input v-model="form.className" maxlength="40" placeholder="例如 Python 1 班" />
        </el-form-item>
        <div class="field-grid">
          <el-form-item label="课程编号" required><el-input v-model="form.courseCode" placeholder="例如 PY101" /></el-form-item>
          <el-form-item label="授课教师" required><el-input v-model="form.teacher" disabled placeholder="填写授课教师姓名" /></el-form-item>
          <el-form-item label="学期" required>
            <el-select popper-class="teaching-options" :show-arrow="false" v-model="form.semester" filterable allow-create default-first-option>
              <el-option v-for="term in terms" :key="term" :value="term" />
            </el-select>
          </el-form-item>
          <el-form-item label="考核方式" required>
            <el-radio-group v-model="form.examType"><el-radio value="考查">考查</el-radio><el-radio value="考试">考试</el-radio></el-radio-group>
          </el-form-item>
          <el-form-item label="学分" required><el-input v-model="form.credit" inputmode="numeric" placeholder="例如 3" /></el-form-item>
          <el-form-item label="学时" required><el-input v-model="form.hours" inputmode="numeric" placeholder="例如 48" /></el-form-item>
        </div>
        <details>
          <summary>院系、教材、先修课程、简介与封面（选填）</summary>
          <div class="field-grid">
            <el-form-item label="开课院系">
              <el-select popper-class="teaching-options" :show-arrow="false" v-model="form.department" filterable allow-create default-first-option clearable placeholder="输入或选择院系">
                <el-option v-for="department in departments" :key="department" :value="department" />
              </el-select>
            </el-form-item>
            <el-form-item label="先修课程"><el-input v-model="form.prerequisite" /></el-form-item>
          </div>
          <el-form-item label="教材"><el-input v-model="form.textbook" /></el-form-item>
          <el-form-item label="课程简介"><el-input type="textarea" v-model="form.courseDescription" /></el-form-item>
          <div class="button-row">
            <img v-if="previewUrl || (!creating && info.coverUrl)" :src="previewUrl || String(info.coverUrl)" width="110" alt="课程封面预览" />
            <el-upload :auto-upload="false" :show-file-list="false" :on-change="chooseCover" accept=".jpg,.jpeg,.png,.gif">
              <el-button :icon="Upload">选择封面</el-button>
            </el-upload>
            <el-button v-if="previewUrl" link @click="resetCover">撤销更换</el-button>
            <span class="subtext">JPG、GIF、PNG · 建议 800 × 480</span>
          </div>
        </details>
        <div v-if="issue" class="inline-notice" role="alert">{{ issue }}</div>
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">{{ creating ? '开课并创建教学班' : '保存课程' }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.course-links { display: flex; flex-wrap: wrap; gap: 12px }
.course-links a { font-weight: 500; padding: 8px 14px; background: var(--wash); border-radius: 7px; }
.course-links a:hover { background: var(--soft); }
.course-summary { padding: 20px 24px; display:flex; align-items:center; gap:24px; flex-wrap:wrap }
.course-mark,.course-summary img { border-radius:14px; width:100px; height:88px; object-fit:cover }
.course-mark { display:grid; place-items:center; font-size:38px; color:var(--blue); background:var(--soft) }
.identity { flex:1 1 350px; min-width:0; overflow-wrap:anywhere }
.term { color:var(--blue); font-size:13px; font-weight:600 }
.identity h2 { font-size:clamp(20px,2vw,25px); margin:4px 0 8px }
.identity .button-row { margin-top:16px }
.course-columns { display:grid; grid-template-columns:minmax(0,1fr) minmax(0,1.2fr); gap:18px; margin-top:18px; align-items:start }
.course-columns section { padding:clamp(18px,2vw,24px) }
.course-columns h2,.cohort-row { display:flex; align-items:center; gap:10px }
.course-columns h2 .el-icon { color:var(--blue) }
.profile .detail-grid { margin-top:22px; gap:24px 18px }
.cohort .panel-heading { padding:0 0 8px }
.cohort .subtext { margin-bottom:12px }
.cohort-row { padding:14px 0; gap:24px; border-top:1px solid var(--soft) }
.cohort-row > div { display:grid; grid-template-columns:minmax(0,1fr) auto; flex:1; min-width:0; gap:6px; align-items:center; overflow-wrap:anywhere }
.cohort-row small { font-size:13px; color:var(--muted); font-variant-numeric:tabular-nums }
.cohort-row progress { grid-column:1 / -1; width:100%; border:none; height:6px; appearance:none; border-radius:4px; overflow:hidden; accent-color:var(--blue) }
progress::-webkit-progress-bar { background:var(--soft) }
progress::-webkit-progress-value { background:var(--blue); border-radius:4px }
summary { color:var(--blue); margin-bottom:12px }
@media(max-width:950px) {
  .course-columns { grid-template-columns:minmax(0,1fr) }
}
@media(max-width:670px) {
  .course-mark { display:none }
  .course-summary img { width:100%; height:120px }
  .cohort-row { gap:12px }
}
</style>
