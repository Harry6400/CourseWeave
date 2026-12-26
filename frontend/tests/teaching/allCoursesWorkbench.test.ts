import { selectField } from './selectField'
import { expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { routes } from '../../src/teaching/routes'
import Workbench from '../../src/teaching/views/TeacherWorkbenchView.vue'

const request = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: request }))

it('shows unique students and course graphs, with links to the actual class and resource', async () => {
  const classes = [
    { id: 10, courseId: 10, className: '甲', courseInfo: { courseName: 'Python' }, studentCount: 5 },
    { id: 17, courseId: 10, className: '乙', courseInfo: { courseName: 'Python' }, studentCount: 6 },
    { id: 20, courseId: 20, className: '甲', courseInfo: { courseName: 'Java' }, studentCount: 2 },
  ]
  request.get.mockImplementation(async (path, { params } = {}) => {
    if (path === '/api/knowledge/v1/overview') throw { response: { status: 404 } }
    if (path === '/api/classes') return { data: { records: classes, total: 3 } }
    if (path === '/api/teacher/students') return { data: { total: 9 } }
    if (path === '/api/resources') {
      const file = params.page === 1
        ? { id: 42, resourceTitle: '旧版', createdAt: '2026-12-10' }
        : { id: 41, resourceTitle: '新版', createdAt: '2026-12-17' }
      return { data: { records: [file], total: 2 } }
    }
    if (path === '/api/knowledge/graph') return { data: { nodes: Array(params.courseId === 10 ? 3 : 4) } }
    throw new Error(path)
  })
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/teacher', children: routes }],
  })
  await router.push('/teacher/workbench')
  const view = mount(Workbench, { global: {
    plugins: [router], stubs: { ElIcon: true }, directives: { loading: {} },
  } })
  await flushPromises()
  expect(view.findAll('nav strong').map(label => label.text())).toEqual(['3', '9', '2', '7'])
  expect(request.get.mock.calls.filter(([path]) => path === '/api/knowledge/graph')
    .map(([, config]) => config.params.courseId)).toEqual([10, 20])
  const classLinks = view.findAll('section:first-child a.row')
  expect(classLinks[1].attributes('href')).toBe('/teacher/classes?classId=17')
  expect(classLinks[2].text()).toContain('Java · 甲')
  expect(view.get('section:last-child a.row').attributes('href')).toBe('/teacher/resources?resourceId=41')
  view.unmount()
})

it('keeps the chosen Python class and loads only aggregate counts when switching to all courses', async () => {
  const rooms = [
    { id: 10, className: '一班', status: 'OPEN', studentCount: 3 },
    { id: 17, className: '二班', status: 'OPEN', studentCount: 5 },
  ]
  request.get.mockReset().mockImplementation(async (path) => {
    if (path === '/api/knowledge/v1/overview') return { data: {
      rooms, hasOtherCourses: true, studentCount: 7, confirmedCount: 4, resourceCount: 2, partial: false, linked: [],
    } }
    if (path === '/api/knowledge/v1/overview/all') return { data: {
      rooms: [...rooms.map(c => ({ ...c, courseId: 10, courseName: 'Python' })),
        { id: 20, className: '一班', courseId: 20, courseName: 'Java', studentCount: 3 }],
      studentCount: 9, nodeCount: 8, resourceCount: 7, recent: [{ id: 42, resourceTitle: 'Java 课件' }],
    } }
    throw Error(path)
  })
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/teacher', children: routes }] })
  await router.push('/teacher/workbench?classId=17')
  const page = mount(Workbench, { global: {
    plugins: [router], stubs: { ElIcon: true, ElSkeleton: true }, directives: { loading: {} },
  } })
  await flushPromises()
  expect(request.get).toHaveBeenCalledTimes(1)
  expect(page.text()).not.toContain('Java 课件')
  const tabs = page.findAll('[aria-label="统计范围"] button')
  await tabs[1].trigger('click')
  await flushPromises()
  expect(page.findAll('nav strong').map(n => n.text())).toEqual(['3', '9', '7', '8'])
  expect(page.get('a[href*="resourceId=42"]').text()).toContain('Java 课件')
  expect(page.get('a[href*="allCourses=true"]').attributes('href')).toContain('/teacher/students')
  await tabs[0].trigger('click')
  expect(selectField(page, '切换工作台教学班').value).toBe(17)
  expect(page.findAll('nav strong').map(n => n.text())).toEqual(['2', '7', '2', '4'])
  expect(page.text()).not.toContain('Java 课件')
  expect(request.get).toHaveBeenCalledTimes(2)
  page.unmount()
})
