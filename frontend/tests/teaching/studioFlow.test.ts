import { it, expect, vi, afterEach, beforeEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import ElementPlus, { ElMessage, ElMessageBox, ElSelect } from 'element-plus'
import { fresh, attachments } from '../../src/teaching/studio/lesson'
import {
  conceptFinder,
  lessonMaterials,
  retestPriority,
  lessonReview,
} from '../../src/teaching/studio/design/lessonFlow'
import { materialSelection, roomFiles } from '../../src/teaching/studio/design/materialRequest'
import Studio from '../../src/teaching/views/TeachingStudio.vue'
import LessonDesigner from '../../src/teaching/studio/LessonDesigner.vue'
import { COURSE_NAME } from '../../src/teaching/course'
import type { CourseResource } from '../../src/teaching/api/resources'
import graph from './courseSample.json'
import { management } from './managementFixtures'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
const query = { map: '91', classId: '92', v: '3', topics: '7,4', materials: '11,14' }
const course = { id: 91, courseName: COURSE_NAME, classes: management.rooms }
function sample() {
  const book = fresh()
  Object.assign(book.draft, {
    title: '双表配对',
    graphVersion: 3,
    knowledgeNodeIds: [7],
    goal: '解释双键',
    probes: '保留原追问',
  })
  book.observations.push({
    id: 'a',
    task: book.draft.title,
    topic: '多键连接',
    alias: '练习者',
    facts: '原观察',
    help: '无',
    date: '',
    levels: ['已展示', '已展示', '需练习', '待核实', '待核实'],
  })
  book.practice.retests.push({
    source: 'a',
    variant: '换一组输入',
    evidence: '复测依据',
    outcome: '独立需练习',
    date: '',
    due: '',
  })
  return book
}
let book = sample()
let preference = ''
let revoked = false
beforeEach(() => {
  book = sample()
  preference = ''
  revoked = false
  api.get.mockImplementation(async (url: string) => {
    if (url.endsWith('/courses')) return { data: [course] }
    if (url.endsWith('/graph')) return { data: graph }
    if (url.endsWith('/studio/v1/92'))
      return { data: { content: book, mode: preference ? 'LONG' : 'OFF', revision: 1, preference } }
    if (url.endsWith('/editions') && revoked)
      return { data: management.resources.map((f) => ({ ...f.edition, draft: true })) }
    return { data: management.data[url as keyof typeof management.data] ?? { records: [] } }
  })
})
afterEach(() => {
  vi.restoreAllMocks()
  vi.clearAllMocks()
  ElMessage.closeAll()
  document.body.replaceChildren()
})

it('uses Python operations, exact names and named attachment links as hints without inferring duplicate titles', () => {
  const nodes = graph.nodes
  const find = conceptFinder(nodes)
  const { draft } = fresh()
  draft.statement = 'df.groupby("x").size()'
  expect(find(draft, []).map((x) => x.node.nodeName)).toContain('分组聚合')
  draft.title = '比较多键连接与表连接'
  expect(find(draft, [])[0].rank).toBeGreaterThan(80)
  expect(draft.knowledgeNodeIds).toEqual([])
  const duplicate = conceptFinder([...nodes, { ...nodes.find((n) => n.id === 7)!, id: 333 }])
  expect(duplicate(draft, []).map((r) => r.node.nodeName)).not.toContain('多键连接')
  draft.title = draft.statement = ''
  expect(find(draft, [{ knowledgeNodeIdsJson: '[7]' } as CourseResource])[0].node.id).toBe(7)
})

it('prefers a unique filename to marginal coverage, never repeats covered topics or proposes an ambiguous filename', async () => {
  const { files } = await roomFiles(91, 92)
  const d = book.draft
  d.knowledgeNodeIds = [4, 7]
  d.statement = '查看 环境搭建.md'
  const flags = attachments(d.statement, [])
  expect(lessonMaterials(files, d, flags).candidate?.id).toBe(12)
  expect(
    lessonMaterials([...files, { ...files.find((f) => f.id === 12)!, id: 888 }], d, flags).candidate?.id,
  ).toBe(14)
  d.resourceIds = [14]
  expect(lessonMaterials(files, d, []).candidate).toBeUndefined()
  expect(lessonMaterials(files, d, []).covered).toEqual(new Set([4, 7]))
  d.resourceIds = [11]
  d.type = 'VIDEO'
  expect(lessonMaterials(files, d, []).candidate?.id).toBe(14)
})

it('requires actual independent evidence, a unique task and a confirmed topic. Prompts exclude identities and raw notes', () => {
  const selected = graph.nodes.filter((n) => n.id === 7)
  const result = () => retestPriority(book, graph.nodes, selected)
  expect(result()).toMatchObject({ need: 1, verified: 1, weak: { name: '边界测试' } })
  expect(JSON.stringify(result())).not.toMatch(/练习者|原观察|复测依据/)
  book.designs.push({ ...book.draft })
  expect(result()).toBeUndefined()
  book.designs = []
  book.practice.retests[0].evidence = ''
  expect(result()).toBeUndefined()
  book.practice.retests[0].evidence = '新证据'
  book.practice.retests[0].outcome = '独立通过'
  expect(result()).toMatchObject({ need: 0, prompt: '' })
  book.observations[0].task = '其他课次'
  expect(result()).toBeUndefined()
})

it('checks room scope, all IDs, direct links, stale versions and limits before forming a single draft patch', async () => {
  const catalog = await roomFiles(91, 92)
  expect(catalog.files.map((f) => f.id)).not.toContain(16)
  expect(catalog.files.map((f) => f.id)).not.toContain(15)
  const ctx = { classId: 92, courseId: 91, version: 3, nodes: graph.nodes, draft: book.draft, catalog }
  expect(materialSelection(query, ctx).patch).toEqual({ knowledgeNodeIds: [7, 4], resourceIds: [11, 14] })
  for (const problem of [
    { classId: '91' },
    { map: '90' },
    { v: '2' },
    { topics: '999' },
    { materials: '11,15' },
    { materials: '16' },
    { materials: '12' },
    { materials: '11,11' },
    { topics: '7,,4' },
    { materials: ['11'] },
    { review: '92.1.10.00' },
  ]) {
    expect(() => materialSelection({ ...query, ...problem }, ctx)).toThrow()
  }
  expect(book.draft.resourceIds).toEqual([])
  expect(book.draft.knowledgeNodeIds).toEqual([7])
})

it('previews new and existing selections together without changing the draft on cancel', async () => {
  book.draft.resourceIds = [11]
  const confirm = vi.spyOn(ElMessageBox, 'confirm').mockRejectedValue('cancel')
  const { view, current } = await page(query)
  try {
    const preview = JSON.stringify(confirm.mock.calls[0]?.[0])
    expect(preview).toContain('已有知识点')
    expect(preview).toContain('已有附件')
    expect(preview).toContain('新增知识点')
    expect(preview).toContain('新增附件')
    expect(current().resourceIds).toEqual([11])
    expect(api.put).not.toHaveBeenCalled()
  } finally { view.unmount() }
})

it('skips a redundant approval when all topics and attachments are already present', async () => {
  const catalog = await roomFiles(91, 92)
  const ctx = { classId: 92, courseId: 91, version: 3, nodes: graph.nodes, draft: book.draft, catalog }
  const first = materialSelection(query, ctx)
  Object.assign(book.draft, first.patch)
  expect(materialSelection(query, ctx).patch).toEqual(first.patch)
  const confirm = vi.spyOn(ElMessageBox, 'confirm').mockRejectedValue('cancel')
  const info = vi.spyOn(ElMessage, 'info')
  const { view, current } = await page(query)
  try {
    expect(confirm).not.toHaveBeenCalled()
    expect(info).toHaveBeenCalledWith(expect.stringContaining('都已在本班草稿中'))
    expect(current().knowledgeNodeIds).toEqual([7, 4])
    expect(view.text()).toContain('已同步')
    expect(current().resourceIds).toEqual([11, 14])
    expect(api.put).not.toHaveBeenCalled()
  } finally {
    view.unmount()
  }
})

async function page(params: Record<string, string>) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/teacher/studio', component: Studio },
      { path: '/:all(.*)*', component: { template: '<div />' } },
    ],
  })
  await router.push({ path: '/teacher/studio', query: params })
  const view = mount(RouterView, { attachTo: document.body, global: { plugins: [router, ElementPlus] } })
  await flushPromises()
  const current = () => view.getComponent(LessonDesigner).props('modelValue')
  const click = async (label: string) => {
    const button = view.findAll('button').find((b) => b.text().includes(label))
    expect(button, label).toBeDefined()
    await button!.trigger('click')
    await flushPromises()
  }
  return { router, view, current, click }
}

