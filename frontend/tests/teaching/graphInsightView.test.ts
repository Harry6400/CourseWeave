import { mount, flushPromises } from '@vue/test-utils'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import ElementPlus from 'element-plus'
import { createRouter, createMemoryHistory, RouterView } from 'vue-router'
import Graph from '../../src/teaching/views/TeacherKnowledgeGraphView.vue'
import { COURSE_NAME } from '../../src/teaching/course'
import type { GraphInsight } from '../../src/teaching/api/graphInsight'
import { example } from './graphExample'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), query: vi.fn(), changes: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
vi.mock('../../src/teaching/flow/changes', () => ({ useTeachingChanges: api.changes, publishTeachingChange: vi.fn() }))

const current: GraphInsight = {
  courseId: 91,
  classId: 91,
  graphVersion: 3,
  revision: 1,
  partialMaterials: false,
  partialNotebook: false,
  nodes: [{ nodeId: 7, quotes: 1, designs: 1, observed: 2, passed: 1, needsPractice: 1, pending: 0 }],
}
const next: GraphInsight = {
  ...current,
  classId: 92,
  revision: 0,
  nodes: [{ nodeId: 7, quotes: 2, designs: 0, observed: 0, passed: 0, needsPractice: 0, pending: 0 }],
}
beforeEach(() => {
  vi.stubGlobal(
    'ResizeObserver',
    class {
      observe() {}
      unobserve() {}
      disconnect() {}
    },
  )
  vi.clearAllMocks()
  api.get.mockReset()
  api.query.mockReset()
  api.query.mockImplementation(async (room: number) => ({ data: room === 91 ? current : next }))
})
afterEach(() => {
  vi.unstubAllGlobals()
  document.body.replaceChildren()
  localStorage.clear()
})

async function open(query = '?classId=91&nodeId=7&insights=1', empty = false, realTransitions = false) {
  const room = { id: 91, className: '实训一班', status: 'OPEN' }
  const payload: Record<string, unknown> = {
    '/api/knowledge/courses': [
      {
        ...room,
        courseName: COURSE_NAME,
        classes: [
          room,
          { ...room, id: 92, className: '实训二班' },
          { ...room, id: 93, className: '归档', status: 'ARCHIVED' },
        ],
      },
    ],
    '/api/classes/91': room,
    '/api/knowledge/graph': empty ? { ...example, nodes: [], edges: [] } : example,
    '/api/knowledge/v1/python-template': example,
    '/api/knowledge/v1/nodes/7/usage': {
      courseId: 91, nodeId: 7, graphVersion: 3, partial: false, references: [], designs: [],
      materials: [{ id: 8, title: '课堂片段', visibleTo: [{ id: 92, name: '实训二班' }], revision: 2,
        confirmed: [4, 8].map(n => ({ location: '单元格 ' + n, fragmentNumber: n, quote: '双键引用' + n })) }],
    },
  }
  api.get.mockImplementation(async (path: string, opts) =>
    path === '/api/knowledge/v1/insights'
      ? api.query(opts.params.classId, opts.signal)
      : { data: payload[path] },
  )
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: Graph },
      { path: '/teacher/resources', component: { template: '<main>核对原文</main>' } },
      { path: '/teacher/studio', component: { template: '<main>教学设计</main>' } },
    ],
  })
  await router.push('/' + query)
  const screen = mount(RouterView, {
    global: { plugins: [ElementPlus, router], stubs: realTransitions ? { transition: false } : {} },
    attachTo: document.body,
  })
  await flushPromises()
  async function click(label: string) {
    const item = screen.findAll('button').find((b) => b.text().trim() === label)
    expect(item, label).toBeDefined()
    await item!.trigger('click')
    await flushPromises()
  }
  return { screen, router, click }
}

