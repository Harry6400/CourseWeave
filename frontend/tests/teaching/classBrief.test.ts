import { flushPromises, mount, RouterLinkStub } from '@vue/test-utils'
import { beforeEach, expect, it, vi } from 'vitest'
import type { TeachingClass } from '../../src/teaching/api/classes'
import type { GraphInsight } from '../../src/teaching/api/graphInsight'
import { indexGraph } from '../../src/teaching/graph/topology'
import { prerequisiteReach } from '../../src/teaching/graph/insight'
import ClassBrief from '../../src/teaching/workbench/ClassBrief.vue'
import { prepareBrief, actionRoute } from '../../src/teaching/workbench/classFocus'
import { example } from './graphExample'

const api = vi.hoisted(() => vi.fn())
vi.mock('../../src/teaching/api/graphInsight', () => ({ getGraphInsight: api }))
const evidence = { nodeId: 7, observed: 2, quotes: 1, designs: 1, passed: 1, needsPractice: 1, pending: 0 }
const current: GraphInsight = {
  courseId: 91,
  classId: 91,
  graphVersion: 3,
  revision: 1,
  partialNotebook: false,
  partialMaterials: false,
  nodes: [evidence],
}
const next = {
  ...current,
  classId: 92,
  nodes: [{ ...evidence, observed: 0, designs: 0, passed: 0, needsPractice: 0 }],
}
const rooms = [91, 92].map((id) => ({ id, className: '实训班' + id, status: 'OPEN' })) as TeachingClass[]
const index = indexGraph(example.nodes, example.edges, [])
const reach = prerequisiteReach(index)
const render = () =>
  mount(ClassBrief, {
    props: { room: 91, rooms, graph: example },
    global: { stubs: { RouterLink: RouterLinkStub, ElIcon: true, ElSkeleton: true } },
  })
beforeEach(() => api.mockReset())

it('puts a verified practice need ahead of reach, then orders tied topics by distinct downstream count', () => {
  const data = {
    ...current,
    nodes: [
      evidence,
      { ...evidence, nodeId: 1, needsPractice: 0, pending: 1 },
      { ...evidence, nodeId: 11, passed: 0, needsPractice: 2 },
    ],
  }
  const brief = prepareBrief(index, data, reach)
  expect(brief.rows.slice(0, 3).map((r) => [r.node.id, r.type])).toEqual([
    [7, '复练'],
    [11, '复练'],
    [1, '待复测'],
  ])
  expect(brief.rows[0].why).toContain('2 人次独立复测中，1 人次仍需练习')
  expect(brief.practiced).toBe(2)
  expect(brief.pending).toBe(1)
  expect(actionRoute(data, 1, brief.rows[2].action).query).toEqual({
    courseId: 91, classId: 91, nodeId: 1, v: 3, panel: 'retests',
  })
  expect(actionRoute(data, 1, 'design').query).toEqual({
    courseId: 91, classId: 91, nodeId: 1, v: 3, panel: 'design',
  })
  expect(() => actionRoute(data, 1, 'unknown' as never)).toThrow('无法识别教学操作')
  expect(actionRoute(data, 7, brief.rows[0].action)).toEqual({
    path: '/teacher/studio',
    query: { classId: 91, nodeId: 7, v: 3, panel: 'evidence' },
  })
})

it('takes an existing design with no evidence to its own classroom observation form', () => {
  const report = { ...next, nodes: [{ ...next.nodes[0], designs: 1, pending: 0 }] }
  const focus = prepareBrief(index, report, reach).byId.get(7)!
  expect(focus.type).toBe('补观察')
  expect(focus.button).toContain('观察')
  expect(actionRoute(report, 7, focus.action)).toEqual({
    path: '/teacher/studio',
    query: { courseId: 91, classId: 92, nodeId: 7, v: 3, panel: 'observations' },
  })
})

it('does not infer a missing plan or materials from a partial response', () => {
  const incomplete = prepareBrief(index, { ...current, partialNotebook: true }, reach)
  expect(incomplete.byId.get(7)?.record.needsPractice).toBe(1)
  expect(incomplete.byId.get(7)?.type).toBe('核实范围')
  expect(incomplete.rows[0].node.id).toBe(1)
  const brief = prepareBrief(index, { ...next, partialMaterials: true, partialNotebook: true }, reach)
  expect(brief.hasGaps).toBe(true)
  expect(brief.rows.every((r) => r.type === '核实范围')).toBe(true)
  expect(brief.sourced).toBe(1)
  expect(actionRoute(next, 7, brief.rows[0].action)).toEqual({
    path: '/teacher/knowledge-graph',
    query: { courseId: 91, nodeId: 7, classId: 92, insights: '1', v: 3 },
  })
})

it('follows prerequisites from the recommendation and returns without changing the class', async () => {
  api.mockResolvedValue({ data: current })
  const screen = render()
  try {
    await flushPromises()
    expect(screen.get('.decision').text()).toContain('多键连接')
    expect(screen.get('.center').text()).toContain('后续 2 点')
    await screen.get('.side button').trigger('click')
    expect(screen.get('.decision').text()).not.toContain('多键连接')
    await screen.get('.links button').trigger('click')
    expect(screen.get('.decision').text()).toContain('多键连接')
    expect(screen.findAllComponents(RouterLinkStub).map((r) => r.props('to'))).toContainEqual({
      path: '/teacher/studio',
      query: { classId: 91, panel: 'library' },
    })
    await screen.get('[aria-label="刷新工作台"]').trigger('click')
    expect(screen.emitted('refresh')).toHaveLength(1)
    expect(api).toHaveBeenCalledTimes(1)
  } finally {
    screen.unmount()
  }
})

it('ignores late data after a switch, preserves the selected class in the append link, and rejects version drift', async () => {
  let finish!: (result: { data: GraphInsight }) => void
  api
    .mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve
        }),
    )
    .mockResolvedValue({ data: next })
  const screen = render()
  try {
    const signal = api.mock.calls[0][3] as AbortSignal
    await screen.setProps({ room: 92 })
    expect(signal.aborted).toBe(true)
    finish({ data: current })
    await flushPromises()
    expect(screen.get('.decision').text()).toContain('用确认过的材料备课')
    expect(screen.findAllComponents(RouterLinkStub).map((r) => r.props('to'))).toContainEqual({
      path: '/teacher/studio',
      query: { classId: 92, map: 91, topics: '7', v: 3 },
    })
    await screen.setProps({ graph: { ...example, graphVersion: 4 } })
    await flushPromises()
    expect(screen.get('[role=alert]').text()).toContain('图谱版本不一致')
    expect(screen.find('.decision').exists()).toBe(false)
  } finally {
    screen.unmount()
  }
})
