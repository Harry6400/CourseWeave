import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import ElementPlus from 'element-plus'
import Courses from '../../src/teaching/views/TeacherCoursesView.vue'
import Catalog from '../../src/teaching/views/TeacherCourseCatalogView.vue'
import CourseClasses from '../../src/teaching/views/TeacherCourseClassesView.vue'
import Classes from '../../src/teaching/views/TeacherClassesView.vue'
import Students from '../../src/teaching/views/TeacherStudentsView.vue'
import { COURSE_NAME } from '../../src/teaching/course'

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn(), delete: vi.fn(), post: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
vi.mock('../../src/utils/confirm', () => ({ confirmDanger: async (_: string, action: () => Promise<void>) => action() }))
enableAutoUnmount(afterEach)
const nodes = [
  { id: 1, nodeType: '章', code: '1', parentId: null, title: '表达式', published: false },
  { id: 2, nodeType: '节', code: '1.1', parentId: 1, title: '输入输出', published: false },
  { id: 3, nodeType: '节', code: '1.2', parentId: 1, title: '布尔运算', published: false },
]
const rooms = [31, 32, 33].map((id) => ({
  id, className: '演示班', status: id === 33 ? 'ARCHIVED' : 'OPEN',
  semester: '秋季', inviteCode: 'CODE' + id, studentCount: id === 32 ? 0 : 2,
  courseInfo: { courseName: COURSE_NAME, catalogNodes: nodes, courseCode: 'TEST' },
}))
const student = { id: 901, name: '示例成员', studentNo: 'DEMO001', className: '演示班', major: '示例专业' }
const page = (records: unknown[]) => ({ data: { total: records.length, records } })
let width = 1100
beforeEach(() => {
  width = 1100
  vi.stubGlobal('ResizeObserver', class {
    constructor(readonly callback: ResizeObserverCallback) {}
    observe(element: HTMLElement) {
      if (!element.classList.contains('manage-view')) return
      this.callback([{ contentRect: { width } }] as ResizeObserverEntry[], this as ResizeObserver)
    }
    unobserve() {}
    disconnect() {}
  })
  vi.clearAllMocks()
  api.get.mockImplementation(async (path: string) => {
    if (path === '/api/classes') return page(rooms)
    if (path === '/api/classes/31') return { data: rooms[0] }
    if (path === '/api/teacher/students') return page([student])
    if (path === '/api/teacher/students/search-all') return { data: [{...student, foundationStudentId: 801}] }
    if (path === '/api/knowledge/graph') return { data: { graphVersion: 1, nodes: [] } }
    if (path === '/api/resources') return page([{ id: 2, catalogNodeId: 3, resourceTitle: '演示资料' }])
    if (path === '/api/foundation/options') return { data: {} }
    throw Error(path)
  })
  api.post.mockResolvedValue({ data: {} })
  api.put.mockResolvedValue({ data: {} })
  api.delete.mockResolvedValue({ data: {} })
})
afterEach(() => { vi.unstubAllGlobals() })

async function render(path: string) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/teacher/courses', component: Courses },
      { path: '/teacher/courses/:courseId/classes', component: CourseClasses },
      { path: '/teacher/courses/:courseId/catalog', component: Catalog },
      { path: '/teacher/classes', component: Classes },
      { path: '/teacher/students', component: Students },
      { path: '/:anything(.*)*', component: { template: '<main />' } },
    ],
  })
  await router.push('/teacher/' + path)
  const view = mount(RouterView, { global: { plugins: [ElementPlus, router], provide: { showTeacherToast: vi.fn() } } })
  await flushPromises()
  const click = async (label: string) => {
    const button = view.findAll('button').find((b) => b.text() === label)
    expect(button, label).toBeDefined()
    await button!.trigger('click')
    await flushPromises()
  }
  return { view, router, click }
}

it('renders one course profile with real counts and separate same-name preparation links', async () => {
  const { view } = await render('courses')
  expect(view.findAll('progress')).toHaveLength(3)
  expect(view.get('a[href="/teacher/courses/31/catalog"]').text()).toBe('课程目录')
  expect(view.findAll('a[href*="/studio"]').map((a) => a.attributes('href'))).toEqual([
    '/teacher/studio?classId=31', '/teacher/studio?classId=32',
  ])
})

it('filters by room and protects the original course even on a compact list', async () => {
  width = 284
  const { view, click } = await render('classes')
  expect(view.findAll('.mobile-list article')).toHaveLength(3)
  expect(view.get('.mobile-list article').text()).not.toContain('删除')
  await view.get('.filter-strip input').setValue('CODE32')
  expect(view.findAll('.mobile-list article')).toHaveLength(1)
  expect(view.get('.mobile-list a').attributes('href')).toBe('/teacher/students?classId=32')
  await click('重置')
  expect(view.findAll('.mobile-list article')).toHaveLength(3)
})

it('keeps the destination id when selecting an existing student for a same-name teaching class', async () => {
  const { view, click } = await render('courses/31/classes')
  const buttons = view.findAll('button').filter((b) => b.text() === '添加学生')
  expect(buttons).toHaveLength(2)
  await buttons[1].trigger('click')
  await flushPromises()
  expect(view.get('.el-dialog').text()).toContain('演示班 · #32')
  await view.get('.el-dialog .el-table__body-wrapper input[type=checkbox]').setValue(true)
  await click('加入教学班')
  expect(api.post).toHaveBeenCalledWith('/api/classes/32/students', { foundationStudentId: 801 })
})

it.each([580, 1100])('removes only the requested student relation at content width %i', async (size) => {
  width = size
  const { click } = await render('students?classId=32')
  await click('移出本班')
  expect(api.delete).toHaveBeenCalledWith('/api/classes/32/students/901')
  expect(api.delete).toHaveBeenCalledTimes(1)
})

it('never falls back to all classes from an invalid roster link', async () => {
  const { view } = await render('students?classId=95')
  expect(view.text()).toContain('原教学班不可用')
  expect(view.text()).not.toContain('跨班移除')
  expect(api.get).not.toHaveBeenCalledWith('/api/teacher/students', expect.anything())
})

it('opens the real CSV form without posting on arrival', async () => {
  const { view } = await render('students?action=import')
  expect(view.get('.el-dialog').text()).toContain('按文件内的「班级」列分班')
  expect(api.post).not.toHaveBeenCalled()
})

it('keeps unchecked descendants out of a batch publication and opens resources by id', async () => {
  const { view, click } = await render('courses/31/catalog')
  expect(view.get('.material').attributes('href')).toBe('/teacher/resources?resourceId=2')
  const boxes = view.findAll('.tree input[type=checkbox]')
  await boxes[0].setValue(true)
  expect(view.text()).toContain('已选 3 项')
  await boxes[1].setValue(false)
  expect(view.text()).toContain('已选 1 项')
  await click('批量发布')
  expect(api.put).toHaveBeenCalledWith('/api/classes/31', {catalogNodes: [
    expect.objectContaining({id:1,published:false}),
    expect.objectContaining({id:2,published:false}),
    expect.objectContaining({id:3,published:true}),
  ]}, expect.anything())
})
