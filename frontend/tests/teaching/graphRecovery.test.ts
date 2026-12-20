import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { afterEach, describe, expect, it, vi } from 'vitest'
import GraphRecovery from '../../src/teaching/graph/recovery/GraphRecovery.vue'
import type { RemovalPreview, RemovalSummary } from '../../src/teaching/api/graphRecovery'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
const base = '/api/knowledge/v1/removals'

function summary(id: number, kind: 'NODE' | 'EDGE' = 'NODE'): RemovalSummary {
  return {
    id,
    kind,
    label: kind === 'NODE' ? '多键连接 ' + id : '数据框 → 文件读取',
    removedAt: '2026-12-18T08:15:00Z',
    removedVersion: 5,
    edgeCount: 1,
  }
}

const node = summary(42)
const edge = summary(41, 'EDGE')
const page = (items: RemovalSummary[], more = false, graphVersion = 7) => ({
  data: { items, more, graphVersion },
})
function detail(item: RemovalSummary, changes: Partial<RemovalPreview> = {}) {
  return {
    data: {
      summary: item,
      graphVersion: 7,
      node:
        item.kind === 'NODE'
          ? { id: 101, name: item.label, code: 'PY07', description: '核对两列', parent: '数据分析' }
          : null,
      edges: [{ id: 301, source: '数据框', target: '文件读取', relationType: 'PREREQUISITE' }],
      problems: [],
      restorable: true,
      ...changes,
    },
  }
}

function waitForData() {
  let resolve!: (data: unknown) => void
  const promise = new Promise((done) => {
    resolve = done
  })
  return { promise, resolve }
}

function dialog(visible = true) {
  const wrapper = mount(GraphRecovery, {
    props: { courseId: 9, version: 7, modelValue: visible },
    global: { plugins: [ElementPlus], stubs: { teleport: true } },
  })
  const button = (text: string) => {
    const item = wrapper.findAll('button').find((b) => b.text() === text)
    expect(item, text + ' · ' + wrapper.text()).toBeDefined()
    return item!
  }
  const click = async (text: string) => {
    await button(text).trigger('click')
    await flushPromises()
  }
  return { wrapper, click, button }
}

