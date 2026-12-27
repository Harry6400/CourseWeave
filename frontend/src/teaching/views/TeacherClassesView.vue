<script setup lang="ts">
import { isPython } from '../course'
import { publishTeachingChange } from '../flow/changes'
import { inject, onMounted, ref, watch } from 'vue'
import { routeLocationKey, routerKey } from 'vue-router'
import { Switch, CopyDocument, Delete, Download, Plus, School, Upload } from '@element-plus/icons-vue'
import { classCourseName, type TeachingClass } from '../api/classes'
import TeachingPageHeader from '../components/TeachingPageHeader.vue'
import { exportSheet, roomLabel, roomStatus } from '../management/data'
import { useCompactList } from '../management/useCompactList'
import { useRooms } from '../management/useRooms'
import RoomEditor from '../management/RoomEditor.vue'
import RoomFilters from '../management/RoomFilters.vue'
import RoomCompare from '../management/RoomCompare.vue'
import RoomRoster from '../management/RoomRoster.vue'
import RoomImport from '../management/RoomImport.vue'
import ListPager from '../management/ListPager.vue'

const { rooms, course, selected, search, status, options, filtered, shown, page, size, loading, busy, error,
  notice, editor, editing, target, canDelete, reason, load, reset, edit, refresh, remove, copy } = useRooms()
const compact = useCompactList(() => { selected.value = [] })
const importing = ref(false)
const detail = ref(false)
const compare = ref(inject(routeLocationKey, undefined)?.query.tool === 'compare')
const table = ref<{ clearSelection: () => void }>()
function showDetails(room: TeachingClass) {
  target.value = room
  detail.value = true
}
async function rosterChanged() {
  const id = target.value?.id
  await refresh(id)
  if (detail.value && id === target.value?.id) {
    target.value = rooms.value.find(r => r.id === id)
    if (!target.value) detail.value = false
  }
}
function exportClasses() {
  exportSheet('教学班名单', [
    ['班级名称', '班级编号', '课程名称', '学期', '状态', '邀请码', '人数', '创建时间'],
    ...filtered.value.map((r) => [r.className, r.id, classCourseName(r), r.semester || '', roomStatus(r.status),
      r.inviteCode || '', r.studentCount ?? '', r.createdAt?.slice(0, 10) || '']),
  ])
}
function imported(message: string) {
  publishTeachingChange('classes')
  notice.value = message
  reset()
  void load()
}
const route = inject(routeLocationKey, undefined)
const router = inject(routerKey, undefined)
watch([() => route?.query.classId, loading], ([classId, pending]) => {
  if (classId == null || pending || !route || !router || error.value) return
  const room = rooms.value.find(r => String(r.id) === classId)
  if (room) showDetails(room)
  else notice.value = '找不到对应教学班，请刷新后重试。'
  const { classId: _, ...query } = route.query
  void router.replace({ path: route.path, query })
})
onMounted(load)
</script>

