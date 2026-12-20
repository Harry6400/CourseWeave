import { vi, afterEach, beforeEach, it, expect } from 'vitest'
import { flushPromises, mount, enableAutoUnmount } from '@vue/test-utils'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import { routes, menu } from '../../src/teaching/routes'
import LessonReturn from '../../src/teaching/components/LessonReturn.vue'
import { buildMap, detailIndex, linkedNode } from '../../src/teaching/brain/context'
import { matching, displayCount } from '../../src/teaching/brain/radar'
import { example } from './graphExample'
const api = vi.hoisted(() => ({ load: vi.fn(), insight: vi.fn(), full: vi.fn(), usage: vi.fn(), changes: vi.fn() }))
vi.mock('../../src/teaching/api/nodeUsage', () => ({ getNodeUsage: api.usage }))
vi.mock('../../src/teaching/workbench/loadOverview', () => ({ loadOverview: api.load }))
vi.mock('../../src/teaching/api/graphInsight', () => ({ getGraphInsight: api.insight }))
vi.mock('../../src/teaching/api/knowledge', () => ({ getKnowledgeGraph: api.full }))
vi.mock('../../src/teaching/flow/changes', () => ({ useTeachingChanges: api.changes }))
const rooms = [91, 92, 93].map((id) => ({
  id,
  status: id === 93 ? 'ARCHIVED' : 'OPEN',
  className: '同名班',
  semester: '春季',
}))
const overview = {
  rooms,
  graph: {
    ...example,
    nodes: example.nodes.map((n) => ({ ...n, difficulty: undefined, description: undefined })),
  },
  confirmedCount: 12,
  linked: [],
  partial: false,
}
const row = { nodeId: 7, quotes: 2, designs: 1, observed: 2, passed: 1, needsPractice: 1, pending: 0 }
function report(id: number) {
  return {
    courseId: 91,
    classId: id,
    graphVersion: 3,
    revision: id,
    partialNotebook: false,
    partialMaterials: false,
    nodes: id === 91 ? [row] : [],
  }
}
enableAutoUnmount(afterEach)
beforeEach(() => {
  api.load.mockReset().mockResolvedValue(overview)
  api.insight.mockReset().mockImplementation(async (_c, id) => ({ data: report(id) }))
  api.full.mockReset().mockResolvedValue({ data: example })
  api.usage.mockReset()
  api.changes.mockClear()
})
async function open(path = '/teacher/radar') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/teacher', children: routes.map((r) => ['resources', 'studio'].includes(r.path)
      ? { path: r.path, component: { components: { LessonReturn },
        template: '<div class="destination"><LessonReturn :course-id="91" :class-id="91" :version="3" /></div>' } } : r) }],
  })
  await router.push(path)
  const screen = mount(RouterView, { attachTo: document.body, global: { plugins: [router], stubs: { ElIcon: true } } })
  const has = async (selector: string) =>
    vi.waitFor(() => expect(screen.find(selector).exists(), selector + ' @ ' + router.currentRoute.value.fullPath)
      .toBe(true), { timeout: 3600 })
  await has('.brain')
  return { router, screen, has }
}

it('registers three independent sidebar targets and joins only confirmed nodes from the exact version', () => {
  for (const name of ['教学雷达', '问课程', '路径规划']) {
    const item = menu.find((i) => i.label === name)!
    expect(routes.filter((r) => '/teacher/' + r.path === item.path)).toHaveLength(1)
  }
  const graph = buildMap(overview)!
  expect(detailIndex(graph, example)?.byId.get(7)?.difficulty).toBe('进阶')
  expect(detailIndex(graph, { ...example, graphVersion: 4 })).toBeUndefined()
  expect(detailIndex(graph, { ...example, nodes: example.nodes.slice(1) })).toBeUndefined()
  expect(buildMap({ ...overview, confirmedCount: 11 })).toBeUndefined()
  expect(linkedNode(graph, { courseId: '91', nodeId: '7', v: '3' })).toBe(7)
  expect(linkedNode(graph, { courseId: '91', nodeId: '7', v: '4' })).toBeUndefined()
})

