import { selectField } from './selectField'
import { mount, flushPromises } from '@vue/test-utils'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import ElementPlus from 'element-plus'
import { createRouter, createMemoryHistory, RouterView } from 'vue-router'
import Graph from '../../src/teaching/views/TeacherKnowledgeGraphView.vue'
import Studio from '../../src/teaching/views/TeachingStudio.vue'
import { COURSE_NAME } from '../../src/teaching/course'
import { fresh } from '../../src/teaching/studio/lesson'
import { example } from './graphExample'
import courseSample from './courseSample.json'
import { sampleAdditions } from './sampleAdditions'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))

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
})
afterEach(() => {
  vi.unstubAllGlobals()
  document.body.replaceChildren()
  localStorage.clear()
})

async function openWorkspace(url = '/', isEmpty = false, data = example, realTransitions = false) {
  const room = { id: 91, className: '实训二班', status: 'OPEN' }
  const third = fresh()
  Object.assign(third.draft, { title: '已有设计', graphVersion: 3, knowledgeNodeIds: [9, 1] })
  const responses: Record<string, unknown> = {
    '/api/knowledge/courses': [
      { ...room, courseName: COURSE_NAME, classes: [room, { ...room, id: 92, className: '实训三班' }] },
    ],
    '/api/classes/91': {
      courseInfo: {
        catalogNodes: [
          { id: 1, title: 'Python 基础' },
          { id: 2, title: '数据处理与分析' },
        ],
      },
    },
    '/api/knowledge/graph': isEmpty ? { ...data, nodes: [], edges: [] } : data,
    '/api/knowledge/v1/python-template': data,
    '/api/resources/v1/editions': [],
    '/api/classes/91/studio/v1/91': { revision: 0, mode: 'OFF', preference: '', content: {} },
    '/api/classes/91/studio/v1/92': { revision: 2, mode: 'OFF', preference: '', content: third },
  }
  api.get.mockImplementation(async (path: string) => ({ data: responses[path] ?? { records: [] } }))
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: Graph },
      { path: '/teacher/studio', component: Studio },
    ],
  })
  await router.push(url)
  const wrapper = mount(RouterView, {
    global: { plugins: [ElementPlus, router], stubs: realTransitions ? { transition: false } : {} },
    attachTo: document.body,
  })
  await flushPromises()
  async function click(label: string) {
    const button = Array.from(document.querySelectorAll('button')).find(
      (el) => el.textContent?.trim() === label,
    )
    expect(button, label).toBeDefined()
    button!.click()
    await flushPromises()
  }
  return { wrapper, router, click }
}

it('opens the join prediction at a confirmed topic and returns to the same graph without persisting', async () => {
  const { wrapper, click } = await openWorkspace('/', false, example, true)
  try {
    await click('反例试讲')
    const stage = () => document.querySelector('[aria-label="核对连接策略"]')
    await vi.waitFor(() => expect(stage()).toBeTruthy())
    expect(stage()!.textContent).not.toContain('L1 × R1')
    stage()!.closest('.el-dialog')!.querySelector<HTMLButtonElement>('.el-dialog__headerbtn')!.click()
    await vi.waitFor(() => expect(stage()).toBeNull())
    expect(wrapper.get('.point.current').text()).toContain('多键连接')
    expect(api.put).not.toHaveBeenCalled()
    expect(api.post).not.toHaveBeenCalled()
  } finally {
    wrapper.unmount()
  }
})

it('moves points with the keyboard, undoes the move and narrows the view to real neighbors', async () => {
  const { wrapper, click } = await openWorkspace()
  try {
    const current = wrapper.get('.point.current')
    expect(current.text()).toContain('多键连接')
    const before = current.attributes('style')
    await current.trigger('keydown', { key: 'ArrowRight', shiftKey: true })
    expect(current.attributes('style')).not.toBe(before)
    await wrapper.get('button[title="撤销位置调整"]').trigger('click')
    expect(current.attributes('style')).toBe(before)
    await wrapper.get('button[title="点击定位所选知识点"]').trigger('click')
    await wrapper.get('.plane').trigger('click', { clientX: 206, clientY: 141 })
    expect(current.attributes('style')).toContain('206px')
    await wrapper.get('button[title="撤销位置调整"]').trigger('click')
    expect(current.attributes('style')).toBe(before)
    await click('查看邻域')
    expect(wrapper.findAll('.point')).toHaveLength(6)
    await click('两步内')
    expect(wrapper.findAll('.point').length).toBeGreaterThan(6)
  } finally {
    wrapper.unmount()
  }
})

