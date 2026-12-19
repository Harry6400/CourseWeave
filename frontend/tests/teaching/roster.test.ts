import { beforeEach, expect, it, vi } from 'vitest'
import { canDeleteClass, getAllClasses } from '../../src/teaching/api/classes'
import {
  deleteTeacherStudent,
  getAllTeacherStudents,
  importTeacherStudents,
  removalClass,
} from '../../src/teaching/api/teacherStudents'

const request = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), delete: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: request }))
beforeEach(() => vi.resetAllMocks())

it('uses the server course id and derives an anchor across pages only for legacy rows', async () => {
  const item = { teacherId: 7, courseInfoJson: '{"courseName":" Python "}', studentCount: 0 }
  request.get.mockResolvedValueOnce({ data: { total: 4, records: [
    { ...item, id: 5 }, { ...item, id: 9, courseId: 9 },
  ] } }).mockResolvedValueOnce({ data: { total: 4, records: [
    { ...item, id: 1, teacherId: 6 }, { ...item, id: 2 },
  ] } })
  const rows = await getAllClasses()
  expect(rows.map(item => [item.id, item.courseId])).toEqual([[1, 1], [2, 2], [5, 2], [9, 9]])
  expect(request.get).toHaveBeenLastCalledWith('/api/classes', { params: { page: 2, pageSize: 500 } })
  expect(canDeleteClass({ id: 5, courseId: 2, studentCount: 1 })).toBe(false)
  expect(canDeleteClass({ id: 9, courseId: 9, studentCount: 0 })).toBe(false)
  expect(canDeleteClass({ id: 5, courseId: 2, studentCount: 0 })).toBe(true)
})

it('keeps the class filter on subsequent student pages', async () => {
  request.get.mockResolvedValueOnce({ data: { total: 2, records: [{ id: 4 }] } })
    .mockResolvedValueOnce({ data: { total: 2, records: [{ id: 6 }] } })
  expect(await getAllTeacherStudents(15)).toEqual([{ id: 4 }, { id: 6 }])
  expect(request.get).toHaveBeenLastCalledWith('/api/teacher/students',
    { params: { classId: 15, page: 2, pageSize: 500 } })
})

it('does not infer the first membership when a student belongs to two classes', async () => {
  const student = { classId: 11, classIds: [11, 1] }
  expect(removalClass(student, '全部')).toBeUndefined()
  expect(removalClass(student, 7)).toBeUndefined()
  expect(removalClass(student, 1)).toBe(1)
  expect(removalClass({ classId: 11 }, '全部')).toBe(11)
  await deleteTeacherStudent(10, 1)
  expect(request.delete).toHaveBeenCalledWith('/api/teacher/students/10', { params: { classId: 1 } })
})

it('uploads the actual CSV with a target only when a class was selected', async () => {
  const file = new File(['姓名,学号\n甲,42'], 'demo.csv')
  await importTeacherStudents(file, 15)
  const [path, form] = request.post.mock.calls[0]
  expect(path).toBe('/api/teacher/students/import')
  expect(form.get('file')).toBe(file)
  expect(form.get('classId')).toBe('15')
  await importTeacherStudents(file)
  expect(request.post.mock.calls[1][1].has('classId')).toBe(false)
})
