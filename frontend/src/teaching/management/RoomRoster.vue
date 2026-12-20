<script setup lang="ts">
import { onUnmounted, ref, watch } from 'vue'
import { confirmDanger } from '../../utils/confirm'
import { removeClassStudent, type TeachingClass } from '../api/classes'
import { createTeacherStudent, getTeacherStudents, type TeacherStudent } from '../api/teacherStudents'
import { roomLabel } from './data'

const props = defineProps<{ room: TeachingClass }>()
const emit = defineEmits<{ changed: [] }>()
const expanded = ref(false)
const rows = ref<TeacherStudent[]>([])
const total = ref(0)
const page = ref(1)
const size = 5
const name = ref('')
const number = ref('')
const pending = ref(false)
const saving = ref(false)
const issue = ref('')
let generation = 0
async function load() {
  const version = ++generation
  rows.value = []
  issue.value = ''
  if (!expanded.value) return
  pending.value = true
  try {
    const { data } = await getTeacherStudents({ classId: props.room.id, page: page.value, pageSize: size })
    if (version !== generation) return
    total.value = data.total
    const last = Math.max(1, Math.ceil(data.total / size))
    if (page.value > last) page.value = last
    else rows.value = data.records
  } catch {
    if (version === generation) issue.value = '班级名单加载失败，请重试。'
  } finally {
    if (generation === version) pending.value = false
  }
}
watch([expanded, page], load)
onUnmounted(() => { generation++ })
async function change(operation: (id: number) => Promise<unknown>) {
  if (props.room.status !== 'OPEN' || saving.value || !expanded.value) return
  saving.value = true
  try {
    await operation(props.room.id)
    name.value = number.value = ''
    emit('changed')
    await load()
  } catch (e) {
    issue.value = e instanceof Error ? e.message : '名单未更新，请核对班级、姓名和学号。'
  } finally {
    saving.value = false
  }
}
function add() {
  if (!name.value.trim() || !number.value.trim()) return
  void change(classId => createTeacherStudent({ classId, name: name.value.trim(), studentNo: number.value.trim() }))
}
function remove(student: TeacherStudent) {
  const version = generation
  void confirmDanger('从「' + roomLabel(props.room) + '」移除 ' + student.name + '（' + student.studentNo +
    '）？保留学生账号和其他班级的记录。', async () => {
    if (generation === version) await change(id => removeClassStudent(id, student.id))
  }, '移出本班')
}
</script>

<template>
  <div class="roster">
    <button type="button" class="quiet-link" :aria-expanded="expanded" :disabled="saving"
      @click="expanded = !expanded">{{ expanded ? '收起班级学生' : '查看班级学生' }}</button>
    <div v-if="expanded" :aria-busy="pending || saving">
      <template v-if="room.status === 'OPEN'">
        <p>已有学号会复用原账号，新生需用学号完成注册。</p>
        <form @submit.prevent="add">
          <input v-model="name" required maxlength="64" placeholder="姓名" aria-label="学生姓名" :disabled="saving"/>
          <input v-model="number" required maxlength="64" placeholder="学号" aria-label="学生学号" :disabled="saving"/>
          <el-button native-type="submit" :disabled="pending || saving || !name.trim() || !number.trim()">新增学生</el-button>
        </form>
      </template>
      <p v-if="issue" role="alert">{{ issue }} <button type="button" @click="load">刷新</button></p>
      <p v-else-if="pending" role="status">正在核对名单…</p>
      <p v-else-if="!rows.length">暂无学生</p>
      <div class="member" v-for="item in rows" :key="item.id">
        <span>{{ item.name }} · {{ item.studentNo }}</span>
        <el-button v-if="room.status === 'OPEN'" type="danger" link :disabled="saving" @click="remove(item)">移出本班</el-button>
      </div>
      <el-pagination v-if="total > size" v-model:current-page="page" :page-size="size" :total="total"
        :disabled="pending || saving" layout="prev, pager, next" />
    </div>
  </div>
</template>

<style scoped>
.roster{padding:12px 0;color:var(--blue);font-size:14px}
form,.member{display:flex;align-items:center;gap:8px;justify-content:space-between;flex-wrap:wrap}
form{padding-bottom:14px}
.member{padding:8px 0;border-top:1px solid #dce7fc;overflow-wrap:anywhere}
input{flex:1 1 90px;min-width:0;border:1px solid #b8ccf5;border-radius:7px;padding:8px;font:inherit}
</style>
