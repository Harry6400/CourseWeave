import { afterEach, expect, it, vi } from 'vitest'
import { enableAutoUnmount, mount } from '@vue/test-utils'
import ElementPlus, { ElCheckbox, ElPagination } from 'element-plus'
import MetricProgress from '../src/components/shared/MetricProgress.vue'
import TeacherClassesView from '../src/views/teacher/TeacherClassesView.vue'
import GradeAnalytics from '../src/components/grades/GradeAnalytics.vue'
import type { Book } from '../src/api/gradebook'

vi.mock('vue-router', () => ({ useRoute: () => ({ query: {} }), useRouter: () => ({}) }))
vi.mock('../src/stores/teaching', () => ({
  teaching: {
    classes: Array.from({ length: 11 }, (_, index) => ({
      id: index + 1, className: '教学班' + (index + 1), status: 'OPEN', semester: '秋季', studentCount: 30,
    })),
  },
  semesters: [], refreshTeaching: vi.fn(),
}))
vi.mock('../src/components/grades/GradeTrend.vue', () => ({ default: { template: '<div/>' } }))
vi.mock('../src/components/grades/GradeComparison.vue', () => ({ default: { template: '<div/>' } }))
enableAutoUnmount(afterEach)

it('limits class selection to the displayed page and clears it after searching', async () => {
  const page = mount(TeacherClassesView, { global: { plugins: [ElementPlus] } })
  const actions = page.get('.class-actions')
  expect(actions.text()).toContain('添加学生')
  expect(actions.get('.row-more').attributes('aria-label')).toContain('教学班1')
  expect(actions.text()).not.toContain('删除')
  expect(actions.text()).not.toContain('归档')
  const selectPage = page.getComponent(ElCheckbox)
  await selectPage.get('input').setValue(true)
  expect(page.findAll('article.chosen')).toHaveLength(10)
  expect(page.text()).toContain('删除所选（10）')
  page.getComponent(ElPagination).vm.$emit('update:current-page', 2)
  await page.vm.$nextTick()
  expect(page.findAll('article')).toHaveLength(1)
  expect(page.text()).not.toContain('删除所选')
  await page.get('article input').setValue(true)
  expect(page.text()).toContain('删除所选（1）')
  await page.get('input[placeholder="搜索教学班名称"]').setValue('教学班11')
  expect(page.text()).toContain('教学班11')
  expect(page.text()).not.toContain('删除所选')
})

it('keeps task links, unpublished status, zeroes and missing rates distinct in the performance list', async () => {
  const book = {
    tasks: [{ taskId: 32, published: false }], stats: { count: 0 },
    trend: [{ taskId: 32, taskTitle: '复测', average: 0, passRate: 0, excellentRate: null }],
  } as unknown as Book
  const page = mount(GradeAnalytics, { props: { book, filters: {} }, global: { plugins: [ElementPlus] } })
  const task = page.get('.performance button')
  expect(task.text()).toContain('未发布')
  expect(task.findAll('b').map(value => value.text())).toEqual(['0', '0%', '—'])
  await task.trigger('click')
  expect(page.emitted('task')).toEqual([[32]])
})

it('distinguishes an unmeasured metric from a measured zero', async () => {
  const page = mount(MetricProgress, {
    props: { label: '考核掌握度', percent: null, value: '—' }, global: { plugins: [ElementPlus] },
  })
  expect(page.find('[role="progressbar"]').exists()).toBe(false)
  await page.setProps({ percent: 0, value: '0%' })
  expect(page.get('[role="progressbar"]').attributes('aria-valuenow')).toBe('0')
})
