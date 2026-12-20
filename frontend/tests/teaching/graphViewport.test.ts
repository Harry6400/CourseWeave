import { nextTick } from 'vue'
import { mount } from '@vue/test-utils'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import CoursePanorama from '../../src/teaching/graph/atlas/CoursePanorama.vue'
import { indexGraph } from '../../src/teaching/graph/topology'
import { partitionGraph } from '../../src/teaching/graph/atlas/units'
import sample from './courseSample.json'

const index = indexGraph(sample.nodes, sample.edges, [])
const parts = partitionGraph(index)

beforeEach(() => {
  vi.stubGlobal('ResizeObserver', class { observe() {} disconnect() {} })
  vi.stubGlobal('matchMedia', () => ({ matches: true }))
})
afterEach(() => vi.unstubAllGlobals())

function open() {
  const wrapper = mount(CoursePanorama, {
    props: { index, parts, selected: 1, wide: false }, global: { stubs: { ElIcon: true } },
  })
  const stage = wrapper.get('.stage')
  const position = () => {
    const style = (wrapper.get('.scene').element as HTMLElement).style.transform
    const [x, y, , scale] = style.match(/-?[\d.]+(?=px|\))/g)!.map(Number)
    return { x, y, scale }
  }
  function checkCenter(id: number) {
    const { x, y, scale } = position()
    const dot = wrapper.get('[data-point="' + id + '"]').element as HTMLElement
    expect(x + parseFloat(dot.style.left) * scale).toBeCloseTo(360)
    expect(y + parseFloat(dot.style.top) * scale).toBeCloseTo(193)
    expect(dot.classList.contains('lit')).toBe(true)
  }
  return { wrapper, stage, position, checkCenter }
}

it('centres consecutive clicks at the current zoom, highlights exactly one hop and clears in place', async () => {
  const { wrapper, stage, position, checkCenter } = open()
  try {
    checkCenter(1)
    await wrapper.get('[aria-label="放大图谱"]').trigger('click')
    for (const id of [7, 2, 39]) {
      const dot = wrapper.get('[data-point="' + id + '"]')
      const before = position()
      await dot.trigger('click')
      expect(wrapper.emitted('choose')?.at(-1)).toEqual([id])
      await wrapper.setProps({ selected: id })
      checkCenter(id)
      expect(position()).not.toEqual(before)
      expect(position().scale).toBeCloseTo(1.2)
      const neighbours = new Set(index.incident.get(id)?.map(e =>
        e.sourceNodeId === id ? e.targetNodeId : e.sourceNodeId))
      for (const el of wrapper.findAll('.leaf')) {
        const other = Number(el.attributes('data-point'))
        if (other === id) continue
        expect(el.classes('near')).toBe(neighbours.has(other))
        expect((el.element as HTMLElement).style.opacity).toBe(neighbours.has(other) ? '1' : '0.25')
      }
    }
    const destination = position()
    await stage.trigger('click')
    expect(wrapper.findAll('.near')).toHaveLength(0)
    expect(position()).toEqual(destination)
    expect(wrapper.emitted('enter')).toBeUndefined()
    await wrapper.get('footer .action').trigger('click')
    expect(wrapper.emitted('enter')).toHaveLength(1)
  } finally { wrapper.unmount() }
})

it('allows pan and two-finger zoom without turning a drag into a node selection', async () => {
  const { wrapper, position, stage, checkCenter } = open()
  const target = wrapper.get('.leaf')
  try {
    const before = position()
    async function send(element: Element, type: string, state: PointerEventInit) {
      element.dispatchEvent(new PointerEvent(type, { ...state, bubbles: true }))
      await nextTick()
    }
    const pointer = { pointerId: 1, button: 0, clientX: 120, clientY: 96 }
    await send(target.element, 'pointerdown', pointer)
    await send(target.element, 'pointermove', { ...pointer, clientX: 200, clientY: 86 })
    await send(target.element, 'pointerup', pointer)
    await send(target.element, 'click', { detail: 1 })
    expect(position().x - before.x).toBeCloseTo(80)
    expect(position().y - before.y).toBeCloseTo(-10)
    expect(wrapper.emitted('choose')).toBeUndefined()
    await send(stage.element, 'pointerdown', pointer)
    await send(stage.element, 'pointerdown', { ...pointer, pointerId: 2, clientX: 220 })
    await send(stage.element, 'pointermove', { ...pointer, pointerId: 2, clientX: 270 })
    expect(position().scale).toBeCloseTo(1.5)
    await send(stage.element, 'pointercancel', pointer)
    await send(stage.element, 'pointercancel', { ...pointer, pointerId: 2 })
    await wrapper.get('[aria-label="回到当前节点"]').trigger('click')
    expect(position().scale).toBe(1)
    checkCenter(1)
  } finally { wrapper.unmount() }
})
