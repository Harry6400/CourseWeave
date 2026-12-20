import { expect, it } from 'vitest'
import { lessonStars, signals, starLines, starBox } from '../../src/teaching/graph/atlas/lessonStars'
import { vector } from '../../src/teaching/graph/theme'
import { example } from './graphExample'
const { nodes, edges } = example

it.each([true, false])('keeps seats stable and reserves label space (portrait %s)', (portrait) => {
  for (let size = 4; size <= 17; size++) {
    const data = Array.from({ length: size }, (_, id) => ({ ...nodes[0], id: id + 1 }))
    const seats = lessonStars(data, edges, portrait)
    expect(seats).toEqual(lessonStars(data.reverse(), [...edges].reverse(), portrait))
    expect(seats.size).toBe(size)
    for (const point of seats.values())
      for (const other of seats.values()) {
        if (point === other) continue
        expect(Math.abs(point.x - other.x) >= starBox.w || Math.abs(point.y - other.y) > 84).toBe(true)
      }
  }
})

it('collects the real prerequisites then lights only the first three shortest hops', () => {
  const { start, land } = signals(nodes, edges, 4)
  expect([...start.keys()].sort((a, b) => a - b)).toEqual([2, 3, 7, 8, 11, 12])
  expect(start.get(2)).toBe(0)
  expect(start.get(7)).toBe(1)
  expect(land.get(10)).toBe(3)
  expect(land.has(9)).toBe(false)
  const chain = nodes
    .slice(1)
    .map((node, i) => ({ ...edges[0], id: i + 1, sourceNodeId: i + 1, targetNodeId: node.id }))
  expect([...signals(nodes, chain, 1).land.keys()]).toEqual([2, 3, 4])
  const cycle = { ...edges[0], id: 99, sourceNodeId: 7, targetNodeId: 4 }
  expect(signals(nodes, [...edges, cycle], 4).start.size).toBe(0)
  expect(signals(nodes, [...edges, { ...cycle, sourceNodeId: 808 }], 4).start.size).toBe(0)
})

it('uses the visible curved lines for SVG export and escapes labels without class evidence', () => {
  const points = lessonStars(nodes, edges)
  const parallel = { ...edges[0], id: 238, relationType: 'RELATED' }
  const links = starLines([edges[0], parallel], points)
  expect(links[0].d).not.toBe(links[1].d)
  const xml = vector(
    [{ ...nodes[0], nodeName: '<script> &' }, ...nodes.slice(1)],
    edges,
    points,
    false,
    starBox,
    true,
  )
  expect(xml).toContain(links[0].d)
  expect(xml).not.toContain('<script>')
  expect(xml).toContain('&lt;script&gt; &amp;')
  expect(xml).not.toContain(nodes[0].description)
})
