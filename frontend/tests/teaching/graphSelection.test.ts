import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { expect, it, vi } from 'vitest'
import { confirmKnowledgeGraph, type GraphPreview } from '../../src/teaching/api/knowledge'
import GraphPreviewReview from '../../src/teaching/components/GraphPreviewReview.vue'
import GraphImportDialog from '../../src/teaching/components/GraphImportDialog.vue'
import {
  allCandidates,
  changeSelection,
  importCounts,
  reviewIndex,
} from '../../src/teaching/components/graphReview'

const post = vi.hoisted(() => vi.fn())
vi.mock('../../src/api/request', () => ({ default: { post } }))

function preview(): GraphPreview {
  return {
    id: 'draft-1',
    graphVersion: 8,
    reused: ['A', 'B'],
    existingEdgeIndexes: [1],
    expiresAt: '2026-12-19T02:00:00Z',
    draft: {
      nodes: ['A', 'B', 'C', 'D'].map((code, i) => ({
        name: code,
        code,
        description: '',
        difficulty: '基础',
        level: i,
        location: '第' + (i + 1) + '页',
        quote: '材料 ' + code,
        parentCode: i === 1 ? 'A' : i === 2 ? 'B' : null,
      })),
      edges: [
        { sourceCode: 'C', targetCode: 'D', relationType: 'PREREQUISITE' },
        { sourceCode: 'A', targetCode: 'B', relationType: 'CONTAINS' },
        { sourceCode: 'B', targetCode: 'C', relationType: 'CONTAINS' },
      ],
    },
  }
}

it('removes descendants and incident links, then restores only required ancestors and links', () => {
  const p = preview(),
    graph = reviewIndex(p)
  const left = changeSelection(graph, allCandidates(p), 'points', ['A'], false)
  expect(left).toEqual({ nodeCodes: ['D'], edgeIndexes: [] })
  const restored = changeSelection(graph, left, 'points', ['C'], true)
  expect(restored).toEqual({ nodeCodes: ['A', 'B', 'C', 'D'], edgeIndexes: [1, 2] })
  expect(importCounts(p, restored)).toEqual({ newNodes: 2, newEdges: 1, reusedNodes: 2, reusedEdges: 1 })
  expect(changeSelection(graph, { nodeCodes: [], edgeIndexes: [] }, 'relations', [0], true)).toEqual(
    allCandidates(p),
  )
})

it('uses original indexes when filtering and restricts confirmation to identifiers', async () => {
  const p = preview()
  const selection = changeSelection(reviewIndex(p), allCandidates(p), 'relations', [0, 1, 2], false)
  await confirmKnowledgeGraph(p.id, 12, { ...selection, draft: p.draft } as typeof selection)
  expect(post).toHaveBeenCalledWith(
    '/api/ai/knowledge-graph-draft/draft-1/confirm-selection',
    { nodeCodes: ['A', 'B', 'C', 'D'], edgeIndexes: [1, 2] },
    expect.objectContaining({ params: { courseId: 12 } }),
  )
})

it('finds a quote beyond page one and applies a bulk change only to matching candidates', async () => {
  const p = preview()
  for (let i = 0; i < 20; i++)
    p.draft.nodes.push({ ...p.draft.nodes[0], name: '额外' + i, code: 'extra' + i, quote: '样例 ' + i })
  const wrapper = mount(GraphPreviewReview, {
    props: { preview: p, busy: false, modelValue: allCandidates(p) },
    global: { plugins: [ElementPlus] },
  })
  expect(wrapper.findAll('.item')).toHaveLength(15)
  await wrapper.get('input[aria-label="检索预览"]').setValue('样例 19')
  expect(wrapper.get('mark').text()).toBe('样例 19')
  await wrapper.get('.batch input').setValue(false)
  expect(wrapper.emitted('update:modelValue')?.[0]?.[0]).toEqual({
    nodeCodes: allCandidates(p).nodeCodes.slice(0, -1),
    edgeIndexes: [0, 1, 2],
  })
  wrapper.unmount()
})

it('keeps one preview through edits, blocks a reuse-only selection, and confirms the reviewed subset', async () => {
  post.mockReset().mockResolvedValueOnce({ data: preview() }).mockResolvedValueOnce({ code: 200 })
  const wrapper = mount(GraphImportDialog, {
    props: { courseId: 12, modelValue: true },
    global: {
      plugins: [ElementPlus],
      stubs: { ElDialog: { template: '<div><slot/><slot name="footer"/></div>' } },
    },
  })
  const input = wrapper.get('input[type="file"]')
  Object.defineProperty(input.element, 'files', { value: [new File(['text'], 'demo.md')] })
  await input.trigger('change')
  const submit = () => wrapper.get('.actions .el-button--primary')
  await submit().trigger('click')
  await flushPromises()
  expect(wrapper.get('.summary').text()).toContain('新增 2 个知识点 · 1 条关系')
  await wrapper.get('.switch button:nth-child(2)').trigger('click')
  const prerequisite = wrapper.get('input[aria-label="C 先于 D"]')
  expect((prerequisite.element as HTMLInputElement).checked).toBe(false)
  await prerequisite.setValue(true)
  expect(wrapper.get('.summary').text()).toContain('新增 2 个知识点 · 2 条关系')
  await wrapper.get('.switch button:nth-child(1)').trigger('click')
  await wrapper.get('input[aria-label="D"]').setValue(false)
  await wrapper.get('input[aria-label="C"]').setValue(false)
  expect(submit().attributes('disabled')).toBeDefined()
  await wrapper.get('input[aria-label="C"]').setValue(true)
  await wrapper.get('.switch button:nth-child(2)').trigger('click')
  expect(wrapper.findAll('.locked input')).toHaveLength(2)
  await submit().trigger('click')
  await flushPromises()
  expect(post).toHaveBeenCalledTimes(2)
  expect(post.mock.calls[1][1]).toEqual({ nodeCodes: ['A', 'B', 'C'], edgeIndexes: [1, 2] })
  expect(wrapper.emitted('confirmed')).toHaveLength(1)
  wrapper.unmount()
})

it('shows only selected draft links and omits a node along with its descendants without posting', async () => {
  vi.stubGlobal(
    'ResizeObserver',
    class {
      observe() {}
      unobserve() {}
      disconnect() {}
    },
  )
  post.mockClear()
  const p = preview()
  const wrapper = mount(GraphPreviewReview, {
    props: { preview: p, busy: false, modelValue: { nodeCodes: ['A', 'B', 'C'], edgeIndexes: [1, 2] } },
    global: { plugins: [ElementPlus] },
  })
  try {
    await wrapper.get('.switch button:last-child').trigger('click')
    expect(wrapper.findAll('.point')).toHaveLength(3)
    expect(wrapper.findAll('path.hit')).toHaveLength(2)
    expect(wrapper.get('aside').text()).toContain('材料 B')
    await wrapper.get('aside .el-button').trigger('click')
    expect(wrapper.emitted('update:modelValue')?.[0]?.[0]).toEqual({ nodeCodes: ['A'], edgeIndexes: [] })
    expect(post).not.toHaveBeenCalled()
  } finally {
    wrapper.unmount()
    vi.unstubAllGlobals()
  }
})
