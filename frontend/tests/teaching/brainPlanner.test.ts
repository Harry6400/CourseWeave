import { selectField } from './selectField'
import { enableAutoUnmount, mount, RouterLinkStub } from '@vue/test-utils'
import { afterEach, expect, it, vi } from 'vitest'
import type { GraphInsight } from '../../src/teaching/api/graphInsight'
import { indexGraph } from '../../src/teaching/graph/topology'
import PathPlanner from '../../src/teaching/brain/planner/PathPlanner.vue'
import { durations, schedule, suggestGoal } from '../../src/teaching/brain/planner/schedule'
import { readBookmark } from '../../src/teaching/brain/planner/bookmark'
import { example } from './graphExample'

const push = vi.hoisted(() => vi.fn())
vi.mock('vue-router', () => ({ useRouter: () => ({ push }) }))
enableAutoUnmount(afterEach)

const index = indexGraph(example.nodes, example.edges, [])
const report: GraphInsight = {
  courseId: 91,
  graphVersion: 3,
  revision: 1,
  classId: 92,
  partialMaterials: false,
  partialNotebook: false,
  nodes: [{ nodeId: 7, needsPractice: 1, observed: 1, pending: 0, passed: 0, designs: 0, quotes: 0 }],
}

it('honors explicit goals, otherwise prioritizes verified practice without scoring partial records', () => {
  expect(suggestGoal(index, report)).toBe(7)
  expect(suggestGoal(index, report, 9)).toBe(9)
  expect(suggestGoal(index, { ...report, partialNotebook: true })).toBe(4)
  const partial = schedule(index, { ...report, partialNotebook: true }, 45, 7)
  expect(partial.lessons.at(-1)?.steps.at(-1)?.practice).toBe(0)
})

it.each(durations)(
  'reserves independent practice within each %i-minute lesson and preserves prerequisite order',
  (budget) => {
    const plan = schedule(index, report, budget, 7)
    expect([...plan.order].sort()).toEqual([1, 2, 3, 4, 7])
    expect(plan.lessons.flatMap((l) => l.order)).toEqual(plan.order)
    expect(plan.lessons.at(-1)?.steps.at(-1)?.minutes).toBe(11)
    for (const lesson of plan.lessons) {
      expect(lesson.spare).toBeGreaterThanOrEqual(3)
      expect(lesson.spare + lesson.steps.at(-1)!.end).toBe(budget)
      for (const step of lesson.steps) {
        for (const id of index.before.get(step.node.id) ?? []) {
          expect(plan.order.indexOf(id)).toBeLessThan(plan.order.indexOf(step.node.id))
        }
      }
    }
  },
)

it('balances spare time when several splits use the minimum number of lessons', () => {
  const nodes = example.nodes.slice(0, 6).map((n) => ({ ...n, difficulty: undefined }))
  const edges = nodes
    .slice(1)
    .map((n) => ({ ...example.edges[0], id: n.id, sourceNodeId: n.id - 1, targetNodeId: n.id }))
  const plan = schedule(indexGraph(nodes, edges, []), { ...report, nodes: [] }, 30, 6)
  expect(plan.lessons.map((l) => l.order)).toEqual([
    [1, 2, 3],
    [4, 5, 6],
  ])
})

it('reveals skipped prerequisites and rejects cycles, missing sources, unconfirmed or unreachable starts', () => {
  const short = schedule(index, report, 45, 7, 4)
  expect(short.order).toEqual([4, 7])
  expect(short.omitted.map((n) => n.id).sort()).toEqual([1, 2, 3])
  expect(schedule(index, report, 45, 7, 8).issue).toContain('无法')
  const reverse = { ...example.edges[0], sourceNodeId: 7, targetNodeId: 1 }
  const cycle = indexGraph(example.nodes, [...example.edges, reverse], [])
  expect(schedule(cycle, report, 45, 7, 4).issue).toContain('循环')
  const missing = indexGraph(example.nodes.slice(1), example.edges, [])
  expect(schedule(missing, report, 45, 7, 4).issue).toContain('缺失')
  const draft = indexGraph(
    example.nodes.map((n) => (n.id === 3 ? { ...n, status: 'DRAFT' } : n)),
    example.edges,
    [],
  )
  expect(schedule(draft, report, 45, 7).lessons).toHaveLength(0)
})

it('accepts a scoped, reproducible period only, rejecting repeated, stale or forged fields', () => {
  const query = { courseId: '91', classId: '92', v: '3', revision: '1', target: '7', start: '4',
    duration: '15', period: '2', focus: '7', lesson: '7' }
  expect(readBookmark(query, index, report)?.settings).toEqual({
    target: 7, start: 4, budget: 15, period: 1, focus: 7,
  })
  for (const change of [
    { courseId: '92' }, { v: '2' }, { classId: '91' }, { revision: '2' }, { lesson: '4,7' },
    { period: '3' }, { period: ['2', '2'] }, { period: '0' }, { focus: '4' }, { duration: '16' },
    { start: '04' }, { start: '1000' }, { target: ['7'] }, { lesson: ['7'] },
    { start: '8' }, { start: '8', period: ['2'] }, { start: '8', focus: '777' },
  ]) expect(readBookmark({ ...query, ...change }, index, report)?.issue).toBeTruthy()
})

it('takes only the selected lesson to the correct class and graph version', async () => {
  const wrapper = mount(PathPlanner, {
    props: { index, report, initialNode: 7 },
    global: { stubs: { RouterLink: RouterLinkStub, ElIcon: true } },
  })
  await selectField(wrapper, '路径起点').choose(8)
  expect(wrapper.find('.primary').exists()).toBe(false)
  await selectField(wrapper, '路径起点').choose(4)
  expect(wrapper.get('.warning').text()).toContain('最短链')
  await wrapper.findAll('.durations button')[0].trigger('click')
  await wrapper.findAll('.periods button')[1].trigger('click')
  await wrapper.get('.primary').trigger('click')
  expect(push).toHaveBeenCalledWith({
    path: '/teacher/studio',
    query: { map: 91, classId: 92, v: 3, topics: '7' },
  })
  await wrapper.setProps({ initialNode: 4 })
  expect(wrapper.find('.warning').exists()).toBe(false)
  expect(wrapper.get('.periods button').attributes('aria-pressed')).toBe('true')
})
