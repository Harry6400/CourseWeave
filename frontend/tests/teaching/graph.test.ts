import { describe, expect, it } from 'vitest'
import {
  indexGraph,
  findNodes,
  vicinity,
  neighborhood,
  connectionTo,
  learningPath,
  edgeProblem,
  isPrior,
} from '../../src/teaching/graph/topology'
import { layout, bounds, smallCard, card } from '../../src/teaching/graph/layout'
import { vector } from '../../src/teaching/graph/theme'
import { example } from './graphExample'

const { nodes, edges } = example
const g = indexGraph(nodes, edges, [
  { id: 1, title: '基础' },
  { id: 2, title: '数据分析' },
])
describe('Python graph', () => {
  it('按最近距离去重，路径沿用原边方向并且不穿过悬空边', () => {
    const links = [[2, 1], [2, 3], [4, 1], [3, 4], [1, 4], [5, 3], [3, 3], [5, 900]].map(
      ([sourceNodeId, targetNodeId], id) => ({ id, sourceNodeId: sourceNodeId!, targetNodeId: targetNodeId!, relationType: 'RELATED' }),
    )
    const index = indexGraph(nodes, links, [])
    const area = neighborhood(index, 1, 3)
    expect(area.layers).toEqual([[2, 4], [3], [5]])
    expect(connectionTo(area, 5).map(item => item.id)).toEqual([1, 2, 3, 5])
    expect(connectionTo(area, 5).map(item => item.edge?.id)).toEqual([undefined, 0, 1, 5])
    expect(connectionTo(area, 900)).toEqual([])
    expect(connectionTo(neighborhood(index, 1, 2), 5)).toEqual([])
    expect(connectionTo(area, 1)).toEqual([{ id: 1 }])
  })

  it('ranks and intersects chapter, code and description, discarding dangling edges', () => {
    expect(g.hub.id).toBe(7)
    expect(findNodes(g, '  py07  错配 数据分析 ').map((n) => n.id)).toEqual([7])
    const other = { ...nodes[0], nodeName: '  变量与类型 ', id: 100, description: '' }
    const result = indexGraph(
      [...nodes, other],
      [...edges, { ...edges[0], sourceNodeId: 100, targetNodeId: 101 }],
      [],
    )
    expect(result.edges).toHaveLength(16)
    expect(result.checks.get('孤立知识点')).toEqual([other])
    expect(result.checks.get('缺少说明')).toEqual([other])
    expect(result.checks.get('名称重复')).toEqual([nodes[0], other])
  })

  it('walks both directions for neighbors, and only prerequisites for teaching order', () => {
    expect(vicinity(g, 7, 1)).toEqual(new Set([7, 3, 4, 10, 11, 8]))
    expect(vicinity(g, 7, 2).has(1)).toBe(true)
    const path = learningPath(g, 11)
    expect(path.ids).toEqual(new Set([1, 2, 3, 4, 7, 11]))
    expect(path.order).toHaveLength(6)
    for (const e of edges.filter((e) => isPrior(e) && path.ids.has(e.targetNodeId))) {
      expect(path.order.indexOf(e.sourceNodeId)).toBeLessThan(path.order.indexOf(e.targetNodeId))
    }
    expect(learningPath(g, 11, 1).order).toEqual([1, 3, 7, 11])
    expect(learningPath(g, 1, 11).order).toEqual([])
    expect(learningPath(g, 11, 9).order).toEqual([])
  })

  it('compares equal shortest explanations without admitting lateral edges or counting duplicate links', () => {
    const fork = indexGraph(nodes, [...edges,
      { ...edges[0], id: 70, relationType: 'PRECEDES' },
      { ...edges[0], id: 71, sourceNodeId: 3, targetNodeId: 4 },
      { ...edges[0], id: 72, targetNodeId: 7, relationType: 'RELATED' },
    ], [])
    const first = learningPath(fork, 7, 1)
    expect(first.order).toEqual([1, 3, 7])
    expect(first.forks).toEqual([{ at:1, next:3, choices:[3, 4] }])
    const other = learningPath(fork, 7, 1, new Map([[1,4]]))
    expect(other.order).toEqual([1, 4, 7])
    expect(other.omitted.sort()).toEqual([2, 3])
    expect(learningPath(fork, 7, 1, new Map([[1,7],[3,4]])).order).toEqual(first.order)
    expect(learningPath(fork, 7, 1).order).toEqual(first.order)
    expect(learningPath(fork, 7).order).toHaveLength(5)
    expect(learningPath(fork, 480).order).toEqual([])
  })

  it('visits only one path through 35 consecutive diamonds and exposes every choice on it', () => {
    const steps = 35
    const points = Array.from({length:3*steps + 1}, (_, i) => ({...nodes[0], id:i+1}))
    const pairs = Array.from({length:steps}, (_, i) => {
      const a = 3*i + 1
      return [[a,a+1],[a,a+2],[a+1,a+3],[a+2,a+3]]
    }).flat()
    const graph = indexGraph(points, pairs.map(([sourceNodeId,targetNodeId],i) =>
      ({...edges[0], id:i+1, sourceNodeId,targetNodeId})), [])
    const route = learningPath(graph, points.length, 1, new Map([[1,3],[4,6]]))
    expect(route.order.slice(0,5)).toEqual([1,3,4,6,7])
    expect(route.order).toHaveLength(2*steps+1)
    expect(route.omitted).toHaveLength(steps)
    expect(route.forks).toHaveLength(steps)
  })

  it('diagnoses self loops, duplicates and legacy cycles without rejecting a weight edit', () => {
    expect(edgeProblem(g, 1, 1, 'RELATED')).toContain('自身')
    expect(edgeProblem(g, 1, 3, 'PREREQUISITE')).toContain('已经存在')
    expect(edgeProblem(g, 1, 3, 'PREREQUISITE', 1)).toBe('')
    expect(edgeProblem(g, 11, 1, 'PREREQUISITE')).toContain(
      '告警分析 → 变量与类型 → 文件读取 → 多键连接 → 告警分析',
    )
    const cycle = indexGraph(
      nodes,
      [...edges, { id: 99, sourceNodeId: 11, targetNodeId: 1, relationType: 'PRECEDES' }],
      [],
    )
    expect(learningPath(cycle, 11).cycle).toBe(true)
    expect(learningPath(cycle, 11, 1)).toEqual(expect.objectContaining({ cycle: true, order: [] }))
    expect(layout(nodes, cycle.edges).size).toBe(nodes.length)
  })

  it.each([true, false])('places every node once, with stable, disjoint cards (compact=%s)', (vertical) => {
    const box = vertical ? smallCard : card
    const points = layout(nodes, edges, vertical)
    expect(points).toEqual(layout(nodes, edges, vertical))
    expect(points.size).toEqual(nodes.length)
    const r = bounds(points, box)
    if (vertical) expect(r.width * 0.78).toBeLessThan(304)
    for (const [id, p] of points)
      for (const [other, q] of points) {
        if (id !== other) expect(Math.abs(p.x - q.x) >= box.w || Math.abs(p.y - q.y) >= box.h).toBe(true)
      }
  })

  it('exports well-formed SVG, escaping names and omitting evidence and notes', () => {
    const title = '<script>alert(1)</script>&'
    const item = { ...nodes[0], nodeName: title, sourceQuote: '原文内容', description: '私有备注' }
    const svg = vector([item], [], layout([item], [], true), true)
    const doc = new DOMParser().parseFromString(svg, 'image/svg+xml')
    expect(doc.querySelector('parsererror, script')).toBeNull()
    expect(doc.querySelector('title')?.textContent).toBe(title)
    expect(svg).not.toMatch(/原文内容|私有备注/)
  })
})