it('opens each classroom layer at the current topic without sending private observation text', async () => {
  const { screen, router } = await open()
  try {
    const link = (panel:string) => screen.get('a[href*="panel=' + panel + '"]')
    expect(link('retests').text()).toContain('复测')
    for (const [label, panel] of [['设计份数','design'],['观察人次','observations']]) {
      const metric = screen.findAll('button').find(b => b.text().includes(label))
      expect(metric).toBeDefined()
      await metric!.trigger('click')
      await flushPromises()
      expect(router.resolve(link(panel).attributes('href')).query).toEqual({
        courseId: '91', classId: '91', v: '3', nodeId: '7', panel,
      })
    }
    await link('observations').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/teacher/studio')
    expect(api.put).not.toHaveBeenCalled()
  } finally { screen.unmount() }
})

it('opens confirmed excerpts on demand and restores the selected class, topic and fragment on return', async () => {
  const { screen, router, click } = await open('?courseId=91&classId=91&nodeId=7&v=3&insights=1')
  const usage = '/api/knowledge/v1/nodes/7/usage'
  const room = () => screen.get('select[aria-label="选择图谱教学班"]').element as HTMLSelectElement
  try {
    await screen.get('select[aria-label="选择图谱教学班"]').setValue('92')
    await flushPromises()
    expect(api.get.mock.calls.some(([path]) => path === usage)).toBe(false)
    await click('确认引文')
    expect(api.get).toHaveBeenCalledWith(usage, expect.objectContaining({
      params: { courseId: 91, graphVersion: 3, classId: 92 },
    }))
    expect(screen.get('.insight-panel').text()).toContain('双键引用8')
    const link = '.insight-panel a[href*="fragment=8"]'
    await screen.get(link).trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query).toMatchObject({
      action: 'locate', courseId: '91', classId: '92', nodeId: '7', v: '3', fragment: '8',
    })
    router.back()
    await flushPromises()
    expect(room().value).toBe('92')
    expect(screen.get('.insight-panel h2').text()).toContain('多键连接')
    expect(document.activeElement).toBe(screen.get(link).element)
    await click('收起引文')
    expect(screen.text()).not.toContain('双键引用8')
    expect(room().value).toBe('92')
    expect(screen.get('.point.current').text()).toContain('多键连接')
    expect(api.post).not.toHaveBeenCalled()
    expect(api.put).not.toHaveBeenCalled()
  } finally {
    screen.unmount()
  }
})

it('cancels a pending excerpt on switching classes and never offers passages from the wrong class', async () => {
  const { screen, click } = await open('?classId=92&nodeId=7&insights=1')
  try {
    let finish!: (value: unknown) => void
    api.get.mockReturnValueOnce(new Promise(resolve => { finish = resolve }))
    await click('确认引文')
    const signal = api.get.mock.calls.find(([path]) => path.endsWith('/usage'))![1].signal as AbortSignal
    expect(api.get.mock.calls.find(([path]) => path.endsWith('/usage'))![1].params)
      .toEqual({courseId: 91, graphVersion: 3, classId: 92})
    await screen.get('select[aria-label="选择图谱教学班"]').setValue('91')
    await flushPromises()
    expect(signal.aborted).toBe(true)
    expect(api.get.mock.calls.filter(([path]) => path.endsWith('/usage'))).toHaveLength(1)
    await click('确认引文')
    finish({ data: {
      courseId: 91, graphVersion: 3, nodeId: 7,
      materials: [{ id: 9, revision: 1, title: '迟到的请求', visibleTo: [{ id: 92 }],
        confirmed: [{ quote: '二班专用引文', location: '第二页' }] }],
    } })
    await flushPromises()
    expect(screen.get('.insight-panel').text()).toContain('未核对到本班可见的确认引文')
    expect(screen.text()).not.toContain('二班专用引文')
    expect(screen.text()).not.toContain('课堂片段')
    expect(screen.find('.insight-panel .excerpt a').exists()).toBe(false)
    const links = screen.findAll('.insight-panel a')
    expect(links).toHaveLength(1)
    const link = new URL(links[0].attributes('href'), 'https://example.invalid')
    expect(link.pathname).toBe('/teacher/studio')
    expect(Object.fromEntries(link.searchParams)).toEqual({
      courseId: '91', classId: '91', v: '3', nodeId: '7', panel: 'retests',
    })
  } finally {
    screen.unmount()
  }
})