it('同一知识点的三步范围可逐层阅读、搜索、切回完整图及重新定中心', async () => {
  const { wrapper, click } = await openWorkspace('/?nodeId=1&view=panorama', false, courseSample)
  try {
    await click('局部探索')
    await click('三步内')
    expect(wrapper.get('.nearby b').text()).toBe('变量与类型')
    expect(wrapper.get('.range-size').text()).toBe('104 个点 · 264 条关系')
    expect(wrapper.findAll('.stops').map(column => column.findAll('button').length)).toEqual([11, 44, 48])
    expect(wrapper.find('.graph-surface').exists()).toBe(false)
    const target = wrapper.findAll('.stops')[2]!.findAll('button')[2]!
    await target.trigger('click')
    expect(wrapper.get('.destination').text()).toBe(target.text())
    expect(wrapper.findAll('.edge[aria-label]')).toHaveLength(3)
    expect(wrapper.findAll('.stops .along')).toHaveLength(3)
    await click('完整连线')
    expect(wrapper.findAll('.point')).toHaveLength(104)
    await click('分层查看')
    expect(wrapper.get('.destination').text()).toBe(target.text())
    await click('两步内')
    expect(wrapper.find('.destination').exists()).toBe(false)
    const search = wrapper.get('input[aria-label="搜索知识点"]')
    await search.setValue('列表与字典')
    await search.trigger('keydown', { key: 'Enter' })
    expect(wrapper.get('.destination').text()).toBe('列表与字典')
    await click('以所选为中心')
    expect(wrapper.get('.nearby b').text()).toBe('列表与字典')
    expect(wrapper.get('.distances [aria-pressed="true"]').text()).toBe('直接相连')
    expect(api.put).not.toHaveBeenCalled()
    expect(api.post).not.toHaveBeenCalled()
  } finally {
    wrapper.unmount()
  }
})

it('leaves example nodes out of the course, parent options and class transfer', async () => {
  const { wrapper, click } = await openWorkspace('/', true)
  try {
    expect(wrapper.text()).toContain('尚未写入课程')
    expect(wrapper.text()).not.toContain('带入备课')
    await click('新增知识点')
    const form = document.querySelector('[role="dialog"]')
    expect(form?.textContent).toContain('知识点名称')
    expect(form?.textContent).not.toContain('上级知识点')
    expect(api.post).not.toHaveBeenCalled()
  } finally {
    wrapper.unmount()
  }
})

it('takes the full prerequisite set to a chosen class, preserves existing choices and waits for save', async () => {
  const { wrapper, click, router } = await openWorkspace()
  try {
    const search = wrapper.get('input[type="search"]')
    await search.setValue('PY11')
    await search.trigger('keydown', { key: 'Enter' })
    expect(wrapper.get('.point.current').text()).toContain('告警分析')
    await click('先修路径')
    expect(wrapper.findAll('.steps button')).toHaveLength(6)
    await click('整条带入备课')
    const target = document.querySelector<HTMLInputElement>('[role=combobox][aria-label="选择备课班级"]')!
    target.closest<HTMLElement>('.el-select__wrapper')!.click()
    await flushPromises()
    const list = document.getElementById(target.getAttribute('aria-controls')!)!
    const options = list.querySelectorAll<HTMLElement>('[role=option]')
    expect(options).toHaveLength(2)
    expect(options[1].textContent).toContain('#92')
    options[1].click()
    await flushPromises()
    await click('追加知识点')
    expect(wrapper.text()).toContain('实训三班')
    expect(wrapper.text()).toContain('尚未保存')
    expect(api.put).not.toHaveBeenCalled()
    expect(router.currentRoute.value.query).toEqual({})
    api.put.mockResolvedValueOnce({ data: { revision: 3 } })
    await click('保存本班记录')
    expect(api.put).toHaveBeenCalledWith(
      '/api/classes/91/studio/v1/92',
      expect.objectContaining({ revision: 2 }),
    )
    const ids = api.put.mock.calls[0][1].content.draft.knowledgeNodeIds
    expect(ids.slice(0, 2)).toEqual([9, 1])
    expect([...ids].sort((a, b) => a - b)).toEqual([1, 2, 3, 4, 7, 9, 11])
  } finally {
    wrapper.unmount()
  }
})

