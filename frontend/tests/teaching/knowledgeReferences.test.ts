import { mount, flushPromises } from '@vue/test-utils'
import { beforeEach, expect, it, vi } from 'vitest'
import KnowledgeReferences from '../../src/teaching/components/KnowledgeReferences.vue'
import { createKnowledgeNode, deleteKnowledgeNode, updateKnowledgeNode } from '../../src/teaching/api/knowledge'

const api = vi.hoisted(() => ({ post: vi.fn(), get: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
beforeEach(() => vi.resetAllMocks())

const path = '/api/knowledge/v1/references'
const body = { courseId: 7, classId: 9, graphVersion: 0, knowledgeNodeIds: [23] }
const selection = { courseId: 7, classId: 9, className: '乙班', graphVersion: 0,
  nodes: [{ id: 23, nodeName: '双键连接', sourceLocation: '第4页', sourceQuote: '保留匹配行' }] }
const receipt = { id: 73, createdAt: '2026-06-01T08:14:00', selection }

function render(version = 0, empty = false) {
  const wrapper = mount(KnowledgeReferences, {
    props: {
      course: { id: 7, courseName: 'Python', className: '甲班', semester: '秋', classes: [
        { id: 7, className: '甲班', status: 'ARCHIVED' }, { id: 9, className: '乙班', status: 'OPEN' },
      ] },
      version, nodes: empty ? [] : [{ rawId: 23, name: '双键连接', code: 'P1' }], initialId: empty ? undefined : 23,
    },
    global: {
      directives: { loading: {} },
      stubs: {
        ElDialog: { template: '<div><slot/><slot name="footer"/></div>' },
        ElForm: { template: '<form><slot/></form>' }, ElFormItem: true, ElSelect: true, ElOption: true,
        ElButton: { template: '<button><slot/></button>' },
      },
    },
  })
  const click = async (label: string) => {
    await wrapper.findAll('button').find(btn => btn.text() === label)!.trigger('click')
    await flushPromises()
  }
  return { wrapper, click }
}

it('uses server evidence for review and only sends IDs and the reviewed version for confirmation', async () => {
  const { wrapper, click } = render()
  api.post.mockResolvedValueOnce({ data: selection }).mockResolvedValueOnce({ data: receipt })
  await click('核对引用')
  expect(api.post).toHaveBeenCalledExactlyOnceWith(path + '/validate', body, expect.anything())
  expect(wrapper.text()).toContain('第4页 · 保留匹配行')
  await click('确认保存')
  expect(api.post).toHaveBeenLastCalledWith(path, body, expect.anything())
  expect(wrapper.text()).toContain('已保存 #73')
})

it('keeps conflicts visible and does not silently retry or save a changed version', async () => {
  const { wrapper, click } = render()
  api.post.mockResolvedValueOnce({ data: selection }).mockRejectedValueOnce(new Error('图谱已更新'))
  await click('核对引用')
  await click('确认保存')
  expect(wrapper.get('[role=alert]').text()).toContain('图谱已更新')
  expect(wrapper.text()).not.toContain('已保存')
  await click('关闭并刷新图谱')
  expect(wrapper.emitted('refresh')).toHaveLength(1)
  expect(api.post).toHaveBeenCalledTimes(2)
})

it('shows a historical quotation even after the current graph becomes empty', async () => {
  const { wrapper, click } = render(3, true)
  api.get.mockResolvedValueOnce({ data: [{ ...receipt, className: '乙班', nodeCount: 1, graphVersion: 0 }] })
    .mockResolvedValueOnce({ data: receipt })
  await click('引用记录')
  await wrapper.get('.record').trigger('click')
  await flushPromises()
  expect(api.get).toHaveBeenLastCalledWith(path + '/73', expect.objectContaining({ params: { courseId: 7 } }))
  expect(wrapper.text()).toContain('旧版')
  expect(wrapper.text()).toContain('保留匹配行')
  expect(api.post).not.toHaveBeenCalled()
})

it('supplies the graph version for all manual node changes, including the initial version', async () => {
  const node = { courseId: 7, nodeName: '双键连接', difficulty: '基础', level: 0 }
  await createKnowledgeNode(node, 0)
  await updateKnowledgeNode(23, node, 1)
  await deleteKnowledgeNode(23, 2)
  expect(api.post).toHaveBeenCalledWith('/api/knowledge/nodes', node, { params: { expectedVersion: 0 } })
  expect(api.put).toHaveBeenCalledWith('/api/knowledge/nodes/23', node, { params: { expectedVersion: 1 } })
  expect(api.delete).toHaveBeenCalledWith('/api/knowledge/nodes/23', { params: { expectedVersion: 2 } })
})
