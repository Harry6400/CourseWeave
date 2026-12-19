<script setup lang="ts">
import { computed, inject, onMounted, reactive, ref, watch } from 'vue'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import type { UploadFile, UploadUserFile } from 'element-plus'
import {
  deleteTeacherStudent,
  downloadStudentImportTemplate,
  downloadBlobResponse,
  importSummary,
  membershipIds,
  removalClass,
  exportTeacherStudents,
  getTeacherStudent,
  getAllTeacherStudents,
  importTeacherStudents,
  searchAllStudents,
  updateTeacherStudent,
} from '../api/teacherStudents'
import type { TeacherStudent } from '../api/teacherStudents'
import { confirmDanger } from '../../utils/confirm'
import { getAllClasses, classCourseName, joinFoundationStudent, type TeachingClass } from '../api/classes'
import {
  Delete,
  Download,
  Plus,
  Refresh,
  Search,
  Upload,
} from '@element-plus/icons-vue'

type StudentItem = TeacherStudent

const schoolOptions = ['东北大学']
const collegeOptions = ['软件学院', '计算机科学与工程学院']

const studentList = ref<StudentItem[]>([])
const searchKeyword = ref('')
const selectedClass = ref<number | '全部'>('全部')
const selectedMajor = ref('全部')
const currentPage = ref(1)
const pageSize = ref(10)
const isLoading = ref(false)
const detailDialogVisible = ref(false)
const editDialogVisible = ref(false)
const addDialogVisible = ref(false)
const selectedStudent = ref<StudentItem | null>(null)
const selectedStudents = ref<StudentItem[]>([])
const studentImportDialogVisible = ref(false)
const studentImportFileList = ref<UploadUserFile[]>([])

const editForm = reactive({
  name: '',
  studentNo: '',
  email: '',
  school: '',
  college: '',
  className: '',
  major: '',
})

const showTeacherToast = inject<(message: string) => void>('showTeacherToast')

const classOptions = ref<TeachingClass[]>([])
const classLabel = (item: TeachingClass) => {
  const sameName = classOptions.value.filter(option => option.className === item.className)
  return sameName.length > 1 ? `${item.className} · ${classCourseName(item)}` : item.className
}
const targetClass = computed(() => classOptions.value.find(item => item.id === selectedClass.value))
const removalTarget = (student: StudentItem) => removalClass(student, selectedClass.value)
const canRemove = (student: StudentItem) => removalTarget(student) !== undefined

const majorOptions = computed(() => [
  '全部',
  ...Array.from(new Set(studentList.value.map((student) => student.major).filter(Boolean))),
])

async function fetchStudents() {
  isLoading.value = true
  try {
    const [students, classes] = await Promise.all([getAllTeacherStudents(), getAllClasses()])
    studentList.value = students
    classOptions.value = classes
    if (!targetClass.value) selectedClass.value = '全部'
    if (!majorOptions.value.includes(selectedMajor.value)) selectedMajor.value = '全部'
    const maxPage = Math.max(1, Math.ceil(filteredStudents.value.length / pageSize.value))
    if (currentPage.value > maxPage) {
      currentPage.value = maxPage
    }
    return true
  } catch (error) {
    showTeacherToast?.(error instanceof Error ? error.message : '未能读取学生名单，请重试')
    return false
  } finally {
    isLoading.value = false
  }
}

const filteredStudents = computed(() => {
  const keyword = searchKeyword.value.trim().toLowerCase()

  return studentList.value.filter((student) => {
    const className = targetClass.value?.className || student.className
    const matchesKeyword = !keyword || [student.name, student.studentNo, student.email, student.school, student.college, className]
      .join(' ').toLowerCase().includes(keyword)
    const matchesClass = selectedClass.value === '全部' || membershipIds(student).includes(selectedClass.value)
    const matchesMajor = selectedMajor.value === '全部' || student.major === selectedMajor.value

    return matchesKeyword && matchesClass && matchesMajor
  })
})

const pagedStudents = computed(() => {
  const start = (currentPage.value - 1) * pageSize.value
  return filteredStudents.value.slice(start, start + pageSize.value)
})

watch([searchKeyword, selectedClass, selectedMajor], () => {
  currentPage.value = 1
  selectedStudents.value = []
})

watch(filteredStudents, (students) => {
  const maxPage = Math.max(1, Math.ceil(students.length / pageSize.value))
  if (currentPage.value > maxPage) {
    currentPage.value = maxPage
  }
})

