<script setup lang="ts">
import { useTeachingContext } from '../navigation/context'
import { computed, inject, onMounted, ref, shallowRef, watch } from 'vue'
import { routeLocationKey, routerKey } from 'vue-router'
import {
  ArrowRight,
  Collection,
  Document,
  Setting,
  EditPen,
  FolderOpened,
  Refresh,
  School,
  Share,
  User,
} from '@element-plus/icons-vue'
import { loadOverview } from '../workbench/loadOverview'
import type { TeachingOverview } from '../api/overview'
import ClassBrief from '../workbench/ClassBrief.vue'
import AllCourses from '../workbench/AllCourses.vue'
import CourseArt from '../workbench/CourseArt.vue'
import FeatureIndex from '../navigation/FeatureIndex.vue'
import FirstLesson from '../workbench/FirstLesson.vue'
import { COURSE_NAME } from '../course'
import { useTeachingChanges, type TeachingChange } from '../flow/changes'

const changed = ref<TeachingChange[]>([])
const notebookChange = ref(0)
const changeLabels = { graph:'图谱', materials:'资料', studio:'备课记录', classes:'班级' }
useTeachingChanges((updates) => {
  if (!changed.value.length && !loading.value && room.value && briefGraph.value &&
      updates.size === 1 && updates.has('studio')) {
    notebookChange.value++
    return
  }
  changed.value = [...new Set([...changed.value, ...updates])]
})
const loading = ref(false)
const failed = ref(false)
const route = inject(routeLocationKey, undefined)
const router = inject(routerKey, undefined)
const data = shallowRef<TeachingOverview>()
const allCourses = ref(route?.query.scope === 'all')
const classes = computed(() => data.value?.rooms ?? [])
const resources = computed(() => data.value?.recent)
const graph = computed(() => data.value?.graph)
const course = computed(() => classes.value[0])
const openClasses = computed(() => classes.value.filter((c) => c.status === 'OPEN'))
const requested = ref(route?.query.classId)
const current = computed(() => openClasses.value.find((c) => String(c.id) === requested.value))
const room = computed(() => current.value?.id)
const graphLink = computed(() => ({
  path: '/teacher/knowledge-graph',
  query: { classId: room.value },
}))
function select(id: number) {
  if (!openClasses.value.some((c) => c.id === id)) return
  requested.value = String(id)
  if (router && route) void router.replace({ path: route.path, query: { ...route.query, classId: id, lessonClass: undefined, time: undefined, catalogNodeId: route.query.lessonClass ? undefined : route.query.catalogNodeId } })
}
watch(
  () => route?.query.classId,
  (id) => {
    requested.value = id === undefined ? openClasses.value[0]?.id.toString() : id
  },
)
const confirmed = computed(() => graph.value?.nodes.filter((n) => n.status === 'CONFIRMED'))
const complete = computed(() => confirmed.value?.length === data.value?.confirmedCount)
const briefGraph = computed(() => {
  const g = graph.value
  if (!g || !complete.value || !confirmed.value?.length || !Array.isArray(g.edges)) return
  if (confirmed.value.length > 4000 || g.edges.length > 60000) return
  if (g.courseId === course.value?.id && Number.isSafeInteger(g.graphVersion) && g.graphVersion >= 0) return g
})
const firstLesson = computed(() => !!room.value && data.value?.confirmedCount === 0 && !confirmed.value?.length)
const unlinked = computed(() => {
  if (!complete.value || !confirmed.value?.length || !resources.value) return
  const linked = new Set(data.value?.linked)
  if (data.value?.partial && !linked.size) return
  return confirmed.value.filter((n) => !linked.has(n.id))
})
const stats = computed(() => [
  { label: '开放教学班', count: openClasses.value.length, icon: School, path: 'classes' },
  { label: '我的学生', count: data.value?.studentCount, icon: User, path: 'students' },
  { label: '课程资源', count: data.value?.resourceCount, icon: FolderOpened, path: 'resources' },
  { label: '已确认知识点', count: data.value?.confirmedCount, icon: Share, path: 'knowledge-graph' },
])

