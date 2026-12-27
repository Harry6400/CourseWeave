import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import DraftSources from '../../src/teaching/studio/design/DraftSources.vue'
import { fresh } from '../../src/teaching/studio/lesson'
import CitationReader from '../../src/teaching/resource/CitationReader.vue'
import type { CitationRequest } from '../../src/teaching/resource/citation'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), delete: vi.fn(), changes: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
vi.mock('../../src/teaching/flow/changes', () => ({ useTeachingChanges: api.changes }))

const request: CitationRequest = {
  courseId: 91, classId: 92, graphVersion: 3, id: 11, revision: 2, version: 4, nodeId: 7, fragment: undefined,
}
const endpoint = '/api/resources/v1/editions/11'
const original = endpoint + '/content'
const preview = original + '/preview'
const slot = 'a'.repeat(32)
const path = preview + '/' + slot
const page = {
  nodeId: 7, name: '连接键', number: 2, location: '第2页', quote: '双键匹配', context: '按日期和路线连接',
}
const pdf = {
  id: 11, revision: 2, version: 4, courseId: 91, classId: 92, graphVersion: 3, fileName: '讲义.pdf', fileUrl: original,
  hits: [{ ...page, quote: '候选引文' }], confirmed: [page],
}
const video = {
  ...pdf, fileName: '录课.mp4', confirmed: [
    { ...page, number: 1, location: '00:00', second: 0 },
    { ...page, number: 3, location: '01:12', second: 72 },
  ],
}
let screen: VueWrapper
beforeEach(() => {
  vi.stubEnv('VITE_API_BASE_URL', '')
  api.post.mockResolvedValue({ data: { id: slot } })
  api.delete.mockResolvedValue({})
})
afterEach(() => {
  screen?.unmount()
  vi.resetAllMocks()
  vi.unstubAllEnvs()
})
async function open(data?: unknown, fragment?: number) {
  if (data) api.get.mockResolvedValueOnce({ data })
  screen = mount(CitationReader, { props: { request: { ...request, fragment } }, global: { plugins: [ElementPlus] } })
  await flushPromises()
}
async function close() {
  await screen.get('.el-dialog__footer button').trigger('click')
  await flushPromises()
  expect(screen.emitted('close')).toHaveLength(1)
}
function pending<T>() {
  let resolve!: (value: T) => void
  const promise = new Promise<T>(done => { resolve = done })
  return { promise, resolve }
}

it('uses the physical PDF page even when the first page is blank and releases the preview on close', async () => {
  await open(pdf, 2)
  expect(api.get).toHaveBeenCalledWith(endpoint + '/citation', {
    params: { courseId: 91, classId: 92, graphVersion: 3, nodeId: 7, revision: 2, version: 4 },
    signal: expect.any(AbortSignal), skipGlobalErrorMessage: true,
  })
  expect(api.post).toHaveBeenCalledWith(preview)
  expect(screen.get('img').attributes('src')).toBe(path + '/pages/2')
  await screen.get('.page-controls button').trigger('click')
  expect(screen.get('object').attributes('data')).toBe(path + '#page=2')
  expect(screen.get('blockquote').text()).toBe(page.context)
  await close()
  expect(api.delete).toHaveBeenCalledWith(path, { skipGlobalErrorMessage: true })
  expect(api.delete).toHaveBeenCalledTimes(1)
})

it('waits for a confirmed location and seeks by whole seconds, including zero, instead of cue index', async () => {
  await open(video)
  expect(screen.text()).not.toContain('候选引文')
  expect(screen.find('video').exists()).toBe(false)
  expect(api.post).not.toHaveBeenCalled()
  const options = screen.findAll('[aria-pressed]')
  expect(options).toHaveLength(2)
  await options[0]!.trigger('click')
  await flushPromises()
  expect(screen.get('video').attributes('src')).toBe(path + '#t=0')
  await options[1]!.trigger('click')
  await flushPromises()
  expect(screen.get('video').attributes('src')).toBe(path + '#t=72')
  expect(options[1]!.attributes('aria-pressed')).toBe('true')
  expect(api.post).toHaveBeenCalledTimes(1)
})

