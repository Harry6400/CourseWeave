import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, expect, it, vi } from 'vitest'
import { checkSource, previewEdition } from '../../src/teaching/resource/editionGraph'
import GraphImportDialog from '../../src/teaching/components/GraphImportDialog.vue'
import type { Edition } from '../../src/teaching/api/editions'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))

const path = '/api/resources/v1/editions'
const source: Edition = {
  id: 27, version: 0, revision: 1, audience: ',2,', fileName: '双键连接.ipynb',
  fileUrl: path + '/27/content', hits: [], confirmed: [], changes: [],
}
const graph = {
  id: 'preview', reused: [], existingEdgeIndexes: [], graphVersion: 0,
  draft: { nodes: [{ name: '多键连接', code: 'MULTI', level: 0, quote: 'merge', location: '第4个单元格' }], edges: [] },
  localReview: { matches: [], links: [], units: 4, matchedUnits: 1 },
}
beforeEach(() => {
  vi.resetAllMocks()
  api.get.mockImplementation(async (url: string) => {
    if (url === path) return { data: [source] }
    if (url === source.fileUrl) return { data: new Blob(['{}'], { type: 'text/plain;charset=utf-8' }) }
    throw Error('Unexpected URL')
  })
  api.post.mockResolvedValue({ data: graph })
})

it('uses only a current original from this course and the local extraction endpoint', async () => {
  expect(await previewEdition(9, source)).toBe(graph)
  expect(api.get).toHaveBeenCalledWith(path, { params: { courseId: 9 } })
  expect(api.get).toHaveBeenCalledWith(source.fileUrl, expect.objectContaining({ params: { download: false } }))
  expect(api.post).toHaveBeenCalledTimes(1)
  const [url, form] = api.post.mock.calls[0]
  expect(url).toBe('/api/ai/knowledge-graph-draft/local')
  expect(form.get('file').name).toBe(source.fileName)
  expect(form.get('courseId')).toBe('9')
})

it.each(['/uploads/lesson.py', path + '/33/content', 'https://example.test/file'])(
  'does not follow an unbound source URL %s', async fileUrl => {
    await expect(previewEdition(9, { ...source, fileUrl })).rejects.toThrow()
    expect(api.get).not.toHaveBeenCalled()
    expect(api.post).not.toHaveBeenCalled()
  },
)

it('stops on a retired edition or an unexpected content type', async () => {
  api.get.mockResolvedValueOnce({ data: [{ ...source, active: false }] })
  await expect(checkSource(9, source)).rejects.toThrow('最新版')
  api.get.mockResolvedValueOnce({ data: [{ ...source, active: true }, { ...source, id: 28, previousId: source.id }] })
  await expect(checkSource(9, source)).resolves.toBeUndefined()
  api.get.mockResolvedValueOnce({ data: [] })
  await expect(checkSource(9, source)).rejects.toThrow('最新版')
  api.get.mockResolvedValueOnce({ data: [source] }).mockResolvedValueOnce({
    data: new Blob(['error'], { type: 'application/json' }),
  })
  await expect(previewEdition(9, source)).rejects.toThrow('读取失败')
  expect(api.post).not.toHaveBeenCalled()
})

it('checks the edition a second time and refuses to confirm a stale preview', async () => {
  const view = mount(GraphImportDialog, {
    props: { modelValue: true, courseId: 9, source },
    global: { plugins: [ElementPlus], stubs: { ElDialog: { template: '<div><slot/><slot name="footer"/></div>' } } },
  })
  try {
    const submit = () => view.get('.actions .el-button--primary').trigger('click')
    expect(view.find('input[type="file"]').exists()).toBe(false)
    await submit()
    await flushPromises()
    expect(view.text()).toContain('新增 1 个知识点')
    api.get.mockResolvedValueOnce({ data: [{ ...source, version: 1 }] })
    await submit()
    await flushPromises()
    expect(view.text()).toContain('资料版本或可见范围已变化')
    expect(api.post).toHaveBeenCalledTimes(1)
    expect(view.emitted('confirmed')).toBeUndefined()
  } finally {
    view.unmount()
  }
})
