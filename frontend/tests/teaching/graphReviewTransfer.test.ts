import { defineComponent, h } from 'vue'
import { mount, flushPromises } from '@vue/test-utils'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { ElMessage, ElMessageBox } from 'element-plus'
import { createRouter, createMemoryHistory, RouterView, type LocationQueryRaw } from 'vue-router'
import { COURSE_NAME } from '../../src/teaching/course'
import { useTeachingStudio } from '../../src/teaching/studio/useTeachingStudio'
import { example } from './graphExample'

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), insight: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
const query = { map: '91', v: '3', topics: '3,4,7', classId: '92', review: '92.1.10.1100' }
const report = {
  courseId: 91,
  classId: 92,
  graphVersion: 3,
  revision: 1,
  partialMaterials: false,
  partialNotebook: false,
  nodes: [{ nodeId: 7, quotes: 1, designs: 1, observed: 2, passed: 1, needsPractice: 1, pending: 0 }],
}
const initial = { graphVersion: 3, knowledgeNodeIds: [7, 11], probes: '保留追问　\n哪些行没有匹配？' }
beforeEach(() => {
  vi.clearAllMocks()
  api.insight.mockResolvedValue({ data: report })
})
function clearDialogs() {
  // jsdom does not run Element Plus' CSS leave transition for the body portal.
  ElMessageBox.close()
  ElMessage.closeAll()
  document.body.replaceChildren()
}
afterEach(() => {
  clearDialogs()
  expect(api.put).not.toHaveBeenCalled()
  expect(api.post).not.toHaveBeenCalled()
})

async function open(extra: LocationQueryRaw = {}, source = initial, graph = example) {
  const room = { id: 91, className: '实训一班', status: 'OPEN' }
  const data: Record<string, unknown> = {
    '/api/knowledge/courses': [
      { ...room, courseName: COURSE_NAME, classes: [room, { ...room, id: 92, className: '实训二班' }] },
    ],
    '/api/classes': { records: [] },
    '/api/resources': { records: [] },
    '/api/resources/v1/editions': [],
    '/api/knowledge/graph': graph,
    '/api/classes/91/studio/v1/92': {
      revision: 1,
      mode: 'OFF',
      preference: '',
      content: { draft: { ...source } },
    },
  }
  api.get.mockImplementation(async (path, options) =>
    path === '/api/knowledge/v1/insights' ? api.insight(options.params) : { data: data[path] },
  )
  let studio!: ReturnType<typeof useTeachingStudio>
  const component = defineComponent({
    setup() {
      studio = useTeachingStudio()
      return () => h('div')
    },
  })
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/teacher/studio', component }],
  })
  await router.push({ path: '/teacher/studio', query: { ...query, ...extra } })
  const screen = mount(RouterView, { global: { plugins: [router] } })
  await flushPromises()
  const done = async () => {
    await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual({ classId: '92' }))
    expect(studio.classId.value).toBe(92)
    expect(studio.busy.value).toBe(false)
  }
  return { screen, studio, done }
}
async function preview() {
  await vi.waitFor(() => expect(document.querySelector('.el-message-box')).toBeTruthy(), { timeout: 2500 })
  const dialog = document.querySelector<HTMLElement>('.el-message-box')!
  const box = dialog.querySelector<HTMLInputElement>('[aria-label="同时追加回讲步骤与教师追问"]')
  const choose = (text: string) =>
    Array.from(dialog.querySelectorAll('button'))
      .find((b) => b.textContent?.trim() === text)!
      .click()
  return { dialog, box, choose }
}

it('recomputes timing and appends only the exact preview when explicitly checked, without publishing', async () => {
  const { screen, studio, done } = await open()
  try {
    const { dialog, box, choose } = await preview()
    expect(dialog.textContent).toContain('#92 实训二班')
    expect(dialog.querySelector('select')).toBeNull()
    const text = dialog.querySelector('pre')!.textContent!
    expect(text).toContain('9 / 10 分钟')
    expect(text).toContain(
      '1. 文件读取 · 0–2 分钟 · 先修\n2. 数据框 · 2–4 分钟 · 先修\n3. 多键连接 · 4–9 分钟 · 复练',
    )
    expect(text).toContain('同一天两条线路都有告警。两次连接各得到几行？')
    expect(text).toContain('增加一条 A 当天的告警')
    expect(dialog.textContent).toContain('已讲先修　变量与类型、列表与字典')
    expect(box!.checked).toBe(false)
    expect(studio.dirty.value).toBe(false)
    box!.click()
    choose('追加到本班设计')
    await done()
    expect(api.insight).toHaveBeenCalledTimes(2)
    expect(api.insight).toHaveBeenLastCalledWith({ courseId: 91, classId: 92, graphVersion: 3 })
    expect(studio.book.value.draft).toMatchObject({
      knowledgeNodeIds: [7, 11, 3, 4],
      probes: initial.probes + '\n\n' + text,
      statement: '',
    })
    expect(studio.dirty.value).toBe(true)
  } finally {
    screen.unmount()
  }
})

