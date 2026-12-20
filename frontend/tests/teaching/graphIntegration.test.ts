import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { flushPromises, mount, enableAutoUnmount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import ElementPlus from 'element-plus'
import CourseMaterialsMap from '../../src/teaching/graph/CourseMaterialsMap.vue'
import { createKnowledgeEdge, updateKnowledgeEdge } from '../../src/teaching/api/knowledge'
import { edgeProblem, indexGraph } from '../../src/teaching/graph/topology'
import { relationLabels } from '../../src/teaching/components/graphReview'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
vi.mock('../../src/stores/user', () => ({ useUserStore: () => ({ state: { user: { id: 77 } } }) }))
vi.mock('../../src/teaching/components/GraphCanvas.vue', () => ({
  default: { template: '<div />' },
}))
enableAutoUnmount(afterEach)
beforeEach(() => {
  vi.stubGlobal('ResizeObserver', class { observe() {} unobserve() {} disconnect() {} })
  vi.clearAllMocks()
})
afterEach(() => {
  vi.unstubAllGlobals()
  document.body.replaceChildren()
})
const data = {
  courseId: 11, graphVersion: 5,
  nodes: [2, 3].map(id => ({ id, courseId: 11, level: 1, nodeName: '主题 ' + id })),
  edges: [{ id: 6, sourceNodeId: 2, targetNodeId: 3, relationType: 'RELATED' }],
}

it('keeps symmetric related edges unique and sends revisions through both editors', async () => {
  expect(edgeProblem(indexGraph(data.nodes, data.edges, []), 3, 2, 'RELATED')).toContain('已')
  expect(relationLabels.APPLIES_TO).toBe('应用')
  const payload = { sourceNodeId: 3, targetNodeId: 2, relationType: 'CONTAINS' }
  await createKnowledgeEdge(payload, 5, true)
  expect(api.post).toHaveBeenCalledWith('/api/knowledge/edges', payload, {
    params: { expectedVersion: 5, syncHierarchy: true },
  })
  await updateKnowledgeEdge(6, payload, 6)
  expect(api.put).toHaveBeenCalledWith('/api/knowledge/edges/6', payload, { params: { expectedVersion: 6 } })
})

it('loads all resource pages in a non-Python course without counting drafts or superseded editions', async () => {
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: CourseMaterialsMap }] })
  await router.push('/?courseId=11')
  const room = { id: 11, status: 'OPEN', className: '统计一班' }
  const courses = [{ ...room, courseName: '统计', classes: [room] }]
  const files = [1, 2, 3, 4].map(id => ({ id, classId: 11, knowledgeNodeIdsJson: '[2]' }))
  api.get.mockImplementation(async (path: string, config?: { params?: { page: number } }) => {
    if (path === '/api/knowledge/courses') return { data: courses }
    if (path === '/api/knowledge/graph') return { data }
    if (path === '/api/resources/v1/editions') return { data: [
      { id: 1, audience: 'DRAFT' }, { id: 2, audience: '*' }, { id: 3, previousId: 2, audience: ',11,' },
    ] }
    if (path === '/api/resources') return { data: { records: config?.params?.page === 1 ? files.slice(0, 2) : files.slice(2), total: 4 } }
    throw Error('unexpected path ' + path)
  })
  const page = mount(CourseMaterialsMap, { global: { plugins: [ElementPlus, router] } })
  await flushPromises()
  expect(page.get('h2').text()).toBe('统计')
  expect(page.get('.graph-stats').text()).toContain('2 资源')
  expect(api.get).toHaveBeenCalledWith('/api/resources', { params: { pageSize: 200, page: 2, courseId: 11 } })
  expect(api.post).not.toHaveBeenCalled()
})
