<script setup lang="ts">
import { computed, inject, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import type { UploadFile, UploadUserFile } from 'element-plus'
import {
  Delete,
  Download,
  Plus,
  Refresh,
  Search,
  Upload,
} from '@element-plus/icons-vue'
import {
  getAllClasses,
  classCourseName,
  canDeleteClass,
  deletionReason,
  createClass as apiCreateClass,
  updateClass as apiUpdateClass,
  deleteClass as apiDeleteClass,
  removeClassStudent,
  type TeachingClass,
} from '../api/classes'
import { createTeacherStudent, getAllTeacherStudents } from '../api/teacherStudents'
import { confirmDanger } from '../../utils/confirm'

interface ClassItem {
  id: number
  courseId: number
  className: string
  courseName: string
  studentCount: number
  status: string
  inviteCode: string
  createdAt: string
}

interface ClassStudentItem {
  id: number
  name: string
  studentNo: string
  email: string
}

const showTeacherToast = inject<(message: string) => void>('showTeacherToast')

const loading = ref(false)
const classList = ref<ClassItem[]>([])
const currentPage = ref(1)
const pageSize = ref(10)

const searchKeyword = ref('')

const detailDialogVisible = ref(false)
const manageDialogVisible = ref(false)
const studentsDialogVisible = ref(false)
const selectedClass = ref<ClassItem | null>(null)
const selectedClasses = ref<ClassItem[]>([])
const classImportDialogVisible = ref(false)
const classImportFileList = ref<UploadUserFile[]>([])
const classStudents = ref<ClassStudentItem[]>([])
const classStudentKeyword = ref('')
const classStudentPage = ref(1)
const classStudentPageSize = ref(5)
const studentsLoading = ref(false)

const manageForm = reactive({
  className: '',
})

const addStudentForm = reactive({
  name: '',
  studentNo: '',
  email: '',
})

// ── 辅助函数 ──
function mapTeachingClass(tc: TeachingClass): ClassItem {
  return {
    id: tc.id,
    className: tc.className,
    courseName: classCourseName(tc),
    courseId: tc.courseId ?? tc.id,
    studentCount: tc.studentCount ?? 0,
    status: tc.status || 'OPEN',
    inviteCode: tc.inviteCode || '-',
    createdAt: tc.createdAt ? tc.createdAt.replace('T', ' ').slice(0, 10) : '',
  }
}

// ── 数据加载 ──
async function loadData() {
  loading.value = true
  try {
    classList.value = (await getAllClasses()).map(mapTeachingClass)
  } catch (error) {
    classList.value = []
    showTeacherToast?.(error instanceof Error ? error.message : '班级加载失败')
  } finally {
    loading.value = false
  }
}

async function loadClassStudents(classId: number) {
  studentsLoading.value = true
  try {
    const students = await getAllTeacherStudents(classId)
    if (selectedClass.value?.id !== classId) return
    selectedClass.value.studentCount = students.length
    classStudents.value = students.map(s => ({
      id: s.id,
      name: s.name || `学生 #${s.id}`,
      studentNo: s.studentNo || '',
      email: s.email || '',
    }))
  } catch (error) {
    if (selectedClass.value?.id === classId) {
      classStudents.value = []
      showTeacherToast?.(error instanceof Error ? error.message : '学生名单加载失败')
    }
  } finally {
    if (selectedClass.value?.id === classId) studentsLoading.value = false
  }
}

// ── 筛选与分页 ──
const filteredClasses = computed(() => {
  const keyword = searchKeyword.value.trim().toLowerCase()
  return classList.value.filter((item) => {
    return !keyword || [item.className, item.courseName, item.inviteCode]
      .some((value) => value.toLowerCase().includes(keyword))
  })
})

const pagedClasses = computed(() => {
  const start = (currentPage.value - 1) * pageSize.value
  return filteredClasses.value.slice(start, start + pageSize.value)
})

const selectedClassStudents = computed(() => classStudents.value)

const filteredSelectedClassStudents = computed(() => {
  const keyword = classStudentKeyword.value.trim().toLowerCase()
  if (!keyword) return selectedClassStudents.value
  return selectedClassStudents.value.filter((student) =>
    [student.name, student.studentNo, student.email].some((v) => v.toLowerCase().includes(keyword))
  )
})

const pagedSelectedClassStudents = computed(() => {
  const start = (classStudentPage.value - 1) * classStudentPageSize.value
  return filteredSelectedClassStudents.value.slice(start, start + classStudentPageSize.value)
})

watch([searchKeyword], () => { currentPage.value = 1 })
watch(filteredClasses, (cls) => {
  const maxPage = Math.max(1, Math.ceil(cls.length / pageSize.value))
  if (currentPage.value > maxPage) currentPage.value = maxPage
})
watch(filteredSelectedClassStudents, (students) => {
  const maxPage = Math.max(1, Math.ceil(students.length / classStudentPageSize.value))
  if (classStudentPage.value > maxPage) classStudentPage.value = maxPage
})

// ── 操作 ──
const handleSearch = () => { currentPage.value = 1 }
const handleReset = () => {
  searchKeyword.value = ''
  currentPage.value = 1
}

const classExcelColumns = ['班级名称', '课程名称', '状态', '邀请码', '人数', '创建时间']
const buildClassExcelRows = (items: ClassItem[]) => items.map((item) => [
  item.className, item.courseName, item.status, item.inviteCode, item.studentCount, item.createdAt,
])
const buildExcelXml = (columns: string[], rows: Array<Array<string | number>>) => {
  const tableRows = [columns, ...rows]
    .map((row) => `<Row>${row.map((cell) => `<Cell><Data ss:Type="String">${String(cell).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/"/g, '&quot;')}</Data></Cell>`).join('')}</Row>`)
    .join('')
  return `<?xml version="1.0"?><?mso-application progid="Excel.Sheet"?><Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet" xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet"><Worksheet ss:Name="班级列表"><Table>${tableRows}</Table></Worksheet></Workbook>`
}
const downloadTextFile = (content: string, filename: string, type: string) => {
  const blob = new Blob([content], { type })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url; link.download = filename
  document.body.appendChild(link); link.click()
  document.body.removeChild(link); URL.revokeObjectURL(url)
}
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

const rowsToClasses = (rows: string[][]) => {
  const [headers = [], ...dataRows] = rows
  const headerIndex = new Map(headers.map((header, index) => [header, index]))
  const read = (row: string[], label: string) => row[headerIndex.get(label) ?? -1]?.trim() || ''
  return dataRows
    .filter((row) => row.some((cell) => cell.trim()))
    .map((row) => ({
      className: read(row, '班级名称'),
      courseName: read(row, '课程名称'),
    }))
    .filter((row) => row.className)
}
const exportClasses = () => {
  downloadTextFile(buildExcelXml(classExcelColumns, buildClassExcelRows(filteredClasses.value)), '班级管理列表.xls', 'application/vnd.ms-excel;charset=utf-8')
  showTeacherToast?.(`已导出 ${filteredClasses.value.length} 个班级`)
}
const downloadClassImportTemplate = () => {
  downloadTextFile(buildExcelXml(['班级名称', '课程名称'], []), '班级批量导入模板.xls', 'application/vnd.ms-excel;charset=utf-8')
}

const openClassImportDialog = () => {
  if (!classList.value.length) {
    showTeacherToast?.('请先到课程管理开设课程')
    return
  }
  classImportFileList.value = []
  classImportDialogVisible.value = true
}

const handleClassImportFileChange = (uploadFile: UploadFile) => {
  if (!uploadFile.raw) return
  const reader = new FileReader()
  reader.onload = async () => {
    try {
      const rows = rowsToClasses(parseClassTableText(String(reader.result || '')))
      if (!rows.length) {
        showTeacherToast?.('未识别到有效班级，请检查导入模板格式')
        classImportFileList.value = []
        return
      }
      const courses = [...new Set(classList.value.map(item => item.courseName))]
      const fallback = courses.length === 1 ? courses[0] : ''
      if (rows.some(row => !courses.includes(row.courseName || fallback))) {
        showTeacherToast?.('请填写已开设的课程名称，只有一门课时可留空')
        classImportFileList.value = []
        return
      }
      let successCount = 0
      for (const row of rows) {
        try {
          await apiCreateClass({
            className: row.className,
            semester: '',
            courseName: row.courseName || fallback,
          })
          successCount++
        } catch {
          // 单个班级失败时继续处理后续行
        }
      }
      classImportDialogVisible.value = false
      classImportFileList.value = []
      await loadData()
      showTeacherToast?.(`已导入 ${successCount} / ${rows.length} 个班级`)
    } catch {
      showTeacherToast?.('导入失败，请使用班级批量导入模板')
    }
  }
  reader.readAsText(uploadFile.raw, 'utf-8')
}
const handleSelectionChange = (rows: ClassItem[]) => { selectedClasses.value = rows }

const openDetail = async (classItem: ClassItem) => {
  selectedClass.value = classItem
  detailDialogVisible.value = true
}

const openManage = (classItem: ClassItem) => {
  selectedClass.value = classItem
  manageForm.className = classItem.className
  resetAddStudentForm()
  resetStudentListState()
  classStudents.value = []
  manageDialogVisible.value = true
  void loadClassStudents(classItem.id)
}

const saveManage = async () => {
  if (!selectedClass.value || !manageForm.className.trim()) return
  try {
    await apiUpdateClass(selectedClass.value.id, { className: manageForm.className.trim() })
    manageDialogVisible.value = false
    showTeacherToast?.('班级名称已更新')
    selectedClass.value = null
    await loadData()
  } catch (error) {
    showTeacherToast?.(error instanceof Error ? error.message : '操作失败')
  }
}

const openClassStudents = async () => {
  if (!selectedClass.value) return
  resetStudentListState()
  classStudents.value = []
  detailDialogVisible.value = false
  studentsDialogVisible.value = true
  await loadClassStudents(selectedClass.value.id)
}

const addStudentToClass = async () => {
  if (!selectedClass.value) return
  const name = addStudentForm.name.trim()
  const studentNo = addStudentForm.studentNo.trim()
  const email = addStudentForm.email.trim()
  if (!name || !studentNo) {
    showTeacherToast?.('请填写学生姓名和学号')
    return
  }
  try {
    const classId = selectedClass.value.id
    await createTeacherStudent({
      name,
      studentNo,
      email,
      classId,
    })
    await Promise.all([loadClassStudents(classId), loadData()])
    if (selectedClass.value?.id !== classId) return
    classStudentPage.value = Math.max(1, Math.ceil(filteredSelectedClassStudents.value.length / classStudentPageSize.value))
    resetAddStudentForm()
    showTeacherToast?.('学生已加入班级')
  } catch (error) {
    showTeacherToast?.(error instanceof Error ? error.message : '新增学生失败，请核对学号与姓名')
  }
}
const removeStudentFromClass = async (student: ClassStudentItem) => {
  if (!selectedClass.value) return
  try {
    const classId = selectedClass.value.id
    await removeClassStudent(classId, student.id)
    await Promise.all([loadClassStudents(classId), loadData()])
    if (selectedClass.value?.id !== classId) return
    showTeacherToast?.(`${student.name}已从班级移除`)
  } catch {
    showTeacherToast?.('移除失败，请重试')
  }
}

const handleDelete = async (classItem: ClassItem) => {
  try {
    await apiDeleteClass(classItem.id)
    selectedClasses.value = selectedClasses.value.filter((item) => item.id !== classItem.id)
    showTeacherToast?.(`${classItem.className}已删除`)
    await loadData()
  } catch (error) {
    showTeacherToast?.(error instanceof Error ? error.message : '删除失败')
  }
}

const handleBatchDelete = async () => {
  if (!selectedClasses.value.length) return
  let successCount = 0
  for (const item of selectedClasses.value) {
    try { await apiDeleteClass(item.id); successCount++ } catch { /* ignore */ }
  }
  showTeacherToast?.(`已删除 ${successCount} / ${selectedClasses.value.length} 个班级`)
  selectedClasses.value = []
  await loadData()
}

const resetAddStudentForm = () => { Object.assign(addStudentForm, { name: '', studentNo: '', email: '' }) }
const resetStudentListState = () => {
  classStudentKeyword.value = ''
  classStudentPage.value = 1
  classStudentPageSize.value = 5
}

const route = useRoute()
const router = useRouter()
function openLinkedClass() {
  if (!route.query.classId || loading.value) return
  const target = classList.value.find(item => item.id === Number(route.query.classId))
  if (target) openManage(target)
  else showTeacherToast?.('找不到对应教学班，请刷新后重试')
  const query = { ...route.query }
  delete query.classId
  void router.replace({ path: route.path, query })
}

watch(() => route.query.classId, openLinkedClass)
onMounted(async () => {
  await loadData()
  openLinkedClass()
})
</script>

<template>
  <div class="class-page">
    <h1 class="page-title">班级管理</h1>

    <el-card class="filter-card" shadow="never">
      <el-form class="filter-form" label-position="top">
        <el-form-item label="班级信息">
          <el-input
            v-model="searchKeyword"
            class="class-search"
            placeholder="搜索班级名称 / 课程名称 / 邀请码"
            :prefix-icon="Search"
            clearable
            @keyup.enter="handleSearch"
          />
        </el-form-item>
        <div class="filter-actions">
          <el-button type="primary" :icon="Search" @click="handleSearch">搜索</el-button>
          <el-button :icon="Refresh" @click="handleReset">重置</el-button>
        </div>
      </el-form>
    </el-card>

    <el-card class="table-card" shadow="never">
      <div class="table-toolbar">
        <el-button :icon="Upload" @click="openClassImportDialog">批量导入</el-button>
        <el-button :icon="Download" @click="exportClasses">导出</el-button>
        <el-button
          plain
          type="danger"
          :icon="Delete"
          :disabled="!selectedClasses.length || loading"
          @click="confirmDanger(
            `确认删除选中的 ${selectedClasses.length} 个班级吗？删除后无法恢复。`,
            handleBatchDelete,
            '批量删除班级',
          )"
        >
          批量删除{{ selectedClasses.length ? ` (${selectedClasses.length})` : '' }}
        </el-button>
      </div>

      <el-table
        class="class-table"
        :data="pagedClasses"
        row-key="id"
        v-loading="loading"
        element-loading-text="正在加载班级..."
        empty-text="暂无班级数据"
        @selection-change="handleSelectionChange"
      >
        <el-table-column type="selection" :selectable="canDeleteClass" width="54" align="center" />
        <el-table-column prop="className" label="班级名称" min-width="170" />
        <el-table-column prop="courseName" label="课程名称" min-width="200" />
        <el-table-column prop="inviteCode" label="邀请码" min-width="130" align="center" />
        <el-table-column label="人数" min-width="110" align="center">
          <template #default="{ row }">{{ row.studentCount }} 人</template>
        </el-table-column>
        <el-table-column prop="status" label="状态" min-width="110" align="center" />
        <el-table-column prop="createdAt" label="创建时间" min-width="130" />
        <el-table-column label="操作" min-width="200" align="center" fixed="right">
          <template #default="{ row }">
            <div class="table-actions">
              <el-button plain type="primary" size="small" @click="openDetail(row)">详情</el-button>
              <el-button plain type="primary" size="small" @click="openManage(row)">管理</el-button>
              <el-button :disabled="!canDeleteClass(row)"
                :title="deletionReason(row)"
                plain type="danger" size="small" @click="confirmDanger(
                `确认删除班级“${row.className}”吗？删除后无法恢复。`,
                () => handleDelete(row),
                '删除班级',
              )">
                删除
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="class-pagination">
        <span class="total-text">共 {{ filteredClasses.length }} 条</span>
        <el-config-provider :locale="zhCn">
          <el-pagination
            v-model:current-page="currentPage"
            v-model:page-size="pageSize"
            background
            layout="sizes, prev, pager, next, jumper"
            :total="filteredClasses.length"
            :page-sizes="[5, 10, 20, 50]"
          />
        </el-config-provider>
      </div>
    </el-card>

    <el-dialog v-model="classImportDialogVisible" title="批量导入班级" width="680px" class="class-detail-dialog">
      <div class="excel-import-panel">
        <div class="import-panel-heading">
          <div>
            <strong>使用班级导入模板</strong>
            <p>按模板填写班级和已开设的课程名称。只有一门课时可省略课程名称。</p>
          </div>
          <el-button :icon="Download" @click="downloadClassImportTemplate">下载导入模板</el-button>
        </div>
        <el-upload
          v-model:file-list="classImportFileList"
          drag
          :auto-upload="false"
          :limit="1"
          :on-change="handleClassImportFileChange"
          accept=".xls,.xml,.csv"
        >
          <el-icon class="upload-icon"><Upload /></el-icon>
          <div class="el-upload__text">拖拽名单文件到此处，或点击选择文件</div>
          <template #tip>
            <div class="el-upload__tip">支持本页导出的 XML 工作表或 UTF-8 CSV。</div>
          </template>
        </el-upload>
      </div>
      <template #footer>
        <el-button @click="classImportDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>
    <el-dialog v-model="detailDialogVisible" title="班级详情" width="720px" class="class-detail-dialog">
      <div v-if="selectedClass" class="detail-dialog-content">
        <section class="detail-section detail-section-main">
          <h3>基础信息</h3>
          <div class="detail-info-grid">
            <p><span>班级名称</span>{{ selectedClass.className }}</p>
            <p><span>课程名称</span>{{ selectedClass.courseName }}</p>
            <p><span>学生人数</span>{{ selectedClass.studentCount }} 人</p>
            <p><span>状态</span>{{ selectedClass.status === 'OPEN' ? '开放' : '已关闭' }}</p>
            <p><span>邀请码</span>{{ selectedClass.inviteCode }}</p>
            <p><span>创建时间</span>{{ selectedClass.createdAt }}</p>
          </div>
        </section>
      </div>
      <template #footer>
        <div class="dialog-actions">
          <el-button @click="openClassStudents">查看班级学生</el-button>
          <el-button @click="detailDialogVisible = false">关闭</el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog v-model="manageDialogVisible" title="管理班级" width="720px" class="class-manage-dialog">
      <div v-if="selectedClass" class="manage-dialog-content">

        <section class="manage-section compact-section">
          <h3>班级信息</h3>
          <el-form class="manage-form" :model="manageForm" label-width="92px">
            <el-form-item label="班级名称">
              <el-input v-model="manageForm.className" placeholder="请输入班级名称" />
            </el-form-item>
          </el-form>
        </section>

        <section v-if="selectedClass" class="manage-section student-list-section">
          <div class="section-title-row">
            <h3>班级学生</h3>
            <span>{{ filteredSelectedClassStudents.length }} / {{ selectedClass.studentCount }} 人</span>
          </div>
          <p v-if="selectedClass.status === 'OPEN'">已有学号会复用原账号。新学生须用该学号完成注册后登录。</p>
          <p v-else>教学班已关闭，不能添加新成员。</p>
          <el-form v-if="selectedClass.status === 'OPEN'" class="student-add-form" :model="addStudentForm" label-position="top">
            <el-form-item label="姓名">
              <el-input v-model="addStudentForm.name" placeholder="输入姓名" />
            </el-form-item>
            <el-form-item label="学号">
              <el-input v-model="addStudentForm.studentNo" placeholder="输入学号" />
            </el-form-item>
            <el-form-item label="邮箱">
              <el-input v-model="addStudentForm.email" placeholder="选填" />
            </el-form-item>
            <el-button type="primary" :icon="Plus" @click="addStudentToClass">新增学生</el-button>
          </el-form>
          <el-table v-loading="studentsLoading" class="member-table" :data="pagedSelectedClassStudents" row-key="id" max-height="260" empty-text="暂无学生">
            <el-table-column prop="name" label="姓名" min-width="120" />
            <el-table-column prop="studentNo" label="学号" min-width="160" />
            <el-table-column prop="email" label="邮箱" min-width="260" />
            <el-table-column label="操作" width="110" align="center">
              <template #default="{ row }">
                <el-button plain type="danger" size="small" @click="confirmDanger(
                  `确认将学生“${row.name}”从该班级中移除吗？`,
                  () => removeStudentFromClass(row),
                  '移除班级学生',
                )">移除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div class="member-pagination">
            <span>共 {{ filteredSelectedClassStudents.length }} 条</span>
            <el-config-provider :locale="zhCn">
              <el-pagination
                v-model:current-page="classStudentPage"
                v-model:page-size="classStudentPageSize"
                background
                layout="sizes, prev, pager, next, jumper"
                :total="filteredSelectedClassStudents.length"
                :page-sizes="[5, 10, 20, 50]"
              />
            </el-config-provider>
          </div>
        </section>
      </div>
      <template #footer>
        <el-button @click="manageDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveManage">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="studentsDialogVisible" title="班级学生" width="960px" class="class-students-dialog">
      <div v-if="selectedClass" class="students-dialog-content">
        <div class="student-list-toolbar">
          <el-input
            v-model="classStudentKeyword"
            class="member-search"
            placeholder="搜索姓名 / 学号 / 邮箱"
            :prefix-icon="Search"
            clearable
          />
          <el-button :icon="Refresh" @click="classStudentKeyword = ''; classStudentPage = 1">重置</el-button>
        </div>
        <el-table v-loading="studentsLoading" class="member-table" :data="pagedSelectedClassStudents" row-key="id" max-height="340" empty-text="暂无学生">
          <el-table-column prop="name" label="姓名" min-width="130" />
          <el-table-column prop="studentNo" label="学号" min-width="170" />
          <el-table-column prop="email" label="邮箱" min-width="280" />
        </el-table>
        <div class="member-pagination">
          <span>共 {{ filteredSelectedClassStudents.length }} 条</span>
          <el-config-provider :locale="zhCn">
            <el-pagination
              v-model:current-page="classStudentPage"
              v-model:page-size="classStudentPageSize"
              background
              layout="sizes, prev, pager, next, jumper"
              :total="filteredSelectedClassStudents.length"
              :page-sizes="[5, 10, 20, 50]"
            />
          </el-config-provider>
        </div>
      </div>
      <template #footer>
        <el-button type="primary" @click="studentsDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.class-page {
  min-height: calc(100vh - 56px);
  padding: 24px 28px 28px;
  background: #f2f6fb;
  box-sizing: border-box;
  color: #14213d;
}

