<script setup lang="ts">
import { useTeachingContext } from '../navigation/context'
import { publishTeachingChange } from '../flow/changes'
import { computed, inject, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { InfoFilled, Delete, Download, Plus, Refresh, Search, Upload, User } from '@element-plus/icons-vue'
import { confirmDanger } from '../../utils/confirm'
import { isPython } from '../course'
import { classCourseName, removeClassStudent, type TeachingClass } from '../api/classes'
import { createTeacherStudent, deleteTeacherStudent, exportTeacherStudents, getTeacherStudent,
  updateTeacherStudent, removalClass, type TeacherStudent } from '../api/teacherStudents'
import { useCompactList } from '../management/useCompactList'
import { download, readRooms, readRoster, roomLabel } from '../management/data'
import TeachingPageHeader from '../components/TeachingPageHeader.vue'
import ListPager from '../management/ListPager.vue'
import EnrollmentDialog from '../management/EnrollmentDialog.vue'
import StudentImport from '../management/StudentImport.vue'
import RosterCheck from '../management/RosterCheck.vue'

const route = useRoute()
const router = useRouter()
const toast = inject<(message: string) => void>('showTeacherToast')
const rooms = ref<TeachingClass[]>([])
const roster = ref<TeacherStudent[]>([])
const target = computed(() => rooms.value.find((r) => String(r.id) === route.query.classId))
const scoped = computed(() => route.query.classId !== undefined)
const unavailable = computed(() => scoped.value && !target.value)
const allCourses = computed(() => !scoped.value && route.query.allCourses === 'true')
const python = computed(() => rooms.value.find(r => isPython(classCourseName(r))))
const pythonOnly = computed(() => !scoped.value && !allCourses.value && !!python.value)
const available = computed(() => pythonOnly.value ? rooms.value.filter(r => r.courseId === python.value?.id) : rooms.value)
const canEditRoster = computed(() => scoped.value ? target.value?.status === 'OPEN' : available.value.some(r => r.status === 'OPEN'))
const search = ref('')
const major = ref('')
const selected = ref<TeacherStudent[]>([])
const compact = useCompactList(() => { selected.value = [] })
const table = ref<{ clearSelection: () => void }>()
const page = ref(1)
const size = ref(10)
const loading = ref(true)
const busy = ref(false)
const exporting = ref(false)
const error = ref('')
const notice = ref('')
const importing = ref(false)
const checkRoll = ref(route.query.tool === 'check')
function localTool(id: string) {
  if (id === 'roster' && !busy.value && canEditRoster.value) importing.value = true
  if (id === 'check') checkRoll.value = true
}
const adding = ref(false)
const mode = ref<'detail' | 'edit' | 'new'>('detail')
const dialog = ref(false)
const student = ref<TeacherStudent>()
const issue = ref('')
const detailLoading = ref(false)
const form = reactive({ name: '', studentNo: '', email: '', school: '', college: '', major: '' })
const majors = computed(() => [...new Set(roster.value.map((s) => s.major).filter(Boolean))])
const filtered = computed(() => {
  const query = search.value.trim().toLowerCase()
  return roster.value.filter((s) => (!major.value || s.major === major.value) && (!query ||
    [s.name, s.studentNo, s.email, s.school, s.college, s.className].some((field) => field?.toLowerCase().includes(query))))
})
const shown = computed(() => filtered.value.slice((page.value - 1) * size.value, page.value * size.value))
const allLabel = computed(() => python.value ? '全部 Python 教学班' : '全部教学班')
const scopeLabel = computed(() => target.value ? roomLabel(target.value) : '所选学生各自的班级')
function removalId(item: TeacherStudent) {
  const room = target.value
  // Legacy single-class records have no membership array. The scoped request already validated the class.
  const id = room && !item.classIds && !item.classId ? room.id : removalClass(item, room?.id ?? '全部')
  return rooms.value.some(r => r.id === id && r.status === 'OPEN') ? id : undefined
}
const canRemove = (item: TeacherStudent) => canEditRoster.value && removalId(item) !== undefined
watch([search, major], () => { page.value = 1 })
watch(shown, () => { selected.value = [] })
let version = 0
function reset() {
  search.value = ''
  major.value = ''
  page.value = 1
}
function switchRoom(id?: number | 'all') {
  if (busy.value) return
  const query = { ...route.query, classId: id === 'all' ? undefined : id || undefined,
    allCourses: id === 'all' ? 'true' : undefined, action: undefined }
  void router.replace({ path: route.path, query })
}
async function load() {
  const turn = ++version
  roster.value = []
  selected.value = []
  error.value = ''
  loading.value = true
  try {
    const list = await readRooms()
    if (turn !== version) return
    rooms.value = list
    if (unavailable.value || !list.length) return
    const students = await readRoster(target.value?.id, allCourses.value)
    if (turn !== version) return
    roster.value = students
    if (major.value && !majors.value.includes(major.value)) major.value = ''
    if (route.query.action === 'import' && canEditRoster.value) {
      importing.value = true
      const { action, ...query } = route.query
      void router.replace({ path: route.path, query })
    }
  } catch {
    if (turn === version) error.value = '学生名单加载失败，请重新加载。'
  } finally {
    if (turn === version) loading.value = false
  }
}
watch([() => route.query.classId, allCourses], () => {
  dialog.value = false
  adding.value = false
  importing.value = false
  notice.value = ''
  reset()
  void load()
}, { immediate: true })
async function remove(items: TeacherStudent[]) {
  if (!items.length || !canEditRoster.value || busy.value) return
  const room = target.value
  const list = [...items]
  const requests = list.map(s => ({ student: s, classId: removalId(s) }))
  if (requests.some(r => r.classId == null)) {
    notice.value = '学生加入了多个班级或班级已关闭，请先筛选一个开放的教学班。'
    return
  }
  const names = list.slice(0, 2).map((s) => s.name + '（' + s.studentNo + '）').join('、')
  const scope = scopeLabel.value
  await confirmDanger('将' + names + (list.length > 2 ? '等 ' + list.length + ' 名学生' : '') +
    '从「' + scope + '」移除。' + '其他教学班的名单不变。' +
    '学生账号会保留。', async () => {
    if (busy.value || target.value?.id !== room?.id || !canEditRoster.value) return
    busy.value = true
    try {
      const failed: string[] = []
      for (const { student: s, classId } of requests) {
        try {
          if (room) await removeClassStudent(room.id, s.id)
          else await deleteTeacherStudent(s.id, classId!)
        } catch { failed.push(s.name) }
      }
      if (list.length > failed.length) publishTeachingChange('classes')
      notice.value = '已从「' + scope + '」移除 ' + (list.length - failed.length) + ' 名学生。' +
        (failed.length ? failed.length + ' 名未移除，请核对名单。' + failed.slice(0, 5).join('、') : '')
      await load()
    } finally { busy.value = false }
  }, room ? '仅从本班移除' : '从各自班级移除')
}
async function exportResults() {
  if (unavailable.value || !filtered.value.length) return
  exporting.value = true
  try {
    const response = await exportTeacherStudents({ classId: target.value?.id, allCourses: allCourses.value || undefined, keyword: search.value.trim() || undefined, major: major.value || undefined })
    download(response.data, 'students.csv')
    toast?.('已开始下载筛选结果')
  } catch {
    notice.value = '导出失败，请重试。'
  } finally {
    exporting.value = false
  }
}
function enrolled(id: number, message: string) {
  publishTeachingChange('classes')
  notice.value = message
  if (id === target.value?.id || !scoped.value) void load()
}
let request = 0
async function showStudent(nextMode: typeof mode.value, item?: TeacherStudent) {
  const turn = ++request
  mode.value = nextMode
  student.value = item
  dialog.value = true
  issue.value = ''
  detailLoading.value = false
  for (const key of Object.keys(form) as (keyof typeof form)[]) form[key] = item?.[key] ?? ''
  if (nextMode !== 'detail' || !item) return
  detailLoading.value = true
  try {
    const result = await getTeacherStudent(item.id)
    if (request === turn && result.data.id === item.id)
      student.value = { ...item, ...result.data, className: item.className, classId: item.classId }
  } catch {
    if (request === turn) issue.value = '详情加载失败，暂显示名单信息。'
  } finally {
    if (request === turn) detailLoading.value = false
  }
}
async function saveStudent() {
  if (busy.value) return
  if (!form.name.trim() || !form.studentNo.trim()) {
    issue.value = '请填写姓名和学号。'
    return
  }
  if (form.email.trim() && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(form.email.trim())) {
    issue.value = '请检查邮箱地址。'
    return
  }
  busy.value = true
  issue.value = ''
  try {
    const { studentNo, ...details } = form
    if (mode.value === 'new' && target.value?.status === 'OPEN') {
      await createTeacherStudent({ ...details, studentNo: studentNo.trim(), classId: target.value.id })
      reset()
      search.value = studentNo.trim()
    } else if (mode.value === 'edit' && student.value) {
      await updateTeacherStudent(student.value.id, details)
    } else return
    dialog.value = false
    toast?.(mode.value === 'new' ? '学生已加入本班' : '学生信息已保存')
    publishTeachingChange('classes')
    await load()
  } catch (e) {
    issue.value = e instanceof Error ? e.message : mode.value === 'new' ? '新增失败。已有学号可从学生库添加。' : '未能保存，请核对后重试。'
  } finally {
    busy.value = false
  }
}
useTeachingContext(() => target.value?.courseId ? {
  courseId: target.value.courseId, classId: target.value.status === 'OPEN' ? target.value.id : undefined,
  python: target.value.courseId === python.value?.id,
} : undefined)
</script>

<template>
  <div ref="host" class="student-page teaching-page manage-view">
    <TeachingPageHeader title="学生管理" :ordinary="!!target && target.courseId !== python?.id" :course-id="target?.courseId ?? python?.id ?? rooms[0]?.id" :class-id="target?.id" @local="localTool"
      :description="target ? roomLabel(target) + ' · 查看、导入或核对本班名单' : '选班后可核对学号、导入名单或从学生库添加成员。'"
      :loading="loading" :error="error" @retry="load">
      <RouterLink class="route-link" to="/teacher/classes">班级管理</RouterLink>
      <template v-if="!loading && !error && canEditRoster">
        <el-button :icon="Upload" :disabled="busy" @click="importing = true">批量导入</el-button>
        <el-button type="primary" :icon="Plus" :disabled="busy" @click="adding = true">从学生库添加</el-button>
      </template>
    </TeachingPageHeader>
    <div v-if="notice" class="inline-notice panel-heading" role="status">
      {{ notice }}<el-button type="primary" link @click="notice = ''">关闭</el-button>
    </div>
    <el-skeleton v-if="loading && !rooms.length" :rows="6" animated />
    <section v-else-if="!error && !rooms.length" class="surface empty-state">
      <el-icon><User /></el-icon>
      <h2>还没有教学班</h2>
      <p>先开课并创建教学班，再从学生库添加成员或导入 CSV 名单。</p>
      <RouterLink class="route-link primary" to="/teacher/courses?action=create">开设课程</RouterLink>
    </section>
    <section v-else-if="rooms.length && !error" class="surface">
      <div class="panel-heading">
        <div>
          <h2>学生名单</h2>
          <span v-if="!loading && !unavailable" class="subtext" aria-live="polite">
            {{ target ? '本班' : '跨班去重后' }}共 {{ roster.length }} 人
            <template v-if="search || major"> · 匹配 {{ filtered.length }} 人</template>
          </span>
        </div>
        <div class="button-row">
          <el-button v-if="target && canEditRoster" :icon="Plus" :disabled="busy || loading" @click="showStudent('new')">新建学生并入班</el-button>
          <el-button :icon="Download" :disabled="loading || !filtered.length" :loading="exporting" @click="exportResults">导出筛选结果</el-button>
        </div>
      </div>
      <div class="filter-strip">
        <el-select popper-class="teaching-options" :show-arrow="false" :model-value="target?.id ?? (scoped ? undefined : allCourses ? 'all' : 0)" :disabled="busy" aria-label="筛选教学班"
          placeholder="请选择教学班" filterable @change="switchRoom">
          <el-option v-if="python || !allCourses" :label="allLabel" :value="0" />
          <el-option v-if="allCourses || (python && rooms.some(r => r.courseId !== python?.id))" label="全部课程的教学班" value="all" />
          <el-option v-for="r in rooms" :key="r.id" :label="roomLabel(r) + ' · ' + classCourseName(r) + (r.status === 'OPEN' ? '' : '（未开放）')" :value="r.id" />
        </el-select>
        <el-input v-model="search" :disabled="busy" aria-label="搜索学生" :prefix-icon="Search" placeholder="姓名、学号、邮箱或院系" clearable />
        <el-select popper-class="teaching-options" :show-arrow="false" v-model="major" :disabled="busy || loading" aria-label="筛选专业" placeholder="全部专业" filterable clearable>
          <el-option v-for="value in majors" :key="value" :value="value" />
        </el-select>
        <el-button v-if="scoped || allCourses || search || major" :icon="Refresh" type="primary" link :disabled="busy"
          @click="reset(); switchRoom()">重置</el-button>
      </div>
      <div v-if="!loading && unavailable" class="empty-state">
        <h2>原教学班不可用</h2>
        <p>请重新选择教学班，或前往班级管理核对班号。</p>
        <el-button type="primary" @click="switchRoom()">查看全部学生</el-button>
      </div>
      <template v-else>
        <RosterCheck v-if="!loading && target" :key="target.id" :room="scopeLabel" :roster="roster" :busy="busy"
          :open="checkRoll" @toggle="checkRoll = $event"
          @lookup="major = ''; search = $event" />
        <div v-else-if="!loading && !scoped && rooms.length" class="roster-hint roster-panel">
          <el-icon aria-hidden="true"><InfoFilled /></el-icon>
          {{ checkRoll ? '核对外部名单前，请先在上方选择一个教学班。' : '选择一个教学班后，可粘贴学号核对两份名单。' }}
        </div>
        <div v-if="!canEditRoster && !loading" class="read-only">
          当前没有可编辑的开放班。可查看或导出这份名单。
          <RouterLink :to="'/teacher/courses/' + rooms[0].id + '/classes'">管理教学班</RouterLink>
        </div>
        <div v-if="selected.length" class="selection-bar">
          <span aria-live="polite">已选 {{ selected.length }} 人 · {{ scopeLabel }}</span>
          <div class="button-row">
            <el-button link type="primary" :disabled="busy" @click="selected = []; table?.clearSelection()">取消选择</el-button>
            <el-button type="danger" plain :icon="Delete" :loading="busy" @click="remove(selected)">批量移除</el-button>
          </div>
        </div>
        <div v-if="compact && shown.length" class="mobile-list">
          <article v-for="s in shown" :key="s.id" :class="{ selected: selected.some(item => item.id === s.id) }">
            <div class="button-row">
              <el-checkbox v-if="canRemove(s)" :model-value="selected.some(item => item.id === s.id)" :disabled="busy"
                :aria-label="'选择 ' + s.name + ' ' + s.studentNo"
                @change="selected = $event ? [...selected,s] : selected.filter(item => item.id !== s.id)" />
              <button class="quiet-link person" type="button" @click="showStudent('detail',s)">{{ s.name }}</button>
              <span class="subtext">{{ s.studentNo }}</span>
            </div>
            <span class="subtext">{{ [s.major, s.college, target ? '' : s.className].filter(Boolean).join(' · ') }}</span>
            <span v-if="s.email" class="subtext">{{ s.email }}</span>
            <div class="row-actions">
              <el-button link type="primary" @click="showStudent('detail',s)">详情</el-button>
              <template v-if="canEditRoster">
                <el-button link type="primary" :disabled="busy" @click="showStudent('edit',s)">编辑</el-button>
                <el-button link type="danger" :disabled="busy || !canRemove(s)" @click="remove([s])">{{ target ? '移出本班' : '移出班级' }}</el-button>
              </template>
            </div>
          </article>
        </div>
        <el-table v-else ref="table" class="student-list" :data="shown" row-key="id" v-loading="loading || busy"
          @selection-change="selected = $event">
          <el-table-column v-if="canEditRoster" type="selection" :selectable="canRemove" align="center" width="42" />
          <el-table-column label="姓名 / 学号" min-width="116">
            <template #default="{ row }">
              <button class="quiet-link person" type="button" @click="showStudent('detail', row)">{{ row.name || '学生 #' + row.id }}</button>
              <span class="subtext">{{ row.studentNo || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="专业 / 院系" min-width="116">
            <template #default="{ row }">{{ row.major || '—' }}<span class="subtext">{{ row.college || row.school || '—' }}</span></template>
          </el-table-column>
          <el-table-column v-if="!target" label="教学班" min-width="132">
            <template #default="{ row }">{{ row.className || '—' }}</template>
          </el-table-column>
          <el-table-column label="邮箱" min-width="190">
            <template #default="{ row }">
              <template v-if="row.email?.includes('@')">{{ row.email.split('@')[0] }}<wbr>@{{ row.email.slice(row.email.indexOf('@') + 1) }}</template>
              <template v-else>{{ row.email || '未填写' }}</template>
            </template>
          </el-table-column>
          <el-table-column label="操作" :width="canEditRoster ? 206 : 84">
            <template #default="{ row }">
              <div class="row-actions">
                <el-button link type="primary" @click="showStudent('detail', row)">详情</el-button>
                <template v-if="canEditRoster">
                  <el-button link type="primary" @click="showStudent('edit', row)">编辑</el-button>
                  <el-button link type="danger" :disabled="!canRemove(row)" :title="canRemove(row) ? '' : '请先筛选要移出的开放班级'" @click="remove([row])">{{ target ? '移出本班' : '移出班级' }}</el-button>
                </template>
              </div>
            </template>
          </el-table-column>
          <template #empty>
            <div v-if="!loading" class="empty-state">
              <el-icon><User /></el-icon>
              <h2>{{ search || major ? '没有符合条件的学生' : '名单中还没有学生' }}</h2>
              <el-button v-if="search || major" link type="primary" @click="reset">清除搜索和专业筛选</el-button>
              <p v-else-if="canEditRoster">可从学生库添加已有学生，也可批量导入新学号。</p>
            </div>
          </template>
        </el-table>
        <ListPager v-model:page="page" v-model:size="size" :total="filtered.length" unit="名学生" />
      </template>
    </section>
    <p v-if="!loading && !error && canEditRoster" class="subtext help">
      {{ target ? '移出本班只变更当前教学班的名单。' : '多班学生请先筛选要移出的班级。移除仅影响所选班级，不会删除账号。' }}
    </p>
    <EnrollmentDialog v-model="adding" :rooms="available" :room="target" @saved="enrolled" />
    <StudentImport v-model="importing" :room="target" :all-courses="allCourses" :scoped-to-python="pythonOnly" @imported="publishTeachingChange('classes');load()" />
    <el-dialog v-model="dialog" :title="mode === 'new' ? '新建学生并入班' : mode === 'detail' ? '学生详情' : '编辑学生'"
      width="min(590px,94vw)" :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy">
      <div v-if="mode === 'new'" class="inline-notice">加入「{{ scopeLabel }}」。已有学生须核对姓名与学号，新学生须用该学号完成注册。</div>
      <dl v-if="mode === 'detail' && student" class="detail-grid" v-loading="detailLoading">
        <div v-if="student.accountStatus === 'INVITED'"><dt>账号</dt><dd>等待学生用该学号注册</dd></div>
        <div><dt>姓名</dt><dd>{{ student.name }}</dd></div>
        <div><dt>学号</dt><dd>{{ student.studentNo }}</dd></div>
        <div><dt>学校</dt><dd>{{ student.school || '—' }}</dd></div>
        <div><dt>院系</dt><dd>{{ student.college || '—' }}</dd></div>
        <div><dt>专业</dt><dd>{{ student.major || '—' }}</dd></div>
        <div><dt>邮箱</dt><dd>{{ student.email || '—' }}</dd></div>
        <div class="full"><dt>教学班</dt><dd>{{ target ? roomLabel(target) : student.className }}</dd></div>
      </dl>
      <el-form v-else :disabled="busy" label-position="top" @submit.prevent="saveStudent">
        <div class="field-grid">
          <el-form-item label="姓名" required><el-input v-model="form.name" /></el-form-item>
          <el-form-item label="学号" required><el-input v-model="form.studentNo" :readonly="mode === 'edit'" /></el-form-item>
          <el-form-item label="学校"><el-input v-model="form.school" /></el-form-item>
          <el-form-item label="院系"><el-input v-model="form.college" /></el-form-item>
          <el-form-item label="专业"><el-input v-model="form.major" /></el-form-item>
          <el-form-item label="邮箱"><el-input v-model="form.email" type="email" /></el-form-item>
        </div>
        <p v-if="mode === 'edit'" class="subtext">修改学生档案会更新各教学班中显示的个人信息，学号和班级不变。</p>
      </el-form>
      <div v-if="issue" role="alert" class="inline-notice">{{ issue }}</div>
      <template #footer>
        <el-button :disabled="busy" @click="dialog = false">{{ mode === 'detail' ? '关闭' : '取消' }}</el-button>
        <el-button v-if="mode === 'detail' && canEditRoster" :disabled="detailLoading" type="primary" @click="showStudent('edit', student)">编辑学生</el-button>
        <el-button v-else-if="mode !== 'detail'" type="primary" :loading="busy" @click="saveStudent">
          {{ mode === 'new' ? '新建并入班' : '保存修改' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.roster-hint { display: flex; align-items: flex-start; gap: 9px; padding: 11px 15px }
.roster-hint .el-icon { margin-top: 3px; font-size: 16px; color: #4167bd }
.person.quiet-link { font-weight:600;overflow-wrap:anywhere;color:var(--ink) }
.help { margin:16px 3px }
.read-only { padding:12px 20px;background:#fff5e3;color:#805307 }
</style>