const handleSearch = async () => {
  currentPage.value = 1
  if (await fetchStudents()) showTeacherToast?.('搜索条件已更新')
}

const handleReset = async () => {
  searchKeyword.value = ''
  selectedClass.value = '全部'
  selectedMajor.value = '全部'
  currentPage.value = 1
  if (await fetchStudents()) showTeacherToast?.('筛选条件已重置')
}

// ── 从学生库添加（替换原来的"新增学生"） ──
const allStudents = ref<TeacherStudent[]>([])
const addClassOptions = ref<TeachingClass[]>([])
const addSelectedClassId = ref<number | null>(null)
const addSelectedStudents = ref<TeacherStudent[]>([])
const addStudentSearchKeyword = ref('')
const addStudentLoading = ref(false)
const addStudentSubmitting = ref(false)

const filteredAddStudents = computed(() => {
  const keyword = addStudentSearchKeyword.value.trim().toLowerCase()
  if (!keyword) return allStudents.value
  return allStudents.value.filter((s) =>
    [s.name, s.studentNo, s.email, s.school, s.college, s.major].some((v) => v.toLowerCase().includes(keyword))
  )
})

const openAddDialog = async () => {
  addSelectedStudents.value = []
  addStudentSearchKeyword.value = ''
  addSelectedClassId.value = null
  addStudentLoading.value = true
  try {
    const [studentsRes, classesRes] = await Promise.all([
      searchAllStudents(),
      getAllClasses(),
    ])
    allStudents.value = studentsRes.data || []
    classOptions.value = classesRes
    addClassOptions.value = classesRes.filter(
      (c: TeachingClass) => c.status === 'OPEN'
    )
    if (addClassOptions.value.some(item => item.id === selectedClass.value)) {
      addSelectedClassId.value = Number(selectedClass.value)
    } else if (addClassOptions.value.length === 1) {
      addSelectedClassId.value = addClassOptions.value[0].id
    }
    addDialogVisible.value = true
  } catch {
    allStudents.value = []
    addClassOptions.value = []
    showTeacherToast?.('加载学生数据失败，请确认后端已启动')
  } finally {
    addStudentLoading.value = false
  }
}

const submitAddStudentsToClass = async () => {
  if (!addSelectedClassId.value) {
    showTeacherToast?.('请选择目标班级')
    return
  }
  if (!addSelectedStudents.value.length) {
    showTeacherToast?.('请选择要加入的学生')
    return
  }
  addStudentSubmitting.value = true
  const classId = addSelectedClassId.value
  const students = [...addSelectedStudents.value]
  let successCount = 0
  for (const student of students) {
    try {
      await joinFoundationStudent(classId, student.foundationStudentId ?? student.id)
      successCount++
    } catch {
      // 单个失败不影响其他
    }
  }
  addStudentSubmitting.value = false
  addDialogVisible.value = false
  showTeacherToast?.(`已将 ${successCount} / ${students.length} 名学生加入班级`)
  if (successCount > 0) await fetchStudents()
}

const exportStudents = async () => {
  const response = await exportTeacherStudents({
    keyword: searchKeyword.value.trim() || undefined,
    classId: targetClass.value?.id,
    major: selectedMajor.value === '全部' ? undefined : selectedMajor.value,
  })
  downloadBlobResponse(response, 'students.csv')
  showTeacherToast?.('学生列表导出已开始下载')
}

const openStudentImportDialog = () => {
  studentImportFileList.value = []
  studentImportDialogVisible.value = true
}

const handleStudentImportFileChange = async (uploadFile: UploadFile) => {
  if (!uploadFile.raw) return
  try {
    const res = await importTeacherStudents(uploadFile.raw, targetClass.value?.id)
    showTeacherToast?.(importSummary(res.data))
    studentImportFileList.value = []
    if (res.data.successCount) {
      studentImportDialogVisible.value = false
      currentPage.value = 1
      await fetchStudents()
    }
  } catch {
    studentImportFileList.value = []
  }
}
const handleSelectionChange = (rows: StudentItem[]) => {
  selectedStudents.value = rows
}

const openDetail = async (student: StudentItem) => {
  selectedStudent.value = student
  detailDialogVisible.value = true
  try {
    const studentRes = await getTeacherStudent(student.id)
    if (selectedStudent.value?.id === student.id) selectedStudent.value = studentRes.data
  } catch {
    showTeacherToast?.('学生详情加载失败，请稍后重试')
  }
}