afterEach(() => vi.clearAllMocks())
describe('graph removal history', () => {
  it('does not load hidden dialogs, paginates via the last removal ID and shows a read-only preview', async () => {
    const rows = Array.from({ length: 20 }, (_, i) => summary(60 - i))
    api.get
      .mockResolvedValueOnce(page(rows, true))
      .mockResolvedValueOnce(detail(rows[0]))
      .mockResolvedValueOnce(page([summary(40, 'EDGE')]))
      .mockResolvedValueOnce(detail(summary(40, 'EDGE')))
      .mockResolvedValueOnce(page(rows, true))
      .mockResolvedValueOnce(detail(rows[0]))
    const { wrapper } = dialog(false)
    try {
      expect(api.get).not.toHaveBeenCalled()
      await wrapper.setProps({ modelValue: true })
      await flushPromises()
      expect(api.get).toHaveBeenCalledWith(base, expect.objectContaining({ params: { courseId: 9 } }))
      expect(wrapper.findAll('.entry')).toHaveLength(20)
      expect(wrapper.get('.detail').text()).toContain('核对两列')
      expect(wrapper.get('.detail').text()).toContain('先修')
      expect(wrapper.get('.detail').text()).toContain('数据分析')
      await wrapper.get('button[aria-label="下一页"]').trigger('click')
      await flushPromises()
      expect(api.get).toHaveBeenCalledWith(
        base,
        expect.objectContaining({ params: { courseId: 9, before: 41 } }),
      )
      expect(wrapper.get('.pages').text()).toContain('第 2 页')
      expect(wrapper.get('.detail').text()).toContain('只恢复选中的关系')
      await wrapper.get('button[aria-label="上一页"]').trigger('click')
      await flushPromises()
      expect(wrapper.findAll('.entry')).toHaveLength(20)
      expect(api.post).not.toHaveBeenCalled()
    } finally {
      wrapper.unmount()
    }
  })

  it('confirms the selected operation explicitly, submits once and emits the original node ID', async () => {
    api.get.mockResolvedValueOnce(page([node])).mockResolvedValueOnce(detail(node))
    const result = waitForData()
    api.post.mockReturnValueOnce(result.promise)
    const { wrapper, click, button } = dialog()
    try {
      await flushPromises()
      await click('核对恢复')
      expect(wrapper.text()).toContain('知识点 #101 和 1 条关系')
      await click('返回预览')
      expect(api.post).not.toHaveBeenCalled()
      await click('核对恢复')
      const confirm = button('确认恢复')
      await Promise.all([confirm.trigger('click'), confirm.trigger('click')])
      expect(api.post).toHaveBeenCalledTimes(1)
      expect(api.post).toHaveBeenCalledWith(
        base + '/42/restore',
        null,
        expect.objectContaining({ params: { courseId: 9, graphVersion: 7 } }),
      )
      expect(wrapper.get('.entry').attributes('disabled')).toBeDefined()
      expect(wrapper.emitted('restored')).toBeUndefined()
      result.resolve({ data: { nodeId: 101, graphVersion: 8, edges: 1 } })
      await flushPromises()
      expect(wrapper.emitted('restored')).toEqual([[101]])
      expect(wrapper.emitted('update:modelValue')).toEqual([[false]])
    } finally {
      wrapper.unmount()
    }
  })

  it('discards late detail responses, clears confirmation on selection and restores a single relation', async () => {
    const delayed = waitForData()
    api.get
      .mockResolvedValueOnce(page([node, edge]))
      .mockReturnValueOnce(delayed.promise)
      .mockResolvedValueOnce(detail(edge))
      .mockResolvedValueOnce(detail(node))
      .mockResolvedValueOnce(detail(edge))
    api.post.mockResolvedValueOnce({ data: { nodeId: null, graphVersion: 8, edges: 1 } })
    const { wrapper, click } = dialog()
    try {
      await flushPromises()
      const previous = api.get.mock.calls[1][1].signal
      await wrapper.findAll('.entry')[1].trigger('click')
      await flushPromises()
      expect(previous.aborted).toBe(true)
      delayed.resolve(detail(node))
      await flushPromises()
      expect(wrapper.get('.detail').text()).not.toContain('PY07')
      await click('核对恢复')
      await wrapper.findAll('.entry')[0].trigger('click')
      await flushPromises()
      expect(wrapper.text()).not.toContain('确认恢复')
      await wrapper.findAll('.entry')[1].trigger('click')
      await flushPromises()
      await click('核对恢复')
      await click('确认恢复')
      expect(api.post.mock.calls[0][0]).toBe(base + '/41/restore')
      expect(wrapper.emitted('restored')).toEqual([[]])
    } finally {
      wrapper.unmount()
    }
  })

  it('blocks a whole group even if only its last relation conflicts', async () => {
    const item = { ...node, edgeCount: 23 }
    const edges = Array.from({ length: 23 }, (_, i) => ({
      id: i + 1,
      source: '集合',
      target: '应用' + i,
      relationType: 'PRECEDES',
      problem: i === 22 ? '另一端已删除' : null,
    }))
    api.get
      .mockResolvedValueOnce(page([item]))
      .mockResolvedValueOnce(detail(item, { edges, problems: ['上级已变化'], restorable: false }))
    const { wrapper, click, button } = dialog()
    try {
      await flushPromises()
      expect(wrapper.get('[role="alert"]').text()).toContain('上级已变化')
      expect(wrapper.get('[role="alert"]').text()).toContain('有 1 条关系冲突')
      expect(wrapper.findAll('.link-row')).toHaveLength(20)
      await wrapper.get('input[type=checkbox]').setValue(true)
      expect(wrapper.findAll('.link-row')).toHaveLength(1)
      expect(wrapper.text()).toContain('另一端已删除')
      expect(wrapper.text()).toContain('先修')
      expect(button('核对恢复').attributes('disabled')).toBeDefined()
      await click('核对恢复')
      expect(wrapper.text()).not.toContain('确认恢复')
      expect(api.post).not.toHaveBeenCalled()
    } finally {
      wrapper.unmount()
    }
  })

  it('rejects mismatched version, wrong receipt and missing edges even if marked restorable', async () => {
    api.get
      .mockResolvedValueOnce(page([node], false, 8))
      .mockResolvedValueOnce(page([node]))
      .mockResolvedValueOnce(detail(edge))
      .mockResolvedValueOnce(page([node]))
      .mockResolvedValueOnce(detail(node, { edges: [] }))
      .mockResolvedValueOnce(page([node]))
      .mockResolvedValueOnce(detail(node, { graphVersion: 8 }))
    const { wrapper, click, button } = dialog()
    try {
      await flushPromises()
      expect(wrapper.text()).toContain('刷新图谱')
      expect(api.get).toHaveBeenCalledTimes(1)
      await click('重新读取')
      expect(wrapper.get('[role="alert"]').text()).toContain('无法核对')
      await click('重新读取')
      expect(button('核对恢复').attributes('disabled')).toBeDefined()
      await click('重新读取')
      expect(wrapper.text()).toContain('刷新图谱')
      expect(api.post).not.toHaveBeenCalled()
    } finally {
      wrapper.unmount()
    }
  })

  it('does not show an old course response or apply its pending write to a new context', async () => {
    const oldPage = waitForData()
    const writing = waitForData()
    api.get
      .mockReturnValueOnce(oldPage.promise)
      .mockResolvedValueOnce(page([node]))
      .mockResolvedValueOnce(detail(node))
      .mockResolvedValueOnce(page([], false, 8))
    api.post.mockReturnValueOnce(writing.promise)
    const { wrapper, click } = dialog()
    try {
      await flushPromises()
      const signal = api.get.mock.calls[0][1].signal
      await wrapper.setProps({ courseId: 10 })
      await flushPromises()
      expect(signal.aborted).toBe(true)
      oldPage.resolve(page([edge]))
      await flushPromises()
      expect(wrapper.get('.entry').text()).toContain(node.label)
      expect(api.get).toHaveBeenCalledWith(
        base + '/42',
        expect.objectContaining({ params: { courseId: 10, graphVersion: 7 } }),
      )
      await click('核对恢复')
      await click('确认恢复')
      await wrapper.setProps({ version: 8 })
      await flushPromises()
      writing.resolve({ data: { nodeId: 101, graphVersion: 8, edges: 1 } })
      await flushPromises()
      expect(wrapper.text()).toContain('暂无可恢复')
      expect(wrapper.emitted('restored')).toBeUndefined()
      expect(wrapper.emitted('update:modelValue')).toBeUndefined()
    } finally {
      wrapper.unmount()
    }
  })

  it('discards the old confirmation when a course changes without changing the graph version', async () => {
    const isolated = { ...node, edgeCount: 0 }
    api.get
      .mockResolvedValueOnce(page([isolated]))
      .mockResolvedValueOnce(detail(isolated, { edges: [] }))
      .mockResolvedValueOnce(page([node]))
      .mockResolvedValueOnce(detail(node))
      .mockResolvedValueOnce(page([]))
    const { wrapper, click, button } = dialog()
    try {
      await flushPromises()
      await click('核对恢复')
      expect(wrapper.get('.decision').text()).not.toContain('0 条关系')
      const oldButton = button('确认恢复')
      await wrapper.setProps({ courseId: 10 })
      await flushPromises()
      expect(wrapper.find('.decision').exists()).toBe(false)
      await oldButton.trigger('click')
      expect(api.post).not.toHaveBeenCalled()
      await click('核对恢复')
      await wrapper.setProps({ modelValue: false })
      await wrapper.setProps({ modelValue: true })
      await flushPromises()
      expect(wrapper.text()).toContain('暂无可恢复')
      expect(wrapper.find('.decision').exists()).toBe(false)
    } finally {
      wrapper.unmount()
    }
  })

  it('does not retry an ambiguous write and requires a fresh preview after conflict or timeout', async () => {
    api.get
      .mockResolvedValueOnce(page([node]))
      .mockResolvedValueOnce(detail(node))
      .mockResolvedValueOnce(page([node]))
      .mockResolvedValueOnce(detail(node))
      .mockResolvedValueOnce(page([]))
    api.post.mockRejectedValueOnce({ response: { status: 409 } }).mockRejectedValueOnce(Error('timeout'))
    const { wrapper, click } = dialog()
    try {
      await flushPromises()
      await click('核对恢复')
      await click('确认恢复')
      expect(wrapper.get('[role="alert"]').text()).toContain('刷新图谱')
      expect(wrapper.text()).not.toContain('确认恢复「')
      await click('重新读取')
      await click('核对恢复')
      await click('确认恢复')
      expect(wrapper.get('[role="alert"]').text()).toContain('未能确认恢复结果')
      expect(api.post).toHaveBeenCalledTimes(2)
      await click('重新读取')
      expect(wrapper.text()).toContain('暂无可恢复')
      expect(api.post).toHaveBeenCalledTimes(2)
    } finally {
      wrapper.unmount()
    }
  })
})