.page-title {
  margin: 0 0 20px;
  color: #14213d;
  font-size: 24px;
  font-weight: 700;
  line-height: 1.2;
  letter-spacing: 0;
}

.filter-card,
.table-card {
  border: 1px solid #e9eef6;
  border-radius: 8px;
  box-shadow: 0 8px 24px rgba(36, 58, 95, 0.06);
}

.filter-card {
  margin-bottom: 22px;
}

.filter-card :deep(.el-card__body) {
  padding: 26px 28px;
}

.filter-form {
  display: grid;
  grid-template-columns: minmax(260px, 1fr) auto;
  align-items: end;
  gap: 18px 24px;
}

.filter-form :deep(.el-form-item) {
  margin-bottom: 0;
}

.filter-form :deep(.el-form-item__label) {
  color: #14213d;
  font-size: 14px;
  font-weight: 700;
}

.filter-form :deep(.el-input__wrapper),
.filter-form :deep(.el-select__wrapper) {
  min-height: 44px;
  border-radius: 5px;
  box-shadow: 0 0 0 1px #dce4f0 inset;
}

.class-search,
.class-filter {
  width: 100%;
}

.filter-actions {
  display: flex;
  justify-content: flex-end;
  gap: 14px;
}

.filter-actions :deep(.el-button),
.table-toolbar :deep(.el-button) {
  height: 44px;
  border-radius: 5px;
  font-weight: 700;
}