const openEdit = (student: StudentItem) => {
  selectedStudent.value = student
  Object.assign(editForm, {
    name: student.name,
    studentNo: student.studentNo,
    email: student.email,
    school: student.school,
    college: student.college,
    className: student.className,
    major: student.major,
  })
  editDialogVisible.value = true
}

const saveEdit = async () => {
  if (selectedStudent.value) {
    const res = await updateTeacherStudent(selectedStudent.value.id, {
      name: editForm.name,
      email: editForm.email,
      school: editForm.school,
      college: editForm.college,
      major: editForm.major,
    })
    Object.assign(selectedStudent.value, res.data)
  }
  editDialogVisible.value = false
  showTeacherToast?.('学生信息已保存')
}

const confirmRemove = (students: StudentItem[]) => {
  const targets = students.map(student => ({ student, classId: removalTarget(student) }))
  if (!targets.length || targets.some(item => !item.classId)) {
    showTeacherToast?.('学生加入了多个班级，请先筛选要移出的班级')
    return
  }
  const label = targetClass.value ? classLabel(targetClass.value) : students.length === 1 ? students[0].className : '各自所在班级'
  const who = students.length === 1 ? `“${students[0].name}”` : `选中的 ${students.length} 名学生`
  return confirmDanger(`确认将${who}从${label}移除吗？账号和其他班级关系会保留。`, async () => {
    const results = await Promise.allSettled(
      targets.map(({ student, classId }) => deleteTeacherStudent(student.id, classId!)),
    )
    const removed = results.filter(item => item.status === 'fulfilled').length
    selectedStudents.value = []
    await fetchStudents()
    showTeacherToast?.(`已移除 ${removed} / ${targets.length} 名学生`)
  }, '移除班级学生')
}

onMounted(() => {
  void fetchStudents()
})
</script>