it('defaults to knowledge points only', async () => {
  const { screen, studio, done } = await open()
  try {
    const { choose } = await preview()
    choose('追加到本班设计')
    await done()
    expect(studio.book.value.draft).toMatchObject({ knowledgeNodeIds: [7, 11, 3, 4], probes: initial.probes })
  } finally {
    screen.unmount()
  }
})

it('never truncates the original question to fit a review', async () => {
  const long = { ...initial, probes: '旧'.repeat(15999) }
  const { screen, studio, done } = await open({}, long)
  try {
    const { box, dialog, choose } = await preview()
    expect(box).toBeNull()
    expect(dialog.textContent).toContain('超过 16,000 字')
    choose('保持原稿')
    await done()
    expect(studio.book.value.draft).toMatchObject(long)
    expect(studio.dirty.value).toBe(false)
  } finally {
    screen.unmount()
  }
})

it('refuses the entire edit if the teacher leaves the preview open while the notebook changes', async () => {
  const { screen, studio, done } = await open()
  try {
    const { box, choose } = await preview()
    box!.click()
    api.insight.mockResolvedValueOnce({ data: { ...report, revision: 2 } })
    choose('追加到本班设计')
    await done()
    expect(studio.book.value.draft).toMatchObject(initial)
    expect(studio.dirty.value).toBe(false)
  } finally {
    screen.unmount()
  }
})

it.each([
  { topics: '4,3,7' },
  { topics: '3,7' },
  { review: '92.1.10.1111' },
  { review: '92.1.10.110000' },
  { review: '92.1.10.1100.<b>arbitrary</b>' },
  { review: '91.1.10.1100' },
  { review: '92.2.10.1100' },
  { review: '92.1.09.1100' },
  { review: null },
  { review: [query.review, query.review] },
  { v: '4' },
  { map: '99' },
])('rejects malformed or stale input without falling back to ordinary transfer %j', async (extra) => {
  const { screen, studio, done } = await open(extra)
  try {
    await done()
    expect(document.querySelector('.el-message-box')).toBeNull()
    expect(studio.book.value.draft).toMatchObject(initial)
    expect(studio.dirty.value).toBe(false)
  } finally {
    screen.unmount()
  }
})

it('never loads another classroom if the class identifier is missing', async () => {
  const { screen, studio } = await open({ classId: undefined })
  try {
    expect(studio.ready.value).toBe(false)
    expect(studio.classId.value).toBeUndefined()
    expect(studio.error.value).toContain('教学班未开放或不属于本课程')
    expect(api.get.mock.calls.some(([path]) => path.includes('/studio/v1/'))).toBe(false)
    expect(api.insight).not.toHaveBeenCalled()
  } finally {
    screen.unmount()
  }
})

it('does not append an identical sequence twice', async () => {
  const first = await open()
  let probes = ''
  try {
    const { dialog, choose } = await preview()
    probes = dialog.querySelector('pre')!.textContent!
    choose('保持原稿')
    await first.done()
  } finally {
    first.screen.unmount()
    clearDialogs()
  }
  const { screen, studio, done } = await open({}, { ...initial, probes })
  try {
    const { box, dialog, choose } = await preview()
    expect(box).toBeNull()
    expect(dialog.textContent).toContain('原稿已有这段回讲')
    choose('追加到本班设计')
    await done()
    expect(studio.book.value.draft.probes).toBe(probes)
    expect(studio.book.value.draft.knowledgeNodeIds).toEqual([7, 11, 3, 4])
  } finally {
    screen.unmount()
  }
})

it('does not merge any part of the route if verification is offline', async () => {
  const { screen, studio, done } = await open()
  try {
    const { box, choose } = await preview()
    box!.click()
    api.insight.mockRejectedValueOnce(new Error('offline'))
    choose('追加到本班设计')
    await done()
    expect(studio.book.value.draft).toMatchObject(initial)
    expect(studio.dirty.value).toBe(false)
  } finally {
    screen.unmount()
  }
})

it('carries a complete 45-minute route even when the identifiers have 16 digits', async () => {
  const ids = Array.from({ length: 21 }, (_, i) => 1000000000000000 + i)
  const graph = {
    ...example,
    nodes: ids.map((id, i) => ({ ...example.nodes[0], id, nodeCode: 'L' + i, nodeName: '概念' + i })),
    edges: ids.slice(1).map((id, i) => ({
      ...example.edges[0],
      id: i + 1,
      sourceNodeId: ids[i],
      targetNodeId: id,
      relationType: 'PREREQUISITE',
    })),
  }
  api.insight.mockResolvedValue({ data: { ...report, nodes: [{ ...report.nodes[0], nodeId: ids[20] }] } })
  const { screen, studio, done } = await open(
    { topics: ids.join(','), review: '92.1.45.' + '0'.repeat(20) },
    { ...initial, knowledgeNodeIds: [] },
    graph,
  )
  try {
    const { dialog, choose } = await preview()
    expect(dialog.textContent).toContain('45 / 45 分钟')
    choose('追加到本班设计')
    await done()
    expect(studio.book.value.draft.knowledgeNodeIds).toEqual(ids)
  } finally {
    screen.unmount()
  }
})
