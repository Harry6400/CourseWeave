import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { afterEach, expect, it, vi } from 'vitest'
import GraphImportDialog from '../../src/teaching/components/GraphImportDialog.vue'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
afterEach(() => vi.resetAllMocks())

async function prepare(metadata: object = { graphVersion: 0 }) {
  api.post.mockResolvedValueOnce({ data: {
    id: 'review', reused: [], existingEdgeIndexes: [], ...metadata,
    draft: { edges: [], nodes: ['A', 'B'].map(code => ({ code, name: code, level: 0 })) },
  } })
  const view = mount(GraphImportDialog, {
    props: { courseId: 21, modelValue: true },
    global: {
      plugins: [ElementPlus],
      stubs: { ElDialog: { template: '<div><slot/><slot name="footer"/></div>' } },
    },
  })
  const input = view.get('input[type=file]')
  Object.defineProperty(input.element, 'files', { value: [new File(['synthetic'], 'demo.md')] })
  await input.trigger('change')
  const primary = () => view.get('.actions .el-button--primary')
  const submit = async () => {
    await primary().trigger('click')
    await flushPromises()
  }
  await submit()
  await view.get('input[aria-label="B"]').setValue(false)
  return { view, primary, submit }
}

it('checks the same course after a lost response and allows only an explicit retry at the original version', async () => {
  const { view, submit, primary } = await prepare()
  try {
    let resolve!: (value: unknown) => void
    api.post.mockRejectedValueOnce(Error('网络断开')).mockResolvedValueOnce({ code: 200 })
    api.get.mockReturnValueOnce(new Promise(done => { resolve = done }))
    await submit()
    expect(api.get).toHaveBeenCalledWith('/api/knowledge/graph', expect.objectContaining({ params: { courseId: 21 } }))
    expect(primary().attributes('disabled')).toBeDefined()
    await submit()
    resolve({ data: { courseId: 21, graphVersion: 0 } })
    await flushPromises()
    expect(api.post).toHaveBeenCalledTimes(2)
    expect(view.text()).toContain('仍为 V0')
    expect(view.emitted('confirmed')).toBeUndefined()
    await submit()
    expect(api.post.mock.calls[2]).toEqual(api.post.mock.calls[1])
    expect(api.post.mock.calls[2][1]).toEqual({ nodeCodes: ['A'], edgeIndexes: [] })
    expect(view.emitted('confirmed')).toHaveLength(1)
  } finally { view.unmount() }
})

it('rechecks a failed read without writing and retains choices when the graph has advanced', async () => {
  const { view, submit, primary } = await prepare()
  try {
    api.post.mockRejectedValueOnce(Error('响应丢失'))
    api.get.mockRejectedValueOnce(Error('离线')).mockResolvedValueOnce({ data: { courseId: 21, graphVersion: 1 } })
    await submit()
    expect(primary().attributes('disabled')).toBeDefined()
    await view.findAll('button').find(button => button.text() === '重新核对版本')!.trigger('click')
    await flushPromises()
    expect(view.text()).toContain('无法确认本次导入')
    expect(view.text()).toContain('V1')
    expect(view.get('a[target="_blank"]').attributes('href')).toBe('/teacher/knowledge-graph?courseId=21')
    expect((view.get('input[aria-label="B"]').element as HTMLInputElement).checked).toBe(false)
    expect(primary().attributes('disabled')).toBeDefined()
    await submit()
    expect(api.post).toHaveBeenCalledTimes(2)
    expect(view.emitted('confirmed')).toBeUndefined()
  } finally { view.unmount() }
})

it.each([
  [{ graphVersion: 0 }, { courseId: 22, graphVersion: 0 }, '响应丢失'],
  [{ graphVersion: 0 }, { courseId: 21, graphVersion: -1 }, '响应丢失'],
  [{}, { courseId: 21, graphVersion: 0 }, '响应丢失'],
  [{ graphVersion: 0, expiresAt: '2000-01-01T00:00:00Z' }, { courseId: 21, graphVersion: 0 }, '响应丢失'],
  [{ graphVersion: 0 }, { courseId: 21, graphVersion: 0 }, '预览已失效，请重新生成'],
] as const)('blocks an unsafe retry with %o and %o after %s', async (metadata, data, message) => {
  const { view, submit, primary } = await prepare(metadata)
  try {
    api.post.mockRejectedValueOnce(Error(message))
    api.get.mockResolvedValueOnce({ data })
    await submit()
    expect(primary().attributes('disabled')).toBeDefined()
    expect(view.text()).toContain('新增 1 个知识点')
    expect(view.emitted('confirmed')).toBeUndefined()
    expect(api.post).toHaveBeenCalledTimes(2)
  } finally { view.unmount() }
})

it('ignores duplicate confirmation clicks while writing and while closing after success', async () => {
  const { view, submit, primary } = await prepare()
  try {
    let complete!: (value: unknown) => void
    api.post.mockReturnValueOnce(new Promise(done => { complete = done }))
    await Promise.all([primary().trigger('click'), primary().trigger('click')])
    expect(primary().attributes('disabled')).toBeDefined()
    complete({ code: 200 })
    await flushPromises()
    await submit()
    expect(api.post).toHaveBeenCalledTimes(2)
    expect(api.get).not.toHaveBeenCalled()
    expect(view.emitted('confirmed')).toHaveLength(1)
  } finally { view.unmount() }
})

it('cancels verification on course change and ignores a late response', async () => {
  const { view, submit, primary } = await prepare()
  try {
    let finish!: (value: unknown) => void
    api.post.mockRejectedValueOnce(Error('响应丢失'))
    api.get.mockReturnValueOnce(new Promise(done => { finish = done }))
    await submit()
    const signal = api.get.mock.calls[0][1].signal as AbortSignal
    await view.setProps({ courseId: 22 })
    expect(signal.aborted).toBe(true)
    finish({ data: { courseId: 21, graphVersion: 0 } })
    await flushPromises()
    expect(view.text()).not.toContain('仍为 V0')
    expect(primary().attributes('disabled')).toBeDefined()
    expect(api.post).toHaveBeenCalledTimes(2)
    expect(view.emitted('confirmed')).toBeUndefined()
  } finally { view.unmount() }
})
