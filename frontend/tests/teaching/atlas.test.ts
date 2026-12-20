import { expect, it } from 'vitest'
import { indexGraph } from '../../src/teaching/graph/topology'
import { partitionGraph, canSummarize } from '../../src/teaching/graph/atlas/units'
import { constellation } from '../../src/teaching/graph/atlas/constellation'
import { card, smallCard, portraitCard, neighbourhoodLayout } from '../../src/teaching/graph/layout'
import { lines, vector } from '../../src/teaching/graph/theme'
import { missingConcepts } from '../../src/teaching/graph/atlas/missingConcepts'
import { sampleAdditions } from './sampleAdditions'
import sample from './courseSample.json'
import { example } from './graphExample'

const g = indexGraph(sample.nodes, sample.edges, [])
const parts = partitionGraph(g)
it('counts every real node once and preserves the direction of cross-unit dependencies', () => {
  expect(canSummarize(parts)).toBe(true)
  expect(parts.unitOf.size).toBe(126)
  expect(parts.units.map((u) => u.members.length)).toEqual(Array(14).fill(9))
  expect(parts.unitOf.get(7)?.label).toBe('数据清洗与连接')
  const crossing = g.edges.filter(
    (e) =>
      e.relationType === 'PREREQUISITE' &&
      parts.unitOf.get(e.sourceNodeId) !== parts.unitOf.get(e.targetNodeId),
  )
  expect(parts.bridges.reduce((sum, b) => sum + b.prior, 0)).toBe(crossing.length)
  for (const edge of crossing) {
    expect(
      parts.bridges.some(
        (b) =>
          b.source === parts.unitOf.get(edge.sourceNodeId)?.id &&
          b.target === parts.unitOf.get(edge.targetNodeId)?.id &&
          b.prior > 0,
      ),
    ).toBe(true)
  }
  expect(canSummarize(partitionGraph(indexGraph(example.nodes, example.edges, [])))).toBe(false)
})
it.each([280, 540, 585, 720, 960, 1620])('keeps unit centres apart at %i px', (width) => {
  const { grid, height } = constellation(parts, width, 440)
  for (const p of grid) {
    expect(p.x).toBeGreaterThan(50)
    expect(p.x).toBeLessThan(width - 50)
    expect(p.y).toBeGreaterThan(45)
    expect(p.y).toBeLessThan(height - 65)
    for (const q of grid) if (p !== q) expect(Math.hypot(p.x - q.x, p.y - q.y)).toBeGreaterThan(108)
  }
})
it('uses hierarchy, then catalogue and finite neighbourhoods for custom and cyclic imports', () => {
  const nodes = sample.nodes
    .slice(0, 40)
    .map((n) => ({ ...n, parentId: null as number | null, catalogNodeId: n.id > 30 ? 6 : null }))
  nodes[0].parentId = 2
  nodes[1].parentId = 1
  const index = indexGraph(
    nodes,
    sample.edges.filter((e) => e.relationType !== 'CONTAINS'),
    [{ id: 6, title: '手工目录' }],
  )
  const groups = partitionGraph(index)
  expect(groups.unitOf.size).toBe(nodes.length)
  expect(groups.unitOf.get(1)).toBe(groups.unitOf.get(2))
  expect(groups.unitOf.get(37)?.label).toBe('手工目录')
  expect(groups.units.flatMap((u) => u.members)).toHaveLength(40)
})
it.each([card, smallCard, portraitCard])('keeps focused neighbours distinct in $w pixel cards', (box) => {
  for (let n = 4; n <= 13; n++) {
    const nodes = g.nodes.slice(0, n)
    const map = neighbourhoodLayout(nodes, g.edges, 1, box)!
    expect(map.size).toBe(n)
    for (const a of map.values())
      for (const b of map.values()) {
        if (a !== b) expect(Math.abs(a.x - b.x) >= box.w || Math.abs(a.y - b.y) >= box.h).toBe(true)
      }
    for (const l of lines(g.edges, map, box !== card, box)) expect(l.d).not.toMatch(/NaN|undefined/)
    expect(vector(nodes, g.edges, map, box !== card, box)).not.toMatch(/NaN|undefined/)
  }
})

it('traces missing prerequisites back from actual anchors, stopping at conflicts and excluding unrelated topics', () => {
  const items = sampleAdditions(example, sample, []).items
  const result = missingConcepts(items, sample, 7)
  expect(result.length).toBeGreaterThan(0)
  expect(result[0].selected).toBe(true)
  expect(result[0].depth).toBe(1)
  expect(result[0].targets.has('多键连接')).toBe(true)
  expect(result.map((x) => x.item.name)).toContain('表连接')
  expect(result.map((x) => x.item.name)).not.toContain('图例与图表导出')
  const blocked = items.map((t) => (t.code === 'PY74' ? { ...t, status: 'CONFLICT' as const } : t))
  expect(missingConcepts(blocked, sample, 7).map((x) => x.item.code)).not.toContain('PY74')
  expect(missingConcepts(sampleAdditions(sample, sample, []).items, sample, 7)).toEqual([])
})