it.each([null, -1, 1.5])('keeps the text and explains missing or invalid cue time %s', async second => {
  await open({ ...video, confirmed: [{ ...page, second }] })
  expect(screen.get('blockquote').text()).toBe(page.context)
  expect(screen.text()).toContain('字幕时间')
  expect(screen.find('video').exists()).toBe(false)
  expect(api.post).not.toHaveBeenCalled()
})

it.each([
  { fileUrl: '' },
  { fileUrl: 'https://example.invalid/other.pdf' },
  { fileUrl: '/api/resources/v1/editions/22/content' },
  { fileName: '讲义.pptx' },
  { confirmed: [{ ...page, number: 0 }] },
])('explains why only confirmed text is available for %j', async change => {
  await open({ ...pdf, ...change })
  expect(screen.get('blockquote').text()).toBe(page.context)
  expect(screen.text()).toContain('已确认的原文摘录')
  expect(screen.find('object, video').exists()).toBe(false)
  expect(api.post).not.toHaveBeenCalled()
})

it('preserves the verified quote when preview authorization fails', async () => {
  api.post.mockRejectedValueOnce({ response: { status: 403 } })
  await open(pdf)
  expect(screen.get('[role=alert]').text()).toContain('无权')
  expect(screen.get('blockquote').text()).toBe(page.context)
  expect(screen.find('object').exists()).toBe(false)
})

it.each([{ id: 12 }, { revision: 3 }, { version: 5 }, { classId: 91 }, { graphVersion: 2 }, { courseId: 92 }])(
  'does not preview an edition that no longer matches the requested scope or version %j', async change => {
    await open({ ...pdf, ...change })
    expect(screen.find('[role=alert]').exists()).toBe(true)
    expect(screen.find('blockquote').exists()).toBe(false)
    expect(api.post).not.toHaveBeenCalled()
  },
)

it('clears an open classroom preview on withdrawal without falling back to teacher history', async () => {
  await open(pdf)
  const notify = api.changes.mock.calls[0][0]
  notify(new Set(['studio']))
  expect(api.get).toHaveBeenCalledOnce()
  api.get.mockRejectedValueOnce({ response: { status: 403 } })
  notify(new Set(['materials']))
  await flushPromises()
  expect(api.get).toHaveBeenCalledTimes(2)
  expect(api.get.mock.calls[1][0]).toBe(endpoint + '/citation')
  expect(screen.get('[role=alert]').text()).toContain('无权')
  expect(screen.find('blockquote').exists()).toBe(false)
  expect(screen.find('object').exists()).toBe(false)
  expect(api.delete).toHaveBeenCalledWith(path, { skipGlobalErrorMessage: true })
})

it('ignores a late edition response after the close event, even before parent navigation finishes', async () => {
  const read = pending<{ data: typeof pdf }>()
  api.get.mockReturnValueOnce(read.promise)
  await open()
  await close()
  read.resolve({ data: pdf })
  await flushPromises()
  expect(api.post).not.toHaveBeenCalled()
  expect(screen.find('blockquote').exists()).toBe(false)
})

it('releases a preview that finishes opening after the reader is closed', async () => {
  const opening = pending<{ data: { id: string } }>()
  api.post.mockReturnValueOnce(opening.promise)
  await open(pdf)
  await close()
  opening.resolve({ data: { id: slot } })
  await flushPromises()
  expect(screen.find('object').exists()).toBe(false)
  expect(api.delete).toHaveBeenCalledTimes(1)
  expect(api.delete).toHaveBeenCalledWith(path, { skipGlobalErrorMessage: true })
})

it('ignores late metadata for an older edition after a new citation has been displayed', async () => {
  const read = pending<{ data: typeof pdf }>()
  api.get.mockReturnValueOnce(read.promise)
  await open()
  api.get.mockResolvedValueOnce({ data: {
    ...pdf, id: 12, revision: 3, fileName: '新版.ipynb', fileUrl: '/api/resources/v1/editions/12/content',
    confirmed: [{ ...page, location: '单元格 2', quote: '新版本摘录', context: '' }],
  } })
  await screen.setProps({ request: { ...request, id: 12, revision: 3 } })
  await flushPromises()
  read.resolve({ data: pdf })
  await flushPromises()
  expect(screen.get('blockquote').text()).toBe('新版本摘录')
  expect(screen.text()).not.toContain('讲义.pdf')
  expect(api.post).not.toHaveBeenCalled()
})

