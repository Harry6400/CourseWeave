import { flushPromises, mount } from '@vue/test-utils'
import { expect, it } from 'vitest'
import ElementPlus from 'element-plus'
import ClassroomPath from '../../src/teaching/graph/ClassroomPath.vue'
import cards from '../../src/teaching/graph/pythonCards.json'
import { indexGraph, learningPath } from '../../src/teaching/graph/topology'
import { example } from './graphExample'

const graph = indexGraph(example.nodes, example.edges, [])
function open(id: number, custom = false) {
  const selected = custom
    ? indexGraph(
        [
          {
            ...example.nodes[id - 1],
            nodeName: '自定义节点',
            sourceQuote: '受限引文',
            description: '教师备忘',
          },
        ],
        [],
        [],
      )
    : graph
  return mount(ClassroomPath, {
    props: { graph: selected, order: learningPath(selected, id).order, preview: custom },
    global: { plugins: [ElementPlus], stubs: { ElDialog: { template: '<div><slot/></div>' } } },
  })
}

it('preserves Python whitespace, hides answers on each step, and carries only flagged points to preparation', async () => {
  const wrapper = open(7)
  try {
    const press = async (key: string) => wrapper.get('.stage').trigger('keydown', { key })
    const order = learningPath(graph, 7).order
    for (const id of order) {
      const card = cards.find((c) => c.topic === graph.byId.get(id)?.nodeName)!
      expect(wrapper.get('code').element.textContent).toBe(card.code)
      expect(wrapper.find('.answer').exists()).toBe(false)
      await press(' ')
      expect(wrapper.get('.answer').element.textContent).toBe(card.result)
      if (id === 1 || id === 7) await wrapper.get('footer [aria-pressed]').trigger('click')
      await press('ArrowRight')
    }
    expect(wrapper.get('.topics').findAll('[aria-pressed=true]')).toHaveLength(2)
    await wrapper.get('main .primary').trigger('click')
    expect(wrapper.emitted('prepare')).toEqual([[[1, 7]]])
  } finally {
    wrapper.unmount()
  }
})

it('uses a neutral question for custom material and excludes teacher notes and source excerpts', async () => {
  const wrapper = open(4, true)
  try {
    await wrapper.get('.reveal').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('最小例子')
    expect(wrapper.text()).not.toMatch(/受限引文|教师备忘/)
    expect(wrapper.find('code').exists()).toBe(false)
    await wrapper.get('.stage').trigger('keydown', { key: 'ArrowRight' })
    expect(wrapper.text()).toContain('模板仅供试讲')
    expect(wrapper.find('main .primary').exists()).toBe(false)
  } finally {
    wrapper.unmount()
  }
})
