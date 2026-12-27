<script setup lang="ts">
import { useTeachingContext } from '../navigation/context'
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ArrowLeft, CopyDocument, Delete, Edit, Plus, User } from '@element-plus/icons-vue'
import { classCourseName, getClassDetail, type TeachingClass } from '../api/classes'
import { isPython } from '../course'
import TeachingPageHeader from '../components/TeachingPageHeader.vue'
import {  roomLabel, roomStatus } from '../management/data'
import { useRooms } from '../management/useRooms'
import EnrollmentDialog from '../management/EnrollmentDialog.vue'
import ListPager from '../management/ListPager.vue'
import RoomEditor from '../management/RoomEditor.vue'
import RoomFilters from '../management/RoomFilters.vue'

const route = useRoute()
const { rooms, course, selected, search, status, options, filtered, shown, page, size, loading, busy, error,
  notice, editor, editing, target, canDelete, reason, load, reset, edit, refresh, remove, copy } = useRooms(() => Number(route.params.courseId))
const adding = ref(false)
const checking = ref(false)
const editable = computed(() => shown.value.filter(canDelete).map((r) => r.id))
const all = computed(() => editable.value.length > 0 && selected.value.length === editable.value.length)
let version = 0
async function initialize() {
  const id = Number(route.params.courseId)
  const turn = ++version
  checking.value = true
  editor.value = false
  adding.value = false
  reset()
  try {
    const [detail] = await Promise.all([getClassDetail(id), load()])
    if (turn !== version || error.value) return
    if (id !== course.value?.id || detail.data.id !== id || (detail.data.courseId ?? id) !== id)
      error.value = '课程链接已失效，请返回课程管理重新选择。'
  } catch {
    if (turn === version) error.value = '教学班列表加载失败。'
  } finally {
    if (turn === version) checking.value = false
  }
}
watch(() => route.params.courseId, initialize, { immediate: true })
function enroll(room: TeachingClass) {
  target.value = room
  adding.value = true
}
function enrolled(id: number, message: string) {
  notice.value = message
  void refresh(id)
}
useTeachingContext(() => course.value && !error.value
  ? { courseId: course.value.id, python: isPython(classCourseName(course.value)) } : undefined)
</script>

