<script setup lang="ts">
import { ref, watch } from 'vue'
import { Download, Upload } from '@element-plus/icons-vue'
import type { UploadUserFile } from 'element-plus'
import { downloadTeacherStudentImportTemplate, importTeacherStudents,
  type ImportTeacherStudentsResult } from '../api/teacherStudents'
import { download, roomLabel } from './data'
import type { TeachingClass } from '../api/classes'
const props = defineProps<{ room?: TeachingClass; allCourses?: boolean; scopedToPython?: boolean }>()

const visible = defineModel<boolean>({ required: true })
const emit = defineEmits<{ imported: [] }>()
const files = ref<UploadUserFile[]>([])
const busy = ref(false)
const downloading = ref(false)
const error = ref('')
const result = ref<ImportTeacherStudentsResult>()
watch(visible, () => { files.value = []; error.value = ''; result.value = undefined })
async function template() {
  downloading.value = true
  try {
    download((await downloadTeacherStudentImportTemplate()).data, 'student-import-template.csv')
  } catch {
    error.value = '模板下载失败，请重试。'
  } finally {
    downloading.value = false
  }
}
async function submit() {
  const file = files.value[0]?.raw
  if (!file || busy.value) return
  error.value = ''
  if (!file.size || !file.name.toLowerCase().endsWith('.csv')) {
    error.value = '请选择非空的 CSV 文件。'
    return
  }
  busy.value = true
  try {
    result.value = (await importTeacherStudents(file, props.room?.id, props.allCourses)).data
    files.value = []
    if (result.value.successCount) emit('imported')
  } catch {
    error.value = '导入未完成。请核对名单再重试。'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <el-dialog v-model="visible" title="批量导入学生" width="min(580px,94vw)" :close-on-click-modal="false"
    :show-close="!busy" :close-on-press-escape="!busy">
    <template v-if="result">
      <div role="status" class="inline-notice">已导入 {{ result.successCount }} 名学生，跳过 {{ result.skippedCount }} 行。</div>
      <p v-if="result.skippedCount">请只重试未导入的行。最多显示 20 条原因。</p>
      <ul v-if="result.errors?.length"><li v-for="reason in result.errors" :key="reason">{{ reason }}</li></ul>
    </template>
    <template v-else>
      <div v-if="room" class="inline-notice">仅导入到「{{ roomLabel(room) }}」，班级列可留空，填写时须与本班一致。</div>
      <div v-else class="inline-notice">按文件内的「班级」列分班，{{ scopedToPython ? '仅匹配本课程的开放教学班' : '匹配所有课程中的开放教学班' }}。遇到重名班，请先筛选教学班。</div>
      <el-button link type="primary" :icon="Download" :loading="downloading" @click="template">下载 CSV 模板</el-button>
      <p>请保留表头，填写姓名和学号。已有账号须与原姓名一致，新成员须用该学号注册。</p>
      <el-upload v-model:file-list="files" drag class="upload-panel" accept=".csv" :auto-upload="false" :limit="1"
        :disabled="busy" :on-remove="() => error = ''">
        <el-icon><Upload /></el-icon>
        <div>选择或拖放 UTF-8 CSV 名单</div>
      </el-upload>
      <div v-if="error" class="inline-notice" role="alert">{{ error }}</div>
    </template>
    <template #footer>
      <template v-if="result">
        <el-button @click="result = undefined">继续导入</el-button>
        <el-button type="primary" @click="visible = false">完成</el-button>
      </template>
      <template v-else>
        <el-button :disabled="busy" @click="visible = false">取消</el-button>
        <el-button type="primary" :loading="busy" :disabled="!files[0]?.raw" @click="submit">{{ room ? '确认导入本班' : '确认按文件分班' }}</el-button>
      </template>
    </template>
  </el-dialog>
</template>

<style scoped>
ul { max-height:240px;overflow:auto;padding-left:20px;line-height:1.9;color:#88530d }
p { line-height:1.7 }
</style>
