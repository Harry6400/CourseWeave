import { expect, it } from 'vitest'
import { indexGraph } from '../../src/teaching/graph/topology'
import { partitionGraph } from '../../src/teaching/graph/atlas/units'
import { meshLayout } from '../../src/teaching/graph/atlas/mesh'
import { offsetMesh } from '../../src/teaching/graph/atlas/useMeshDrag'
import { arrival, ripple, traversalEdge } from '../../src/teaching/graph/atlas/ripple'
import { layerScroll } from '../../src/teaching/graph/atlas/useTraversal'
import type { GraphInsight } from '../../src/teaching/api/graphInsight'
import sample from './courseSample.json'
import { example } from './graphExample'

const index = indexGraph(sample.nodes, sample.edges, [])
const parts = partitionGraph(index)
it('keeps each unit in the same area when the layer controls take space', () => {
  const initial = meshLayout(index, parts, 720, 393)
  const player = meshLayout(index, parts, 720, 356)
  for (const [i, hub] of initial.hubs.entries()) {
    expect(Math.abs(player.hubs[i].x - hub.x)).toBeLessThan(15)
    expect(Math.abs(player.hubs[i].y - hub.y)).toBeLessThan(44)
  }
})
it('follows the highlighted branch on small screens without moving a readable layer', () => {
  expect(layerScroll([470, 530], 0, 240, 750)).toBe(380)
  expect(layerScroll([470, 530], 390, 240, 750)).toBe(390)
  expect(layerScroll([460, 40, 650], 0, 240, 750)).toBe(340)
  expect(layerScroll([730], 0, 240, 750)).toBe(510)
  expect(layerScroll([50], 0, 420, 420)).toBe(0)
})
it('lights only edges that reach the next layer in traversal order', () => {
  const g = diamond([[1, 5], [4, 5]])
  const parts = partitionGraph(g)
  const forward = ripple(g, parts, 1, 'after')
  const backward = ripple(g, parts, 5, 'before')
  expect(arrival(forward, 2, 4, 2)).toBe(true)
  expect(arrival(forward, 4, 5, 2)).toBe(false)
  expect(arrival(backward, 4, 5, 1)).toBe(true)
  expect(arrival(backward, 1, 2, 2)).toBe(false)
})
it.each([
  [304, 450],
  [720, 355],
  [720, 390],
  [940, 532],
])('places every topic inside a %i by %i network with real links', (w, h) => {
  const g = meshLayout(index, parts, w, h)
  expect(g.hubs).toHaveLength(14)
  expect(g.nodes).toHaveLength(112)
  expect(g.omitted.size).toBe(0)
  expect(g.links).toHaveLength(233)
  expect(g.nodes).toEqual(meshLayout(index, parts, w, h).nodes)
  for (const p of g.nodes) {
    expect(p.x).toBeGreaterThanOrEqual(13)
    expect(p.y).toBeGreaterThanOrEqual(12)
    expect(p.x).toBeLessThanOrEqual(w - 13)
    expect(p.y).toBeLessThanOrEqual(g.height - 13)
    expect(g.nodes.some((q) => q !== p && Math.hypot(p.x - q.x, p.y - q.y) < p.radius + q.radius)).toBe(false)
  }
  const moved = offsetMesh(g, { unit: g.hubs[0].unit.id, x: 20, y: 20 }, w)
  expect(moved.hubs[0].x - g.hubs[0].x).toBeCloseTo(20)
  expect(moved.hubs[1]).toBe(g.hubs[1])
  for (const l of moved.links) {
    expect(l.a).toBe(moved.points.get(l.a.id))
    expect(l.b).toBe(moved.points.get(l.b.id))
  }
})
function diamond(extra: number[][] = []) {
  const links = [[1, 2], [1, 3], [2, 4], [3, 4], [4, 5], [6, 7], [7, 6], ...extra]
  return indexGraph(
    example.nodes,
    links.map(([sourceNodeId, targetNodeId], id) => ({
      id,
      sourceNodeId,
      targetNodeId,
      relationType: id === 4 ? 'RELATED' : 'PREREQUISITE',
      weight: 1,
    })),
    [],
  )
}
it('keeps cross-links out of the highlighted history in both directions', () => {
  const g = diamond([[2, 3]])
  const parts = partitionGraph(g)
  const down = ripple(g, parts, 1, 'after')
  const up = ripple(g, parts, 4, 'before')
  for (const wave of [up, down]) {
    expect(traversalEdge(wave, 2, 3, 1)).toBe('other')
    expect(traversalEdge(wave, 2, 3, 2)).toBe('other')
    expect(traversalEdge(wave, 1, 2, 2)).toBe(wave === up ? 'current' : 'past')
    expect(traversalEdge(wave, 3, 4, 2)).toBe(wave === up ? 'past' : 'current')
    expect(wave.layers[2]).toHaveLength(1)
  }
})
it('deduplicates shared steps, ignores unrelated cycles and only prioritizes verified observations', () => {
  const g = diamond(),
    units = partitionGraph(g)
  const report: GraphInsight = {
    courseId: 91,
    classId: 91,
    graphVersion: 3,
    revision: 1,
    partialMaterials: false,
    partialNotebook: false,
    nodes: [{ nodeId: 3, quotes: 0, designs: 1, observed: 3, passed: 1, needsPractice: 2, pending: 0 }],
  }
  expect(ripple(g, units, 1, 'after', report)).toMatchObject({ layers: [[1], [3, 2], [4]], follow: [3, 4] })
  expect(ripple(g, units, 1, 'after', { ...report, partialNotebook: true }).follow).toEqual([2, 4])
  expect(ripple(g, units, 4, 'before').layers).toEqual([[4], [2, 3], [1]])
  expect(ripple(g, units, 6, 'before').issue).toContain('先修环')
  expect(ripple(g, units, 999, 'after').issue).toBeTruthy()
})
it.each([
  [99, 3],
  [3, 99],
])('declines a broken propagation %i to %i', (a, b) => {
  const g = diamond([[a, b]])
  expect(ripple(g, partitionGraph(g), 1, 'after').issue).toContain('缺失')
})