it.each(['accept', 'cancel', 'revoked'])(
  'rechecks material scope after the teacher decision and clears the handoff URL (%s)',
  async (mode) => {
    vi.spyOn(ElMessageBox, 'confirm').mockImplementation(async () => {
      if (mode === 'cancel') throw Error('cancel')
      if (mode === 'revoked') revoked = true
      return 'confirm' as const
    })
    const { view, router, current } = await page(query)
    try {
      await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual({ classId: '92' }))
      expect(ElMessageBox.confirm).toHaveBeenCalledTimes(1)
      expect(current().resourceIds).toEqual(mode === 'accept' ? [11, 14] : [])
      expect(current().knowledgeNodeIds).toEqual(mode === 'accept' ? [7, 4] : [7])
      expect(current().probes).toEqual('保留原追问')
    } finally {
      view.unmount()
    }
  },
)

it('refreshes the catalog without reloading the book and lets the teacher retire one revoked source', async () => {
  book.draft.resourceIds = [11, 14]
  book.draft.probes = '【本地追问 · 多键连接】原件 · 第 2 版 · 第1页 · 资料 #11\n引文 · 请核对线路和日期\n追问 · 举例。'
  book.draft.citations = [{ resourceId: 11, revision: 2, version: 1, nodeId: 7, fragmentNumber: 1, quote: '请核对线路和日期' }]
  const { view, current, click } = await page({ classId: '92' })
  try {
    current().probes = current().probes.replace('第 2 版','第 3 版')
    await flushPromises()
    expect(view.text()).toContain('引文或版次已修改')
    current().probes = current().probes.replace('第 3 版','第 2 版') + '\n教师另写的内容'
    revoked = true
    await click('刷新资料和图谱')
    expect(view.text()).toContain('本班不可见')
    expect(api.get.mock.calls.filter(([url]) => url.endsWith('/studio/v1/92'))).toHaveLength(1)
    expect(current().probes).toContain('教师另写的内容')
    const confirm = vi.spyOn(ElMessageBox, 'confirm').mockRejectedValueOnce('cancel').mockResolvedValueOnce('confirm')
    await click('转为教师笔记')
    expect(current().citations).toHaveLength(1)
    await click('转为教师笔记')
    expect(confirm).toHaveBeenCalledTimes(2)
    expect(current()).not.toHaveProperty('citations')
    expect(current().probes).toContain('摘录 · 请核对线路和日期\n追问 · 举例。\n教师另写的内容')
    expect(current().resourceIds).toEqual([11, 14])
    await click('移除此附件')
    expect(current().resourceIds).toEqual([14])
    expect(api.put).not.toHaveBeenCalled()
  } finally {
    view.unmount()
  }
})

