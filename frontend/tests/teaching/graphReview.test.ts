import { flushPromises, mount } from '@vue/test-utils'
import { expect, it, vi } from 'vitest'
import GraphImportDialog from '../../src/teaching/components/GraphImportDialog.vue'

const generate = vi.hoisted(() => vi.fn())
const confirm = vi.hoisted(() => vi.fn())
vi.mock('../../src/teaching/api/knowledge', () => ({
  generateKnowledgeGraphDraft: generate,
  confirmKnowledgeGraph: confirm,
}))

it('omits conflicts and unchecked nodes, pruning relations and preventing empty import', async () => {
  const wrapper = mount(GraphImportDialog, {
    props: { modelValue: true, courseId: 23, append: true },
    global: { stubs: {
      ElDialog: { template: '<section><slot/><slot name="footer"/></section>' },
      ElButton: { template: '<button><slot/></button>' }, ElAlert: true,
    } },
  })
  const source = new File(['A B C'], 'lesson.md')
  const input = wrapper.get('input[type=file]')
  Object.defineProperty(input.element, 'files', { value: [source] })
  await input.trigger('change')
  generate.mockResolvedValue({ data: {
    id: 'preview', conflicts: [{ code: 'A', reason: '已有同名知识点' }],
    draft: {
      nodes: ['A', 'B', 'C'].map(code => ({ code, name: code, parentCode: code === 'C' ? 'B' : null })),
      edges: [{ sourceCode: 'B', targetCode: 'C', relationType: 'PREREQUISITE' }],
    },
  } })
  const submit = () => wrapper.findAll('button').at(-1)!
  await submit().trigger('click')
  await flushPromises()
  expect(generate).toHaveBeenCalledWith(23, source, true)
  const [a, b, c] = wrapper.findAll('input[type=checkbox]')
  expect(a!.attributes()).toHaveProperty('disabled')
  expect(wrapper.text()).toContain('已有同名知识点')
  expect(wrapper.text()).toContain('先于')
  await b!.setValue(false)
  expect(wrapper.text()).not.toContain('先于')
  expect(wrapper.text()).toContain('上级未选')
  await c!.setValue(false)
  expect(submit().attributes()).toHaveProperty('disabled')
  expect(confirm).not.toHaveBeenCalled()
  await c!.setValue(true)
  await submit().trigger('click')
  await flushPromises()
  expect(confirm).toHaveBeenCalledWith('preview', 23, ['C'])
  expect(wrapper.emitted('confirmed')).toHaveLength(1)
  wrapper.unmount()
})