it('runs the existing join prediction from the class panel without reading excerpts or losing the topic', async () => {
  const { screen, click } = await open('?courseId=91&classId=92&nodeId=7&v=3&insights=1', false, true)
  try {
    await click('反例试讲')
    const stage = () => document.querySelector('[aria-label="核对连接策略"]')
    await vi.waitFor(() => expect(stage()).toBeTruthy())
    stage()!.closest('.el-dialog')!.querySelector<HTMLButtonElement>('.el-dialog__headerbtn')!.click()
    await vi.waitFor(() => expect(stage()).toBeNull())
    expect(screen.get('.insight-panel h2').text()).toContain('多键连接')
    expect((screen.get('select[aria-label="选择图谱教学班"]').element as HTMLSelectElement).value).toBe('92')
    await click('告警分析')
    expect(screen.get('.insight-panel h2').text()).toContain('告警分析')
    expect(screen.get('.insight-panel').text()).not.toContain('反例试讲')
    expect(screen.findAll('.insight-panel button').some(b => b.text() === '确认引文')).toBe(false)
    expect(api.get.mock.calls.some(([path]) => path.endsWith('/usage'))).toBe(false)
    expect(api.post).not.toHaveBeenCalled()
    expect(api.put).not.toHaveBeenCalled()
  } finally {
    screen.unmount()
  }
})

it('restores the actual graph classroom, usage tab, topic and citation after a round trip', async () => {
  const { screen, router, click } = await open('?nodeId=7&classId=91&insights=1')
  try {
    await screen.get('.class-strip select:first-child').setValue('92')
    await flushPromises()
    await screen.get('button[aria-label="关闭班级视角"]').trigger('click')
    await click('使用情况')
    const link = '.usage a[href*="fragment=8"]'
    await screen.get(link).trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query).toMatchObject({ nodeId: '7', classId: '92', fragment: '8' })
    router.back()
    await flushPromises()
    expect(screen.find('.insight-panel').exists()).toBe(false)
    expect(screen.get('.usage').text()).toContain('双键引用8')
    expect(document.activeElement).toBe(screen.get(link).element)
    expect(api.post).not.toHaveBeenCalled()
  } finally {
    screen.unmount()
  }
})

it('keeps the ordinary graph network cost, overlays verified counts and traces a downstream path', async () => {
  const { screen, click } = await open('?nodeId=7&node=文件读取')
  try {
    expect(api.query).not.toHaveBeenCalled()
    expect(screen.get('.point.current').text()).toContain('多键连接')
    await click('班级视角')
    expect(api.query).toHaveBeenCalledTimes(1)
    expect(screen.findAll('.class-strip select:first-child option')).toHaveLength(3)
    expect(screen.get('.point.current').text()).toContain('复练 1')
    expect(screen.get('.insight-panel').text()).toContain('已核实 2 / 2 人次')
    await click('需复练 1')
    expect(screen.findAll('.entry')).toHaveLength(1)
    expect(screen.findAll('.point.subdued')).toHaveLength(11)
    await screen.get('select[aria-label="图谱着色依据"]').setValue('material')
    expect(screen.get('.point.current').text()).toContain('引文 1')
    await click('告警分析')
    expect(screen.findAll('.steps button').map((x) => x.text())).toEqual(['1 · 多键连接', '2 · 告警分析'])
    await screen.get('button[aria-label="关闭班级视角"]').trigger('click')
    expect(screen.find('.class-strip').exists()).toBe(false)
    expect(screen.get('.point.current').text()).toContain('PY11')
    expect(api.query).toHaveBeenCalledTimes(1)
  } finally {
    screen.unmount()
  }
})

it('discards late answers after a class switch and carries the correct class to the lesson', async () => {
  let resolve!: (data: { data: GraphInsight }) => void
  api.query.mockImplementationOnce(
    () =>
      new Promise((r) => {
        resolve = r
      }),
  )
  const { screen, click, router } = await open()
  try {
    const previous = api.query.mock.calls[0][1] as AbortSignal
    await screen.get('select[aria-label="选择图谱教学班"]').setValue('92')
    await flushPromises()
    expect(previous.aborted).toBe(true)
    resolve({ data: current })
    await flushPromises()
    expect(screen.get('.point.current').text()).toContain('无观察')
    expect(screen.get('.insight-panel').text()).toContain('2引文段数')
    await click('带入本班备课')
    expect(router.currentRoute.value.query).toEqual({ map: '91', v: '3', topics: '7', classId: '92' })
    expect(api.post).not.toHaveBeenCalled()
    expect(api.put).not.toHaveBeenCalled()
  } finally {
    screen.unmount()
  }
})

