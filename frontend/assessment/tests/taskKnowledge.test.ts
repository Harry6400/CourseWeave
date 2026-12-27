import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, ref } from 'vue'
import { flushPromises } from '@vue/test-utils'
import { getKnowledgeGraph, validateReference, type KnowledgeGraphData } from '../../src/teaching/public'
import { useTaskKnowledge } from '../composables/useTaskKnowledge'

vi.mock('../../src/teaching/public', () => ({
  getKnowledgeGraph: vi.fn(),
  validateReference: vi.fn(),
}))

const graph = (courseId = 10, graphVersion = 2): KnowledgeGraphData => ({
  courseId, graphVersion, edges: [],
  nodes: [
    { id: 31, courseId, nodeName: '左连接', status: 'CONFIRMED', level: 1, sourceType: 'MANUAL' },
    { id: 32, courseId, nodeName: '内连接', status: 'CONFIRMED', level: 1, sourceType: 'MANUAL' },
    { id: 33, courseId, nodeName: '待核对', status: 'DRAFT', level: 1, sourceType: 'MANUAL' },
    { id: 34, courseId: 98, nodeName: '另一课程', status: 'CONFIRMED', level: 1, sourceType: 'MANUAL' },
  ],
})

describe('task knowledge selection', () => {
  let scope: ReturnType<typeof effectScope>
  beforeEach(() => {
    scope = effectScope()
    vi.mocked(getKnowledgeGraph).mockResolvedValue({ code: 200, data: graph() })
    vi.mocked(validateReference).mockImplementation(async request => ({
      code: 200, data: {
        ...request, className: '同名班',
        nodes: graph().nodes.filter(node => request.knowledgeNodeIds.includes(node.id)),
      },
    }))
  })
  afterEach(() => {
    scope.stop()
    vi.resetAllMocks()
  })

  it('exposes only confirmed nodes of the selected course, never local examples or arbitrary labels', async () => {
    const selection = scope.run(() => useTaskKnowledge(() => 10))!
    await flushPromises()
    expect([...selection.names.value.entries()]).toEqual([[31,'左连接'],[32,'内连接']])
    for (const ids of [[],[31,33],[34],[999]]) await expect(selection.check([11], ids)).rejects.toThrow()
    await expect(selection.check([], [31])).rejects.toThrow()
    expect(validateReference).not.toHaveBeenCalled()
  })

  it('preflights all target IDs against the same course and version and deduplicates the selected nodes', async () => {
    const selection = scope.run(() => useTaskKnowledge(() => 10))!
    await flushPromises()
    const input = { courseId: 10, graphVersion: 2, knowledgeNodeIds: [32,31] }
    expect(await selection.check([10,11], [32,31,32])).toEqual(input)
    expect(validateReference).toHaveBeenNthCalledWith(1,{...input,classId:10})
    expect(validateReference).toHaveBeenNthCalledWith(2,{...input,classId:11})
    vi.mocked(validateReference).mockRejectedValueOnce(Error('图谱已更新'))
    await expect(selection.check([10,11], [31])).rejects.toThrow('图谱已更新')
  })

  it('cannot submit after a failed load or a cross-course response', async () => {
    vi.mocked(getKnowledgeGraph).mockRejectedValueOnce(Error('图谱暂不可用'))
    const selection = scope.run(() => useTaskKnowledge(() => 10))!
    await flushPromises()
    expect(selection.error.value).toContain('图谱暂不可用')
    vi.mocked(getKnowledgeGraph).mockResolvedValueOnce({code:200,data:graph(99)})
    selection.refresh()
    await flushPromises()
    expect(selection.options.value).toEqual([])
    await expect(selection.check([10], [31])).rejects.toThrow()
    selection.refresh()
    await flushPromises()
    expect(selection.error.value).toBe('')
    expect(selection.options.value).toHaveLength(2)
  })

  it('drops delayed responses after switching courses or closing the form', async () => {
    const course = ref<number | undefined>(10)
    let finish!: (result: {data:KnowledgeGraphData;code:number}) => void
    vi.mocked(getKnowledgeGraph).mockImplementationOnce(() => new Promise(resolve => { finish = resolve }))
      .mockResolvedValueOnce({ code: 200, data: graph(20,5) })
    const selection = scope.run(() => useTaskKnowledge(() => course.value))!
    course.value = 20
    await flushPromises()
    finish({code:200,data:graph(10,1)})
    await flushPromises()
    expect(selection.graph.value?.courseId).toBe(20)
    expect(selection.graph.value?.graphVersion).toBe(5)
    course.value = undefined
    expect(selection.graph.value).toBeUndefined()
    expect(selection.options.value).toHaveLength(0)
  })

  it('rejects inconsistent preflight results and an in-flight refresh', async () => {
    const selection = scope.run(() => useTaskKnowledge(() => 10))!
    await flushPromises()
    for (const change of [{courseId:20},{classId:12},{graphVersion:3},{nodes:[graph().nodes[1]!]}]) {
      vi.mocked(validateReference).mockResolvedValueOnce({code:200,data:{
        courseId:10,classId:11,graphVersion:2,className:'A',nodes:[graph().nodes[0]!],...change,
      }})
      await expect(selection.check([11], [31])).rejects.toThrow('重新核对')
    }
    const checking = selection.check([11],[31])
    selection.refresh()
    await expect(checking).rejects.toThrow('重新核对')
  })
})