<template>
  <div ref="host" class="class-page teaching-page manage-view">
    <TeachingPageHeader title="班级管理" :ordinary="!!course && !isPython(classCourseName(course))" :course-id="course?.id" @local="id => compare = id === 'compare'"
      description="管理教学班、邀请码与班级名单" :loading="loading" :error="error" @retry="load">
      <template v-if="course && !error" #trail><h2>教学班列表</h2></template>
      <template v-if="course">
        <el-button v-if="!error" :icon="Download" :disabled="!filtered.length" class="export-roster" title="导出筛选结果" aria-label="导出筛选结果" @click="exportClasses">导出名单</el-button>
        <el-button v-if="!error" :icon="Upload" @click="importing = true" :disabled="busy || loading">批量导入</el-button>
        <RouterLink class="route-link" :to="'/teacher/courses/' + course.id + '/classes'">邀请与分班</RouterLink>
        <el-button :disabled="busy || loading" :icon="Plus" type="primary" @click="edit()">新建教学班</el-button>
      </template>
    </TeachingPageHeader>
    <div v-if="notice" class="inline-notice panel-heading" role="status">
      {{ notice }}<el-button link type="primary" @click="notice = ''">关闭</el-button>
    </div>
    <el-skeleton v-if="loading" animated :rows="6" />
    <section v-else-if="!error && !course" class="surface empty-state">
      <el-icon><School /></el-icon>
      <h2>先创建课程和首个教学班</h2>
      <p>开课时填写班名。其他教学班可在这里逐个新建，也能用模板批量导入。</p>
      <RouterLink class="route-link primary" to="/teacher/courses?action=create">开设课程</RouterLink>
    </section>
    <section v-else-if="course && !error" class="surface">
      <RoomFilters v-model:search="search" v-model:status="status" :options="options" @reset="reset" />
      <details v-if="rooms.filter(r => r.status === 'OPEN').length > 1" class="compare-rooms roster-panel"
        :open="compare" @toggle="compare = ($event.target as HTMLDetailsElement).open">
        <summary><el-icon aria-hidden="true"><Switch /></el-icon>跨班核对人数与重复成员<span>共同成员只计一次</span></summary>
        <RoomCompare :rooms="rooms"/>
      </details>
      <p v-else-if="compare" class="roster-panel" role="status">需要两个开放的教学班才能核对共同成员。</p>
      <div v-if="selected.length" class="selection-bar">
        <span aria-live="polite">已选 {{ selected.length }} 个教学班</span>
        <div class="button-row">
          <el-button type="primary" link :disabled="busy" @click="selected = []; table?.clearSelection()">取消选择</el-button>
          <el-button type="danger" plain :icon="Delete" :loading="busy" @click="remove(selected)">批量删除</el-button>
        </div>
      </div>
      <div v-if="compact && shown.length" class="mobile-list">
        <article v-for="r in shown" :key="r.id" :class="{ selected: selected.includes(r.id) }">
          <div class="button-row">
            <el-checkbox v-if="canDelete(r)" :aria-label="'选择 ' + roomLabel(r)" :model-value="selected.includes(r.id)"
              :disabled="busy" @change="selected = $event ? [...selected, r.id] : selected.filter(id => id !== r.id)" />
            <button class="quiet-link name" type="button" @click="showDetails(r)">{{ roomLabel(r) }}</button>
            <span class="pill" :class="{ good: r.status === 'OPEN' }">{{ roomStatus(r.status) }}</span>
          </div>
          <span class="subtext">{{ classCourseName(r) }} · {{ r.semester || '未设置学期' }} · {{ r.studentCount ?? '—' }} 人</span>
          <button v-if="r.inviteCode && r.status === 'OPEN'" class="quiet-link" type="button" @click="copy(r)">
            邀请码 {{ r.inviteCode }} <el-icon><CopyDocument /></el-icon>
          </button>
          <div class="row-actions">
            <RouterLink :to="{ path:'/teacher/students',query:{classId:r.id} }">管理名单</RouterLink>
            <el-button link type="primary" :disabled="busy" @click="edit(r)">编辑</el-button>
            <el-button v-if="canDelete(r)" link type="danger" :disabled="busy" @click="remove([r.id])">删除</el-button>
            <span v-else class="pill info" :title="reason(r)">{{ r.id === r.courseId ? '首班' : '保留' }}</span>
          </div>
        </article>
      </div>
      <el-table v-else ref="table" class="room-list" :data="shown" row-key="id" v-loading="busy"
        @selection-change="(items: TeachingClass[]) => selected = items.map(r => r.id)">
        <el-table-column type="selection" :selectable="canDelete" width="44" align="center" />
        <el-table-column label="教学班 / 学期" min-width="200">
          <template #default="{ row }">
            <button class="quiet-link name" type="button" @click="showDetails(row)">{{ row.className }}</button>
            <span class="subtext">#{{ row.id }} · {{ classCourseName(row) }} · <span class="term">{{ row.semester || '未设置学期' }}</span></span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="94" align="center">
          <template #default="{ row }"><span class="pill" :class="{good: row.status === 'OPEN'}">{{ roomStatus(row.status) }}</span></template>
        </el-table-column>
        <el-table-column label="学生人数" width="100" align="center">
          <template #default="{ row }">
            <RouterLink :to="{ path: '/teacher/students', query: { classId: row.id } }">
              {{ row.studentCount == null ? '待核对' : row.studentCount + ' 人' }}
            </RouterLink>
          </template>
        </el-table-column>
        <el-table-column label="邀请码" min-width="126">
          <template #default="{ row }">
            <button v-if="row.inviteCode && row.status === 'OPEN'" class="quiet-link code" type="button"
              :aria-label="'复制 ' + roomLabel(row) + ' 的邀请码'" @click="copy(row)">
              {{ row.inviteCode }} <el-icon><CopyDocument /></el-icon>
            </button>
            <span v-else class="subtext">—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="209">
          <template #default="{ row }">
            <div class="row-actions">
              <RouterLink :to="{ path: '/teacher/students', query: { classId: row.id } }">管理名单</RouterLink>
              <el-button link type="primary" @click="edit(row)">编辑</el-button>
              <el-button v-if="canDelete(row)" link type="danger" @click="remove([row.id])">删除</el-button>
              <span v-else class="pill info" :title="reason(row)">{{ row.id === row.courseId ? '首班' : '保留' }}</span>
            </div>
          </template>
        </el-table-column>
        <template #empty>
          <div class="empty-state">
            <p>没有符合当前筛选的教学班。</p>
            <el-button link type="primary" @click="reset">查看全部教学班</el-button>
          </div>
        </template>
      </el-table>
      <ListPager v-model:page="page" v-model:size="size" :total="filtered.length" unit="个教学班" />
    </section>
    <p v-if="course && !loading" class="subtext help">
      勾选班级可批量删除。每门课的首班和仍有学生的教学班不能删除。
      <RouterLink to="/teacher/students?allCourses=true">查看全部学生</RouterLink>
    </p>
    <RoomEditor v-model="editor" :room="editing" :rooms="rooms" @saved="refresh" />
    <RoomImport v-model="importing" :rooms="rooms" @imported="imported" />
    <el-dialog v-model="detail" title="教学班详情" width="min(540px,94vw)">
      <dl v-if="target" class="detail-grid">
        <div class="full"><dt>教学班</dt><dd>{{ roomLabel(target) }}</dd></div>
        <div class="full"><dt>课程</dt><dd>{{ classCourseName(target) }}</dd></div>
        <div><dt>学期</dt><dd>{{ target.semester || '未设置' }}</dd></div>
        <div><dt>创建时间</dt><dd>{{ target.createdAt?.slice(0,10) || '—' }}</dd></div>
        <div><dt>状态</dt><dd>{{ roomStatus(target.status) }}</dd></div>
        <div><dt>学生人数</dt><dd>{{ target.studentCount ?? '—' }}</dd></div>
        <div v-if="target.inviteCode && target.status === 'OPEN'"><dt>邀请码</dt><dd>{{ target.inviteCode }}</dd></div>
      </dl>
      <RoomRoster v-if="detail && target" :key="target.id" :room="target" @changed="rosterChanged" />
      <template #footer>
        <el-button @click="detail = false">关闭</el-button>
        <el-button v-if="target" @click="detail = false; edit(target)">编辑教学班</el-button>
        <RouterLink v-if="target" class="route-link" :to="'/teacher/courses/' + target.courseId + '/classes'">邀请与分班</RouterLink>
        <RouterLink v-if="target" class="route-link primary" :to="{path:'/teacher/students',query:{classId:target.id}}">管理本班名单</RouterLink>
      </template>
    </el-dialog>
  </div>
</template>
<style scoped>
p.roster-panel { padding: 12px 16px }
.compare-rooms summary span { color: var(--muted); font-weight: 400; font-size: 13px; margin-left: 5px; }
@container management (max-width: 520px) { .compare-rooms summary span { display: none; } }
.name.quiet-link { font-weight:600;text-align:left;overflow-wrap:anywhere;color:var(--ink) }
.term { display: inline-block; max-width: 100%; }
.code.quiet-link { font:600 14px Consolas,monospace;letter-spacing:0.6px }
.help { margin:16px 3px }
.room-list :deep(.el-table__cell .cell) { overflow-wrap:anywhere }
</style>