it('lets the teacher narrow a chapter before appending without changing saved topics', async () => {
  const { wrapper, click, router } = await openWorkspace('/teacher/studio?map=91&v=3&classId=92&topics=1,2,7')
  try {
    const boxes = () => document.querySelectorAll<HTMLInputElement>('.topic-choice input[type=checkbox]')
    expect(boxes()).toHaveLength(3)
    await click('清空选择')
    await click('追加知识点')
    expect(document.querySelector('.topic-choice [role=alert]')?.textContent).toContain('至少选择')
    boxes()[1].click()
    await flushPromises()
    await click('追加知识点')
    expect(router.currentRoute.value.query).toEqual({ classId: '92' })
    expect(api.put).not.toHaveBeenCalled()
    api.put.mockResolvedValueOnce({ data: { revision: 3 } })
    await click('保存本班记录')
    expect(api.put.mock.calls[0][1].content.draft.knowledgeNodeIds).toEqual([9, 1, 2])
  } finally {
    wrapper.unmount()
  }
})

it('rejects stale transfers before displaying class selection', async () => {
  const { wrapper, router } = await openWorkspace('/teacher/studio?map=91&v=1&topics=7&tab=keep')
  try {
    expect(document.querySelector('[role=combobox][aria-label="选择备课班级"]')).toBeNull()
    expect(router.currentRoute.value.query).toEqual({ tab: 'keep' })
    expect(wrapper.text()).not.toContain('尚未保存')
    expect(api.put).not.toHaveBeenCalled()
  } finally {
    wrapper.unmount()
  }
})

it('lets the teacher opt in to a spelling suggestion and then locate a Python operation without sending a query', async () => {
  const { wrapper } = await openWorkspace()
  try {
    const input = wrapper.get('input[aria-label="搜索知识点"]')
    await input.setValue('gruopby')
    expect(wrapper.get('.results').text()).toContain('groupby')
    expect(wrapper.get('.point.current').text()).toContain('多键连接')
    await input.trigger('keydown', { key: 'Enter' })
    expect(wrapper.get('.results').text()).toContain('分组聚合')
    expect(wrapper.get('.results').text()).toContain('课程术语')
    await input.trigger('keydown', { key: 'Enter' })
    await flushPromises()
    expect(wrapper.get('.point.current').text()).toContain('分组聚合')
    expect(wrapper.find('.results').exists()).toBe(false)
    await input.setValue('KeyError')
    expect(wrapper.get('.results').text()).toContain('排查线索')
    await input.trigger('keydown', { key: 'ArrowDown' })
    expect(input.attributes('aria-activedescendant')).toBe('graph-hit-1')
    await input.trigger('keydown', { key: 'Escape' })
    expect(wrapper.find('.results').exists()).toBe(false)
  } finally {
    wrapper.unmount()
  }
})