it('never falls back to another class on a stale link or a wrong-class response; refresh remains usable', async () => {
  api.query.mockResolvedValueOnce({ data: next })
  const { screen, click, router } = await open('?insights=1&classId=93&nodeId=7')
  try {
    expect(api.query).not.toHaveBeenCalled()
    expect(screen.get('[role=alert]').text()).toContain('原教学班已不可用')
    await screen.get('select[aria-label="选择图谱教学班"]').setValue('91')
    await flushPromises()
    expect(screen.get('[role=alert]').text()).toContain('请刷新图谱')
    expect(screen.get('.point.current').text()).toContain('PY07')
    await screen.get('[aria-label="刷新班级数据"]').trigger('click')
    await flushPromises()
    expect(screen.get('.point.current').text()).toContain('复练 1')
    await click('本班复盘')
    expect(router.currentRoute.value.query).toEqual({ classId: '91', panel: 'evidence', nodeId: '7', v: '3' })
  } finally {
    screen.unmount()
  }
})

it('does not turn a withdrawn class selection into unscoped usage when leaving class mode', async () => {
  const { screen, click } = await open('?classId=93&insights=1&nodeId=7')
  try {
    await screen.get('button[aria-label="关闭班级视角"]').trigger('click')
    await click('使用情况')
    expect(screen.text()).not.toContain('双键引用')
    expect(screen.text()).toContain('重新选择教学班')
    expect(api.get.mock.calls.some(([url]) => url.endsWith('/usage'))).toBe(false)
  } finally { screen.unmount() }
})

it('withdraws a confirmed excerpt after an invalidation in either inspection mode', async () => {
  const { screen, click } = await open('?classId=92&insights=1&nodeId=7')
  try {
    await click('确认引文')
    const notify = api.changes.mock.calls[0][0]
    expect(screen.text()).toContain('双键引用8')
    notify(new Set(['classes']))
    await flushPromises()
    expect(screen.text()).not.toContain('双键引用8')
    expect(screen.get('.insight-panel').text()).toContain('刷新图谱')
    await screen.get('button[aria-label="关闭班级视角"]').trigger('click')
    await click('使用情况')
    expect(screen.text()).not.toContain('双键引用8')
    expect(api.get.mock.calls.filter(([url]) => url.endsWith('/usage'))).toHaveLength(1)
  } finally { screen.unmount() }
})

it('reloads expanded usage after replacement and ignores a lower classroom revision', async () => {
  const { screen, click } = await open('?classId=92&nodeId=7')
  try {
    await click('使用情况')
    const notify = api.changes.mock.calls[0][0]
    expect(screen.text()).toContain('双键引用8')
    api.get.mockResolvedValueOnce({ data: { courseId:91, graphVersion:3, nodeId:7, materials:[], references:[], designs:[] } })
    notify(new Set(['materials']))
    await flushPromises()
    expect(screen.text()).not.toContain('双键引用8')
    api.query.mockResolvedValueOnce({ data:{...next, revision:2} })
    await screen.get('.class-switch').trigger('click')
    await flushPromises()
    api.query.mockResolvedValueOnce({ data:{...next, revision:0} })
    notify(new Set(['studio']))
    await flushPromises()
    expect(screen.get('.insight-panel').text()).toContain('较早')
    expect(screen.get('.insight-panel').text()).not.toContain('2引文段数')
  } finally { screen.unmount() }
})

it('prevents class lookups in the unconfirmed template preview', async () => {
  const { screen } = await open('?insights=1&classId=91', true)
  try {
    expect(api.query).not.toHaveBeenCalled()
    expect(screen.find('.class-switch').exists()).toBe(false)
    expect(screen.text()).not.toContain('反例试讲')
    expect(screen.text()).toContain('从材料构图')
  } finally {
    screen.unmount()
  }
})