it('loads the comparison only on request, filters per primary class and preserves topic and revision links', async () => {
  const { screen, has } = await open()
  await has('.records')
  expect(api.full).not.toHaveBeenCalled()
  expect(api.insight).toHaveBeenCalledOnce()
  expect(screen.get('.priority').text()).toContain('多键连接')
  const compare = screen.get('select[aria-label="选择对照班级"]')
  expect(compare.findAll('option')).toHaveLength(2)
  await compare.setValue('92')
  await flushPromises()
  expect(
    screen
      .get('.record.active')
      .findAll('.values i')
      .map((i) => i.text()),
  ).toEqual(['0', '0', '0', '0'])
  expect(
    screen
      .get('.record.active')
      .findAll('.values b')
      .map((i) => i.text()),
  ).toEqual(['2', '1', '2', '2'])
  await screen
    .findAll('.filters button')
    .find((b) => b.text() === '需复练')!
    .trigger('click')
  expect(screen.findAll('.record')).toHaveLength(1)
  const destination = screen.get('.priority a[href*="/teacher/planner"]').attributes('href')
  expect(destination).toContain('classId=91')
  expect(destination).toContain('nodeId=7')
  expect(destination).toContain('v=3')
  await screen.get('input[type="search"]').setValue('不存在')
  expect(screen.find('.nothing').exists()).toBe(true)
  await screen.get('.nothing button').trigger('click')
  expect(screen.findAll('.record')).toHaveLength(10)
})
it('discards an old comparison, keeps a selected class across menu entries and reuses the same map', async () => {
  const { screen, router, has } = await open()
  await has('.records')
  let resolve!: (data: unknown) => void
  api.insight.mockImplementationOnce(() => new Promise((done) => (resolve = done)))
  await screen.get('select[aria-label="选择对照班级"]').setValue('92')
  const signal = api.insight.mock.calls.at(-1)![3]
  await router.replace('/teacher/radar?classId=92')
  await flushPromises()
  expect(signal.aborted).toBe(true)
  resolve({ data: report(92) })
  await flushPromises()
  expect(screen.find('.compare').exists()).toBe(false)
  expect(screen.get('.priority').text()).not.toContain('复练')
  await router.push('/teacher/ask')
  await has('.ask')
  expect(router.currentRoute.value.query.classId).toBe('92')
  await router.push('/teacher/planner')
  await has('.planner')
  expect(router.currentRoute.value.query.classId).toBe('92')
  expect(api.full).toHaveBeenCalledOnce()
})
it.each([false, true])('restores only the current question after a citation, revision changed = %s', async (changed) => {
  const { screen, router, has } = await open('/teacher/ask?classId=91')
  await has('.ask')
  api.usage.mockResolvedValue({ data: {
    courseId: 91, nodeId: 7, graphVersion: 3,
    materials: [{ id: 5, revision: 2, title: '讲义', visibleTo: [{ id: 91 }],
      confirmed: [4, 8].map((n) => ({ fragmentNumber: n, location: '单元格 ' + n, quote: '本班讲义' })) }],
  } })
  await screen.get('.ask input').setValue('它的出处呢？')
  await screen.get('.ask form').trigger('submit')
  await has('.excerpt a')
  await screen.get('.ask input').setValue('尚未发送的追问')
  await screen.get('.excerpt a[href*="fragment=8"]').trigger('click')
  await has('.destination')
  expect(router.currentRoute.value.query).toMatchObject({ action: 'locate', fragment: '8', classId: '91' })
  expect(decodeURIComponent(router.currentRoute.value.fullPath)).not.toMatch(/出处|本班讲义|尚未发送/)
  await router.replace('/teacher/resources?courseId=91&classId=91&v=3&nodeId=7')
  if (changed) api.insight.mockResolvedValueOnce({ data: { ...report(91), revision: 92 } })
  router.back()
  await has('.ask')
  expect(screen.get('.ask .bar').text().includes('它的出处呢')).toBe(!changed)
  expect(api.usage).toHaveBeenCalledTimes(changed ? 1 : 2)
  expect(screen.get<HTMLInputElement>('.ask input').element.value).toBe(changed ? '' : '尚未发送的追问')
  if (!changed) expect(document.activeElement).toBe(screen.get('.excerpt a[href*="fragment=8"]').element)
})

