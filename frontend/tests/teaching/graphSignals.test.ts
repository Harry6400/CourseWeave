import { mount } from '@vue/test-utils'
import { defineComponent, nextTick, reactive, ref } from 'vue'
import { afterEach, expect, it, vi } from 'vitest'
import CoursePanorama from '../../src/teaching/graph/atlas/CoursePanorama.vue'
import { meshLayout } from '../../src/teaching/graph/atlas/mesh'
import { at, parentLinks, route, routeBends } from '../../src/teaching/graph/atlas/routes'
import { signalRoutes } from '../../src/teaching/graph/atlas/signals'
import { captionSize, namedLayout, unitSize } from '../../src/teaching/graph/atlas/topicLabels'
import { zoomAround } from '../../src/teaching/graph/atlas/useMeshViewport'
import { partitionGraph, unitOrder } from '../../src/teaching/graph/atlas/units'
import { between } from '../../src/teaching/graph/atlas/useMeshUpdate'
import { indexGraph } from '../../src/teaching/graph/topology'
import { useViewport } from '../../src/teaching/graph/useViewport'
import sample from './courseSample.json'

const index = indexGraph(sample.nodes, sample.edges, [])
const parts = partitionGraph(index)
const mesh = meshLayout(index, parts, 720, 390)
const extra = { ...sample.nodes[0], id: 501, nodeCode: 'NEST', nodeName: '字段类型检查', parentId: 1 }
const edge = { id: 999, sourceNodeId: 1, targetNodeId: 501, relationType: 'CONTAINS' }
const revised = indexGraph([...sample.nodes, extra], [...sample.edges, edge], [])
const updated = meshLayout(revised, partitionGraph(revised), 720, 390, 501, mesh.slots)

afterEach(() => {
  vi.unstubAllGlobals()
  vi.useRealTimers()
})

it('retains unit slots across wide mode and additions, with the real parent for a nested child', () => {
  const wide = meshLayout(index, parts, 960, 560, 1, mesh.slots)
  expect(wide.slots).toEqual(mesh.slots)
  expect(updated.slots).toEqual(mesh.slots)
  expect(parentLinks(revised, updated).find(l => l.id === extra.id)?.parent).toBe(1)
  expect(parentLinks(revised, updated)).toHaveLength(113)
  for (const t of [0, 0.5, 1]) {
    const frame = between(mesh, updated, t)
    for (const l of frame.links) {
      expect(frame.points.get(l.a.id)).toBe(l.a)
      expect(frame.points.get(l.b.id)).toBe(l.b)
    }
  }
  const child = between(mesh, updated, 0).points.get(501)!
  const root = mesh.hubs.find(h => h.unit.id === child.group)!
  expect([child.x, child.y]).toEqual([root.x, root.y])
  expect(between(mesh, updated, 1).points.get(501)).toEqual(updated.points.get(501))
})

it('splits overlapping relations and sends only bounded prerequisite signals on their own curves', () => {
  const first = mesh.links.find(l => l.prior)!
  const other = { ...first, prior: false, id: 99991, a: first.b, b: first.a }
  const bends = routeBends({ ...mesh, links: [first, other] })
  const midpoint = (l: typeof first) => at(route(l.a, l.b, bends.get(l.id)!), 0.5)
  expect(midpoint(first)).not.toEqual(midpoint(other))
  const sources = mesh.links.map(l => ({
    ...l, curve: route(l.a, l.b, 0.12), hot: false, one: false,
    suggested: l.id === first.id, front: l.id === first.id || !l.prior,
  }))
  const paths = signalRoutes(sources, undefined, false, false)
  expect(paths.length).toBeGreaterThan(12)
  expect(paths.length).toBeLessThanOrEqual(36)
  expect(paths.every(p => index.edges.find(e => e.id === p.id)?.relationType === 'PREREQUISITE')).toBe(true)
  const back = signalRoutes(sources, undefined, true, true)
  expect(back.map(p => p.id)).toEqual([first.id])
  expect(back[0].reverse).toBe(true)
  expect(at(back[0].curve, 1)).toEqual({ x: first.b.x, y: first.b.y })
  expect(at(back[0].curve, 0)).toEqual({ x: first.a.x, y: first.a.y })
})

it('orders each unit by its actual prerequisites and withholds numbering for cycles', () => {
  for (const unit of parts.units) {
    const order = unitOrder(index, unit.id)
    expect(order).toHaveLength(8)
    for (const id of order) {
      for (const prior of index.before.get(id) ?? []) {
        if (order.includes(prior)) expect(order.indexOf(prior)).toBeLessThan(order.indexOf(id))
      }
    }
  }
  const ai = sample.nodes.find(n => n.nodeCode === 'AI01')!
  const reverse = { id: 500, sourceNodeId: ai.id + 1, targetNodeId: ai.id, relationType: 'PREREQUISITE' }
  const loop = indexGraph(sample.nodes, [...sample.edges, reverse], [])
  expect(unitOrder(loop, ai.parentId!)).toEqual([])
  const another = { ...extra, parentId: ai.parentId }
  const more = indexGraph([...sample.nodes, another], [...sample.edges, { ...reverse, targetNodeId: another.id }], [])
  expect(unitOrder(more, ai.parentId!)).toHaveLength(9)
  expect(unitOrder(more, ai.parentId!).at(-1)).toBe(another.id)
})