<template>
  <div class="course-class-page teaching-page manage-view">
    <TeachingPageHeader title="教学班管理" :ordinary="!!course && !isPython(classCourseName(course))" :course-id="course?.id" description="按教学班分发邀请码，核对班级状态和人数。" :loading="checking || loading" :error="error" @retry="initialize">
      <template #trail><RouterLink to="/teacher/courses"><el-icon><ArrowLeft /></el-icon>课程管理</RouterLink></template>
      <template v-if="course && !checking && !error">
        <RouterLink class="route-link" :to="'/teacher/courses/' + course.id + '/catalog'">课程目录</RouterLink>
        <el-button type="primary" :disabled="busy || loading" :icon="Plus" @click="edit()">新建教学班</el-button>
      </template>
    </TeachingPageHeader>
    <el-skeleton v-if="checking || loading" animated :rows="6" />
    <template v-else-if="!error && course">
      <div v-if="notice" class="inline-notice panel-heading" role="status">
        {{ notice }}<el-button link type="primary" @click="notice = ''">关闭</el-button>
      </div>
      <div class="surface tools">
        <RoomFilters v-model:search="search" v-model:status="status" :options="options" @reset="reset" />
        <div class="selection-bar" :class="{ idle: !selected.length }">
          <el-checkbox :model-value="all" :disabled="!editable.length || busy" :indeterminate="selected.length > 0 && !all"
            @change="selected = $event ? [...editable] : []">选择本页可删除的班级</el-checkbox>
          <div v-if="selected.length" class="button-row">
            已选 {{ selected.length }} 个
            <el-button link @click="selected = []" :disabled="busy">取消选择</el-button>
            <el-button type="danger" plain :loading="busy" :icon="Delete" @click="remove(selected)">批量删除</el-button>
          </div>
          <span v-else class="subtext">首个教学班保留课程目录和图谱，可修改班名。</span>
        </div>
      </div>
      <div v-if="!shown.length" class="empty-state surface">
        <h2>没有匹配的教学班</h2>
        <el-button type="primary" @click="reset">查看全部教学班</el-button>
      </div>
      <div v-else class="room-grid" aria-label="教学班列表">
        <article v-for="r in shown" :key="r.id" class="surface room" :class="{ checked: selected.includes(r.id) }">
          <div class="room-head">
            <el-checkbox v-if="canDelete(r)" :model-value="selected.includes(r.id)" :disabled="busy"
              @change="selected = $event ? [...selected, r.id] : selected.filter(id => id !== r.id)"
              :aria-label="'选择 ' + roomLabel(r)" />
            <span v-else class="pill info" :title="reason(r)">{{ r.id === r.courseId ? '首班' : '保留' }}</span>
            <span class="pill" :class="{ good: r.status === 'OPEN' }">{{ roomStatus(r.status) }}</span>
            <span class="subtext">#{{ r.id }}</span>
            <el-button link type="primary" :icon="Edit" :disabled="busy" @click="edit(r)">编辑</el-button>
          </div>
          <h2>{{ r.className }}</h2>
          <span class="subtext">{{ classCourseName(r) }}</span>
          <span class="subtext">{{ r.semester || '未设置学期' }}</span>
          <div class="roster">
            <RouterLink :to="{ path: '/teacher/students', query: { classId: r.id } }">
              <span class="subtext">学生名单</span>
              <strong>{{ r.studentCount ?? '—' }}</strong> 人
            </RouterLink>
            <div v-if="r.status === 'OPEN'" class="code">
              <span class="subtext">入班邀请码</span>
              <button v-if="r.inviteCode && r.inviteCode !== '-'" type="button" class="quiet-link" @click="copy(r)"
                :aria-label="'复制 ' + roomLabel(r) + ' 的邀请码'">
                {{ r.inviteCode }} <el-icon><CopyDocument /></el-icon>
              </button>
              <span v-else>暂无邀请码</span>
            </div>
            <span v-else class="subtext">当前未开放入班</span>
          </div>
          <div class="row-actions">
            <el-button v-if="r.status === 'OPEN' && r.inviteCode && r.inviteCode !== '-'" link @click="copy(r, true)">复制入班邀请</el-button>
            <el-button v-if="r.status === 'OPEN'" :disabled="busy" :icon="User" type="primary" plain @click="enroll(r)">添加学生</el-button>
            <RouterLink :to="{path:'/teacher/students', query:{classId:r.id}}">查看名单</RouterLink>
            <RouterLink v-if="r.status === 'OPEN'" :to="{path:'/teacher/students',query:{classId:r.id,action:'import'}}">导入 CSV</RouterLink>
            <RouterLink v-if="r.status === 'OPEN' && isPython(classCourseName(r))" :to="{path:'/teacher/studio',query:{classId:r.id}}">去备课</RouterLink>
            <el-button v-if="canDelete(r)" type="danger" link :disabled="busy" @click="remove([r.id])">删除</el-button>
          </div>
        </article>
      </div>
      <ListPager v-model:page="page" v-model:size="size" :total="filtered.length" unit="个教学班" />
      <p class="subtext">使用名单文件时，请到 <RouterLink to="/teacher/students?action=import">学生管理导入 CSV</RouterLink>，按文件中的教学班全名分班。</p>
    </template>
    <RoomEditor v-model="editor" :room="editing" :rooms="rooms" @saved="refresh" />
    <EnrollmentDialog v-model="adding" :room="target" :rooms="rooms" @saved="enrolled" />
  </div>
</template>

<style scoped>
.tools { margin-bottom:16px;overflow:hidden }
.tools .filter-strip { padding-top:17px }
.tools .selection-bar { padding-block:8px;min-height:38px;border-top:1px solid var(--soft) }
.tools .idle { background:var(--wash) }
.room-grid { display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,325px),1fr));gap:16px;align-items:stretch }
.room { padding:17px 20px;display:flex;flex-direction:column;overflow-wrap:anywhere }
.room.checked { border-color:var(--blue);box-shadow:0 0 0 1px var(--blue) }
.room-head, .roster { display:flex;align-items:center;gap:9px }
.room-head .el-button, .row-actions .el-button--danger { margin-left:auto }
.room-head .el-checkbox { margin-right:0 }
.room h2 { margin:10px 0 4px;font-size:20px }
.room > .subtext { margin-bottom:14px }
.roster { justify-content:flex-start;margin-top:auto;padding:12px 0;border-block:1px solid var(--soft);gap:24px }
.roster strong { color:var(--ink);font-size:23px;font-variant-numeric:tabular-nums }
.roster a { min-width:78px }
.code { padding-left:24px;border-left:1px solid #dce7fc }
.code .quiet-link { font:600 17px/34px Consolas,monospace;letter-spacing:1px }
.row-actions { margin-top:15px }
@media(max-width:620px) {
  .room { padding:14px }
  .roster { gap:14px }
  .code { padding-left:14px }
}
</style>
