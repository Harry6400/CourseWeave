import { selectField } from './selectField'
import { mount } from '@vue/test-utils'
import { nextTick } from 'vue'
import { expect, it, vi } from 'vitest'
import CoursePanorama from '../../src/teaching/graph/atlas/CoursePanorama.vue'
import { indexGraph } from '../../src/teaching/graph/topology'
import { partitionGraph } from '../../src/teaching/graph/atlas/units'
import { example } from './graphExample'

it('prioritizes the actual current edge even when it is last among 991 links', async () => {
  const nodes = Array.from({ length: 46 }, (_, i) => ({
    ...example.nodes[0], id: i + 1, nodeCode: 'T' + i, nodeName: '分支' + i,
  }))
  const edges = nodes.slice(0, 45).flatMap((a, i) => nodes.slice(i + 1, 45).map((b) => ({
    ...example.edges[0], id: a.id * 100 + b.id, sourceNodeId: a.id, targetNodeId: b.id, relationType: 'RELATED',
  })))
  edges.push({ ...example.edges[0], id: 9999, sourceNodeId: 46, targetNodeId: 1, relationType: 'PREREQUISITE' })
  const index = indexGraph(nodes, edges, [])
  const units = [0, 16, 32].map((start) => ({
    id: 100 + start, type: '章节' as const, label: '章节' + start, members: nodes.slice(start, start + 16),
  }))
  const unitOf = new Map(units.flatMap((unit) => unit.members.map((node) => [node.id, unit] as const)))
  vi.stubGlobal('ResizeObserver', class { observe() {} disconnect() {} })
  const wrapper = mount(CoursePanorama, {
    props: { index, parts: { units, unitOf, bridges: [] }, selected: 46, wide: true },
    global: { stubs: { ElIcon: true } },
  })
  try {
    wrapper.vm.init('after')
    await nextTick()
    const lines = wrapper.findAll('.threads > g[opacity]')
    expect(lines).toHaveLength(900)
    expect(lines.filter((line) => line.attributes('opacity') === '1')).toHaveLength(1)
    expect(lines.at(-1)!.get('path').attributes('stroke-dasharray')).toBeUndefined()
    expect(wrapper.text()).toContain('部分点线已折叠')
    expect(wrapper.text()).toContain('已显示 900 / 991 条关系')
    expect(wrapper.get('.examples').text()).toContain('分支0')
  } finally {
    wrapper.unmount()
    vi.unstubAllGlobals()
  }
})

it('opens paths beyond the first forty, filters the whole layer and resets on navigation', async () => {
  const nodes = Array.from({ length: 62 }, (_, id) => ({
    ...example.nodes[0]!,
    id: id + 1,
    nodeCode: 'PY-' + id,
    nodeName: '分支' + id,
  }))
  const edges = nodes.slice(1).map(({ id }) => ({
    ...example.edges[0]!,
    id,
    sourceNodeId: id === 62 ? 2 : 1,
    targetNodeId: id,
  }))
  const index = indexGraph(nodes, edges, [])
  vi.stubGlobal('ResizeObserver', class { observe() {} disconnect() {} })
  const wrapper = mount(CoursePanorama, {
    props: { index, parts: partitionGraph(index), selected: 1, wide: true },
    global: { stubs: { ElIcon: true } },
  })
  try {
    wrapper.vm.init('after')
    await nextTick()
    expect(wrapper.findAll('.examples button')).toHaveLength(40)
    await selectField(wrapper, '本层知识点范围').choose(1)
    expect(wrapper.findAll('.examples button')).toHaveLength(20)
    await wrapper.get('.examples button').trigger('click')
    const search = wrapper.get('[aria-label="筛选本层知识点"]')
    await search.setValue('py-60')
    expect(wrapper.get('.examples').text()).toContain('分支60')
    await wrapper.get('.examples button').trigger('click')
    expect(wrapper.emitted('path')).toEqual([[42, 1], [61, 1]])
    await search.setValue('不存在')
    expect(wrapper.get('.examples').text()).toContain('无匹配')
    await wrapper.get('[aria-label="推演层数"]').setValue('2')
    expect(wrapper.get('.examples').text()).toContain('分支61')
    await wrapper.get('[aria-label="推演层数"]').setValue('1')
    expect(wrapper.findAll('.examples button')).toHaveLength(40)
  } finally {
    wrapper.unmount()
    vi.unstubAllGlobals()
  }
})
