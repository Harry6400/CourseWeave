import { selectField } from './selectField'
import { afterEach, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount, RouterLinkStub } from '@vue/test-utils'
import type { TeachingClass } from '../../src/teaching/api/classes'
import type { TeacherStudent } from '../../src/teaching/api/teacherStudents'
import { compareRoll } from '../../src/teaching/management/reconcile'
import { readMembership } from '../../src/teaching/management/data'
import RoomCompare from '../../src/teaching/management/RoomCompare.vue'
import RosterCheck from '../../src/teaching/management/RosterCheck.vue'
import CourseReadiness from '../../src/teaching/management/CourseReadiness.vue'

const read = vi.hoisted(() => vi.fn())
vi.mock('../../src/teaching/api/classes', async (load) => ({
  ...await load<typeof import('../../src/teaching/api/classes')>(),
  getClassStudents: read,
  getClasses: vi.fn(),
}))
enableAutoUnmount(afterEach)
afterEach(() => read.mockReset())
const global = { stubs: { RouterLink: RouterLinkStub, ElIcon: true } }
const rooms = [1, 2, 3].map(id => ({
  id, status: id === 3 ? 'ARCHIVED' : 'OPEN', className: '演示班' + id, studentCount: id === 1 ? 3 : 2,
})) as TeachingClass[]
function members(classId: number, students: number[], total = students.length) {
  return { data: { total, records: students.map(studentId => ({ classId, studentId, id: studentId * 10 + classId })) } }
}

it('changes workbench and roster together without counting archived classes as open', async () => {
  const page = mount(CourseReadiness, {
    global, props: { id: 1, rooms, metadata: [['课程编号', ''], ['学期', '春季']], catalog: [{title:'导入', published:false}] },
  })
  expect(selectField(page, '开课核对教学班').labels).toHaveLength(2)
  expect(page.text()).toContain('可补充课程编号')
  expect(page.text()).toContain('1 项未发布')
  await selectField(page, '开课核对教学班').choose(2)
  const links = page.findAllComponents(RouterLinkStub).map(l => l.props('to'))
  for (const path of ['/teacher/students', '/teacher/workbench']) {
    expect(links).toContainEqual({ path, query: { classId: 2 } })
  }
})

it('loads complete paged lists only on request, counts the intersection once and discards old results', async () => {
  read.mockImplementation((room, {page}) => room === 2 ? members(2, [13, 14]) :
    members(1, page === 1 ? [11, 12] : [13], 3))
  const page = mount(RoomCompare, { props: { rooms } })
  expect(read).not.toHaveBeenCalled()
  await page.get('button').trigger('click')
  await flushPromises()
  expect(read).toHaveBeenCalledTimes(3)
  expect(page.text()).toContain('两班共有 1')
  expect(page.text()).toContain('合计 4 人')
  expect(page.text()).not.toContain('13')
  await selectField(page, '班级乙').choose(1)
  expect(page.find('[role="status"]').exists()).toBe(false)
  expect(page.get('button').attributes('disabled')).toBeDefined()
})

it('rejects mismatched classrooms, repeated pages and changing totals before calculating a union', async () => {
  read.mockResolvedValueOnce(members(2, [12]))
  await expect(readMembership(1)).rejects.toThrow('无法核实')
  read.mockResolvedValueOnce(members(1, [11], 2)).mockResolvedValueOnce(members(1, [11], 2))
  await expect(readMembership(1)).rejects.toThrow('列表不完整')
  read.mockResolvedValueOnce(members(1, [11], 2)).mockResolvedValueOnce(members(1, [12], 3))
  await expect(readMembership(1)).rejects.toThrow('人数发生变化')
})

it('does not display late counts from an obsolete choice of classes', async () => {
  let finish!: (v: ReturnType<typeof members>) => void
  read.mockReturnValueOnce(new Promise(resolve => { finish = resolve })).mockResolvedValueOnce(members(2, [13,14]))
  const page = mount(RoomCompare, { props: { rooms } })
  await page.get('button').trigger('click')
  await selectField(page, '班级乙').choose(1)
  await selectField(page, '班级乙').choose(2)
  finish(members(1, [11,12,13]))
  await flushPromises()
  expect(page.find('.result').exists()).toBe(false)
})

it('compares identifiers literally and distinguishes input duplicates from ambiguous enrolments', () => {
  const rows = ['0007', 'AA', 'AA', 'aA', ' '].map(studentNo => ({studentNo}))
  expect(compareRoll('0007，7；AA\n0007 aa', rows)).toEqual({
    total: 4, blank: 1, matched: ['0007'], missing: ['7', 'aa'],
    repeated: ['0007'], ambiguous: ['AA'], extra: ['aA'],
  })
})

it('resets roster pagination and clears pasted identifiers when the teacher closes the check', async () => {
  const roster = [{studentNo:'0007'}] as TeacherStudent[]
  const page = mount(RosterCheck, { global, props: { roster, room: '演示班', busy: false } })
  const input = page.get('textarea')
  await input.setValue(Array.from({length: 25}, (_, i) => 'Z' + i).join('\n'))
  await page.findAll('button').find(b => b.text() === '下一页')!.trigger('click')
  expect(page.get('.items').text()).toBe('Z24')
  await input.setValue('0007')
  await page.get('.items button').trigger('click')
  expect(page.emitted('lookup')).toEqual([['0007']])
  await page.get('details').trigger('toggle')
  expect(input.element.value).toBe('')
  expect(page.find('.items').exists()).toBe(false)
})
