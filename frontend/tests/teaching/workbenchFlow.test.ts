import { enableAutoUnmount, flushPromises, mount, RouterLinkStub } from '@vue/test-utils'
import { afterEach, beforeEach, it, expect, vi } from 'vitest'
import { createRouter, createMemoryHistory, RouterView, routerKey } from 'vue-router'
import { example } from './graphExample'
import Workbench from '../../src/teaching/views/TeacherWorkbenchView.vue'
import ClassBrief from '../../src/teaching/workbench/ClassBrief.vue'
import { indexGraph } from '../../src/teaching/graph/topology'
import { prerequisiteReach } from '../../src/teaching/graph/insight'
import { prepareBrief } from '../../src/teaching/workbench/classFocus'
import { closestSource, branches } from '../../src/teaching/workbench/lessonFlow'

const api = vi.hoisted(() => ({ insight: vi.fn(), usage: vi.fn(), overview: vi.fn(), changes: vi.fn() }))
vi.mock('../../src/teaching/flow/changes', () => ({ useTeachingChanges: api.changes }))
vi.mock('../../src/teaching/workbench/loadOverview', () => ({ loadOverview: api.overview }))
vi.mock('../../src/teaching/api/graphInsight', () => ({ getGraphInsight: api.insight }))
vi.mock('../../src/teaching/api/nodeUsage', () => ({ getNodeUsage: api.usage }))
enableAutoUnmount(afterEach)
beforeEach(() => {
  api.insight.mockReset()
  api.usage.mockReset()
  api.overview.mockReset()
  api.changes.mockClear()
})

const summary = {
  courseId: 91,
  classId: 91,
  graphVersion: 3,
  revision: 1,
  partialMaterials: false,
  partialNotebook: false,
}
const record = { nodeId: 7, quotes: 1, designs: 1, observed: 3, passed: 1, needsPractice: 1, pending: 1 }
const rooms = [91, 92].map((id) => ({ id, status: 'OPEN', className: '同名班' }))
const material = (id: number, room: number) => ({
  id,
  title: '讲义' + id,
  revision: 2,
  confirmed: [{ location: '第 3 页', quote: '班级' + room + '的引文' }],
  visibleTo: [{ id: room, name: '同名班' }],
})
const usage = {
  courseId: 91,
  graphVersion: 3,
  nodeId: 7,
  partial: false,
  references: [],
  materials: [material(2, 92), material(1, 91)],
  designs: [
    { classId: 92, classOpen: true, graphVersion: 3, title: '其他班' },
    { classId: 91, classOpen: true, graphVersion: 2, title: '旧图谱' },
    { classId: 91, classOpen: true, graphVersion: 3, title: '双键核对' },
  ],
}

async function open(nodes = [record], partialMaterials = false) {
  api.insight.mockImplementation(async (_course, classId) => ({
    data: { ...summary, classId, nodes, partialMaterials },
  }))
  api.usage.mockResolvedValue({ data: usage })
  const wrapper = mount(ClassBrief, {
    props: { room: 91, rooms, graph: example },
    global: { stubs: { RouterLink: RouterLinkStub, ElIcon: true, ElSkeleton: true } },
  })
  await flushPromises()
  const stage = async (title: string) => {
    await wrapper.get('[title="查看' + title + '"]').trigger('click')
    await flushPromises()
  }
  const routes = () => wrapper.findAllComponents(RouterLinkStub).map((link) => link.props('to'))
  return { wrapper, stage, routes }
}