it('keeps the course panorama, selected concept, question and path synchronized without writes', async () => {
  const { wrapper, click } = await openWorkspace('/', false, courseSample)
  try {
    expect(wrapper.findAll('.hub')).toHaveLength(14)
    expect(wrapper.findAll('.leaf')).toHaveLength(112)
    expect(wrapper.findAll('.leaf b, .hub b')).toHaveLength(126)
    await wrapper.get('[aria-label="定位多键连接"]').trigger('click')
    expect(wrapper.get('.leaf.lit').text()).toContain('多键连接')
    expect(wrapper.findAll('.near').length).toBeGreaterThan(1)
    expect(wrapper.get('.subject').text()).toContain('多键连接')
    await click('进入主题')
    expect(wrapper.findAll('.point')).toHaveLength(9)
    expect(wrapper.get('.point.current').text()).toContain('多键连接')
    expect(wrapper.get('[aria-label="备课提示"]').text()).toContain('预测练习')
    await click('全课图谱')
    const search = wrapper.get('input[aria-label="搜索知识点"]')
    await search.setValue('学 merge 前先讲什么')
    await search.trigger('keydown', { key: 'Enter' })
    await vi.waitFor(() => expect(document.querySelector('[aria-label="选择 多键连接 PY07"]')).toBeTruthy())
    document.querySelector<HTMLButtonElement>('[aria-label="选择 多键连接 PY07"]')!.click()
    await flushPromises()
    await click('查看先修路径')
    expect(wrapper.get('.steps [aria-current="step"]').text()).toContain('多键连接')
    expect(wrapper.findAll('.steps button').length).toBeGreaterThan(5)
    expect(api.post).not.toHaveBeenCalled()
    expect(api.put).not.toHaveBeenCalled()
  } finally {
    wrapper.unmount()
  }
})

it('opens a linked unit on the continuous map when explicitly requested', async () => {
  const url = '/?courseId=91&view=panorama&node=' + encodeURIComponent('机器学习与预测')
  const { wrapper } = await openWorkspace(url, false, courseSample)
  try {
    expect(wrapper.get('.hub.chosen').text()).toContain('单元 13 · 8 个知识点')
    expect(wrapper.text()).toContain('14 个单元、112 个知识点')
    expect(wrapper.findAll('.leaf.near i.numbered')).toHaveLength(8)
  } finally {
    wrapper.unmount()
  }
})

it('jumps from the unit directory to the ordered AI lessons and a worked example without writing', async () => {
  const { wrapper } = await openWorkspace('/', false, courseSample)
  try {
    const menu = selectField(wrapper, '跳转到单元')
    expect(menu.labels).toHaveLength(14)
    const id = courseSample.nodes.find(n => n.nodeCode === 'PU14')!.id
    await menu.choose(id)
    await flushPromises()
    expect(wrapper.get('.hub.chosen').text()).toContain('单元 14 · 8 个知识点')
    expect(wrapper.findAll('.leaf.near i.numbered')).toHaveLength(8)
    const rag = wrapper.get('[aria-label="定位检索增强生成 RAG"]')
    expect(rag.get('i').text()).toBe('6')
    await rag.trigger('click')
    expect(wrapper.get('.directory').text()).toContain('大模型与检索问答')
    expect(wrapper.findAll('.leaf i.numbered')).toHaveLength(0)
    expect(wrapper.get('.hub.near').text()).toContain('单元 14')
    expect(wrapper.get('[aria-label="备课提示"]').text()).toContain('检索没命中')
    await wrapper.get('.stage').trigger('click')
    expect(wrapper.findAll('.near')).toHaveLength(0)
    expect(api.post).not.toHaveBeenCalled()
  } finally {
    wrapper.unmount()
  }
})

it('previews the full course on an empty graph and does not transfer synthetic points', async () => {
  const { wrapper } = await openWorkspace('/', true, courseSample)
  try {
    expect(api.get).toHaveBeenCalledWith(
      '/api/knowledge/v1/python-template',
      expect.objectContaining({
        params: { courseId: 91, scope: 'course' },
      }),
    )
    expect(wrapper.findAll('.hub')).toHaveLength(14)
    await wrapper.get('[aria-label="定位多键连接"]').trigger('click')
    expect(wrapper.text()).not.toContain('带入备课')
    expect(wrapper.text()).not.toContain('补齐图谱')
    expect(api.post).not.toHaveBeenCalled()
  } finally {
    wrapper.unmount()
  }
})

