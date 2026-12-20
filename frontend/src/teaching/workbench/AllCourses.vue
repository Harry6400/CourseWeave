<script setup lang="ts">
import { computed, onMounted, ref, shallowRef } from 'vue'
import { ArrowRight, Collection, FolderOpened, Share, User, School } from '@element-plus/icons-vue'
import { classCourseName, type TeachingClass } from '../api/classes'
import { getTeacherStudents } from '../api/teacherStudents'
import { getAllResources } from '../api/resources'
import { getAllOverview, type AllCoursesOverview } from '../api/overview'
import { getKnowledgeGraph } from '../api/knowledge'
import FindButton from '../navigation/FindButton.vue'

const props = defineProps<{ legacyRooms?: TeachingClass[] }>()
const loading = ref(true)
const failed = ref(false)
const summary = shallowRef<AllCoursesOverview>()
const classes = computed(() => summary.value?.rooms ?? [])
const resources = computed(() => summary.value?.recent ?? [])
const course = computed(() => classes.value[0])
const multipleCourses = computed(() => new Set(classes.value.map(item => item.courseId)).size > 1)
const links = computed(() => [
  { label: '班级管理', detail: '教学班总数', count: classes.value.length, icon: School, path: 'classes' },
  { label: '学生管理', detail: '跨班去重的学生人数', count: summary.value?.studentCount, icon: User, path: 'students',
    query: { allCourses: 'true' } },
  { label: '教学资源', detail: '全部班级的资源总数', count: summary.value?.resourceCount, icon: FolderOpened, path: 'resources' },
  { label: '知识图谱', detail: '按课程汇总的知识点数', count: summary.value?.nodeCount, icon: Share, path: 'knowledge-graph',
    query: !multipleCourses.value && course.value ? { courseId: course.value.courseId } : undefined },
])

// Older servers return individual pages and one graph per course.
async function legacy(roster: TeachingClass[]): Promise<AllCoursesOverview> {
  const rooms = roster.map(item => ({
    ...item, courseId: item.courseId ?? item.id, courseName: classCourseName(item),
  }))
  const ids = [...new Set(rooms.map(item => item.courseId))]
  const [people, files, graphs] = await Promise.all([
    getTeacherStudents({ pageSize: 1 }), getAllResources(), Promise.all(ids.map(id => getKnowledgeGraph(id))),
  ])
  const recent = files.sort((a,b) => (b.createdAt || '').localeCompare(a.createdAt || '') || b.id - a.id)
  return { rooms, studentCount: people.data.total, resourceCount: files.length,
    nodeCount: graphs.reduce((sum, item) => sum + item.data.nodes.length, 0), recent: recent.slice(0, 6) }
}

async function load() {
  loading.value = true
  failed.value = false
  try {
    summary.value = props.legacyRooms ? await legacy(props.legacyRooms) : (await getAllOverview()).data
  } catch {
    failed.value = true
  } finally {
    loading.value = false
  }
}
onMounted(load)
</script>

<template>
  <div v-loading="loading" class="all-courses">
    <el-result v-if="failed" icon="warning" title="课程概览加载失败">
      <template #extra><el-button @click="load">重新加载</el-button></template>
    </el-result>
    <template v-else-if="!loading">
      <header>
        <div>
          <span class="term"><el-icon><Collection /></el-icon>课程大脑</span>
          <h1>{{ multipleCourses ? '全部课程' : course?.courseName || '课程概览' }}</h1>
        </div>
        <FindButton :course-id="multipleCourses ? undefined : course?.courseId" />
        <RouterLink class="primary" :to="course ? '/teacher/courses' : '/teacher/courses?action=create'">
          {{ course ? '课程管理' : '开设课程' }} <el-icon><ArrowRight /></el-icon>
        </RouterLink>
      </header>
      <nav aria-label="教学概览">
        <RouterLink v-for="link in links" :key="link.path" :title="link.detail"
          :to="{ path: '/teacher/' + link.path, query: link.query }">
          <el-icon><component :is="link.icon" /></el-icon>
          <span>{{ link.label }}<strong>{{ link.count }}</strong></span>
        </RouterLink>
      </nav>
      <div class="panels">
        <section>
          <h2>教学班 <RouterLink to="/teacher/classes">管理班级</RouterLink></h2>
          <p v-if="!classes.length">开设课程后，可在这里查看教学班。</p>
          <RouterLink v-for="item in classes.slice(0, 6)" :key="item.id" class="row"
            :to="{ name: 'teacher-classes', query: { classId: item.id } }">
            <span>{{ multipleCourses ? item.courseName + ' · ' : '' }}{{ item.className }}</span>
            <small>{{ item.studentCount ?? 0 }} 人</small>
          </RouterLink>
        </section>
        <section>
          <h2>最近上传 <RouterLink to="/teacher/resources">教学资源</RouterLink></h2>
          <p v-if="!resources.length">还没有上传教学资源。</p>
          <RouterLink v-for="file in resources.slice(0, 6)" :key="file.id" class="row"
            :to="{ name: 'teacher-resources', query: { resourceId: file.id } }">
            <span>{{ file.resourceTitle || file.fileName }}</span><small>{{ file.createdAt?.slice(0, 10) }}</small>
          </RouterLink>
        </section>
      </div>
    </template>
  </div>
</template>

<style scoped>
.all-courses { min-height: 300px; color: var(--ink); font-size: 14px; }
header, nav a, section { background: white; border-radius: 12px; padding: 24px; border: 1px solid var(--soft); }
header, h2, .row { display: flex; justify-content: space-between; align-items: center; gap: 14px; }
header { flex-wrap: wrap; padding: 32px 26px; background: linear-gradient(105deg, #fff 38%, var(--soft)); }
h1 { text-wrap: balance; font-size: clamp(22px, 2vw, 30px); margin: 10px 0 0; line-height: 1.35; }
h2 { margin: 0 0 16px; font-size: 17px; }
a, .term { display: inline-flex; align-items: center; gap: 8px; color: var(--blue); text-decoration: none; font-size: 14px; font-weight: 500; }
a:hover { text-decoration: underline; }
.primary { padding: 11px 16px; border-radius: 8px; color: white; background: var(--blue); }
nav, .panels { display: grid; grid-template-columns: repeat(4,minmax(0,1fr)); gap: 16px; margin-top: 18px; }
nav a { gap: 16px; color: #394968; }
nav a:hover { border-color: #486fd0; text-decoration: none; }
nav .el-icon { font-size: 22px; color: var(--blue); background: var(--soft); padding: 12px; box-sizing: content-box; border-radius: 12px; }
strong { display: block; font-size: 26px; margin-top: 3px; color: var(--ink); }
.panels { grid-template-columns: repeat(2,minmax(0,1fr)); }
.row { color: var(--ink); font-weight: 400; padding: 15px 0; border-top: 1px solid var(--wash); overflow-wrap: anywhere; }
small, p { color: var(--muted); font-size: 13px; }
small { flex-shrink: 0; }
p { text-align: center; margin: 48px 0; }
@media (max-width: 1060px) { nav { grid-template-columns: repeat(2,minmax(0,1fr)); } }
@media (max-width: 760px) {
  .panels { grid-template-columns: 1fr; }
  nav, .panels { gap: 10px; margin-top: 10px; }
  section, header { padding: 16px; }
  nav a { padding: 14px; gap: 6px; flex-wrap: wrap; }
  nav .el-icon { display: none; }
}
</style>