async function load() {
  if (loading.value) return
  changed.value=[]
  loading.value = true
  failed.value = false
  try {
    data.value = await loadOverview()
    // Keep the original id on refresh so an archived class never redirects an upload to another room.
    if (requested.value === undefined) requested.value = openClasses.value[0]?.id.toString()
  } catch {
    failed.value = true
  } finally {
    loading.value = false
  }
}
onMounted(load)
useTeachingContext(() => course.value && !allCourses.value
  ? { courseId: course.value.id, classId: room.value, python: true } : undefined)
</script>

<template>
  <main class="overview" :aria-busy="loading">
    <el-skeleton v-if="loading || (!data && !failed)" :rows="8" animated />
    <el-result v-else-if="failed" icon="warning" title="课程概览加载失败">
      <template #extra><el-button @click="load">重新加载</el-button></template>
    </el-result>
    <div class="workbench-scopes" v-if="data?.hasOtherCourses && course && !loading && !failed" role="group" aria-label="统计范围">
      <button type="button" :aria-pressed="!allCourses" @click="allCourses = false">Python 课程</button>
      <button type="button" :aria-pressed="allCourses" @click="allCourses = true">全部课程</button>
    </div>
    <template v-if="data && !loading && !failed">
    <AllCourses v-if="data.hasOtherCourses && (!course || allCourses)" :legacy-rooms="data.legacyRooms" />
    <el-empty v-else-if="!course" description="先开设 Python 课程并创建首个教学班，再用示例图谱或自己的讲义备课。">
      <RouterLink class="primary" to="/teacher/courses?action=create"
        >开设课程 <el-icon><ArrowRight /></el-icon
      ></RouterLink>
    </el-empty>
    <template v-else>
      <header v-if="!room || !briefGraph" class="compact">
        <div class="identity">
          <div class="term">
            <el-icon><Collection /></el-icon
            >{{ current?.semester || '课程概览' }}
          </div>
          <h1>{{ COURSE_NAME }}</h1>
          <div class="actions links">
            <RouterLink to="/teacher/courses"><el-icon><Setting /></el-icon>课程管理</RouterLink>
            <RouterLink :to="'/teacher/courses/' + course.id + '/catalog'"><el-icon><Collection /></el-icon>课程目录</RouterLink>
          </div>
        </div>
        <div v-if="room && !briefGraph" class="room-tools">
          <label>
            当前教学班
            <select
              :value="room"
              aria-label="切换工作台教学班"
              @change="select(Number(($event.target as HTMLSelectElement).value))"
            >
              <option v-for="c in openClasses" :key="c.id" :value="c.id">#{{ c.id }} · {{ c.className }}</option>
            </select>
          </label>
          <div class="actions links">
            <RouterLink :to="{ path: '/teacher/resources', query: { action: 'upload', classId: room } }">
              上传资料
            </RouterLink>
            <RouterLink :to="{ path: '/teacher/studio', query: { classId: room, panel: 'library' } }">
              本班教案库
            </RouterLink>
            <button type="button" aria-label="刷新工作台" title="刷新工作台" @click="load">
              <el-icon><Refresh /></el-icon>
            </button>
          </div>
        </div>
        <div class="actions shortcuts" v-if="!firstLesson">
          <RouterLink class="secondary" :to="graphLink"
            ><el-icon><Share /></el-icon>知识图谱</RouterLink
          >
          <RouterLink v-if="room" class="primary" :to="{ path: '/teacher/studio', query: { classId: room } }"
            ><el-icon><EditPen /></el-icon>教学设计</RouterLink
          >
          <RouterLink v-else class="primary" :to="'/teacher/courses/' + course.id + '/classes'"
            >管理教学班</RouterLink
          >
        </div>
      </header>
      <header v-else class="home">
        <CourseArt/>
        <div class="identity">
          <div class="term"><el-icon><Collection /></el-icon>{{ current?.semester || '教学工作台' }}</div>
          <h1>{{ COURSE_NAME }}</h1>
          <label>当前教学班
            <select :value="room" aria-label="切换工作台教学班" @change="select(Number(($event.target as HTMLSelectElement).value))">
              <option v-for="c in openClasses" :key="c.id" :value="c.id">{{ c.className }} · #{{ c.id }}</option>
            </select>
          </label>
        </div>
        <FeatureIndex :scope="{ courseId: course.id, classId: room, overview: data, stale: !!changed.length, requireClass: true }" />
      </header>
      <div v-if="changed.length" role="status" class="sync">
        <span>其他页面更新了{{changed.map(key=>changeLabels[key]).join('、')}}，建议与统计可能已变化。</span>
        <button @click="load" type="button"><el-icon><Refresh /></el-icon> 重新核对</button>
      </div>
      <div v-if="stats.some((item) => item.count == null)" class="warning" role="alert">
        部分统计暂时无法核对，以「—」表示。
        <el-button text :icon="Refresh" @click="load">重试</el-button>
      </div>
      <div v-if="!openClasses.length" class="warning" role="status">
        当前没有开放的教学班。请在「管理教学班」中新建教学班，再上传资料或备课。
      </div>
      <div v-else-if="!room" class="warning actions" role="alert">
        原教学班已不可用，请另选一个开放班。
        <select
          aria-label="重新选择工作台教学班"
          @change="select(Number(($event.target as HTMLSelectElement).value))"
        >
          <option value="">请选择</option>
          <option v-for="c in openClasses" :key="c.id" :value="c.id">{{ c.className }} · #{{ c.id }}</option>
        </select>
      </div>
      <FirstLesson v-if="firstLesson && room" :room="room" />
      <div v-else-if="room && !briefGraph && data?.confirmedCount" class="warning" role="status">
        {{ !graph ? '图谱超出首页分析范围或暂不可用。' : '工作台暂时无法分析完整图谱。' }}
        请进入知识图谱查看，仍可为本班备课。
      </div>
      <FeatureIndex v-if="!briefGraph || !room"
        :scope="{ courseId: course.id, classId: room, overview: data, stale: !!changed.length, requireClass: true }" />
      <ClassBrief
        v-if="room && briefGraph"
        hide-picker
        :graph="briefGraph"
        :stale="changed.length > 0"
        :notebook-change="notebookChange"
        :rooms="openClasses"
        :room="room"
        @update:room="select"
        @refresh="load"
      />
      <nav aria-label="教学概览">
        <RouterLink
          v-for="link in stats"
          :key="link.path"
          :to="link.path === 'knowledge-graph' ? graphLink : '/teacher/' + link.path"
        >
          <el-icon class="symbol"><component :is="link.icon" /></el-icon>
          <span
            >{{ link.label }}<strong>{{ link.count ?? '—' }}</strong></span
          >
          <el-icon class="drill"><ArrowRight /></el-icon>
        </RouterLink>
      </nav>
      <details class="overview-extra">
        <summary>{{ confirmed && unlinked ? '查看全课资料关联、教学班与最近上传' : '查看教学班与最近上传' }}</summary>
      <section class="coverage" v-if="confirmed && unlinked">
        <h2>
          全课资料关联
          <RouterLink :to="graphLink"
            >查看图谱 <el-icon><ArrowRight /></el-icon
          ></RouterLink>
        </h2>
        <div>
          按课程资源上的关联标记统计，含手工标记。已有标记的知识点
          <b>
            {{ data?.partial ? '至少 ' : '' }}{{ confirmed.length - unlinked.length }} / {{ confirmed.length }}
          </b>
        </div>
        <progress
          :value="confirmed.length - unlinked.length"
          :max="confirmed.length"
          aria-label="已关联资料的知识点"
        ></progress>
        <p v-if="data?.partial">部分历史标记无法核实，实际关联数可能更多。</p>
        <div v-else-if="unlinked.length" class="actions">
          <span>待关联 {{ unlinked.length }} 个</span>
          <RouterLink
            v-for="node in unlinked.slice(0, 5)"
            :key="node.id"
            :to="{ path: graphLink.path, query: { classId: room, nodeId: node.id, courseId: briefGraph?.courseId, v: briefGraph?.graphVersion } }"
            >{{ node.nodeName }}</RouterLink
          >
        </div>
      </section>
      <div class="panels">
        <section>
          <h2>教学班 <RouterLink :to="'/teacher/courses/' + course.id + '/classes'">教学班管理</RouterLink></h2>
          <RouterLink v-for="item in classes.slice(0, 6)" :key="item.id" class="row"
            :to="{ path: '/teacher/classes', query: { classId: item.id } }">
            <span>{{ item.className }} · #{{ item.id }}<small v-if="room === item.id" class="active-room">当前</small></span>
            <small>{{ item.status === 'OPEN' ? '开放' : '未开放' }} · {{ item.studentCount ?? '—' }} 人</small>
          </RouterLink>
        </section>
        <section>
          <h2>最近上传 <RouterLink to="/teacher/resources">全部资料</RouterLink></h2>
          <p v-if="!resources">资源列表暂不可用。</p>
          <p v-else-if="!resources.length">还没有上传教学资源。</p>
          <RouterLink
            v-for="file in resources?.slice(0, 5)"
            :key="file.id"
            class="row"
            :to="{ path: '/teacher/resources', query: { resourceId: file.id } }"
          >
            <span class="file-title"><el-icon><Document /></el-icon>{{ file.resourceTitle || file.fileName }}</span
            ><small>{{ file.createdAt?.slice(0, 10) }}</small>
          </RouterLink>
        </section>
      </div>
      </details>
    </template>
    </template>
  </main>