it('looks up the selected class only on demand and can carry an eligible source into lesson design', async () => {
  const { wrapper, stage, routes } = await open()
  expect(api.usage).not.toHaveBeenCalled()
  await stage('确认引文')
  expect(api.usage).toHaveBeenCalledWith(91, 7, 3, expect.any(AbortSignal), 91)
  expect(wrapper.text()).toContain('班级91的引文')
  expect(wrapper.text()).not.toContain('班级92的引文')
  expect(routes()).toContainEqual({
    path: '/teacher/resources',
    query: { courseId: 91, classId: 91, v: 3, nodeId: 7 },
  })
  expect(routes()).toContainEqual({
    path: '/teacher/studio',
    query: { map: 91, classId: 91, v: 3, topics: '7', materials: '1' },
  })
  await stage('关联设计')
  expect(wrapper.text()).toContain('双键核对')
  expect(wrapper.text()).not.toContain('其他班')
  expect(wrapper.text()).not.toContain('旧图谱')
  await stage('课堂观察')
  expect(wrapper.text()).toContain('待复测 1 人次')
  expect(routes()).toContainEqual({
    path: '/teacher/studio',
    query: { courseId: 91, classId: 91, v: 3, nodeId: 7, panel: 'observations' },
  })
  await stage('独立复测')
  expect(wrapper.text()).toContain('已核实通过 1 人次')
  expect(api.usage).toHaveBeenCalledOnce()
})

it('aborts late lookups on a class switch and rejects a different graph version', async () => {
  const { wrapper, stage } = await open()
  let resolve!: (result: unknown) => void
  api.usage.mockImplementationOnce(
    () =>
      new Promise((done) => {
        resolve = done
      }),
  )
  await stage('确认引文')
  const signal = api.usage.mock.calls[0][3]
  await wrapper.setProps({ room: 92 })
  await flushPromises()
  expect(signal.aborted).toBe(true)
  resolve({ data: usage })
  await flushPromises()
  expect(wrapper.text()).not.toContain('班级91的引文')
  expect(wrapper.find('.detail').exists()).toBe(false)
  api.usage.mockResolvedValueOnce({ data: { ...usage, graphVersion: 4 } })
  await stage('确认引文')
  expect(wrapper.text()).toContain('无法核对最新')
  expect(wrapper.text()).not.toContain('班级92的引文')
})

it('chooses only upstream citations, by nearest distance then most quotes, independent of edge order', () => {
  const index = indexGraph(example.nodes, [...example.edges].reverse(), [])
  const rows = [
    { ...record, nodeId: 1, quotes: 10 },
    { ...record, nodeId: 3, quotes: 1 },
    { ...record, nodeId: 4, quotes: 2 },
    { ...record, nodeId: 8, quotes: 50 },
  ]
  const brief = prepareBrief(index, { ...summary, nodes: rows }, prerequisiteReach(index))
  const focus = brief.byId.get(7)!
  const found = closestSource(index, focus, brief.byId)
  expect(found?.chain).toEqual([4, 7])
  expect(branches(index, focus, brief, 4)[0].items[0].node.id).toBe(4)
  expect(closestSource(index, brief.byId.get(1)!, brief.byId)).toBeUndefined()
  const cyclic = indexGraph(
    example.nodes,
    [...example.edges, { id: 45, sourceNodeId: 7, targetNodeId: 1, relationType: 'PRECEDES' }],
    [],
  )
  const blocked = prepareBrief(cyclic, { ...summary, nodes: rows }, prerequisiteReach(cyclic))
  expect(closestSource(cyclic, blocked.byId.get(7)!, blocked.byId)).toBeUndefined()
})

it('offers a source-first route without crediting the downstream target with a quote', async () => {
  const { wrapper, routes } = await open()
  await wrapper.get('[aria-label="切换备课知识点"]').setValue('11')
  expect(wrapper.get('.hint').text()).toContain('多键连接 → 告警分析')
  expect(wrapper.get('[title="查看确认引文"]').text()).toContain('0 条')
  expect(routes()).toContainEqual({
    path: '/teacher/studio',
    query: { map: 91, classId: 91, v: 3, topics: '7,11' },
  })
  await wrapper.get('.hint button').trigger('click')
  expect(wrapper.get('.decision').text()).toContain('多键连接')
  const limited = await open([record], true)
  await limited.wrapper.get('[aria-label="切换备课知识点"]').setValue('11')
  expect(limited.wrapper.find('.hint').exists()).toBe(false)
  expect(limited.wrapper.get('[title="查看确认引文"]').text()).toContain('待核对')
})