it('reacts to the teacher decision in the actual notebook, allows safe undo and opens the right classroom data', async () => {
  const { view, current, click } = await page({ classId: '92' })
  try {
    const flow = () => view.get('.lesson-flow')
    expect(flow().text()).toContain('边界测试')
    await flow().get('summary').trigger('click')
    await click('追加至教师追问')
    expect(current().probes).toContain('保留原追问')
    expect(current().probes).toContain('多键连接 · 边界测试')
    expect(current().statement).toBe('')
    expect(flow().text()).toContain('加入附件')
    await click('已追加到教师追问')
    expect(current().probes).toBe('保留原追问')
    await click('本班资料')
    await click('加入附件')
    expect(current().resourceIds.length).toBe(1)
    await click('独立复测')
    await click('查看复测')
    expect((view.get('textarea[aria-label="新变式"]').element as HTMLTextAreaElement).value).toBe(
      '换一组输入',
    )
    expect(api.post).not.toHaveBeenCalled()
  } finally {
    view.unmount()
  }
})

it('compares the other window with the last save and protects local input when reload is cancelled', async () => {
  const { view, current, click } = await page({ classId: '92' })
  const peer = sample()
  peer.draft.goal = '另一个窗口的目标'
  peer.practice.retests[0].evidence = '复核证据'
  try {
    current().goal = '这里还未保存'
    api.put.mockRejectedValueOnce(Error('另一个窗口已修改此班记录'))
    await click('保存本班记录')
    expect(view.text()).toContain('另一个窗口已修改此班记录')
    api.get.mockResolvedValueOnce({ data: { content: peer, revision: 2 } })
    await click('核对保存版本')
    const comparison = view.get('[aria-label="本班保存版本"]')
    expect(comparison.text()).toContain('两边都改过　教案草稿')
    expect(comparison.text()).toContain('服务端修改　教案草稿、复测记录')
    expect(comparison.text()).toContain('另一个窗口的目标')
    vi.spyOn(ElMessageBox, 'confirm').mockRejectedValueOnce('cancel')
    await click('重新载入已保存版本')
    expect(current().goal).toBe('这里还未保存')
    expect(api.put).toHaveBeenCalledTimes(1)
  } finally {
    view.unmount()
  }
})