it('keeps the third 15-minute lesson through resources and studio, then explains a 45-minute replan', async () => {
  const { screen, router, has } = await open('/teacher/planner?courseId=91&v=3&nodeId=7&classId=91')
  await has('.planner')
  await screen.findAll('.durations button')[0].trigger('click')
  await screen.findAll('.periods button')[2].trigger('click')
  await flushPromises()
  const query = router.currentRoute.value.query
  expect(query).toMatchObject({ period: '3', duration: '15', target: '7', revision: '91' })
  const label = screen.get('.planner aside h3').text()
  for (const via of ['resources', 'studio']) {
    if (via === 'resources') {
      await screen.get('.planner a[href*="/teacher/resources"]').trigger('click')
      await has('.destination')
      expect(router.currentRoute.value.query.nodeId).toBe(query.focus)
      await router.push('/teacher/studio?classId=91')
      router.back()
      await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/teacher/resources'))
    } else {
      await screen.get('.planner .primary').trigger('click')
      await has('.destination')
      expect(router.currentRoute.value.query.topics).toBe(query.lesson)
    }
    router.back()
    await has('.planner')
    expect(screen.get('.periods button[aria-pressed=true]').text()).toContain('第 3 课')
    expect(screen.get('.planner aside h3').text()).toBe(label)
  }
  await screen.findAll('.durations button')[2].trigger('click')
  expect(screen.get('.planner aside h3').text()).toBe(label)
  expect(screen.text()).toContain('原第 3 课，现第 1 课')
})

it('offers a direct return from the matching material and cleaned studio request only', async () => {
  const { screen, router, has } = await open('/teacher/planner?classId=91&nodeId=7&courseId=91&v=3')
  await has('.planner')
  await screen.findAll('.durations button')[0].trigger('click')
  await screen.findAll('.periods button')[2].trigger('click')
  await flushPromises()
  const query = router.currentRoute.value.query
  const original = router.currentRoute.value.fullPath
  const studio = { path: '/teacher/studio', query: {
    classId: '91', map: '91', v: '3', topics: query.lesson, materials: '11',
  } }
  for (const via of ['materials', 'direct']) {
    if (via === 'materials') {
      await screen.get('.planner a[href*="/teacher/resources"]').trigger('click')
      await has('.destination')
      expect(screen.get('.destination a').text()).toContain('返回第 3 课')
      await router.push(studio)
    } else {
      await screen.get('.planner .primary').trigger('click')
      await has('.destination')
    }
    await router.replace('/teacher/studio?classId=91')
    await has('.destination a')
    expect(screen.get('.destination a').attributes('href')).toBe(original)
    await screen.get('.destination a').trigger('click')
    await has('.planner')
    expect(screen.get('.periods button[aria-pressed=true]').text()).toContain('第 3 课')
    expect(document.activeElement).toBe(screen.get('.periods button[aria-pressed=true]').element)
  }
  await router.push({ ...studio, query: { ...studio.query, topics: '999' } })
  await has('.destination')
  expect(screen.find('.destination a').exists()).toBe(false)
  await router.push(studio)
  expect(screen.find('.destination a').exists()).toBe(false)
  await router.push(original)
  await has('.planner')
  await router.push(studio)
  await has('.destination a')
  await router.replace('/teacher/studio?classId=92')
  expect(screen.find('.destination a').exists()).toBe(false)
  await router.replace('/teacher/studio?classId=91')
  expect(screen.find('.destination a').exists()).toBe(false)
})