.filter-actions :deep(.el-button) {
  width: 86px;
}

.filter-actions :deep(.el-button--primary),
.table-toolbar :deep(.el-button--primary),
.dialog-actions :deep(.el-button--primary),
.student-add-form :deep(.el-button--primary),
.class-pagination :deep(.el-pagination.is-background .el-pager li.is-active),
.member-pagination :deep(.el-pagination.is-background .el-pager li.is-active) {
  --el-button-bg-color: #2fb8aa;
  --el-button-border-color: #2fb8aa;
  --el-button-hover-bg-color: #26a79a;
  --el-button-hover-border-color: #26a79a;
  background-color: #2fb8aa;
  border-color: #2fb8aa;
}

.excel-import-panel {
  padding: 2px 0 4px;
}

.import-panel-heading {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.excel-import-panel strong {
  display: block;
  margin-bottom: 8px;
  color: #14213d;
  font-size: 16px;
}

.excel-import-panel p {
  margin: 0;
  color: #64748b;
  font-size: 14px;
  line-height: 1.7;
}

.excel-import-panel :deep(.el-upload-dragger) {
  border-radius: 8px;
  background: #f8fbff;
}

.upload-icon {
  margin-bottom: 8px;
  color: #2fb8aa;
  font-size: 32px;
}
.table-card {
  overflow: hidden;
}

.table-card :deep(.el-card__body) {
  padding: 0;
  overflow-x: auto;
}

.table-toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 16px;
  padding: 22px 24px;
  border-bottom: 1px solid #edf1f7;
}

