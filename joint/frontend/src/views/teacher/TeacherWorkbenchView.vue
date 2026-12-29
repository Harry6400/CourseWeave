<script setup lang="ts">
import ListOverview from '../../components/shared/ListOverview.vue'
import SegmentedControl from '../../components/shared/SegmentedControl.vue'
import { useListTable } from '../../composables/useListTable'
import { computed, onMounted, ref } from 'vue'
import { ArrowDown, Plus, Tickets, OfficeBuilding, User, EditPen, DataLine } from '@element-plus/icons-vue'
import { useRoute, useRouter } from 'vue-router'
import { getDashboardOverview, type DashboardOverview } from '../../api/teacherDashboard'
import { teaching } from '../../stores/teaching'

const router = useRouter()
const route = useRoute()
const dashboard = ref<DashboardOverview>()
const indicators = {
  '教学班': { icon: OfficeBuilding, tone: 'blue' },
  '学生总人数': { icon: User, tone: 'primary' },
  '待批改任务': { icon: EditPen, tone: 'warning' },
  '本周到期任务提交率': { icon: DataLine, tone: 'success' },
} as const
const stats = computed(() => (dashboard.value?.kpiCards ?? []).map(card => ({
  label: card.label,
  value: card.value,
  unit: card.unit,
  noteTitle: '本周一至周日截止的任务，按已提交人次与应交人次计算',
  note: card.expected ? card.submitted + ' / ' + card.expected + ' 人次' : undefined,
  ...(indicators[card.label as keyof typeof indicators] ?? { icon: Tickets, tone: 'primary' as const }),
})))
const failed = ref(false)
const page = ref(Math.max(1, Number.parseInt(String(route.query.page)) || 1))
const filter = ref(['待批改','待发布'].includes(String(route.query.filter)) ? String(route.query.filter) : '')
function submissions(id:number) {
  void router.push({path:'/teacher/tasks/'+id+'/submissions',query:{
    fromWorkbench:'1',filter:filter.value || undefined,page:page.value,classId:teaching.classId || undefined,
  }})
}
const filtered = computed(() => (dashboard.value?.recentTasks || []).filter(t => !filter.value || t.status === filter.value))
async function load() {
  failed.value = false
  try {
    dashboard.value = (await getDashboardOverview({classId:teaching.classId || undefined, semester:teaching.semester || undefined})).data
    page.value = Math.min(page.value, Math.max(1,Math.ceil(filtered.value.length/8)))
  } catch { failed.value = true }
}
onMounted(load)
const actions = [
  { label: '上传资源', path: '/teacher/resources?action=upload' },
  { label: '创建试卷', path: '/teacher/exams/compose' },
  { label: '创建教学班', path: '/teacher/classes?action=create' },
]
const repeatedNames = computed(() => {
  const seen = new Set<string>()
  const duplicates = new Set<string>()
  for (const item of teaching.classes) {
    if (seen.has(item.className)) duplicates.add(item.className)
    seen.add(item.className)
  }
  return duplicates
})
useListTable(page, filtered)
</script>
<template>
  <section class="sc-page list-page teaching-surface workbench">
    <ListOverview compact title="教学工作台" inline :stats="stats" />
    <div class="sc-head page-band">
      <h2><el-icon><Tickets/></el-icon>教学任务</h2>
      <div class="sc-tools">
        <el-dropdown trigger="click" @command="router.push($event)">
          <el-button text>更多操作<el-icon class="el-icon--right"><ArrowDown /></el-icon></el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item v-for="action in actions" :key="action.path" :command="action.path">
                {{ action.label }}
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-button @click="router.push('/teacher/assistant')">备课中心</el-button>
        <el-button @click="router.push('/teacher/grades')">查看成绩</el-button>
        <el-button type="primary" :icon="Plus" @click="router.push('/teacher/tasks?action=publish')">发布任务</el-button>
      </div>
    </div>
    <template v-if="dashboard">
      <section class="surface-card list-stack">
        <div class="sc-head">
          <SegmentedControl class="segments" label="按任务状态筛选" :model-value="filter"
            :options="[
              { id:'', label:'全部' },
              { id:'待批改', label:'待批改', count:dashboard.todoCount },
              { id:'待发布', label:'待发布', count:dashboard.readyCount },
            ]" @update:model-value="filter = $event; page = 1" />
        </div>
        <el-table ref="listTable" class="list-table" height="100%" scrollbar-always-on :data="filtered.slice((page-1)*8,page*8)" empty-text="当前范围暂无教学任务" row-key="id">
          <el-table-column prop="title" label="任务名称" class-name="task-name" min-width="196" show-overflow-tooltip/>
          <el-table-column v-if="!teaching.classId" label="教学班" min-width="125" show-overflow-tooltip>
            <template #default="{ row }">
              <span :title="row.className">{{ row.className.replace(/^Python\s*数据分析\s*·\s*/, '') || row.className }}</span><span v-if="!teaching.semester && repeatedNames.has(row.className)"> · {{ row.semester }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="deadline" label="截止时间" width="124"/>
          <el-table-column label="提交人数" width="96"><template #default="{row}">{{row.submitted}} / {{row.total}}</template></el-table-column>
          <el-table-column label="提交率" min-width="120"><template #default="{row}"><el-progress v-if="row.rate!==null" :percentage="row.rate" :stroke-width="6" color="#128577"/><span v-else>暂无成员</span></template></el-table-column>
          <el-table-column prop="status" label="状态" width="84">
            <template #default="{row}"><span class="state" :data-status="row.status">{{row.status}}</span></template>
          </el-table-column>
          <el-table-column width="96" label="操作" fixed="right"><template #default="{row}"><el-button link type="primary" @click="submissions(row.id)">查看提交</el-button></template></el-table-column>
        </el-table>
        <el-pagination v-if="filtered.length>8" v-model:current-page="page" :total="filtered.length" :page-size="8" layout="total, prev, pager, next" />
      </section>
    </template>
    <el-result v-else-if="failed" icon="warning" title="无法获取教学数据"><template #extra><el-button @click="load">重新加载</el-button></template></el-result>
    <el-skeleton v-else animated />
  </section>
</template>
<style scoped src="./teaching-surface.css"></style>
<style scoped>
.workbench.sc-page {
  gap:var(--page-gap); color:var(--ink);
}
.list-stack { padding:0 var(--gutter) 14px; border-radius:16px }
.page-band :deep(.el-button) { height:36px }
.list-stack > .sc-head { padding:14px 0; margin:0 }
.sc-head h2 { display:flex; align-items:center; gap:8px; font-size:16px; font-weight:700; color:#20363e }
.workbench .el-table {
  --el-table-header-text-color:#40565f;
  --el-table-text-color:#34474f;
}
.workbench :deep(.el-table .cell) { line-height:23px }
:deep(.task-name .cell) { font-weight:600; color:var(--ink) }
:deep(.el-progress__text) { font-size:13px !important; color:#4e5969; min-width:36px }
:deep(.el-button.is-link) { font-weight:600 }
.state { font-size:13px; font-weight:600 }
.state[data-status="待批改"] { color:#ae5600 }
.state[data-status="已完成"] { color:#078661 }
.state[data-status="进行中"] { color:#315cbf }
@media (max-width:800px) {
  .sc-tools { gap:6px }
}
@media (max-width:600px) {
  .sc-tools { display:grid; width:100%; grid-template-columns:repeat(2,minmax(0,1fr)) }
  .sc-tools :deep(.el-dropdown .el-button) { width:100% }
  .list-stack > .sc-head { padding:12px 0 }
  .list-stack { padding-inline:8px }
  .list-stack :deep(.el-pagination) { justify-content:center }
}

@media (max-height:600px) and (min-width:761px) {
  .list-stack > .sc-head { padding:4px 0 }
  .list-stack { padding-bottom:6px }
  .list-stack > .el-table.list-table { flex-basis:128px }
  .page-band :deep(.el-button) { height:30px }
}
</style>