const corrected = { ...report(91), revision: 93, nodes: [{ ...row, passed: 2, needsPractice: 0 }] }

it('restores same-page bookmarks without rewriting history or letting an impossible start keep an old lesson', async () => {
  const { screen, router, has } = await open('/teacher/planner?courseId=91&v=3&nodeId=7&classId=91')
  await has('.planner')
  await screen.findAll('.durations button')[0].trigger('click')
  await screen.findAll('.periods button')[2].trigger('click')
  await flushPromises()
  const third = router.currentRoute.value.fullPath
  const start = '[aria-label="路径起点"]'
  await screen.get(start).setValue('8')
  await flushPromises()
  expect(screen.text()).toContain('无法沿先修关系')
  expect(router.currentRoute.value.query).toMatchObject({ duration: '15', target: '7', start: '8' })
  for (const key of ['period','lesson','focus']) expect(router.currentRoute.value.query[key]).toBeUndefined()
  const blocked = router.currentRoute.value.fullPath
  await router.push(third)
  await flushPromises()
  expect(screen.get('.periods button[aria-pressed=true]').text()).toContain('第 3 课')
  router.back()
  await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe(blocked))
  expect(screen.get<HTMLSelectElement>(start).element.value).toBe('8')
  expect(screen.find('.planner .primary').exists()).toBe(false)
  await screen.get('.planner .warning button').trigger('click')
  await flushPromises()
  expect(router.currentRoute.value.query.period).toBe('1')
  expect(router.currentRoute.value.query.start).toBeUndefined()
  expect(screen.find('.planner .primary').exists()).toBe(true)
})

it('blocks a stale revision pushed into an already active planner and leaves its URL untouched until replanning', async () => {
  const { screen, router, has } = await open('/teacher/planner?courseId=91&v=3&classId=91')
  await has('.planner')
  const stale = '/teacher/planner?courseId=91&v=3&classId=91&revision=88&duration=15&period=3'
  await router.push(stale)
  await flushPromises()
  expect(screen.get('.planner [role=alert]').text()).toContain('备课记录已更新')
  expect(screen.find('.planner .primary').exists()).toBe(false)
  expect(router.currentRoute.value.fullPath).toBe(stale)
  expect(api.load).toHaveBeenCalledOnce()
})

it('rechecks both radar columns without resetting the search or accepting an earlier response', async () => {
  const { screen, has } = await open()
  await has('.records')
  await screen.get('select[aria-label="选择对照班级"]').setValue('92')
  await screen.get('input[type=search]').setValue('多键')
  await flushPromises()
  const notify = api.changes.mock.calls[0][0]
  let finish!: (value: unknown) => void
  api.insight.mockImplementationOnce(() => new Promise((resolve) => (finish = resolve)))
  notify(new Set(['studio']))
  await flushPromises()
  const old = api.insight.mock.calls[2][3]
  api.insight.mockImplementation(async (_course, id) => ({
    data: id === 91 ? corrected : { ...report(92), revision: 94, nodes: [row] },
  }))
  notify(new Set(['studio']))
  await flushPromises()
  expect(old.aborted).toBe(true)
  finish({ data: report(91) })
  await flushPromises()
  expect(api.insight.mock.calls.map((c) => c[1])).toEqual([91, 92, 91, 92, 91, 92])
  expect(api.load).toHaveBeenCalledOnce()
  expect(screen.get<HTMLInputElement>('input[type=search]').element.value).toBe('多键')
  expect(screen.get('.record.active').text()).toContain('通过 2 人次')
  expect(screen.get('.record.active').findAll('.values i').map((i) => i.text())).toEqual(['2','1','2','2'])
  expect(screen.get('.priority').text()).toContain('换个情境验证迁移')
})

