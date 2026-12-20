<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Download, Upload } from '@element-plus/icons-vue'
import type { UploadFile, UploadUserFile } from 'element-plus'
import { classCourseName, createClass, type TeachingClass } from '../api/classes'
import { COURSE_NAME, isPython } from '../course'
import { exportSheet } from './data'

const props = defineProps<{ rooms: TeachingClass[] }>()
const emit = defineEmits<{ imported: [message: string] }>()
const visible = defineModel<boolean>({ required: true })
const files = ref<UploadUserFile[]>([])
const names = ref<{ className: string; courseName: string }[]>([])
const busy = ref(false)
const reading = ref(false)
const error = ref('')
const skipped = ref(0)
const done = ref(0)
const semester = ref('')
const duplicate = computed(() => {
  const existing = new Set(props.rooms.map((room) => JSON.stringify([classCourseName(room), room.className.trim()])))
  return names.value.filter(row => {
    const name = JSON.stringify([row.courseName, row.className])
    if (existing.has(name)) return true
    existing.add(name)
    return false
  })
})
let turn = 0
function clear() {
  turn++
  names.value = []
  files.value = []
  error.value = ''
  skipped.value = 0
  reading.value = false
}
watch(visible, () => { clear(); semester.value = props.rooms[0]?.semester || '' })

const parseClassCsvLine = (line: string) => {
  const values: string[] = []
  let current = ''
  let quoted = false
  for (let index = 0; index < line.length; index += 1) {
    const char = line[index]
    if (char === '"' && line[index + 1] === '"') {
      current += '"'
      index += 1
    } else if (char === '"') {
      quoted = !quoted
    } else if (char === ',' && !quoted) {
      values.push(current.trim())
      current = ''
    } else {
      current += char
    }
  }
  values.push(current.trim())
  return values
}

const parseClassTableText = (content: string) => {
  const trimmed = content.replace(/^\uFEFF/, '').trim()
  if (!trimmed) return []
  if (trimmed.startsWith('<?xml') || trimmed.includes('<Workbook')) {
    const documentXml = new DOMParser().parseFromString(trimmed, 'text/xml')
    const rows = Array.from(documentXml.getElementsByTagName('Row'))
    return rows.map((row) => Array.from(row.getElementsByTagName('Data')).map((cell) => cell.textContent?.trim() || ''))
  }
  return trimmed.split(/\r?\n/).map(parseClassCsvLine)
}

async function read(file: UploadFile) {
  if (!file.raw) return
  const request = ++turn
  reading.value = true
  try {
    const content = await file.raw.text()
    if (turn !== request) return
    const [head, ...rows] = parseClassTableText(content)
    const index = head?.indexOf('班级名称') ?? -1
    if (index < 0) throw Error()
    const courses = new Set(props.rooms.map(classCourseName))
    const column = head.indexOf('课程名称')
    const fallback = courses.size === 1 ? [...courses][0] : ''
    names.value = rows.map(row => {
      const title = row[column]?.trim() || fallback
      return { className: row[index]?.trim(), courseName: isPython(title) ? COURSE_NAME : title }
    }).filter(row => !!row.className)
    if (names.value.some(row => !courses.has(row.courseName))) {
      clear()
      error.value = '请填写已开设的课程名称，只有一门课时可留空。'
      return
    }
    if (!names.value.length) throw Error()
    skipped.value = rows.length - names.value.length
  } catch {
    if (turn !== request) return
    clear()
    error.value = '没有读到班级名称。请使用下载的模板，或检查 UTF-8 CSV 文件的表头。'
  } finally {
    if (turn === request) reading.value = false
  }
}
async function submit() {
  if (busy.value || !names.value.length || duplicate.value.length) return
  busy.value = true
  done.value = 0
  const failed: string[] = []
  try {
    for (const { className, courseName } of names.value) {
      try { await createClass({ className, courseName, semester: semester.value.trim() }) }
      catch { failed.push(courseName + ' · ' + className) }
      done.value++
    }
    emit('imported', '已导入 ' + (names.value.length - failed.length) + ' 个教学班。' +
      (failed.length ? failed.length + ' 个失败，请只重试以下班级。' + failed.join('、') : ''))
    visible.value = false
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <el-dialog v-model="visible" width="min(570px,94vw)" title="批量导入教学班" :show-close="!busy"
    :close-on-click-modal="false" :close-on-press-escape="!busy">
    <div class="panel-heading">
      <span>请填写班级名称和课程名称，只有一门课时可省略课程名称。</span>
      <el-button type="primary" link :icon="Download" @click="exportSheet('班级批量导入模板', [['班级名称', '课程名称']])">下载模板</el-button>
    </div>
    <el-upload v-model:file-list="files" class="upload-panel" drag :disabled="busy || reading" :limit="1" accept=".xls,.csv,.xml"
      :auto-upload="false" :on-change="read" :on-remove="clear">
      <el-icon><Upload /></el-icon>
      <div>点击或拖放模板文件</div>
      <span class="subtext">支持模板格式的 XML / XLS 或 UTF-8 CSV</span>
    </el-upload>
    <div v-if="error" class="inline-notice" role="alert">{{ error }}</div>
    <template v-if="names.length">
      <el-form label-position="top" @submit.prevent>
        <el-form-item label="这些教学班的学期"><el-input v-model="semester" :disabled="busy" /></el-form-item>
      </el-form>
      <p>将新建 {{ names.length }} 个教学班<span v-if="skipped">，跳过 {{ skipped }} 个空名称</span>。</p>
      <ol><li v-for="(name,index) in names" :key="index">{{ name.courseName }} · {{ name.className }}</li></ol>
      <p v-if="duplicate.length" class="inline-notice" role="alert">
        有 {{ duplicate.length }} 个班名重复。请核对课程名称和班名，修改后重新上传。
      </p>
    </template>
    <template #footer>
      <el-button :disabled="busy" @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="busy" :disabled="!names.length || reading || !!duplicate.length" @click="submit">
        {{ busy ? '导入中 ' + done + ' / ' + names.length : '确认导入' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.panel-heading { padding:0 }
ol { max-height:180px;overflow:auto;line-height:2;background:var(--wash);padding:12px 36px;border-radius:8px;overflow-wrap:anywhere }
</style>