</template>

<style scoped>
.workbench-scopes { display:flex; gap:4px; background:#dce7fc; width:fit-content; padding:4px; border-radius:11px; }
.workbench-scopes button { border:0; background:transparent; color:var(--blue); border-radius:8px; font:inherit; cursor:pointer; padding:8px 16px; }
.workbench-scopes button[aria-pressed="true"] { background:white; color:var(--blue); font-weight:600; box-shadow:0 2px 6px #174a3710; }
.overview {
  --forest:var(--blue);
  --line:#dce7fc;

  padding:var(--page-pad);
  display:grid;
  grid-template-columns:minmax(0,1fr);
  align-content:start;
  max-width:1680px;
  margin:auto;
  gap:16px;
  min-height:100%;
  color:var(--ink);
  font-size:14px;
  container-type:inline-size;
}
header,nav,section{
  min-width:0;
  background:white;
  border:1px solid var(--line);
  border-radius:16px;
  padding:22px 25px;
  box-shadow:0 3px 8px #25494704;
}
header{
  position:relative;
  isolation:isolate;
  overflow:hidden;
  padding:19px 28px;
  background:linear-gradient(112deg,#fff 0%,var(--wash) 36%,#dce7fc);
  border-color:#dce7fc;
}
.home .identity{max-width:65%;margin-bottom:15px}
.home .course-art{height:180px;width:min(34%,410px);z-index:-1}
.home label{display:flex;align-items:center;gap:10px;font-size:13px;color:var(--blue)}
.home select{min-width:0;max-width:min(68%,320px);padding:6px 7px}
.home h1{font-size:clamp(22px,2.1vw,29px)}
.overview-extra{min-width:0}
.overview-extra summary{cursor:pointer;color:var(--blue);font-weight:600;padding:10px 3px}
.overview-extra[open]{display:grid;gap:13px}
@container (max-width:740px){
  .home .identity{max-width:100%}
  .home .course-art{display:none}
}
.compact, h2, .row, .warning{
  display:flex;
  align-items:center;
  gap:14px;
  justify-content:space-between;
}
.compact,.actions{flex-wrap:wrap}
h1{margin:5px 0 8px; font-size:clamp(23px,2.33vw,33px); letter-spacing:-.025em; line-height:1.35}
h2{font-size:17px; margin:0 0 14px}
.actions,.term,a,.file-title,.room-tools button{
  display:inline-flex; align-items:center; gap:7px;
}
.actions,.term,a,.room-tools button{font-size:14px;text-decoration:none;font-weight:550;color:var(--blue)}
.term{font-size:13px;color:var(--blue)}
.term i{font-size:16px}
.actions{gap:12px}
.links{gap:22px}
.links a{color:var(--muted);min-height:28px;font-size:13px}
.links a:hover,a:hover{color:var(--blue-dark);text-decoration:underline}
.links i,.file-title i{font-size:16px;color:var(--blue)}
header:not(.compact) .shortcuts{margin-top:12px}
.sync{display:flex;gap:8px 16px;align-items:center;justify-content:space-between;flex-wrap:wrap;background:var(--soft);color:var(--blue);padding:10px 16px;border-radius:10px}
.sync button{border:0;cursor:pointer;color:var(--blue);font:inherit;font-weight:600;background:none;display:flex;align-items:center;gap:6px;padding:4px}
.room-tools{display:grid;gap:7px;min-width:0;max-width:100%}
.room-tools label{display:flex;align-items:center;gap:8px;font-weight:600}
select,.room-tools button{border:1px solid #b8ccf5;background:white;color:var(--blue);border-radius:8px;padding:8px;max-width:100%;min-width:0;cursor:pointer;font:inherit}
.room-tools button{color:var(--forest)}
a:focus-visible,button:focus-visible,select:focus-visible{outline:3px solid var(--blue);outline-offset:3px}
.primary,.secondary{border:1px solid #b8ccf5;border-radius:9px;background:white; color:var(--blue);padding:10px 17px;min-height:40px}
.primary i,.secondary i{font-size:17px}
.primary,.primary:hover{background:var(--forest);color:white;border-color:transparent;box-shadow:0 3px 7px #156e6215}
.primary:hover{background:var(--blue-dark);text-decoration:none}
.secondary:hover{border-color:var(--forest);text-decoration:none}
.warning{background:#fff5e5;color:#804600;padding:12px 16px;border-radius:9px;line-height:1.6;flex-wrap:wrap}
nav,.panels{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:18px}
nav{gap:0;padding:12px 4px}
nav a{
  padding:4px clamp(14px,2.3vw,42px);
  gap:15px;
  font-weight:500;
  color:var(--muted);
  border-right:1px solid var(--line);
}
nav a:last-child{border-right:0}
nav a:hover{text-decoration:none}
.symbol{font-size:21px;background:var(--soft);color:var(--blue);border-radius:13px;padding:12px;box-sizing:content-box;flex-shrink:0}
nav a:nth-child(2) .symbol{background:#eaf2fe;color:var(--muted)}
nav a:nth-child(3) .symbol{background:#fff4df;color:#996113}
nav a:nth-child(4) .symbol{background:#f2effd;color:#6f58a1}
.drill{margin-left:auto;color:#72809b}
a:hover .drill{color:var(--forest)}
nav strong{display:block;font-weight:650;font-size:26px;color:var(--ink);line-height:1.3;margin-top:2px;font-variant-numeric:tabular-nums}
.panels{grid-template-columns:repeat(2,minmax(0,1fr))}
.row{padding:14px 0;border-top:1px solid var(--line);overflow-wrap:anywhere}
.row:last-child{padding-bottom:0}
small,p{font-size:13px;color:var(--muted)}
small{flex-shrink:0}
.active-room{font-size:12px;color:var(--blue);background:var(--soft);border-radius:5px;padding:3px 7px;margin-left:8px}
progress{width:100%;height:10px;accent-color:var(--blue);display:block;margin:12px 0 18px}
.coverage .actions a{padding:6px 10px; background:var(--soft); border-radius:7px;overflow-wrap:anywhere;font-size:13px}
@container(max-width:920px){
  nav a{padding-inline:16px;gap:10px}
  .drill{display:none}
  header{padding:22px 24px}
}
@container(max-width:740px){
  .links{gap:12px}
  .course-art{width:44%;right:0}
  nav a{flex-direction:column;align-items:center;gap:5px;padding:1px 6px;font-size:13px;text-align:center}
  .symbol{padding:8px;font-size:19px}
  nav strong{font-size:22px}
  .panels{grid-template-columns:1fr;gap:12px}
}
@media(max-width:760px){.overview{padding:12px;gap:12px}}
@container(max-width:522px){
  .course-art{display:none}
  header:not(.compact) .identity,header:not(.compact) .shortcuts{max-width:100%}
  nav{grid-template-columns:1fr 1fr;gap:14px 0}
  nav a{flex-direction:row;text-align:left}
  nav a:nth-child(2){border:0}
}
@container(max-width:430px){
  header,section{padding:16px}
  .room-tools label{flex-wrap:wrap}
  .room-tools,.room-tools select{width:100%}
  .links{gap:6px 14px}
  .shortcuts{display:flex}
  .shortcuts a{flex:1;justify-content:center;padding-inline:6px;min-width:114px}
  nav a{font-size:13px;padding:2px 12px}
  nav strong{font-size:22px}
  .symbol{font-size:17px;padding:8px;border-radius:9px}
  .row{flex-wrap:wrap;gap:5px}
}
</style>