.table-toolbar :deep(.el-button) {
  padding: 0 20px;
}

.class-table {
  width: 100%;
  min-width: 1420px;
}

.class-table :deep(.el-table__header th),
.member-table :deep(.el-table__header th) {
  height: 56px;
  color: #14213d;
  background: #fbfcff;
  font-size: 15px;
  font-weight: 700;
}

.class-table :deep(.el-table__row) {
  height: 64px;
}

.class-table :deep(.el-table__cell),
.member-table :deep(.el-table__cell) {
  color: #14213d;
  border-color: #edf1f7;
}

.table-actions {
  display: flex;
  justify-content: center;
  gap: 8px;
}

.table-actions :deep(.el-button) {
  min-width: 52px;
  height: 32px;
  margin-left: 0;
  border-radius: 5px;
  font-weight: 700;
}

.class-pagination {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  padding: 24px 26px 26px;
  border-top: 1px solid #edf1f7;
}

.total-text {
  flex-shrink: 0;
  color: #14213d;
  font-size: 15px;
}

.class-pagination :deep(.el-pagination) {
  --el-pagination-font-size: 14px;
  --el-pagination-button-width: 36px;
  --el-pagination-button-height: 36px;
  --el-pagination-button-bg-color: #ffffff;
  --el-pagination-hover-color: #2fb8aa;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.class-pagination :deep(.el-select__wrapper),
.class-pagination :deep(.el-input__wrapper) {
  height: 36px;
  min-height: 36px;
}

.detail-dialog-content {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.detail-section,
.manage-section {
  padding: 14px 18px;
  border: 1px solid #e6edf3;
  border-radius: 8px;
  background: #ffffff;
}

.detail-section-main {
  grid-column: 1 / -1;
  background: #fbfcff;
}

.detail-section h3,
.manage-section h3 {
  margin: 0 0 10px;
  color: #1e293b;
  font-size: 15px;
  font-weight: 700;
}

.detail-section p {
  margin: 0 0 8px;
  color: #475569;
  font-size: 14px;
  line-height: 1.55;
}

.detail-section p:last-child {
  margin-bottom: 0;
}

.detail-section span {
  display: inline-block;
  min-width: 86px;
  color: #64748b;
}

.detail-info-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 18px;
}

.detail-info-grid p {
  min-width: 0;
  margin: 0;
  word-break: break-word;
}

.detail-info-grid span {
  display: block;
  min-width: 0;
  margin-bottom: 3px;
  font-size: 13px;
}

.dialog-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}