it('separates export from saving the notebook, with consent and a write-free retry after export fails', async () => {
  Object.assign(book.draft, {
    statement: '核对配对', startAt: '2026-12-01T10:00:00', dueAt: '2026-12-02T10:00:00',
  })
  const confirm = vi.spyOn(ElMessageBox, 'confirm').mockRejectedValueOnce('cancel').mockResolvedValue('confirm')
  api.put.mockResolvedValue({ data: { revision: 2 } })
  api.post.mockRejectedValue(Error('图谱已更新'))
  const { view, current, click } = await page({ classId: '92' })
  try {
    current().goal = '对照行号'
    const classroom = view.getComponent(LessonDesigner).props('book')!
    classroom.practice.retests[0].evidence = '尚未保存的复核'
    await click('核验并导出')
    expect(confirm.mock.calls[0][0]).toContain('教案草稿、复测记录')
    expect(api.put).not.toHaveBeenCalled()
    expect(api.post).not.toHaveBeenCalled()
    expect(current().goal).toBe('对照行号')
    await click('核验并导出')
    expect(api.put).toHaveBeenCalledTimes(1)
    expect(api.post).toHaveBeenCalledWith('/api/classes/91/studio/v1/92/handoff',
      expect.objectContaining({ revision: 2, goal: '对照行号' }))
    expect(view.text()).toContain('本班修改已保存。设计未能导出')
    classroom.practice.retests[0].evidence = '仅本地更新'
    await click('核验并导出')
    expect(api.put).toHaveBeenCalledTimes(1)
    expect(api.post).toHaveBeenCalledTimes(2)
    expect(api.post.mock.calls[1][1]).not.toHaveProperty('practice')
    expect(view.text()).toContain('尚未保存')
  } finally {
    view.unmount()
    api.post.mockReset()
  }
})

