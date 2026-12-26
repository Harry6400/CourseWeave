<script setup lang="ts">
import TeachingSelect from '../components/TeachingSelect.vue'
import { computed, ref } from 'vue'
import { classCourseName, type TeachingClass } from '../api/classes'
import { courseInfo, exportSheet, roomLabel } from './data'

const props = defineProps<{ rooms: TeachingClass[]; current: number }>()
const emit = defineEmits<{ select: [id: number] }>()
const directory = ref<HTMLDetailsElement>()
const query = ref('')
const department = ref('')
const semester = ref('')
const headings = ['课程名称', '课程编号', '院系', '学分', '学时', '学期', '考核方式', '教学班', '授课教师', '教材']
const rows = computed(() => {
  const groups = new Map<number, string[]>()
  for (const room of props.rooms) {
    const id = room.courseId ?? room.id
    if (!groups.has(id)) groups.set(id, [])
    groups.get(id)!.push(roomLabel(room))
  }
  return props.rooms.filter(room => room.id === room.courseId).map(room => {
    const info = courseInfo(room)
    const name = classCourseName(room)
    const teacher = String(info.teacher || room.teacherName || '')
    const faculty = String(info.department || '')
    const term = room.semester || ''
    const words = [name, info.courseCode, teacher, faculty].join(' ').toLowerCase()
    const cells = [name, info.courseCode, faculty, info.credit, info.hours, term, info.examType,
      groups.get(room.id)?.join('、'), teacher, info.textbook].map(v => String(v ?? ''))
    return { id: room.id, name, teacher, faculty, term, words, cells }
  })
})
const faculties = computed(() => [...new Set(rows.value.map(r => r.faculty).filter(Boolean))])
const terms = computed(() => [...new Set(rows.value.map(r => r.term).filter(Boolean))])
const results = computed(() => rows.value.filter(row =>
  (!department.value || row.faculty === department.value) && (!semester.value || row.term === semester.value) &&
  row.words.includes(query.value.trim().toLowerCase())))
function choose(id: number) {
  emit('select', id)
  if (directory.value) directory.value.open = false
}
</script>

<template>
  <details ref="directory" class="surface directory">
    <summary>查找其他课程与批量导出 · {{ rows.length }} 门课</summary>
    <div class="filters">
      <input v-model="query" type="search" aria-label="查找课程" placeholder="课程名、编号、教师或院系" />
      <TeachingSelect v-model="department" label="按院系筛选课程"
        :options="[{ value: '', label: '全部院系' }, ...faculties.map(value => ({ value, label: value }))]" />
      <TeachingSelect v-model="semester" label="按学期筛选课程"
        :options="[{ value: '', label: '全部学期' }, ...terms.map(value => ({ value, label: value }))]" />
      <el-button :disabled="!results.length" @click="exportSheet('课程列表', [headings, ...results.map(item => item.cells)])">
        导出 {{ results.length }} 门课程
      </el-button>
    </div>
    <p v-if="!results.length" role="status">没有符合条件的课程。</p>
    <div class="matches">
      <button v-for="item in results" :key="item.id" type="button" :aria-current="current === item.id" @click="choose(item.id)">
        <b>{{ item.name }}</b>
        <span>{{ item.cells[1] || '未编号' }}</span>
        <span>{{ [item.teacher, item.faculty].filter(Boolean).join(' · ') }}</span>
        <span>{{ item.term }}</span>
        <span>{{ current === item.id ? '当前课程' : '查看详情 →' }}</span>
      </button>
    </div>
  </details>
</template>

<style scoped>
.directory{margin-bottom:16px;padding:14px 20px;color:var(--blue);font-size:14px}
summary{cursor:pointer;font-weight:600}
.filters,.matches button{display:flex;flex-wrap:wrap;gap:10px;align-items:center}
.filters{margin:15px 0}
input{border:1px solid #b8ccf5;border-radius:7px;min-width:0;max-width:100%;padding:8px;background:white;color:inherit;font:inherit}
input{flex:1 1 210px}
.filters .teaching-select { flex: 1 1 148px; max-width: 100%; }
.matches{max-height:300px;overflow:auto}
.matches button{border:none;border-top:1px solid var(--soft);background:white;color:inherit;font:inherit;cursor:pointer;width:100%;justify-content:space-between;padding:12px;text-align:left;overflow-wrap:anywhere}
.matches button:hover,.matches button[aria-current=true]{background:var(--soft)}
.matches button { display:grid; grid-template-columns: minmax(160px, 1.5fr) .7fr 1fr 1.2fr auto; padding:13px 15px; color:var(--muted); font-size:13px }
.matches b { color:var(--ink); font-size:14px; font-weight:600 }
.matches button span:last-child { color:var(--blue) }
@container (max-width: 780px) {
  .matches button { grid-template-columns:minmax(0,1fr) auto; gap:6px }
  .matches button span:last-child { grid-column:2;grid-row:1 }
}
</style>