it('uses clockwise positions around each AI title without moving nodes on selection', () => {
  const layout = namedLayout(index, parts)
  for (const h of layout.hubs.slice(-2)) {
    const order = unitOrder(index, h.unit.id)
    const angles = order.map(id => {
      const p = layout.points.get(id)!
      return (Math.atan2(p.y - h.y, p.x - h.x) + Math.PI * 2.875) % (2 * Math.PI)
    })
    expect(angles).toEqual([...angles].sort((a,b) => a - b))
  }
})

it('reserves a name for every point in course coordinates beyond the initial screen', () => {
  const graph = namedLayout(index, parts)
  const labels = [
    ...graph.nodes.map(p => ({ ...p, ...captionSize(p.node.nodeName) })),
    ...graph.hubs.map(p => ({ ...p, ...unitSize(p.unit.label) })),
  ]
  expect(labels.length).toBe(index.nodes.length)
  expect(Math.max(...labels.map(p => p.x)) - Math.min(...labels.map(p => p.x))).toBeGreaterThan(1200)
  for (const p of labels) {
    // Include both the highlighted point and its two-pixel label padding.
    const top = 'unit' in p ? p.y - p.height / 2 : p.y - 18
    const bottom = 'unit' in p ? p.y + p.height / 2 : p.y + 25 + p.height
    const collision = labels.find(q => q !== p && Math.abs(p.x - q.x) < (p.width + q.width) / 2 &&
      top < ('unit' in q ? q.y + q.height / 2 : q.y + 25 + q.height) &&
      bottom > ('unit' in q ? q.y - q.height / 2 : q.y - 18))
    expect(collision && [p.x, p.y, collision.x, collision.y]).toBeUndefined()
  }
})

it.each([0.1, 0.8, 1.3, 3])('keeps the world point beneath the pointer on zoom by %f', factor => {
  const camera = { x: -431, y: 43, scale: 1.1 }
  const pivot = { x: 203, y: 170 }
  const result = zoomAround(camera, pivot, factor)
  expect(result.scale).toBeGreaterThanOrEqual(0.5)
  expect(result.scale).toBeLessThanOrEqual(2)
  for (const key of ['x', 'y'] as const)
    expect((pivot[key] - result[key]) / result.scale).toBeCloseTo((pivot[key] - camera[key]) / camera.scale)
})

it('reports a committed addition once, even with reduced motion, without resetting the theme', async () => {
  vi.useFakeTimers()
  vi.stubGlobal('ResizeObserver', class { observe() {} disconnect() {} })
  vi.stubGlobal('matchMedia', () => ({ matches: true }))
  const wrapper = mount(CoursePanorama, {
    props: { index, parts, selected: 1, wide: false }, global: { stubs: { ElIcon: true } },
  })
  try {
    expect(wrapper.find('canvas').exists()).toBe(false)
    expect(wrapper.find('.notice').exists()).toBe(false)
    expect(wrapper.find('.panorama.dark').exists()).toBe(false)
    await wrapper.get('[aria-label="深色画布"]').trigger('click')
    await wrapper.setProps({ index: revised, parts: partitionGraph(revised), selected: extra.id })
    expect(wrapper.get('.joined').attributes('aria-label')).toBe('定位字段类型检查')
    expect(wrapper.get('.notice').text()).toContain('新加入 字段类型检查 · 新增 1 条关系')
    expect(wrapper.find('.panorama.dark').exists()).toBe(true)
    await vi.advanceTimersByTimeAsync(5300)
    expect(wrapper.find('.notice').exists()).toBe(false)
    await wrapper.setProps({ selected: 2 })
    expect(wrapper.find('.joined').exists()).toBe(false)
  } finally {
    wrapper.unmount()
  }
})

it('preserves the selected screen position and zoom on a live revision in the same unit', async () => {
  const frame = reactive({ nodes: sample.nodes.slice(0, 7), edges: sample.edges.slice(0, 0),
    storageKey: '', graphVersion: 4, active: 3 })
  let view!: ReturnType<typeof useViewport>
  const wrapper = mount(defineComponent({
    setup() {
      view = useViewport(frame, ref(undefined), () => {}, ref(true))
      return () => null
    },
  }))
  try {
    view.size.value = { width: 720, height: 410 }
    view.zoom(1.6)
    const position = () => {
      const p = view.points.value.get(3)!
      return [p.x * view.scale.value + view.offset.value.x, p.y * view.scale.value + view.offset.value.y]
    }
    const previous = position()
    frame.nodes = sample.nodes.slice(0, 8)
    frame.graphVersion++
    await nextTick()
    expect(view.scale.value).toBe(1.6)
    expect(position()[0]).toBeCloseTo(previous[0])
    expect(position()[1]).toBeCloseTo(previous[1])
  } finally {
    wrapper.unmount()
  }
})