it('keeps both edits when cancelling a retest save and writes the full notebook only after consent', async () => {
  api.put.mockResolvedValue({ data: { revision: 2 } })
  const confirm = vi.spyOn(ElMessageBox, 'confirm').mockRejectedValueOnce('cancel').mockResolvedValue('confirm')
  const { view, current, click } = await page({ classId: '92' })
  try {
    await view.get('[data-focus="goal"] textarea').setValue('还在编辑的教学目标')
    await click('独立复测')
    await click('查看复测')
    const evidence = view.get('textarea[aria-label="变式作答证据"]')
    await evidence.setValue('撤去提示后独立配对')
    const result = view.findAllComponents(ElSelect).find((select) => select.props('ariaLabel') === '复测结果')
    expect(result).toBeDefined()
    result!.vm.$emit('change', '独立通过')
    await flushPromises()
    expect(api.put).not.toHaveBeenCalled()
    expect(confirm).toHaveBeenCalledWith(
      expect.stringMatching(/教案草稿/),
      expect.any(String),
      expect.objectContaining({ confirmButtonText: '全部保存', cancelButtonText: '取消，保留输入' }),
    )
    expect(view.get('.unsaved').text()).toContain('尚未保存')
    expect(current().goal).toBe('还在编辑的教学目标')
    expect((evidence.element as HTMLTextAreaElement).value).toBe('撤去提示后独立配对')
    expect(result!.props('modelValue')).toBe('独立通过')

    await click('保存复测')
    expect(confirm).toHaveBeenCalledTimes(2)
    expect(api.put).toHaveBeenCalledTimes(1)
    expect(api.put).toHaveBeenCalledWith('/api/classes/91/studio/v1/92', {
      revision: 1,
      content: expect.objectContaining({
        draft: expect.objectContaining({ goal: '还在编辑的教学目标' }),
        practice: expect.objectContaining({
          retests: [expect.objectContaining({ evidence: '撤去提示后独立配对', outcome: '独立通过' })],
        }),
      }),
    })
    expect(view.find('.unsaved').exists()).toBe(false)
  } finally {
    view.unmount()
  }
})

it('saves a single retest without prompting and protects unsaved evidence on a different row', async () => {
  book.observations.push({ ...book.observations[0], id: 'b', alias: '同伴' })
  book.practice.retests.push({ ...book.practice.retests[0], source: 'b' })
  api.put.mockResolvedValue({ data: { revision: 2 } })
  const confirm = vi.spyOn(ElMessageBox, 'confirm').mockRejectedValue('cancel')
  const { view, click } = await page({ classId: '92' })
  try {
    await click('独立复测')
    await click('查看复测')
    const [first, second] = view.findAll('textarea[aria-label="变式作答证据"]')
    await first.setValue('已核实')
    await click('保存复测')
    expect(confirm).not.toHaveBeenCalled()
    expect(api.put).toHaveBeenCalledTimes(1)
    await second.setValue('还需核实')
    await click('保存复测')
    expect(confirm.mock.calls[0]?.[0]).toContain('其他复测')
    expect(api.put).toHaveBeenCalledTimes(1)
    expect(view.get('.unsaved').text()).toContain('尚未保存')
    await click('保存本班记录')
    expect(confirm).toHaveBeenCalledTimes(1)
    expect(api.put).toHaveBeenLastCalledWith('/api/classes/91/studio/v1/92', expect.objectContaining({ revision: 2 }))
    expect(view.find('.unsaved').exists()).toBe(false)
  } finally {
    view.unmount()
  }
})