it('recomputes the current answer without losing a draft and defers a mixed graph update', async () => {
  const { screen, has } = await open('/teacher/ask?classId=91')
  await has('.ask')
  const notify = api.changes.mock.calls[0][0]
  const input = screen.get<HTMLInputElement>('.ask input')
  await input.setValue('它有哪些先修？')
  const count = () => screen.get('.ask a[href*="panel=retests"] strong').text()
  expect(screen.get('.ask a[href*="panel=observations"]').attributes('href'))
    .toContain('courseId=91&classId=91&v=3&nodeId=7')
  expect(count()).toBe('1')
  api.insight.mockResolvedValueOnce({ data: corrected })
  notify(new Set(['studio']))
  await flushPromises()
  expect(count()).toBe('0')
  expect(screen.text()).toContain('备课记录 V93')
  expect(screen.get<HTMLInputElement>('.ask input').element.value).toBe('它有哪些先修？')
  notify(new Set(['graph','studio']))
  notify(new Set(['studio']))
  await flushPromises()
  expect(screen.text()).toContain('请刷新')
  expect(api.insight).toHaveBeenCalledTimes(2)
  expect(api.full).toHaveBeenCalledOnce()
})

it('withdraws old quotes and restores only the unsent question after reloading the same scope', async () => {
  const { screen, router, has } = await open('/teacher/ask?classId=91')
  await has('.ask')
  api.usage.mockResolvedValue({ data: {
    courseId: 91, nodeId: 7, graphVersion: 3,
    materials: [{ id: 5, revision: 2, title: '讲义', visibleTo: [{ id: 91 }],
      confirmed: [{ fragmentNumber: 4, location: '单元格 4', quote: '旧版讲义段落' }] }],
  } })
  await screen.get('.ask input').setValue('它的出处呢？')
  await screen.get('.ask form').trigger('submit')
  await has('.excerpt blockquote')
  await screen.get('.ask input').setValue('它的先修呢？')
  const notify = api.changes.mock.calls[0][0]
  notify(new Set(['materials']))
  await flushPromises()
  expect(screen.text()).not.toContain('旧版讲义段落')
  expect(screen.find('.ask a').exists()).toBe(false)
  expect(screen.get('.ask button[type=submit]').attributes('disabled')).toBeDefined()
  api.insight.mockResolvedValueOnce({ data: { ...report(91), revision: 94, nodes: [{...row, nodeId: 8}] } })
  await screen.get('.picker button').trigger('click')
  await has('.ask')
  expect(screen.get<HTMLInputElement>('.ask input').element.value).toBe('它的先修呢？')
  expect(screen.get('.ask .prompt').text()).toContain('多键连接')
  expect(decodeURIComponent(router.currentRoute.value.fullPath)).not.toContain('先修')
  await screen.get('.ask form').trigger('submit')
  expect(screen.get('.ask .context h4').text()).toContain('多键连接')
  expect(api.usage).toHaveBeenCalledOnce()
  await screen.get('.ask input').setValue('这个班的待复测内容')
  await screen.get('.picker select').setValue('92')
  await vi.waitFor(() => expect(router.currentRoute.value.query.classId).toBe('92'))
  await has('.ask')
  expect(screen.get<HTMLInputElement>('.ask input').element.value).toBe('')
})

it('keeps the antecedent of a pending follow-up when notebook updates move the recommendation', async () => {
  const { screen, has } = await open('/teacher/ask?classId=91')
  await has('.ask')
  await screen.get('.ask input').setValue('它的先修呢？')
  api.insight.mockResolvedValueOnce({ data: { ...report(91), revision: 94, nodes: [{...row, nodeId: 8}] } })
  api.changes.mock.calls[0][0](new Set(['studio']))
  await flushPromises()
  expect(screen.get('.ask .context h4').text()).toContain('数据去重')
  await screen.get('.ask form').trigger('submit')
  expect(screen.get('.ask .context h4').text()).toContain('多键连接')
})