it('offers the two AI units without selecting the rest of the course or auto-confirming', async () => {
  const { wrapper, click } = await openWorkspace()
  const preview = '/api/knowledge/v1/python-template/preview-additions'
  api.post.mockImplementation(async (_url: string, data: { codes: string[] }) =>
    ({ data: sampleAdditions(example, courseSample, data.codes) }))
  try {
    await click('补齐图谱')
    await vi.waitFor(() => expect(document.body.textContent).toContain('选中 AI 专题（18）'))
    await click('选中 AI 专题（18）')
    await click('核对变更')
    expect(document.body.textContent).toContain('将新增 2 个单元、16 个知识点')
    const ai = courseSample.nodes.filter(n => n.nodeCode.startsWith('AI') || ['PU13', 'PU14'].includes(n.nodeCode))
    expect(api.post).toHaveBeenLastCalledWith(preview,
      { courseId: 91, expectedVersion: 3, codes: ai.map(n => n.nodeCode) }, expect.anything())
    expect(api.post.mock.calls.map(c => c[0])).toEqual([preview, preview])
  } finally {
    wrapper.unmount()
  }
})

it('compares a lesson with the course, shows required parents and confirms only explicitly selected codes', async () => {
  const { wrapper, click } = await openWorkspace()
  const preview = '/api/knowledge/v1/python-template/preview-additions'
  const confirm = '/api/knowledge/v1/python-template/confirm-additions'
  api.post.mockImplementation(async (url: string, data: { codes: string[] }) => {
    if (url === preview) return { data: sampleAdditions(example, courseSample, data.codes) }
    throw new Error('图谱已更新')
  })
  try {
    await click('补齐图谱')
    await vi.waitFor(() => expect(document.querySelector('input[aria-label="解释器与脚本"]')).toBeTruthy())
    document.querySelector<HTMLInputElement>('input[aria-label="解释器与脚本"]')!.click()
    await flushPromises()
    await click('核对变更')
    expect(document.body.textContent).toContain('含必要上级 Python 与运行环境')
    expect(api.post.mock.calls.map((c) => c[0])).toEqual([preview, preview])
    await click('确认补齐')
    expect(api.post).toHaveBeenLastCalledWith(
      confirm,
      { courseId: 91, expectedVersion: 3, codes: ['PY13'], fingerprint: 'read-only-sample' },
      expect.anything(),
    )
    expect(document.body.textContent).toContain('图谱已更新')
    expect(wrapper.findAll('.point')).toHaveLength(12)
  } finally {
    wrapper.unmount()
    api.post.mockReset()
  }
})

it('plays downstream and upstream layers and keeps branch selection read-only', async () => {
  const { wrapper, click } = await openWorkspace('/', false, courseSample)
  try {
    const first = wrapper.get('.leaf[tabindex="0"]')
    await first.trigger('keydown', { key: 'ArrowRight' })
    expect(document.activeElement?.classList.contains('leaf')).toBe(true)
    expect(wrapper.findAll('.leaf[tabindex="0"]')).toHaveLength(1)
    await click('推演影响')
    expect(wrapper.get('.player').text()).toContain('后续 43 点')
    expect(wrapper.get('[aria-label="推演层数"]').attributes('max')).toBe('6')
    await click('结束推演')
    await wrapper.get('[aria-label="定位多键连接"]').trigger('click')
    await click('推演影响')
    expect(wrapper.get('.player').text()).toContain('后续 5 点')
    await click('回溯先修')
    expect(wrapper.get('.player').text()).toContain('先修 13 点')
    await wrapper.get('[aria-label="推演层数"]').setValue('2')
    expect(wrapper.get('.controls b').text()).toMatch(/^2 /)
    await wrapper.get('.examples button').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('课堂推演')
    expect(api.post).not.toHaveBeenCalled()
    expect(api.put).not.toHaveBeenCalled()
  } finally {
    wrapper.unmount()
  }
})
it('compares two routes from a shared prerequisite and restores the whole closure on a small graph', async () => {
  const { wrapper, click } = await openWorkspace('/?courseId=91&classId=91&v=3&nodeId=7')
  try {
    await click('回溯先修')
    expect(wrapper.find('.backwards').exists()).toBe(true)
    expect(wrapper.get('[aria-label="推演层数"]').attributes('max')).toBe('2')
    expect(selectField(wrapper, '本层知识点').labels.join(' ')).toContain('文件读取')
    await wrapper.get('[aria-label="推演层数"]').setValue('2')
    expect(selectField(wrapper, '本层知识点').labels.join(' ')).toContain('变量与类型')
    await selectField(wrapper, '本层知识点').choose(1)
    await flushPromises()
    const steps = () => wrapper.findAll('.steps button').map(n => n.text().split(' · ')[1])
    expect(steps()).toEqual(['变量与类型','文件读取','多键连接'])
    await selectField(wrapper, '变量与类型之后的先修分支').choose(4)
    expect(steps()).toEqual(['变量与类型','数据框','多键连接'])
    expect(wrapper.get('.itinerary').text()).toContain('另有 2 个先修点')
    expect(wrapper.get('.itinerary').text()).toContain('文件读取')
    await click('查看全部先修')
    expect(steps()).toHaveLength(5)
    expect(wrapper.find('[aria-label="变量与类型之后的先修分支"]').exists()).toBe(false)
    expect(api.post).not.toHaveBeenCalled()
    expect(api.put).not.toHaveBeenCalled()
  } finally { wrapper.unmount() }
})