async function reviewDialog(screen: Awaited<ReturnType<typeof open>>['screen']) {
  await screen.get('[aria-label="安排回讲"]').trigger('click')
  await vi.waitFor(() => expect(document.querySelector('.cw-review-route .route-body')).not.toBeNull())
  return document.querySelector<HTMLElement>('.cw-review-route')!
}

it('fits a route only after explicitly skipping taught steps and rechecks evidence before class transfer', async () => {
  const { screen, router } = await open()
  try {
    const dialog = await reviewDialog(screen)
    expect(dialog.textContent).toContain('用时 13 分')
    const range = dialog.querySelector<HTMLInputElement>('input[type=range]')!
    const submit = dialog.querySelector<HTMLButtonElement>('.el-button--primary')!
    range.value = '10'
    range.dispatchEvent(new Event('input'))
    await flushPromises()
    expect(submit.disabled).toBe(true)
    expect(dialog.textContent).toContain('还差 3 分钟')
    const options = dialog.querySelectorAll<HTMLInputElement>('input[type=checkbox]')
    expect(options.length).toBe(4)
    options[0].click()
    await flushPromises()
    options[1].click()
    await flushPromises()
    expect(dialog.textContent).toContain('用时 9 分')
    expect(submit.disabled).toBe(false)
    submit.click()
    await flushPromises()
    expect(api.query).toHaveBeenCalledTimes(2)
    expect(router.currentRoute.value.query).toEqual({
      map: '91',
      classId: '91',
      v: '3',
      topics: '3,4,7',
      review: '91.1.10.1100',
    })
    expect(api.post).not.toHaveBeenCalled()
    expect(api.put).not.toHaveBeenCalled()
  } finally {
    screen.unmount()
  }
})

it('discards a planned lesson when a newer notebook revision appears', async () => {
  const { screen, router } = await open()
  try {
    const dialog = await reviewDialog(screen)
    api.query.mockResolvedValueOnce({ data: { ...current, revision: 2 } })
    const submit = dialog.querySelector<HTMLButtonElement>('.el-button--primary')!
    submit.click()
    await flushPromises()
    expect(dialog.querySelector('[role=alert]')?.textContent).toContain('已变化')
    expect(submit.disabled).toBe(true)
    expect(router.currentRoute.value.path).toBe('/')
  } finally {
    screen.unmount()
  }
})

it('disables routes for an incomplete notebook and hides them when there are no verified practice needs', async () => {
  api.query.mockResolvedValueOnce({ data: { ...current, partialNotebook: true } })
  const { screen } = await open()
  try {
    expect(screen.get('[aria-label="安排回讲"]').attributes('disabled')).toBeDefined()
    await screen.get('select[aria-label="选择图谱教学班"]').setValue('92')
    await flushPromises()
    expect(screen.find('[aria-label="安排回讲"]').exists()).toBe(false)
  } finally {
    screen.unmount()
  }
})

it('preserves the workbench class while using the ordinary graph without fetching student counts', async () => {
  const { screen, click, router } = await open('?classId=92&nodeId=7')
  try {
    expect(api.query).not.toHaveBeenCalled()
    expect(screen.get('.room-link').text()).toContain('#92 实训二班')
    await click('带入备课')
    expect(router.currentRoute.value.query).toEqual({ map: '91', v: '3', topics: '7', classId: '92' })
  } finally {
    screen.unmount()
  }
})

it('requests an explicit selection for a removed class even outside the class overlay', async () => {
  const { screen, click, router } = await open('?classId=93&nodeId=7')
  try {
    await click('带入备课')
    expect(router.currentRoute.value.path).toBe('/')
    expect(api.query).not.toHaveBeenCalled()
    expect(screen.get('[role=alert]').text()).toContain('原教学班已不可用')
    await screen.get('select[aria-label="选择图谱教学班"]').setValue('92')
    await flushPromises()
    await screen.get('button[aria-label="关闭班级视角"]').trigger('click')
    await click('带入备课')
    expect(router.currentRoute.value.query.classId).toBe('92')
  } finally {
    screen.unmount()
  }
})