it('ranks task requirements ahead of optional attachments and applies the same handoff limits', () => {
  const selected = graph.nodes.filter((n) => n.id === 7)
  const d = book.draft
  const inspect = () => lessonReview(d, selected, [], 3).map((i) => i.field)
  expect(inspect()).toEqual(['statement', 'time'])
  d.type = 'VIDEO'
  expect(inspect()[0]).toBe('attachments')
  d.graphVersion = 2
  expect(inspect()[0]).toBe('version')
  d.graphVersion = 3
  d.probes = '追'.repeat(16001)
  expect(inspect()).toContain('probes')
})

it('finds a concept as a title is written, moves focus to the next missing field, and guards manual changes', async () => {
  book = fresh()
  const { view, current, click } = await page({ classId: '92' })
  try {
    await view.get('[data-focus="title"] input').setValue('用 groupby 汇总每个班')
    expect(current().knowledgeNodeIds).toEqual([])
    await click('关联分组聚合')
    expect(current().knowledgeNodeIds).toEqual([9])
    expect(view.get('.lesson-flow').text()).toContain('已关联知识点')
    await click('写学习目标')
    expect(document.activeElement).toBe(view.get('[data-focus="goal"] textarea').element)
    current().knowledgeNodeIds.push(4)
    await flushPromises()
    expect(view.get('.lesson-flow').text()).not.toContain('撤销')
    expect(api.post).not.toHaveBeenCalled()
  } finally {
    view.unmount()
  }
})

it('binds an optional preference to the reviewed revision and excludes the private notebook', async () => {
  preference = '先独立预测，再演示'
  const confirm = vi.spyOn(ElMessageBox, 'confirm').mockResolvedValue('confirm')
  api.post.mockResolvedValueOnce({data:'请按来源编号描述这两次连接'})
  const { view, click, current } = await page({ classId:'92' })
  try {
    const checkbox = view.findAll('label').find(item => item.text().includes('带入本班偏好'))!
    await checkbox.get('input').setValue(true)
    await click('AI 拟稿')
    const checked = String(confirm.mock.calls[0][0])
    expect(confirm.mock.calls[0][2]).toMatchObject({ autofocus: false })
    expect(checked).toContain(preference)
    expect(checked).not.toMatch(/原观察|复测依据|练习者|保留原追问/)
    expect(api.post).toHaveBeenCalledWith('/api/classes/91/studio/v1/92/prompts',
      {topic:'多键连接',goal:'解释双键',includeMemory:true,revision:1,graphVersion:3},
      expect.objectContaining({signal:expect.any(AbortSignal)}))
    expect(current().probes).toBe('保留原追问')
    expect(view.text()).toContain('请按来源编号描述这两次连接')
    await checkbox.get('input').setValue(false)
    expect(view.text()).not.toContain('请按来源编号描述这两次连接')
    expect(api.put).not.toHaveBeenCalled()
  } finally { view.unmount() }
})

it('cancels before sending if the goal changed during approval even when restored later', async () => {
  const { view, click, current } = await page({ classId:'92' })
  vi.spyOn(ElMessageBox, 'confirm').mockImplementationOnce(async () => {
    const previous = current().goal
    current().goal = '另一个目标'
    current().goal = previous
    return 'confirm' as const
  })
  api.post.mockResolvedValue({data:'旧目标的拟稿'})
  try {
    await click('AI 拟稿')
    expect(api.post).not.toHaveBeenCalled()
    expect(view.text()).not.toContain('旧目标的拟稿')
    expect(current().probes).toBe('保留原追问')
  } finally { view.unmount(); api.post.mockReset() }
})

it('can remove a plain appended suggestion without changing the original prompts or saving', async () => {
  const { view, current, click } = await page({ classId:'92' })
  try {
    await click('生成分层追问')
    await click('追加到追问')
    expect(current().probes.length).toBeGreaterThan('保留原追问'.length)
    expect(document.activeElement).toBe(view.get('[data-focus="probes"] textarea').element)
    await click('撤销追加')
    expect(document.activeElement).toBe(view.get('[data-focus="probes"] textarea').element)
    expect(current().probes).toBe('保留原追问')
    expect(view.text()).not.toContain('撤销追加')
    expect(api.put).not.toHaveBeenCalled()
  } finally { view.unmount() }
})

