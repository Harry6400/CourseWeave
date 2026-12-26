<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Search } from '@element-plus/icons-vue'
import { getImportedClasses, joinFoundationClassStudents, joinFoundationStudent, searchAllStudents,
  type StudentSearchResult, type TeachingClass } from '../api/classes'
import { roomLabel } from './data'
import ListPager from './ListPager.vue'

type SourceClass = TeachingClass & { foundationClassId?: number; college?: string; major?: string }
const props = defineProps<{ rooms: TeachingClass[]; room?: TeachingClass }>()
const emit = defineEmits<{ saved: [id: number, message: string] }>()
const visible = defineModel<boolean>({ required: true })
const choices = computed(() => props.rooms.filter((r) => r.status === 'OPEN'))
const targetId = ref<number>()
const target = computed(() => choices.value.find((r) => r.id === targetId.value))
const source = ref<'student' | 'class'>('student')
const students = ref<StudentSearchResult[]>([])
const groups = ref<SourceClass[]>([])
const selected = ref<(StudentSearchResult | SourceClass)[]>([])
const query = ref('')
const college = ref('')
const major = ref('')
const page = ref(1)
const size = ref(10)
const loading = ref(false)
const saving = ref(false)
const problem = ref('')
const done = ref(0)
const records = computed(() => source.value === 'student' ? students.value : groups.value)
const colleges = computed(() => [...new Set(records.value.map((r) => r.college).filter(Boolean))])
const majors = computed(() => [...new Set(records.value.map((r) => r.major).filter(Boolean))])
const filtered = computed(() => {
  const text = query.value.trim().toLowerCase()
  return records.value.filter((r) => {
    if (college.value && college.value !== r.college || major.value && major.value !== r.major) return false
    const fields = 'studentNo' in r ? [r.name, r.studentNo, r.email, r.school] : [r.className]
    return !text || [...fields, r.college, r.major].some((field) => field?.toLowerCase().includes(text))
  })
})
const rows = computed(() => filtered.value.slice((page.value - 1) * size.value, page.value * size.value))
const table = ref<{ clearSelection: () => void }>()
let token = 0
function clear() {
  query.value = ''
  college.value = ''
  major.value = ''
  page.value = 1
}
async function load() {
  if (!visible.value) return
  const turn = ++token
  loading.value = true
  problem.value = ''
  students.value = []
  groups.value = []
  selected.value = []
  table.value?.clearSelection()
  clear()
  try {
    if (source.value === 'student') {
      const result = await searchAllStudents()
      if (turn === token) students.value = result.data
    } else {
      const result = await getImportedClasses()
      if (turn === token) groups.value = result.data
    }
  } catch {
    if (turn === token) problem.value = '暂时无法读取名单。'
  } finally {
    if (turn === token) loading.value = false
  }
}
watch(visible, (open) => {
  if (!open) { token++; return }
  targetId.value = props.room?.id ?? (choices.value.length === 1 ? choices.value[0].id : undefined)
  source.value = 'student'
  void load()
}, { immediate: true })
watch([query, college, major], () => { page.value = 1 })
async function save() {
  const room = target.value
  if (!room || !selected.value.length || saving.value) return
  const list = [...selected.value]
  saving.value = true
  done.value = 0
  let added = 0
  let skipped = 0
  const failed: string[] = []
  try {
    for (const entry of list) {
      try {
        if ('studentNo' in entry) {
          await joinFoundationStudent(room.id, entry.foundationStudentId ?? entry.id)
          added++
        } else {
          const { data } = await joinFoundationClassStudents(room.id, entry.foundationClassId ?? entry.id)
          added += data.addedCount
          skipped += data.skippedCount
        }
      } catch {
        failed.push('name' in entry ? entry.name : entry.className)
      }
      done.value++
    }
    visible.value = false
    emit('saved', room.id, roomLabel(room) + ' 已添加 ' + added + ' 人' +
      (skipped ? '，跳过 ' + skipped + ' 人' : '') +
      (failed.length ? '。' + failed.length + ' 项未成功，请核对后重试。' + failed.slice(0, 5).join('、') : '。'))
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-dialog v-model="visible" title="添加学生" width="min(820px,94vw)" destroy-on-close
    :show-close="!saving" :close-on-click-modal="false" :close-on-press-escape="!saving">
    <div class="inline-notice" v-if="room">添加至 <strong>{{ roomLabel(room) }}</strong></div>
    <el-form v-else label-position="top" @submit.prevent>
      <el-form-item label="目标教学班" required>
        <el-select popper-class="teaching-options" :show-arrow="false" v-model="targetId" filterable :disabled="saving" placeholder="请选择一个开放的教学班">
          <el-option v-for="r in choices" :key="r.id" :value="r.id" :label="roomLabel(r)" />
        </el-select>
      </el-form-item>
    </el-form>
    <el-tabs v-model="source" @tab-change="load">
      <el-tab-pane label="从学生库选择" name="student" :disabled="saving" />
      <el-tab-pane label="按行政班添加" name="class" :disabled="saving" />
    </el-tabs>
    <div v-if="problem" class="inline-notice" role="alert">{{ problem }} <el-button link type="primary" @click="load">重试</el-button></div>
    <div v-else>
      <div class="lookup">
        <el-input v-model="query" :disabled="saving" :prefix-icon="Search" clearable aria-label="搜索名单"
          :placeholder="source === 'student' ? '姓名、学号或邮箱' : '行政班名称'" />
        <el-select popper-class="teaching-options" :show-arrow="false" v-model="college" :disabled="saving" placeholder="全部院系" aria-label="筛选院系" filterable clearable>
          <el-option v-for="name in colleges" :key="name" :value="name" />
        </el-select>
        <el-select popper-class="teaching-options" :show-arrow="false" v-model="major" :disabled="saving" placeholder="全部专业" aria-label="筛选专业" filterable clearable>
          <el-option v-for="name in majors" :key="name" :value="name" />
        </el-select>
      </div>
      <el-table ref="table" v-loading="loading" :key="source" :data="rows" row-key="id" max-height="310"
        @selection-change="selected = $event">
        <el-table-column type="selection" :reserve-selection="true" :selectable="() => !saving" width="42" />
        <el-table-column :label="source === 'student' ? '姓名 / 学号' : '行政班 / 人数'" min-width="150">
          <template #default="{ row }">
            <b>{{ source === 'student' ? row.name : row.className }}</b>
            <span class="subtext">{{ source === 'student' ? row.studentNo : (row.studentCount ?? '—') + ' 人' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="院系 / 专业" min-width="142">
          <template #default="{ row }">{{ row.college || '—' }}<span class="subtext">{{ row.major || '—' }}</span></template>
        </el-table-column>
        <el-table-column v-if="source === 'student'" label="学校 / 邮箱" min-width="170">
          <template #default="{ row }">{{ row.school || '—' }}<span class="subtext">{{ row.email || '—' }}</span></template>
        </el-table-column>
        <template #empty>
          <template v-if="!loading">
            {{ records.length ? '没有匹配的记录。' : '当前库中暂无可选记录。' }}
            <el-button v-if="records.length" link type="primary" @click="clear">清除筛选</el-button>
          </template>
        </template>
      </el-table>
      <ListPager v-model:page="page" v-model:size="size" :total="filtered.length" unit="条" />
      <div class="button-row">
        <span aria-live="polite">已选 {{ selected.length }} {{ source === 'student' ? '名学生' : '个行政班' }}（含其他页）</span>
        <el-button v-if="selected.length" link type="primary" :disabled="saving" @click="table?.clearSelection()">清空选择</el-button>
      </div>
    </div>
    <template #footer>
      <el-button :disabled="saving" @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="!target || !selected.length || loading" @click="save">
        {{ saving ? '正在添加 ' + done + ' / ' + selected.length : '加入教学班' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.lookup { display:grid;grid-template-columns:1.4fr 1fr 1fr;gap:10px;margin-bottom:12px }
@media(max-width:660px) {
  .lookup { grid-template-columns:repeat(2,minmax(0,1fr)) }
  .lookup .el-input { grid-column:1 / -1 }
}
</style>