<template>
  <div class="student-page">
    <h1 class="page-title">学生管理</h1>

    <el-card class="filter-card" shadow="never">
      <el-form class="filter-form" label-position="top">
        <el-form-item label="学生信息">
          <el-input
            v-model="searchKeyword"
            class="student-search"
            placeholder="搜索姓名 / 学号 / 邮箱"
            :prefix-icon="Search"
            clearable
            @keyup.enter="handleSearch"
          />
        </el-form-item>
        <el-form-item label="班级">
          <el-select v-model="selectedClass" class="student-filter">
            <el-option label="全部" value="全部" />
            <el-option v-for="option in classOptions" :key="option.id" :label="classLabel(option)" :value="option.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="专业">
          <el-select v-model="selectedMajor" class="student-filter">
            <el-option v-for="option in majorOptions" :key="option" :label="option" :value="option" />
          </el-select>
        </el-form-item>
        <div class="filter-actions">
          <el-button type="primary" :icon="Search" @click="handleSearch">搜索</el-button>
          <el-button :icon="Refresh" @click="handleReset">重置</el-button>
        </div>
      </el-form>
    </el-card>

    <el-card class="table-card" shadow="never">
      <div class="table-toolbar">
        <el-button type="primary" :icon="Plus" @click="openAddDialog">新增学生</el-button>
        <el-button :icon="Upload" @click="openStudentImportDialog">批量导入</el-button>
        <el-button :icon="Download" @click="exportStudents">导出</el-button>
        <el-button
          plain
          type="danger"
          :icon="Delete"
          :disabled="!selectedStudents.length"
          @click="confirmRemove(selectedStudents)"
        >
          批量移除{{ selectedStudents.length ? ` (${selectedStudents.length})` : '' }}
        </el-button>
      </div>

      <el-table
        class="student-table"
        :data="pagedStudents"
        v-loading="isLoading"
        row-key="id"
        empty-text="暂无学生数据"
        @selection-change="handleSelectionChange"
      >
        <el-table-column type="selection" :selectable="canRemove" width="54" align="center" />
        <el-table-column prop="name" label="姓名" min-width="120" />
        <el-table-column prop="studentNo" label="学号" min-width="140" />
        <el-table-column prop="email" label="邮箱" min-width="220" />
        <el-table-column prop="school" label="学校" min-width="150" />
        <el-table-column prop="college" label="学院" min-width="210" />
        <el-table-column prop="major" label="专业" min-width="190" align="center" />
        <el-table-column prop="className" label="班级" min-width="150" align="center" />
        <el-table-column label="操作" min-width="190" align="center" fixed="right">
          <template #default="{ row }">
            <div class="table-actions">
              <el-button plain type="primary" size="small" @click="openDetail(row)">详情</el-button>
              <el-button plain type="primary" size="small" @click="openEdit(row)">编辑</el-button>
              <el-button plain type="danger" size="small" :disabled="!canRemove(row)"
                :title="canRemove(row) ? '' : '已加入多个班级，请先筛选要移出的班级'"
                @click="confirmRemove([row])">移除</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="student-pagination">
        <span class="total-text">共 {{ filteredStudents.length }} 条</span>
        <el-config-provider :locale="zhCn">
          <el-pagination
            v-model:current-page="currentPage"
            v-model:page-size="pageSize"
            background
            layout="sizes, prev, pager, next, jumper"
            :total="filteredStudents.length"
            :page-sizes="[5, 10, 20, 50]"
          />
        </el-config-provider>
      </div>
    </el-card>

    <el-dialog v-model="studentImportDialogVisible" title="批量导入学生" width="680px" class="student-detail-dialog">
      <div class="excel-import-panel">
        <div class="import-panel-heading">
          <div>
            <strong>使用学生导入模板</strong>
            <p v-if="targetClass">导入到「{{ classLabel(targetClass) }}」。班级列可留空，填写时须与目标班级一致。</p>
            <p v-else>请按模板填写姓名、学号和已开设的班级名称。遇到同名班级，请先筛选目标班级。</p>
          </div>
          <el-button :icon="Download" @click="downloadStudentImportTemplate">下载导入模板</el-button>
        </div>
        <el-upload
          v-model:file-list="studentImportFileList"
          drag
          :auto-upload="false"
          :limit="1"
          :on-change="handleStudentImportFileChange"
          accept=".csv"
        >
          <el-icon class="upload-icon"><Upload /></el-icon>
          <div class="el-upload__text">拖拽 CSV 文件到此处，或点击选择文件</div>
          <template #tip>
            <div class="el-upload__tip">请保留模板表头，以 UTF-8 编码保存。</div>
          </template>
        </el-upload>
      </div>
      <template #footer>
        <el-button @click="studentImportDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>
    <el-dialog v-model="detailDialogVisible" title="学生详情" width="680px" class="student-detail-dialog">
      <div v-if="selectedStudent" class="detail-dialog-content">
        <section class="detail-section detail-section-main">
          <h3>基础信息</h3>
          <div class="detail-info-grid">
            <p><span>姓名</span>{{ selectedStudent.name }}</p>
            <p><span>学号</span>{{ selectedStudent.studentNo }}</p>
            <p v-if="selectedStudent.accountStatus === 'INVITED'"><span>账号</span>等待学生用该学号注册</p>
            <p><span>邮箱</span>{{ selectedStudent.email }}</p>
            <p><span>学校</span>{{ selectedStudent.school }}</p>
            <p><span>学院</span>{{ selectedStudent.college }}</p>
            <p><span>专业</span>{{ selectedStudent.major }}</p>
            <p><span>班级</span>{{ selectedStudent.className }}</p>
          </div>
        </section>
      </div>
      <template #footer>
        <div class="dialog-actions">
          <el-button @click="detailDialogVisible = false">关闭</el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog v-model="editDialogVisible" title="编辑学生" width="520px">
      <el-form class="edit-form" :model="editForm" label-width="82px">
        <el-form-item label="姓名">
          <el-input v-model="editForm.name" />
        </el-form-item>
        <el-form-item label="学号">
          <el-input v-model="editForm.studentNo" disabled />
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="editForm.email" />
        </el-form-item>
        <el-form-item label="学校">
          <el-select v-model="editForm.school" class="form-select">
            <el-option v-for="option in schoolOptions" :key="option" :label="option" :value="option" />
          </el-select>
        </el-form-item>
        <el-form-item label="学院">
          <el-select v-model="editForm.college" class="form-select">
            <el-option v-for="option in collegeOptions" :key="option" :label="option" :value="option" />
          </el-select>
        </el-form-item>
        <el-form-item label="班级">
          <el-input v-model="editForm.className" disabled />
        </el-form-item>
        <el-form-item label="专业">
          <el-select v-model="editForm.major" class="form-select">
            <el-option v-for="option in majorOptions.slice(1)" :key="option" :label="option" :value="option" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveEdit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="addDialogVisible" title="从学生库添加" width="760px">
      <div class="add-student-picker">
        <div class="picker-toolbar">
          <div class="picker-class-select">
            <label>目标班级</label>
            <el-select v-model="addSelectedClassId" placeholder="请选择班级" class="class-picker-select">
              <el-option v-for="cls in addClassOptions" :key="cls.id" :label="classLabel(cls)" :value="cls.id" />
            </el-select>
          </div>
          <div class="picker-search">
            <label>搜索学生</label>
            <el-input v-model="addStudentSearchKeyword" placeholder="按姓名/学号/邮箱搜索" clearable :prefix-icon="Search" />
          </div>
        </div>

        <el-table
          :data="filteredAddStudents"
          v-loading="addStudentLoading"
          row-key="id"
          max-height="400"
          empty-text="暂无学生数据"
          @selection-change="addSelectedStudents = $event"
        >
          <el-table-column type="selection" width="50" align="center" />
          <el-table-column prop="name" label="姓名" min-width="110" />
          <el-table-column prop="studentNo" label="学号" min-width="130" />
          <el-table-column prop="email" label="邮箱" min-width="180" />
          <el-table-column prop="college" label="学院" min-width="150" />
          <el-table-column prop="major" label="专业" min-width="120" />
        </el-table>
        <div class="picker-footer-info">
          <span>已选 {{ addSelectedStudents.length }} 名学生</span>
          <span>共 {{ filteredAddStudents.length }} 条</span>
        </div>
      </div>
      <template #footer>
        <el-button @click="addDialogVisible = false">取消</el-button>
        <el-button type="primary" :disabled="!addSelectedClassId || !addSelectedStudents.length" :loading="addStudentSubmitting" @click="submitAddStudentsToClass">
          加入班级
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.student-page {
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
  grid-template-columns: minmax(260px, 1.2fr) minmax(200px, 0.9fr) minmax(220px, 0.9fr) auto;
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

.student-search,
.student-filter {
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
.student-pagination :deep(.el-pagination.is-background .el-pager li.is-active) {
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

.student-table {
  width: 100%;
  min-width: 1280px;
}

.student-table :deep(.el-table__header th) {
  height: 56px;
  color: #14213d;
  background: #fbfcff;
  font-size: 15px;
  font-weight: 700;
}

.student-table :deep(.el-table__row) {
  height: 64px;
}

.student-table :deep(.el-table__cell) {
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

.student-pagination {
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

.student-pagination :deep(.el-pagination) {
  --el-pagination-font-size: 14px;
  --el-pagination-button-width: 36px;
  --el-pagination-button-height: 36px;
  --el-pagination-button-bg-color: #ffffff;
  --el-pagination-hover-color: #2fb8aa;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.student-pagination :deep(.el-select__wrapper),
.student-pagination :deep(.el-input__wrapper) {
  height: 36px;
  min-height: 36px;
}

.detail-dialog-content {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.detail-section {
  padding: 16px 18px;
  border: 1px solid #e6edf3;
  border-radius: 8px;
  background: #ffffff;
}

.detail-section-main {
  grid-column: 1 / -1;
  background: #fbfcff;
}

.detail-section h3 {
  margin: 0 0 12px;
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

.edit-form {
  padding: 4px 8px 0 0;
}

/* ── 从学生库添加对话框 ── */
.add-student-picker {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.picker-toolbar {
  display: flex;
  gap: 16px;
  align-items: flex-end;
}
.picker-class-select {
  flex: 0 0 240px;
}
.picker-class-select label,
.picker-search label {
  display: block;
  margin-bottom: 6px;
  font-size: 13px;
  font-weight: 600;
  color: #374151;
}
.class-picker-select { width: 100%; }
.picker-search { flex: 1; }
.picker-footer-info {
  display: flex;
  justify-content: space-between;
  color: #6b7280;
  font-size: 13px;
  padding: 0 4px;
}

.form-select {
  width: 100%;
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
  .student-page {
    padding: 18px;
  }

  .filter-form {
    grid-template-columns: 1fr;
  }

  .table-toolbar,
  .student-pagination {
    align-items: flex-start;
    flex-direction: column;
  }

  .table-toolbar {
    padding: 18px;
  }

  .table-toolbar :deep(.el-button),
  .filter-actions :deep(.el-button) {
    width: 100%;
    justify-content: center;
  }

  .filter-actions {
    width: 100%;
    flex-direction: column;
  }

  .student-pagination :deep(.el-pagination) {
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

  :global(.student-detail-dialog) {
    width: calc(100vw - 32px);
  }
}
</style>
