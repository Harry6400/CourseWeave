import { afterEach, expect, it } from 'vitest'
import { edgeCurve, graphModel, layoutKey, placeNodes, readPositions } from '../../src/teaching/graphModel'
import type { CourseResource } from '../../src/teaching/api/resources'

const nodes = ['连接', '双键内连接', '键的选择'].map((nodeName, i) => ({
  id: i + 1, courseId: 8, nodeName, level: i ? 2 : 1, parentId: i ? 1 : null,
}))
const graph = { nodes, edges: [
  { id: 5, sourceNodeId: 1, targetNodeId: 2, relationType: 'CONTAINS' },
  { id: 6, sourceNodeId: 3, targetNodeId: 2, relationType: 'PRECEDES' },
  { id: 7, sourceNodeId: 3, targetNodeId: 99, relationType: 'RELATED' },
] }
const resource = (id: number, ids: string) => ({ id, knowledgeNodeIdsJson: ids } as CourseResource)

it('keeps edge identity and direction, never treating a parent as a prerequisite', () => {
  const model = graphModel(graph, [])
  expect(model.nodes[1]?.prerequisites).toEqual(['键的选择'])
  expect(model.edges.map(edge => [edge.id, edge.source, edge.target, edge.relation])).toEqual([
    [5, '1', '2', '包含'], [6, '3', '2', '前置'],
  ])
  // A missing code or description must not turn placeholder text into persisted content.
  expect(model.nodes[0]).toMatchObject({ code: '', description: '' })
})

it('distinguishes unavailable resources from an empty list and tolerates old JSON', () => {
  expect(graphModel(graph, null).nodes[0]?.resourceCount).toBe('—')
  const model = graphModel(graph, [resource(1, '[2,2,"2",3]'), resource(2, 'not JSON'), resource(3, '[2]')])
  expect(model.nodes.map(n => n.resourceCount)).toEqual([0, 2, 1])
  expect(model.nodes[1]?.resources.map(r => r.id)).toEqual([1, 3])
})

afterEach(() => localStorage.clear())

it('isolates saved positions by teacher and course, ignoring missing or malformed coordinates', () => {
  const key = layoutKey(7, 11)
  expect(layoutKey(undefined, 11)).toBe('')
  localStorage.setItem(key, '{bad')
  expect(readPositions(key)).toEqual({})
  localStorage.setItem(key, JSON.stringify({ 1: { x: .33, y: .4 }, 2: { x: 0 }, 3: { x: 2, y: 0 } }))
  expect(readPositions(layoutKey(8, 11))).toEqual({})
  expect(readPositions(layoutKey(7, 12))).toEqual({})
  const saved = readPositions(key)
  expect(saved).toEqual({ 1: { x: .33, y: .4 } })
  const view = graphModel(graph, []).nodes
  const pts = placeNodes(view, saved)
  expect(pts['1']).toEqual(saved['1'])
  expect(pts['3']?.x).toBeLessThan(pts['2']!.x)
  expect(placeNodes([...view].reverse(), saved)).toEqual(pts)
  expect(placeNodes(view, {})['1']).not.toEqual(pts['1'])
})

const sameLevel = ['连接键', '内连接', '左连接'].map((nodeName, i) => ({
  id: i + 1, courseId: 8, nodeName, level: 1,
}))
const depends = (sourceNodeId: number, targetNodeId: number) => ({
  id: sourceNodeId * 10 + targetNodeId, sourceNodeId, targetNodeId, relationType: 'PREREQUISITE',
})

it('separates two dependants of the same prerequisite, including portrait layouts', () => {
  const view = graphModel({ nodes: sameLevel, edges: [depends(1, 2), depends(1, 3)] }, []).nodes
  const pts = placeNodes(view, {})
  expect(pts['1']!.x).toBeLessThan(pts['2']!.x)
  expect(pts['2']!.x).toBe(pts['3']!.x)
  expect(pts['2']!.y).not.toBe(pts['3']!.y)
  const portrait = placeNodes(view, {}, true)
  expect(portrait['1']!.y).toBeLessThan(portrait['2']!.y)
  expect(portrait['2']!.x).not.toBe(portrait['3']!.x)
  expect(placeNodes(view, { 1: pts['1']! }, true)['1']).toEqual(pts['1'])
})

it('uses the longest prerequisite path, even with a shortcut, and tolerates legacy cycles', () => {
  const edges = [depends(1, 3), depends(1, 2), depends(2, 3)]
  const stages = () => graphModel({ nodes: sameLevel, edges }, []).nodes.map(n => n.stage)
  expect(stages()).toEqual([0, 1, 2])
  edges.push(depends(3, 1))
  expect(stages()).toEqual([0, 0, 0])
})

it('bends a shortcut around a middle node while keeping clear links straight', () => {
  const from = { x: 50, y: 200 }
  const to = { x: 550, y: 200 }
  const middle = { x: 300, y: 200 }
  const curve = edgeCurve(from, to, [from, middle, to], 86, 600, 400)!
  expect(Math.abs(curve) * 250).toBeGreaterThan(43)
  expect(edgeCurve(from, middle, [from, middle, to], 86, 600, 400)).toBeUndefined()
  expect(edgeCurve(from, from, [from, middle, to], 86, 600, 400)).toBeUndefined()
})
