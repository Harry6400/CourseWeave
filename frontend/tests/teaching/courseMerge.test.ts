import { selectField } from './selectField'
import { afterEach, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import { ElButton } from 'element-plus'
import type { TeachingClass } from '../../src/teaching/api/classes'
import CourseDirectory from '../../src/teaching/management/CourseDirectory.vue'
import RoomRoster from '../../src/teaching/management/RoomRoster.vue'
import { useRooms } from '../../src/teaching/management/useRooms'
import { roomFiles } from '../../src/teaching/studio/design/materialRequest'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), delete: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
vi.mock('../../src/utils/confirm', () => ({
  confirmDanger: (_: string, accept: () => Promise<void>) => accept(),
}))
const global = { components: { ElButton }, stubs: { ElPagination: true } }
const room = (id: number, courseId: number, name: string, department: string) => ({
  id, courseId, className: '一班', inviteCode: 'DEMO' + id, status: 'OPEN',
  courseInfo: { courseName: name, courseCode: 'CODE' + courseId, department, teacher: '示例教师' },
  semester: courseId === 1 ? '春' : '秋',
}) as TeachingClass
const first = room(1, 1, 'Python', '计算机')
const second = room(2, 1, 'Python', '计算机')
const other = room(3, 3, 'Java', '软件')
enableAutoUnmount(afterEach)
afterEach(() => { vi.unstubAllGlobals(); vi.restoreAllMocks(); vi.resetAllMocks() })

it('exports each course once, with its own classrooms and the selected semester and faculty', async () => {
  const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
  const sink = vi.fn(() => 'blob:example')
  vi.stubGlobal('URL', { createObjectURL: sink, revokeObjectURL: vi.fn() })
  const page = mount(CourseDirectory, { props: { rooms: [first, other, second], current: 3 }, global })
  expect(page.findAll('.matches button')).toHaveLength(2)
  await page.get('input').setValue('code1')
  await selectField(page, '按院系筛选课程').choose('计算机')
  await selectField(page, '按学期筛选课程').choose('春')
  await page.get('.filters button').trigger('click')
  expect(click).toHaveBeenCalledOnce()
  const blob = vi.mocked(sink).mock.calls[0] as unknown as [Blob]
  const xml = await new Promise<string>((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result))
    reader.onerror = reject
    reader.readAsText(blob[0])
  })
  expect(xml).toContain('一班 · #1、一班 · #2')
  expect(xml).not.toContain('Java')
  await page.get('.matches button').trigger('click')
  expect(page.emitted('select')).toEqual([[1]])
})

it('copies just the code or a complete invitation, never the code of an archived class', async () => {
  const writeText = vi.fn()
  vi.stubGlobal('navigator', { clipboard: { writeText } })
  const page = mount({ setup: () => useRooms(), template: '<div />' })
  await page.vm.copy(first)
  await page.vm.copy(second, true)
  await page.vm.copy({ ...other, status: 'ARCHIVED' }, true)
  expect(writeText.mock.calls).toEqual([['DEMO1'], ['Python · 一班　课程邀请码 DEMO2']])
})

it('loads the class dialog on demand and scopes add and remove to the displayed class', async () => {
  api.get.mockResolvedValue({ data: { total: 1, records: [{ id: 31, name: '示例学生', studentNo: 'S31' }] } })
  const page = mount(RoomRoster, { props: { room: second }, global })
  expect(api.get).not.toHaveBeenCalled()
  await page.get('button').trigger('click')
  await flushPromises()
  expect(api.get).toHaveBeenCalledWith('/api/teacher/students', { params: { classId: 2, page: 1, pageSize: 5 } })
  await page.get('input[aria-label="学生姓名"]').setValue('示例同学')
  await page.get('input[aria-label="学生学号"]').setValue('S32')
  await page.get('form').trigger('submit')
  await flushPromises()
  expect(api.post).toHaveBeenCalledWith('/api/teacher/students', { classId: 2, studentNo: 'S32', name: '示例同学' })
  await page.get('.member button').trigger('click')
  await flushPromises()
  expect(api.delete).toHaveBeenCalledWith('/api/classes/2/students/31')
  expect(page.emitted('changed')).toHaveLength(2)
  await page.setProps({ room: { ...second, status: 'ARCHIVED' } })
  expect(page.find('form').exists()).toBe(false)
  expect(page.find('.member button').exists()).toBe(false)
})

it('reads subsequent material pages and rejects other rooms, drafts, superseded files and missing private metadata', async () => {
  api.get.mockImplementation(async (url, { params }) => {
    if (url.endsWith('/editions')) return { data: [
      { id: 4, audience: '*' }, { id: 5, previousId: 4, audience: ',2,' }, { id: 6, draft: true },
    ] }
    expect(params.courseId).toBe(1)
    const records = params.page === 1
      ? [{ id: 1, classId: 1 }, { id: 2, classId: 2 }, { id: 3, classId: 3 }]
      : [4, 5, 6, 7].map(id => ({ id, classId: 1, fileUrl: '/api/resources/v1/editions/' + id + '/content' }))
    return { data: { total: 7, records } }
  })
  expect((await roomFiles(1, 2)).files.map(f => f.id)).toEqual([2, 5])
  expect((await roomFiles(1, 1)).files.map(f => f.id)).toEqual([1])
})