it('never replaces a later local suggestion with a delayed model response', async () => {
  const { view, current, click } = await page({ classId:'92' })
  vi.spyOn(ElMessageBox, 'confirm').mockResolvedValueOnce('confirm')
  let finish!: (reply: unknown) => void
  api.post.mockImplementationOnce(() => new Promise(done => { finish = done }))
  try {
    await click('AI 拟稿')
    await click('生成分层追问')
    finish({data:'迟到拟稿'})
    await flushPromises()
    expect(api.post.mock.calls[0][2].signal.aborted).toBe(true)
    expect(view.text()).not.toContain('迟到拟稿')
    expect(view.text()).toContain('追加到追问')
    expect(current().probes).toBe('保留原追问')
  } finally { view.unmount() }
})

it('hands a deliberate citation search to the current class without calling the model or modifying private fields', async () => {
  api.post.mockResolvedValue({ data: { matches: [], uncovered: ['多键连接'], modelReady: false } })
  const { view, current, click } = await page({ classId: '92' })
  try {
    await click('本班资料')
    await click('检索引文')
    expect(api.post).toHaveBeenCalledTimes(1)
    expect(api.post).toHaveBeenCalledWith(
      '/api/classes/91/studio/v1/92/evidence-search',
      { graphVersion: 3, knowledgeNodeIds: [7], goal: book.draft.goal },
      expect.anything(),
    )
    expect(current().probes).toBe('保留原追问')
    expect(current().statement).toBe('')
  } finally {
    view.unmount()
  }
})

it('shows a preference field only when a retention period is selected and offers no empty delete', async () => {
  const { view } = await page({ classId: '92', tool: 'preferences' })
  try {
    const dialog = view.get('.studio-preferences')
    expect(dialog.text()).not.toContain('删除偏好')
    expect(dialog.find('textarea').exists()).toBe(false)
    await dialog.findAll('input[type=radio]')[1]!.setValue()
    const update = dialog.get('.preference-actions .el-button--primary')
    expect(update.attributes('disabled')).toBeDefined()
    await dialog.get('textarea').setValue('先给出反例')
    expect(update.attributes('disabled')).toBeUndefined()
    await dialog.get('.preference-actions > div button').trigger('click')
    await flushPromises()
    expect(api.put).not.toHaveBeenCalled()
  } finally { view.unmount() }
})

it('keeps a saved preference after cancellation and asks again before clearing it via the off setting', async () => {
  preference = '先独立预测，再演示'
  const confirm = vi.spyOn(ElMessageBox, 'confirm').mockRejectedValueOnce('cancel').mockResolvedValueOnce('confirm')
  api.put.mockResolvedValueOnce({ data: { revision: 2, mode: 'OFF', preference: '' } })
  const { view } = await page({ classId: '92', tool: 'preferences' })
  try {
    const dialog = view.get('.studio-preferences')
    const remove = dialog.get('.preference-actions .el-button--danger')
    expect(remove.text()).toBe('删除偏好')
    await remove.trigger('click')
    await flushPromises()
    expect(confirm).toHaveBeenCalledTimes(1)
    expect(api.put).not.toHaveBeenCalled()
    expect((dialog.get('textarea').element as HTMLTextAreaElement).value).toBe(preference)
    await dialog.get('input[type=radio]').setValue()
    await dialog.get('.preference-actions .el-button--primary').trigger('click')
    await flushPromises()
    expect(confirm).toHaveBeenCalledTimes(2)
    expect(api.put).toHaveBeenCalledWith(expect.stringMatching(/\/studio\/v1\/92\/memory$/), {
      revision: 1, mode: 'OFF', preference: '',
    })
  } finally { view.unmount() }
})
