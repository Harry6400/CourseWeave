<script setup lang="ts">
import { inject, ref, watch } from 'vue'
import { createClass, updateClass, type TeachingClass } from '../api/classes'
import { COURSE_NAME } from '../course'

const props = defineProps<{ rooms: TeachingClass[]; room?: TeachingClass }>()
const emit = defineEmits<{ saved: [id: number] }>()
const visible = defineModel<boolean>({ required: true })
const toast = inject<(message: string) => void>('showTeacherToast')
const name = ref('')
const semester = ref('')
const error = ref('')
const busy = ref(false)
watch(visible, (open) => {
  if (!open) return
  name.value = props.room?.className ?? ''
  semester.value = props.room?.semester || props.rooms[0]?.semester || ''
  error.value = ''
}, { immediate: true })

async function save() {
  if (!name.value.trim() || busy.value) return
  busy.value = true
  error.value = ''
  const form = { className: name.value.trim(), semester: semester.value.trim() }
  try {
    const result = props.room
      ? await updateClass(props.room.id, form)
      : await createClass({ ...form, courseName: COURSE_NAME })
    visible.value = false
    toast?.(props.room ? '教学班信息已保存' : '已新建教学班，可添加学生或复制邀请码')
    emit('saved', result.data?.id ?? props.room?.id)
  } catch {
    error.value = '教学班保存失败，请核对后重试。'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <el-dialog v-model="visible" :title="room ? '编辑教学班 #' + room.id : '新建教学班'" width="min(480px,94vw)"
    :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy">
    <el-form label-position="top" :disabled="busy" @submit.prevent="save">
      <p class="inline-notice">{{ COURSE_NAME }}</p>
      <el-form-item label="教学班名称" required>
        <el-input v-model="name" maxlength="40" show-word-limit placeholder="例如 数据分析实训 2 班" @keyup.enter="save" />
      </el-form-item>
      <el-form-item label="学期"><el-input v-model="semester" placeholder="例如 2026-2027学年秋季学期" /></el-form-item>
      <p class="subtext" v-if="rooms.some((r) => r.id !== room?.id && r.className.trim() === name.trim())">
        已有同名教学班。建议加上学期或班号，以便 CSV 名单准确匹配。
      </p>
      <div v-if="error" class="inline-notice" role="alert">{{ error }}</div>
    </el-form>
    <template #footer>
      <el-button :disabled="busy" @click="visible = false">取消</el-button>
      <el-button type="primary" :disabled="!name.trim()" :loading="busy" @click="save">
        {{ room ? '保存修改' : '创建教学班' }}
      </el-button>
    </template>
  </el-dialog>
</template>
