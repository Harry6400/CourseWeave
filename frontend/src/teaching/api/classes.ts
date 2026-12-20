import request from '../../api/request'
import { COURSE_NAME, isPython } from '../course'

export interface TeachingClass {
  courseId?: number
  id: number
  teacherId: number
  className: string
  semester: string
  courseInfoJson: string
  courseInfo?: Record<string, unknown>
  startDate: string
  endDate: string
  status: string
  inviteCode: string
  createdAt: string
  studentCount?: number
  teacherName?: string
}

export interface ClassStudent {
  id: number
  classId: number
  studentId: number
  joinedAt: string
  status: string
}

export interface PageResult<T> {
  records: T[]
  page: number
  pageSize: number
  total: number
}

export function getClasses(params?: { page?: number; pageSize?: number; semester?: string; status?: string }) {
  return request.get<any, { code: number; data: PageResult<TeachingClass> }>('/api/classes', { params })
}

export function getClassDetail(classId: number) {
  return request.get<any, { code: number; data: TeachingClass }>(`/api/classes/${classId}`)
}

export function getClassStudents(classId: number, params?: { page?: number; pageSize?: number; keyword?: string }) {
  return request.get<any, { code: number; data: PageResult<ClassStudent> }>(`/api/classes/${classId}/students`, { params })
}

export function joinClass(classId: number, studentId: number) {
  return request.post<any, { code: number; data: ClassStudent }>(`/api/classes/${classId}/students`, { studentId })
}


export function joinFoundationStudent(classId: number, foundationStudentId: number) {
  return request.post<any, { code: number; data: ClassStudent }>(`/api/classes/${classId}/students`, { foundationStudentId })
}

export interface JoinFoundationClassResult {
  addedCount: number
  skippedCount: number
  totalCount: number
}

export function joinFoundationClassStudents(classId: number, foundationClassId: number) {
  return request.post<any, { code: number; data: JoinFoundationClassResult }>(`/api/classes/${classId}/foundation-classes/${foundationClassId}/students`)
}
export function removeClassStudent(classId: number, studentId: number) {
  return request.delete<any, { code: number; data: null }>(`/api/classes/${classId}/students/${studentId}`)
}

export function joinByInviteCode(inviteCode: string) {
  return request.post<any, { code: number; data: TeachingClass }>('/api/classes/join', { inviteCode })
}

export interface CreateClassRequest {
  teacherId?: number
  className: string
  semester: string
  courseName: string
  courseCode?: string
  department?: string
  credit?: number
  hours?: number
  examType?: string
  teacher?: string
  prerequisite?: string
  textbook?: string
  courseDescription?: string
  coverUrl?: string
  startDate?: string
  endDate?: string
}

export interface UpdateClassRequest {
  className?: string
  semester?: string
  courseName?: string
  courseCode?: string
  department?: string
  credit?: number
  hours?: number
  examType?: string
  teacher?: string
  prerequisite?: string
  textbook?: string
  courseDescription?: string
  coverUrl?: string
  catalogNodes?: Record<string, unknown>[]
  startDate?: string
  endDate?: string
}

export function getStudentClasses() {
  return request.get<any, { code: number; data: TeachingClass[] }>('/api/classes/student')
}

export function createClass(data: CreateClassRequest) {
  return request.post<any, { code: number; data: TeachingClass }>('/api/classes', data, { skipGlobalErrorMessage: true })
}

export function updateClass(classId: number, data: UpdateClassRequest) {
  return request.put<any, { code: number; data: TeachingClass }>(`/api/classes/${classId}`, data, { skipGlobalErrorMessage: true })
}

export function deleteClass(classId: number) {
  return request.delete<any, { code: number; data: null }>(`/api/classes/${classId}`, { skipGlobalErrorMessage: true })
}

export function getImportedClasses() {
  return request.get<any, { code: number; data: TeachingClass[] }>('/api/classes/imported')
}

export interface StudentSearchResult {
  id: number
  foundationStudentId?: number
  boundUserId?: number | null
  name: string
  studentNo: string
  email: string
  school: string
  college: string
  major: string
  adminClassName?: string
}

export function searchAllStudents(keyword?: string) {
  return request.get<any, { code: number; data: StudentSearchResult[] }>('/api/teacher/students/search-all', { params: { keyword: keyword || '' } })
}

// 这些页面按本地筛选结果分页，必须先取完整数据集。
export async function collectPages<T extends { id: number }>(load: (page: number) => Promise<{ data: PageResult<T> }>) {
  const records = new Map<number, T>()
  for (let page = 1; ; page++) {
    const { data } = await load(page)
    const before = records.size
    for (const item of data.records) records.set(item.id, item)
    if (records.size - before !== data.records.length || records.size > data.total) {
      throw new Error('列表不完整或名单已变化，请刷新后重试')
    }
    if (data.total == null && page === 1) return [...records.values()]
    if (!Number.isSafeInteger(data.total) || data.total < 0) throw new Error('列表总数无效，请刷新')
    if (records.size === data.total) return [...records.values()]
    if (records.size === before) throw new Error('名单未加载完整，请刷新后重试')
  }
}

export async function getAllClasses() {
  const classes = await collectPages((page) => getClasses({ page, pageSize: 500 }))
  // 旧服务端未提供 courseId 时，与后端保持一致，取该教师同课最小班级 ID。
  const anchors = new Map<string, number>()
  const key = (item: TeachingClass) => JSON.stringify([item.teacherId, courseTitle(item) || item.id])
  for (const item of classes) {
    anchors.set(key(item), Math.min(anchors.get(key(item)) ?? item.id, item.id))
  }
  return classes.map(item => ({ ...item, courseId: item.courseId ?? anchors.get(key(item)) ?? item.id }))
    .sort((a, b) => a.id - b.id)
}

function courseTitle(item: TeachingClass) {
  try {
    const info = item.courseInfo ?? JSON.parse(item.courseInfoJson || '{}')
    const name = typeof info?.courseName === 'string' ? info.courseName.trim() : ''
    return isPython(name) ? COURSE_NAME : name
  } catch {
    return ''
  }
}

export function classCourseName(item: TeachingClass) {
  return courseTitle(item) || item.className
}

export function deletionReason(item: { id: number; courseId: number; studentCount?: number }) {
  if (item.id === item.courseId) return '此班级承载课程目录和图谱，可改名'
  if (item.studentCount == null) return '请先核实学生人数'
  return item.studentCount ? '请先核对并移除班内学生' : ''
}

export function canDeleteClass(item: Parameters<typeof deletionReason>[0]) {
  return !deletionReason(item)
}
