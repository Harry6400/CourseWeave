<script setup lang="ts">
import { computed, inject, ref, watch } from 'vue'
import { classCourseName, createClass, updateClass, type TeachingClass } from '../api/classes'

const props = defineProps<{ rooms: TeachingClass[]; room?: TeachingClass }>()
const emit = defineEmits<{ saved: [id: number] }>()
const visible = defineModel<boolean>({ required: true })
const toast = inject<(message: string) => void>('showTeacherToast')
const course = ref('')
const titles = computed(() => [...new Set(props.rooms.map(classCourseName))])
const name = ref('')
const duplicate = computed(() => props.rooms.some(r => r.id !== props.room?.id &&
  classCourseName(r) === course.value && r.className.trim() === name.value.trim()))
const semester = ref('')
const error = ref('')
const busy = ref(false)
watch(visible, (open) => {
  if (!open) return
  course.value = props.room ? classCourseName(props.room) : titles.value.length === 1 ? titles.value[0] : ''
  name.value = props.room?.className ?? ''
  semester.value = props.room?.semester || props.rooms[0]?.semester || ''
  error.value = ''
}, { immediate: true })

async function save() {
  if (!name.value.trim() || !course.value || busy.value || duplicate.value) return
  busy.value = true
  error.value = ''
  const form = { className: name.value.trim(), semester: semester.value.trim() }
  try {
    const result = props.room
      ? await updateClass(props.room.id, form)
      : await createClass({ ...form, courseName: course.value })
    visible.value = false
    toast?.(props.room ? '教学班信息已保存' : '已新建教学班，可添加学生或复制邀请码')
    emit('saved', result.data?.id ?? props.room?.id)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '教学班保存失败，请核对后重试。'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <el-dialog v-model="visible" :title="room ? '编辑教学班 #' + room.id : '新建教学班'" width="min(480px,94vw)"
    :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy">
    <el-form label-position="top" :disabled="busy" @submit.prevent="save">
      <el-form-item v-if="!room && titles.length > 1" label="课程" required>
        <el-select popper-class="teaching-options" :show-arrow="false" v-model="course" placeholder="请选择所属课程">
          <el-option v-for="title in titles" :key="title" :value="title" />
        </el-select>
      </el-form-item>
      <p v-else class="inline-notice">{{ course }}</p>
      <el-form-item label="教学班名称" required>
        <el-input v-model="name" maxlength="40" show-word-limit placeholder="例如 数据分析实训 2 班" @keyup.enter="save" />
      </el-form-item>
      <el-form-item label="学期"><el-input v-model="semester" placeholder="例如 2026-2027学年秋季学期" /></el-form-item>
      <p class="subtext" v-if="duplicate">
        该课程下已有同名教学班，请添加学期或班号。
      </p>
      <div v-if="error" class="inline-notice" role="alert">{{ error }}</div>
    </el-form>
    <template #footer>
      <el-button :disabled="busy" @click="visible = false">取消</el-button>
      <el-button type="primary" :disabled="!name.trim() || !course || duplicate" :loading="busy" @click="save">
        {{ room ? '保存修改' : '创建教学班' }}
      </el-button>
    </template>
  </el-dialog>
</template>