it('rejects a lower revision in the active class and never reuses its earlier recommendation', async () => {
  const { screen, has } = await open()
  await has('.records')
  api.insight.mockResolvedValueOnce({ data: { ...report(91), revision: 90 } })
  api.changes.mock.calls[0][0](new Set(['studio']))
  await flushPromises()
  expect(screen.find('.priority').exists()).toBe(false)
  expect(screen.text()).toContain('修订')
})

it('keeps a projected agenda in place but requires an updated plan before picking files or preparing', async () => {
  const { screen, router, has } = await open('/teacher/planner?courseId=91&v=3&nodeId=7&classId=91')
  await has('.planner')
  await screen.findAll('.durations button')[0].trigger('click')
  await screen.findAll('.periods button')[2].trigger('click')
  await flushPromises()
  const before = router.currentRoute.value
  const name = screen.get('.planner aside h3').text()
  api.changes.mock.calls[0][0](new Set(['studio']))
  await flushPromises()
  expect(screen.get('.planner aside h3').text()).toBe(name)
  expect(screen.find('.planner a[href*="/teacher/resources"]').exists()).toBe(false)
  expect(screen.get('.planner .primary').attributes('disabled')).toBeDefined()
  await screen.get('.planner .primary').trigger('click')
  expect(router.currentRoute.value).toBe(before)
  api.insight.mockResolvedValueOnce({ data: corrected })
  await screen.get('.picker button').trigger('click')
  await has('.planner [role=alert]')
  expect(screen.find('.planner .primary').exists()).toBe(false)
  await screen.get('.planner .warning button').trigger('click')
  await flushPromises()
  expect(router.currentRoute.value.query).toMatchObject({ revision: '93', duration: '15', target: '7', focus: before.query.focus })
  expect(screen.get('.planner aside h3').text()).toBe(name)
  expect(screen.get('.planner .primary').attributes('disabled')).toBeUndefined()
})

it('stops before taking a stale saved lesson into studio and requires a deliberate replan', async () => {
  const { screen, has } = await open('/teacher/planner?courseId=91&v=3&classId=91&revision=90&duration=15&period=3')
  await has('.planner')
  expect(screen.get('.planner [role=alert]').text()).toContain('备课记录已更新')
  expect(screen.find('.planner .primary').exists()).toBe(false)
  await screen.get('.planner .warning button').trigger('click')
  expect(screen.find('.planner .primary').exists()).toBe(true)
})

it('blocks archived class links and mismatched record versions', async () => {
  const { screen, router, has } = await open('/teacher/radar?classId=93')
  await has('.empty')
  expect(api.insight).not.toHaveBeenCalled()
  api.insight.mockResolvedValueOnce({ data: { ...report(91), graphVersion: 2 } })
  await router.replace('/teacher/radar?classId=91')
  await flushPromises()
  expect(screen.text()).toContain('图谱版本不一致')
  expect(screen.find('.records').exists()).toBe(false)
})
it('never treats unknown material or notebook counts as confirmed gaps', () => {
  const partial = { ...report(92), partialNotebook: true, partialMaterials: true }
  const unknown = { ...row, quotes: 0, designs: 0 }
  expect(matching(unknown, 'noPlan', partial)).toBe(false)
  expect(matching(unknown, 'noSource', partial)).toBe(false)
  expect(displayCount(0, true)).toBe('待核对')
  expect(displayCount(2, true)).toBe('≥2')
})

it('keeps structural navigation and known counts without ranking partial classroom records', async () => {
  api.insight.mockResolvedValueOnce({ data: { ...report(91), partialNotebook: true } })
  const { screen, has } = await open('/teacher/radar?classId=91&courseId=91&v=3&nodeId=7')
  await has('.records')
  expect(screen.get('.priority').text()).toContain('核实范围')
  expect(screen.get('.priority').text()).not.toContain('优先跟进')
  expect(screen.get('.priority .go').attributes('href')).toContain('knowledge-graph')
  expect(screen.get('.record.active').text()).toContain('≥2')
})
