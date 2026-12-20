import { afterEach, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount, RouterLinkStub } from '@vue/test-utils'
import { indexGraph } from '../../src/teaching/graph/topology'
import { courseEngine, firstQuestion } from '../../src/teaching/brain/ask/askCourse'
import CourseAsk from '../../src/teaching/brain/ask/CourseAsk.vue'
import { example } from './graphExample'

const usage = vi.hoisted(() => vi.fn())
vi.mock('../../src/teaching/api/nodeUsage', () => ({ getNodeUsage: usage }))
enableAutoUnmount(afterEach)
const index = indexGraph(example.nodes, example.edges, [])
const report = {
  courseId: 91,
  classId: 3,
  graphVersion: 3,
  revision: 4,
  partialMaterials: false,
  partialNotebook: false,
  nodes: [{ nodeId: 7, quotes: 1, designs: 2, observed: 2, passed: 1, needsPractice: 1, pending: 0 }],
}
const open = () =>
  mount(CourseAsk, {
    props: { index, report },
    global: { stubs: { RouterLink: RouterLinkStub, ElIcon: true } },
  })

it('links priority, follow-up questions, pending and missing material to current evidence', () => {
  const ask = courseEngine(index, report)!
  expect(ask({ text: firstQuestion }).focus).toBe(7)
  expect(ask({ text: '哪些地方需要复练？' }).rows[0].count).toEqual({ need: 1, verified: 2 })
  expect(ask({ text: '多键连接有哪些先修' }).rows.map((r) => r.node.id)).toEqual([3, 4])
  expect(ask({ text: '它的后续呢？', context: 7 }).rows.map((r) => r.node.id)).toEqual([10, 11])
  expect(ask({ text: '哪里缺资料？' }).rows).toHaveLength(11)
  expect(ask({ text: '哪些点待复测？' }).rows).toHaveLength(0)
  const empty = courseEngine(index, { ...report, nodes: [] })!
  expect(empty({ text: firstQuestion }).rows.every((r) => !index.before.get(r.node.id)?.length)).toBe(true)
})

it('declines stale scope and avoids ranking incomplete records or treating gaps as zeros', () => {
  expect(courseEngine(index, { ...report, courseId: 456 })).toBeUndefined()
  const ask = courseEngine(index, { ...report, partialMaterials: true, partialNotebook: true })!
  for (const text of [firstQuestion, '哪些地方需要复练', '哪里缺资料']) {
    const answer = ask({ text })
    expect(answer.rows).toHaveLength(0)
    expect(answer.title).toMatch(/核对|不完整/)
  }
  expect(ask({ text: '多键连接有哪些先修' }).rows).toHaveLength(2)
})

it('opens only visible citations, carries the selected class into design and drops history on class switch', async () => {
  const screen = open()
  const links = () => screen.findAllComponents(RouterLinkStub).map((l) => l.props('to'))
  expect(links()).toContainEqual({
    path: '/teacher/studio',
    query: { map: 91, classId: 3, v: 3, topics: '7' },
  })
  usage.mockResolvedValueOnce({
    data: {
      courseId: 91,
      nodeId: 7,
      graphVersion: 3,
      partial: false,
      materials: [4, 3].map((id) => ({
        id,
        title: '讲义',
        revision: 1,
        confirmed: [{ location: '第4页', quote: '班级原文' + id, fragmentNumber: 17 }],
        visibleTo: [{ id }],
      })),
    },
  })
  await screen.get('input').setValue('它的出处呢？')
  await screen.get('form').trigger('submit')
  await flushPromises()
  expect(screen.text()).toContain('班级原文3')
  expect(links()).toContainEqual({
    path: '/teacher/resources',
    query: { action: 'locate', courseId: 91, classId: 3, nodeId: 7, v: 3, resourceId: 3, edition: 1, fragment: 17 },
  })
  expect(screen.text()).not.toContain('班级原文4')
  expect(screen.findAll('.recent button')).toHaveLength(2)
  await screen.setProps({ report: { ...report, classId: 4, nodes: [] } })
  expect(screen.findAll('.recent button')).toHaveLength(1)
  expect(screen.text()).not.toContain('班级原文3')
})

it('does not display outdated quotes when the graph version changes', async () => {
  usage.mockResolvedValueOnce({
    data: {
      courseId: 91,
      nodeId: 7,
      graphVersion: 2,
      materials: [
        {
          visibleTo: [{ id: 3 }],
          confirmed: [{ quote: '旧资料' }],
        },
      ],
    },
  })
  const screen = open()
  await screen.get('input').setValue('查多键连接的出处')
  await screen.get('form').trigger('submit')
  await flushPromises()
  expect(screen.text()).toContain('无法核对')
  expect(screen.text()).not.toContain('旧资料')
})

it('lists every visible passage even when titles and words repeat and the result is partial', async () => {
  const screen = open()
  const file = (id: number, room: number, numbers: number[]) => ({
    id, title: '实验讲义', revision: 2, visibleTo: [{ id: room }],
    confirmed: numbers.map((n) => ({
      fragmentNumber: n, location: '单元格 ' + n, quote: room === 3 ? '键不完整' : '另一个班',
    })),
  })
  usage.mockResolvedValueOnce({ data: {
    courseId: 91, nodeId: 7, graphVersion: 3, partial: true,
    materials: [file(19, 4, [1]), file(20, 3, [4, 8, 9, 11]), file(21, 3, [4])],
  } })
  await screen.get('input').setValue('查多键连接的出处')
  await screen.get('form').trigger('submit')
  await flushPromises()
  const list = screen.get('.excerpt')
  expect(list.text()).toContain('部分')
  expect(list.text()).not.toContain('另一个班')
  const links = () => list.findAllComponents(RouterLinkStub).map((link) => link.props('to').query)
  expect(links().filter((q) => q.fragment).map((q) => q.fragment)).toEqual([4, 8, 9, 11])
  expect(links().some((q) => q.resourceId === 20 && !q.fragment)).toBe(true)
  await list.get('button').trigger('click')
  expect(links().at(-1)).toMatchObject({ resourceId: 21, edition: 2, fragment: 4, classId: 3 })
  expect(list.text()).toContain('#20')
  expect(list.text()).toContain('#21')
  expect(list.findAll('blockquote')).toHaveLength(5)
})

it('drops a delayed citation after switching classes even if the request ignores abort', async () => {
  let resolve!: (value: unknown) => void
  usage.mockImplementationOnce(() => new Promise((done) => (resolve = done)))
  const screen = open()
  await screen.get('input').setValue('查多键连接的出处')
  await screen.get('form').trigger('submit')
  const signal = usage.mock.calls.at(-1)![3]
  await screen.setProps({ report: { ...report, classId: 4 } })
  expect(signal.aborted).toBe(true)
  resolve({ data: { courseId: 91, nodeId: 7, graphVersion: 3, materials: [{
    id: 3, revision: 1, title: '旧班', visibleTo: [{ id: 3 }], confirmed: [{ quote: '旧班引文' }],
  }] } })
  await flushPromises()
  expect(screen.text()).not.toContain('旧班引文')
})
