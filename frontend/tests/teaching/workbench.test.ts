import { selectField } from './selectField'
import { enableAutoUnmount, mount, flushPromises, RouterLinkStub } from '@vue/test-utils'
import { afterEach, expect, it, vi } from 'vitest'
import Workbench from '../../src/teaching/views/TeacherWorkbenchView.vue'
import { getClasses } from '../../src/teaching/api/classes'
import { getResources } from '../../src/teaching/api/resources'
import { COURSE_NAME } from '../../src/teaching/course'

enableAutoUnmount(afterEach)

vi.mock('../../src/teaching/api/overview', () => ({
  getOverview: vi.fn().mockRejectedValue({ response: { status: 404 } }),
}))
vi.mock('../../src/teaching/api/classes', () => ({ getClasses: vi.fn() }))
vi.mock('../../src/teaching/api/resources', () => ({ getResources: vi.fn() }))
vi.mock('../../src/teaching/api/teacherStudents', () => ({
  getTeacherStudents: async () => ({ data: { total: 12 } }),
}))
vi.mock('../../src/teaching/api/knowledge', () => ({
  getKnowledgeGraph: async () => ({
    data: {
      nodes: [
        { id: 1, status: 'CONFIRMED', nodeName: '函数' },
        { id: 2, status: 'CONFIRMED', nodeName: '列表' },
        { id: 3, status: 'DRAFT', nodeName: '未确认' },
      ],
    },
  }),
}))
const courses = {
  data: { records: [{ id: 10, className: '甲班', status: 'OPEN', courseInfo: { courseName: COURSE_NAME } }] },
}
const render = () =>
  mount(Workbench, {
    global: {
      stubs: {
        RouterLink: RouterLinkStub,
        ElIcon: true,
        ElSkeleton: true,
        ElResult: true,
        ElButton: { template: '<button><slot/></button>' },
        ElEmpty: { template: '<div><slot/></div>' },
      },
    },
  })
it('retains the roster on partial failure and recomputes distinct confirmed coverage after retry', async () => {
  vi.mocked(getClasses).mockResolvedValue(courses as Awaited<ReturnType<typeof getClasses>>)
  vi.mocked(getResources)
    .mockRejectedValueOnce(Error())
    .mockResolvedValue({
      data: {
        records: [
          { id: 7, classId: 10, knowledgeNodeIdsJson: '[1,1]', resourceTitle: '讲义' },
          { id: 8, classId: 11, knowledgeNodeIdsJson: '[2]', resourceTitle: '其他课程' },
        ],
      },
    } as Awaited<ReturnType<typeof getResources>>)
  const wrapper = render()
  await flushPromises()
  expect(wrapper.text()).toContain('甲班')
  expect(wrapper.find('progress').exists()).toBe(false)
  await wrapper.get('button').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain('1 / 2')
  expect(wrapper.text()).not.toContain('其他课程')
  const links = wrapper.findAllComponents(RouterLinkStub).map((link) => link.props('to'))
  expect(links).toContainEqual({
    path: '/teacher/knowledge-graph',
    query: { classId: 10, nodeId: 2 },
  })
  expect(links).toContainEqual({ path: '/teacher/resources', query: { resourceId: 7 } })
})
it('offers setup only when there is no course', async () => {
  vi.mocked(getClasses).mockResolvedValueOnce({
    code: 200,
    data: { records: [], total: 0, page: 1, pageSize: 10 },
  })
  const wrapper = render()
  await flushPromises()
  expect(wrapper.getComponent(RouterLinkStub).props('to')).toBe('/teacher/courses?action=create')
})

it('reads missing legacy pages before counting Python rooms and their resource links', async () => {
  const classroom = courses.data.records[0]
  vi.mocked(getClasses).mockImplementation(async ({ page = 1 } = {}) => ({
    data: { page, total: 2, pageSize: 1, records: [{ ...classroom, id: page === 1 ? 11 : 10 }] },
  }) as Awaited<ReturnType<typeof getClasses>>)
  vi.mocked(getResources).mockImplementation(async ({ page = 1 } = {}) => ({
    data: {
      page, total: 2, pageSize: 1,
      records: [{ id: page, classId: 10, resourceTitle: '讲义' + page, knowledgeNodeIdsJson: '[' + page + ']' }],
    },
  }) as Awaited<ReturnType<typeof getResources>>)
  const wrapper = render()
  await flushPromises()
  expect(wrapper.get('nav').text()).toContain('开放教学班2')
  expect(wrapper.get('nav').text()).toContain('课程资源2')
  expect(wrapper.text()).toContain('2 / 2')
  expect(wrapper.text()).toContain('讲义2')
  expect(wrapper.text()).not.toContain('待关联')
})

it('marks mixed valid and malformed ids as partial without coercing booleans or arrays', async () => {
  vi.mocked(getClasses).mockResolvedValue(courses as Awaited<ReturnType<typeof getClasses>>)
  vi.mocked(getResources).mockResolvedValue({
    data: { records: [{ id: 7, classId: 10, knowledgeNodeIdsJson: '[true,[1],"2","2"]' }] },
  } as Awaited<ReturnType<typeof getResources>>)
  const wrapper = render()
  await flushPromises()
  expect(wrapper.text()).toContain('至少 1 / 2')
  expect(wrapper.text()).not.toContain('待关联')
})

it('keeps class tools and omits exact totals when a resource page repeats and student scope is ambiguous', async () => {
  const classroom = courses.data.records[0]
  vi.mocked(getClasses).mockResolvedValue({
    data: { records: [classroom, { ...classroom, id: 11 }, { ...classroom, id: 12, courseInfo: { courseName: '其他课程' } }] },
  } as Awaited<ReturnType<typeof getClasses>>)
  vi.mocked(getResources).mockResolvedValue({
    data: { page: 1, pageSize: 1, total: 2, records: [{ id: 7, classId: 10, knowledgeNodeIdsJson: '[1]' }] },
  } as Awaited<ReturnType<typeof getResources>>)
  const wrapper = render()
  await flushPromises()
  expect(wrapper.get('nav').text()).toContain('我的学生—')
  expect(wrapper.get('nav').text()).toContain('课程资源—')
  expect(wrapper.find('progress').exists()).toBe(false)
  expect(wrapper.text()).not.toContain('还没有上传')
  expect(selectField(wrapper, '切换工作台教学班').labels).toHaveLength(2)
})