:global(.class-manage-dialog .el-dialog__body),
:global(.class-students-dialog .el-dialog__body) {
  max-height: calc(100vh - 170px);
  padding: 12px 20px 0;
  overflow-y: auto;
}

.manage-dialog-content {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.manage-form {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0 16px;
}

.compact-section {
  padding-bottom: 4px;
}

.student-list-section {
  padding-bottom: 0;
  overflow: hidden;
}

.student-list-toolbar {
  display: grid;
  grid-template-columns: minmax(280px, 1fr) auto;
  gap: 12px;
  margin-bottom: 10px;
}

.member-search {
  width: 100%;
}

.student-list-toolbar :deep(.el-button) {
  height: 40px;
  border-radius: 5px;
  font-weight: 700;
}

.student-add-form {
  display: grid;
  grid-template-columns: minmax(100px, 0.9fr) minmax(120px, 1fr) minmax(160px, 1.2fr) auto;
  align-items: end;
  gap: 12px;
  margin-bottom: 10px;
}

.student-add-form :deep(.el-form-item) {
  margin-bottom: 0;
}

.student-add-form :deep(.el-button) {
  height: 40px;
  padding: 0 18px;
  border-radius: 5px;
  font-weight: 700;
  white-space: nowrap;
}

.member-table {
  border-top: 1px solid #edf1f7;
}

.member-table :deep(.el-table__row) {
  height: 52px;
}

.member-pagination {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  padding: 12px 0 0;
}

.member-pagination span {
  flex-shrink: 0;
  color: #14213d;
  font-size: 14px;
}

.member-pagination :deep(.el-pagination) {
  --el-pagination-font-size: 14px;
  --el-pagination-button-width: 36px;
  --el-pagination-button-height: 36px;
  --el-pagination-button-bg-color: #ffffff;
  --el-pagination-hover-color: #2fb8aa;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.member-pagination :deep(.el-select__wrapper),
.member-pagination :deep(.el-input__wrapper) {
  height: 36px;
  min-height: 36px;
}

.section-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
}

.section-title-row span {
  color: #64748b;
  font-size: 14px;
}
.form-select {
  width: 100%;
}

.plain-contact-input :deep(.el-input__wrapper) {
  background: transparent;
  box-shadow: none;
}

.plain-contact-input :deep(.el-input__inner) {
  color: #14213d;
}

@media (max-width: 1280px) {
  .filter-form {
    grid-template-columns: repeat(2, minmax(220px, 1fr));
  }

  .filter-actions {
    justify-content: flex-start;
  }
}

@media (max-width: 760px) {
  .class-page {
    padding: 18px;
  }

  .filter-form,
  .manage-form,
  .student-add-form {
    grid-template-columns: 1fr;
  }

  .table-toolbar,
  .class-pagination {
    align-items: flex-start;
    flex-direction: column;
  }

  .table-toolbar {
    padding: 18px;
  }

  .table-toolbar :deep(.el-button),
  .filter-actions :deep(.el-button),
  .student-add-form :deep(.el-button) {
    width: 100%;
    justify-content: center;
  }

  .filter-actions {
    width: 100%;
    flex-direction: column;
  }

  .class-pagination :deep(.el-pagination) {
    justify-content: flex-start;
  }

  .detail-dialog-content,
  .detail-info-grid {
    grid-template-columns: 1fr;
  }

  .dialog-actions {
    flex-direction: column;
  }

  .dialog-actions :deep(.el-button) {
    width: 100%;
    margin-left: 0;
  }

  :global(.class-detail-dialog),
  :global(.class-manage-dialog),
  :global(.class-students-dialog) {
    width: calc(100vw - 32px);
  }
}
</style>
