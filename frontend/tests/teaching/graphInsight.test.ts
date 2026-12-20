import { describe, expect, it } from 'vitest'
import { isCurrent, prerequisiteReach, projectInsight } from '../../src/teaching/graph/insight'
import { indexGraph } from '../../src/teaching/graph/topology'
import type { GraphInsight, InsightNode } from '../../src/teaching/api/graphInsight'
import { example } from './graphExample'

const graph = indexGraph(example.nodes, example.edges, [])
const row: InsightNode = {
  nodeId: 7,
  quotes: 1,
  designs: 1,
  observed: 4,
  passed: 1,
  needsPractice: 1,
  pending: 1,
}
const snapshot: GraphInsight = {
  courseId: 91,
  classId: 91,
  graphVersion: 3,
  revision: 5,
  partialMaterials: false,
  partialNotebook: false,
  nodes: [row],
}

describe('班级图谱的聚合和先修分析', () => {
  it('excludes unrelated edges, shared descendants count once and reachable IDs remain inspectable', () => {
    const counts = prerequisiteReach(graph)
    expect(counts.targets?.(7)).toEqual([10, 11])
    expect(counts.totals?.get(1)).toBe(7)
    expect(counts.targets?.(1)).toEqual([3, 4, 6, 7, 8, 10, 11])
    expect(counts.targets?.(9)).toEqual([12])
    expect(counts.targets?.(11)).toEqual([])
  })

  it('counts across multiple bitset words and handles a cycle without returning a misleading order', () => {
    const nodes = Array.from({ length: 129 }, (_, i) => ({ ...example.nodes[0], id: i + 1 }))
    const edges = nodes
      .slice(1)
      .map((node, i) => ({ id: i + 1, sourceNodeId: i + 1, targetNodeId: node.id, relationType: 'PRECEDES' }))
    const reach = prerequisiteReach(indexGraph(nodes, edges, []))
    expect(reach.totals?.get(1)).toBe(128)
    expect(reach.targets?.(32)).toEqual(nodes.slice(32).map((n) => n.id))
    edges.push({ id: 129, sourceNodeId: 129, targetNodeId: 1, relationType: 'PRECEDES' })
    const cyclic = prerequisiteReach(indexGraph(nodes, edges, []))
    expect(cyclic.reason).toContain('先修环')
    expect(cyclic.targets).toBeUndefined()
  })

  it('shows pending and unresolved cases even when classmates on the same topic need practice', () => {
    const reach = prerequisiteReach(graph)
    const view = projectInsight(graph, snapshot, reach, 'retest')
    expect(view.ranked[0].node.id).toBe(7)
    expect(view.legend.map((l) => [l.tone, l.count])).toEqual([
      ['practice', 1],
      ['pending', 1],
      ['unresolved', 1],
      ['empty', 11],
    ])
    for (const filter of ['pending', 'practice', 'unresolved'] as const) {
      const selected = projectInsight(graph, snapshot, reach, 'retest', filter)
      expect(selected.ranked.map((item) => item.node.id)).toEqual([7])
      expect(selected.badges.get(2)?.muted).toBe(true)
    }
    const missing = projectInsight(graph, snapshot, reach, 'material', 'empty')
    expect(missing.ranked.map((item) => item.node.id)).not.toContain(7)
    expect(missing.ranked.slice(0, 2).map((item) => [item.node.id, item.reach])).toEqual([
      [2, 8],
      [1, 7],
    ])
  })

  it('keeps partial readings distinct from zero counts, including missing sparse rows', () => {
    const source = { ...snapshot, partialMaterials: true, partialNotebook: true }
    for (const layer of ['retest', 'material', 'observation', 'design'] as const) {
      const view = projectInsight(graph, source, prerequisiteReach(graph), layer)
      expect(view.badges.get(1)?.text).toBe('待核对')
      expect(view.badges.get(7)?.text).toContain(layer === 'observation' ? '≥4' : '≥1')
    }
  })

  it('refuses wrong-class, stale, foreign, duplicated or internally inconsistent counts', () => {
    expect(isCurrent(snapshot, 91, 91, 3, graph)).toBe(true)
    expect(isCurrent(snapshot, 91, 92, 3, graph)).toBe(false)
    expect(isCurrent(snapshot, 91, 91, 4, graph)).toBe(false)
    for (const nodes of [
      [row, row],
      [{ ...row, nodeId: 300 }],
      [{ ...row, pending: 4 }],
      [{ ...row, quotes: -3 }],
    ]) {
      expect(isCurrent({ ...snapshot, nodes }, 91, 91, 3, graph)).toBe(false)
    }
  })
})
