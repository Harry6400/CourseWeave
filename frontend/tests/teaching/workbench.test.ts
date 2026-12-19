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
  request.get.mockImplementation(async (path, { params }) => {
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