it('does not present or transfer a route with an unresolved upstream dependency', async () => {
  const broken = { ...example, edges: [...example.edges,
    { ...example.edges[0], id: 95, sourceNodeId: 1234, targetNodeId: 3 }] }
  const { wrapper, click } = await openWorkspace('/?nodeId=7', false, broken)
  try {
    await click('先修路径')
    expect(wrapper.get('.itinerary').text()).toContain('先修点缺失')
    expect(wrapper.get('.itinerary').text()).not.toContain('整条带入备课')
    expect(wrapper.get('.itinerary').text()).not.toContain('课堂推演')
    expect(api.post).not.toHaveBeenCalled()
  } finally { wrapper.unmount() }
})

it('also traces a small legacy graph without requiring a course upgrade', async () => {
  const { wrapper, click } = await openWorkspace()
  try {
    await click('推演影响')
    expect(wrapper.findAll('.point.reached')).toHaveLength(2)
    await click('结束推演')
    expect(wrapper.findAll('.reached')).toHaveLength(0)
    expect(api.post).not.toHaveBeenCalled()
  } finally {
    wrapper.unmount()
  }
})
it.each(['courseId=900&v=3', 'courseId=91&v=1'])('does not open a stale node by id for %s', async (query) => {
  const { wrapper } = await openWorkspace('/?nodeId=7&' + query, false, courseSample)
  try {
    expect(wrapper.findAll('.hub')).toHaveLength(14)
    expect(document.body.textContent).toContain('原链接与当前课程或图谱版本不符')
  } finally {
    wrapper.unmount()
  }
})

it('switches between network and card positions without losing selection, edits or motion controls', async () => {
  const { wrapper, click } = await openWorkspace()
  try {
    expect(wrapper.findAll('.stars .point')).toHaveLength(12)
    const active = wrapper.get('.point.current')
    const before = active.attributes('style')
    expect(wrapper.findAll('.signal').length).toBeGreaterThan(0)
    await active.trigger('keydown', { key: 'ArrowRight', shiftKey: true })
    const moved = active.attributes('style')
    expect(moved).not.toBe(before)
    await click('卡片')
    expect(wrapper.find('.stars').exists()).toBe(false)
    expect(wrapper.get('.point.current').text()).toContain('多键连接')
    expect(wrapper.get('.point.current').attributes('style')).not.toBe(moved)
    await click('关系网')
    expect(wrapper.get('.point.current').attributes('style')).toBe(moved)
    await wrapper.get('[aria-label="深色画布"]').trigger('click')
    expect(wrapper.find('.stars.night').exists()).toBe(true)
    await wrapper.get('[aria-label="关闭动效"]').trigger('click')
    expect(wrapper.find('.signal').exists()).toBe(false)
    expect(wrapper.findAll('path.hit')).toHaveLength(example.edges.length)
    await wrapper.get('[aria-label="开启动效"]').trigger('click')
    const first = wrapper.get('.signal').element
    await click('重播先修路径')
    expect(wrapper.get('.signal').element).not.toBe(first)
  } finally {
    wrapper.unmount()
  }
})
