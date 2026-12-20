import request from '../../api/request'
import { collectPages, type PageResult } from './classes'

export interface TeacherStudent {
  id: number
  foundationStudentId?: number
  boundUserId?: number | null
  name: string
  studentNo: string
  email: string
  school: string
  college: string
  classId?: number
  classIds?: number[]
  className: string
  major: string
  joinedAt?: string
  status?: string
  accountStatus?: string
  lastLogin: string
}

export interface TeacherStudentQuery {
  allCourses?: boolean
  page?: number
  pageSize?: number
  keyword?: string
  classId?: number
  major?: string
}

export interface UpdateTeacherStudentRequest {
  name?: string
  email?: string
  school?: string
  college?: string
  major?: string
}

export interface CreateTeacherStudentRequest {
  name: string
  studentNo: string
  email?: string
  school?: string
  college?: string
  major?: string
  classId?: number
  password?: string
}

export function createTeacherStudent(data: CreateTeacherStudentRequest) {
  return request.post<any, { code: number; data: TeacherStudent }>('/api/teacher/students', data)
}

export function getTeacherStudents(params?: TeacherStudentQuery) {
  return request.get<any, { code: number; data: PageResult<TeacherStudent> }>('/api/teacher/students', { params })
}

export function getTeacherStudent(studentId: number) {
  return request.get<any, { code: number; data: TeacherStudent }>(`/api/teacher/students/${studentId}`)
}

export function updateTeacherStudent(studentId: number, data: UpdateTeacherStudentRequest) {
  return request.put<any, { code: number; data: TeacherStudent }>(`/api/teacher/students/${studentId}`, data)
}

export function deleteTeacherStudent(studentId: number, classId: number) {
  return request.delete<any, { code: number }>(`/api/teacher/students/${studentId}`, { params: { classId } })
}

export function searchAllStudents(keyword?: string) {
  return request.get<any, { code: number; data: TeacherStudent[] }>('/api/teacher/students/search-all', {
    params: { keyword: keyword || '' },
  })
}
export interface ImportTeacherStudentsResult {
  successCount: number
  skippedCount: number
  errors: string[]
}

export function exportTeacherStudents(params?: TeacherStudentQuery) {
  return request.get('/api/teacher/students/export', {
    params,
    responseType: 'blob',
  }) as Promise<any>
}

export function downloadTeacherStudentImportTemplate() {
  return request.get('/api/teacher/students/import-template', {
    responseType: 'blob',
  }) as Promise<any>
}

export function importTeacherStudents(file: File, classId?: number, allCourses = false) {
  const formData = new FormData()
  formData.append('file', file)
  if (classId !== undefined) formData.append('classId', String(classId))
  else if (allCourses) formData.append('allCourses', 'true')
  return request.post<any, { code: number; data: ImportTeacherStudentsResult }>('/api/teacher/students/import', formData)
}

export function getAllTeacherStudents(classId?: number) {
  return collectPages((page) => getTeacherStudents({ classId, page, pageSize: 500 }))
}

export function membershipIds(student: Pick<TeacherStudent, 'classId' | 'classIds'>) {
  return student.classIds ?? (student.classId ? [student.classId] : [])
}

export function removalClass(student: Pick<TeacherStudent, 'classId' | 'classIds'>, selected: number | '全部') {
  const classes = membershipIds(student)
  if (selected === '全部') return classes.length === 1 ? classes[0] : undefined
  return classes.includes(selected) ? selected : undefined
}

export const downloadBlobResponse = (response: { data: Blob; headers?: Record<string, string> }, fallbackFilename: string) => {
  const disposition = response.headers?.['content-disposition'] || response.headers?.['Content-Disposition'] || ''
  const filenameMatch = /filename\*=UTF-8''([^;]+)|filename="?([^";]+)"?/i.exec(disposition)
  const filename = filenameMatch?.[1] ? decodeURIComponent(filenameMatch[1]) : filenameMatch?.[2] || fallbackFilename
  const url = URL.createObjectURL(response.data)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
}

export const downloadStudentImportTemplate = async () => {
  const response = await downloadTeacherStudentImportTemplate()
  downloadBlobResponse(response, 'student-import-template.csv')
}

export function importSummary(result: ImportTeacherStudentsResult) {
  const skipped = result.skippedCount ? `，跳过 ${result.skippedCount} 条` : ''
  const details = result.errors?.slice(0, 3).join('；')
  return `已导入 ${result.successCount} 条记录${skipped}${details ? '。' + details : ''}`
}