it('never attaches a late preview to a new edition and releases its session', async () => {
  const old = pending<{ data: { id: string } }>()
  api.post.mockReturnValueOnce(old.promise)
  await open(pdf)
  const newPath = '/api/resources/v1/editions/12/content'
  api.get.mockResolvedValueOnce({ data: {
    ...video, id: 12, revision: 3, fileUrl: newPath, confirmed: [video.confirmed[1]],
  } })
  const nextSlot = 'b'.repeat(32)
  api.post.mockResolvedValueOnce({ data: { id: nextSlot } })
  await screen.setProps({ request: { ...request, id: 12, revision: 3 } })
  await flushPromises()
  old.resolve({ data: { id: slot } })
  await flushPromises()
  expect(screen.get('video').attributes('src')).toBe(newPath + '/preview/' + nextSlot + '#t=72')
  expect(screen.find('object').exists()).toBe(false)
  expect(api.delete).toHaveBeenCalledTimes(1)
  expect(api.delete).toHaveBeenCalledWith(path, { skipGlobalErrorMessage: true })
})

const previous = {
  id: 11, revision: 2, citationVersion: 4, version: 7, audience: ',91,', active: true, restorable: true,
}
async function historicalDraft(summary = previous, detail: object = { ...pdf, ...previous }) {
  const { draft } = fresh()
  draft.graphVersion = 3
  draft.citations = [{ resourceId: 11, nodeId: 7, revision: 2, version: 4, fragmentNumber: 2, quote: page.quote }]
  api.get.mockImplementation(async (url: string) => {
    if (url === endpoint) return { data: detail }
    if (url === '/api/resources/v1/editions') return { data: [summary] }
    throw Error('Unexpected classroom read')
  })
  screen = mount(DraftSources, {
    props: {
      modelValue: draft, files: [], versions: new Map([[11, previous]]),
      api: { courseId: 91, classId: 92 }, revision: 4, version: 3,
    }, global: { plugins: [ElementPlus] },
  })
  expect(api.get).not.toHaveBeenCalled()
  const action = screen.findAll('button').find(button => button.text() === '回看旧版原文')
  expect(action).toBeDefined()
  await action!.trigger('click')
  await flushPromises()
  return draft
}

it('教师从已换版的备课出处主动回看原页，不改变本班当前采用版或追问', async () => {
  const draft = await historicalDraft()
  expect(screen.text()).toContain('本班不可见')
  expect(screen.text()).toContain('仅供教师回看')
  expect(screen.get('img').attributes('src')).toBe(path + '/pages/2')
  await screen.get('img').trigger('error')
  expect(screen.text()).toContain('已切换至 PDF 阅读器')
  expect(screen.get('object').attributes('data')).toBe(path + '#page=2')
  expect(screen.get('blockquote').text()).toBe(page.context)
  expect(screen.text()).not.toContain('候选引文')
  expect(api.get).toHaveBeenCalledWith(endpoint, { params: { courseId: 91 } })
  expect(api.post).toHaveBeenCalledOnce()
  expect(api.post).toHaveBeenCalledWith(preview)
  expect(draft.citations).toHaveLength(1)
  expect(draft.resourceIds).toEqual([])
  await screen.get('.el-dialog__footer button').trigger('click')
  await flushPromises()
  expect(api.delete).toHaveBeenCalledWith(path, { skipGlobalErrorMessage: true })
})

it.each([
  { summary: { ...previous, restorable: false } },
  { summary: { ...previous, audience: 'DRAFT' } },
  { summary: { ...previous, citationVersion: 6 } },
  { detail: { ...pdf, ...previous, audience: 'DRAFT' } },
  { detail: { ...pdf, ...previous, confirmed: [{ ...page, number: 3 }] } },
  { detail: { ...pdf, ...previous, confirmed: [{ ...page, quote: '替换过的引文' }] } },
])('旧版已撤回、已删除或确认原文不一致时不打开历史预览 %j', async ({ summary, detail }) => {
  await historicalDraft(summary, detail)
  expect(screen.find('.el-dialog [role=alert]').exists()).toBe(true)
  expect(screen.find('blockquote').exists()).toBe(false)
  expect(api.post).not.toHaveBeenCalled()
})