it('can select the second citation and return to it without changing the class or the chosen topic', async () => {
  api.overview.mockResolvedValue({ rooms, graph: example, confirmedCount: 12, linked: [7], recent: [],
    resourceCount: 2, studentCount: 4 })
  api.insight.mockResolvedValue({ data: { ...summary, nodes: [record, { ...record, nodeId: 11, quotes: 2 }] } })
  api.usage.mockResolvedValue({ data: { ...usage, nodeId: 11, materials: [material(1, 91), material(3, 91)] } })
  const router = createRouter({ history: createMemoryHistory(), routes: [
    { path: '/teacher/workbench', component: Workbench },
    { path: '/teacher/resources', component: { template: '<div>核对原文</div>' } },
  ] })
  await router.push('/teacher/workbench?classId=91')
  const screen = mount(RouterView, { attachTo: document.body, global: {
    plugins: [router], stubs: { ElIcon: true, ElSkeleton: true, ElButton: true, ElResult: true, ElEmpty: true },
  } })
  await flushPromises()
  await screen.get('[aria-label="切换备课知识点"]').setValue('11')
  await screen.get('[title="查看确认引文"]').trigger('click')
  await flushPromises()
  await screen.get('[aria-label="下一条确认引文"]').trigger('click')
  const source = '.source a[href*="action=locate"]'
  expect(screen.get('.source a[href*="materials=3"]').exists()).toBe(true)
  await screen.get(source).trigger('click')
  await flushPromises()
  expect(router.currentRoute.value.query).toMatchObject({ nodeId: '11', classId: '91', resourceId: '3' })
  router.back()
  await flushPromises()
  expect(screen.get('.decision').text()).toContain('告警分析')
  expect(screen.get(source).text()).toContain('讲义3')
  expect(document.activeElement).toBe(screen.get(source).element)
  screen.unmount()
})

it('keeps the selected class and a second update received while refreshing', async () => {
  const overview = {
    rooms,
    graph: example,
    confirmedCount: 12,
    linked: [7],
    resourceCount: 1,
    studentCount: 4,
    recent: [],
  }
  api.insight.mockImplementation(async (_course, classId) => ({
    data: { ...summary, classId, nodes: [record] },
  }))
  api.overview.mockResolvedValue(overview)
  const wrapper = mount(Workbench, {
    global: {
      stubs: {
        RouterLink: RouterLinkStub,
        ElIcon: true,
        ElSkeleton: true,
        ElButton: true,
        ElResult: true,
        ElEmpty: true,
      },
    },
  })
  await flushPromises()
  const choose = '[aria-label="切换工作台教学班"]'
  await wrapper.get(choose).setValue('92')
  await flushPromises()
  const notify = api.changes.mock.calls.at(-1)![0]
  await wrapper.get('[aria-label="切换备课知识点"]').setValue('7')
  await wrapper.get('[title="查看独立复测"]').trigger('click')
  expect(wrapper.text()).toContain('仍需复练 1 人次')
  api.insight.mockResolvedValueOnce({ data: { ...summary, classId: 92, revision: 2,
    nodes: [{ ...record, passed: 2, needsPractice: 0 }] } })
  notify(new Set(['studio']))
  await flushPromises()
  expect(api.insight.mock.calls.at(-1)?.[1]).toBe(92)
  expect(wrapper.text()).toContain('已核实通过 2 人次，仍需复练 0 人次')
  expect(wrapper.find('.sync').exists()).toBe(false)
  notify(new Set(['materials', 'studio']))
  await flushPromises()
  expect(wrapper.get('.sync').text()).toContain('资料、备课记录')
  expect(wrapper.text()).not.toContain('已核实通过 2 人次')
  expect(wrapper.find('.brief .decision').exists()).toBe(false)
  expect(api.overview).toHaveBeenCalledOnce()
  let resolve!: (data: unknown) => void
  api.overview.mockImplementationOnce(
    () =>
      new Promise((done) => {
        resolve = done
      }),
  )
  await wrapper.get('.sync button').trigger('click')
  notify(new Set(['graph']))
  resolve(overview)
  await flushPromises()
  expect(wrapper.get('.sync').text()).toContain('图谱')
  expect((wrapper.get(choose).element as HTMLSelectElement).value).toBe('92')
  expect(api.insight.mock.calls.at(-1)?.[1]).toBe(92)
  await wrapper.get('.sync button').trigger('click')
  await flushPromises()
  expect(wrapper.find('.sync').exists()).toBe(false)
  expect(wrapper.find('.brief .decision').exists()).toBe(true)
})

it('projects just the teacher’s choice and transfers only the marked route to the same class', async () => {
  const push = vi.fn()
  api.insight.mockImplementation(async (_course, classId) => ({
    data: { ...summary, classId, nodes: [record] },
  }))
  const wrapper = mount(ClassBrief, {
    props: { room: 92, rooms, graph: example },
    global: {
      provide: { [routerKey as symbol]: { push } },
      stubs: {
        RouterLink: RouterLinkStub,
        ElIcon: true,
        ElSkeleton: true,
        ClassroomPath: {
          props: ['order'],
          emits: ['prepare', 'close'],
          template: `<div id="project"><b>{{order.join(',')}}</b><button class="accept" @click="$emit('prepare',order.slice(0,1))"/><button class="exit" @click="$emit('close')"/></div>`,
        },
      },
    },
  })
  await flushPromises()
  await wrapper.get('.trial').trigger('click')
  expect(wrapper.get('#project').text()).toBe('7')
  await wrapper.get('#project .exit').trigger('click')
  expect(push).not.toHaveBeenCalled()
  await wrapper.get('[aria-label="切换备课知识点"]').setValue('11')
  await wrapper.get('.hint button:nth-child(2)').trigger('click')
  expect(wrapper.get('#project').text()).toBe('7,11')
  await wrapper.get('#project .accept').trigger('click')
  expect(push).toHaveBeenCalledWith({
    path: '/teacher/studio',
    query: { map: 91, classId: 92, v: 3, topics: '7' },
  })
})

it('replays verified evidence once and stops at the retest, with manual controls when motion is disabled', async () => {
  const { wrapper } = await open()
  const play = () => wrapper.get('.play').trigger('click')
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
  try {
    await play()
    await flushPromises()
    expect(wrapper.get('.detail').text()).toContain('班级91的引文')
    await vi.advanceTimersByTimeAsync(4400)
    expect(wrapper.get('.detail').text()).toContain('双键核对')
    await play()
    await vi.advanceTimersByTimeAsync(18000)
    expect(wrapper.get('.detail').text()).toContain('双键核对')
    await play()
    await vi.advanceTimersByTimeAsync(4400)
    expect(wrapper.get('.detail').text()).toContain('待复测 1 人次')
    await vi.advanceTimersByTimeAsync(10000)
    expect(wrapper.get('.detail').text()).toContain('仍需复练 1 人次')
    expect(wrapper.get('.play').text()).toContain('重新回放')
    expect(api.usage).toHaveBeenCalledOnce()
    await wrapper.get('[aria-label="关闭动效"]').trigger('click')
    expect(wrapper.get('.play').text()).toContain('逐步查看')
    await play()
    await vi.advanceTimersByTimeAsync(18000)
    expect(wrapper.get('.detail').text()).toContain('班级91的引文')
    await play()
    expect(wrapper.get('.detail').text()).toContain('双键核对')
  } finally {
    if (wrapper.find('[aria-label="开启动效"]').exists())
      await wrapper.get('[aria-label="开启动效"]').trigger('click')
    vi.useRealTimers()
  }
})

it('waits for visible sources, stops at a partial step and clears the previous topic on switch', async () => {
  const { wrapper } = await open([record], true)
  let resolve!: (value: unknown) => void
  api.usage.mockImplementationOnce(
    () =>
      new Promise((done) => {
        resolve = done
      }),
  )
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
  try {
    await wrapper.get('.play').trigger('click')
    await vi.advanceTimersByTimeAsync(9000)
    expect(wrapper.get('.detail').text()).toContain('正在核对')
    resolve({ data: usage })
    await flushPromises()
    expect(wrapper.get('.play').text()).toContain('回放依据')
    await vi.advanceTimersByTimeAsync(9000)
    expect(wrapper.get('.detail').text()).toContain('请先核对')
    await wrapper.get('[aria-label="切换备课知识点"]').setValue('11')
    expect(wrapper.find('.detail').exists()).toBe(false)
    expect(wrapper.text()).not.toContain('班级91的引文')
  } finally {
    vi.useRealTimers()
  }
})
