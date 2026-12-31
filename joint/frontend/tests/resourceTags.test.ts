import { afterEach, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import ResourceTags from '../src/components/teaching/ResourceTags.vue'
import { inspect, type Inspection } from '../src/api/teaching'

vi.mock('../src/api/teaching', () => ({ inspect: vi.fn() }))
enableAutoUnmount(afterEach)
afterEach(() => vi.resetAllMocks())

const second = { location: '第2页', text: '按名称传值 关键字参数通过形参名称指定传值对象' }
const inspection: Inspection = {
  version: 1, localModel: false, batches: [],
  matches: [
    { id: 1, name: '返回值', evidence: { location: '第1页', text: '返回值' } },
    { id: 2, name: '关键字参数', evidence: { location: '第2页', text: '关键字参数的顺序' }, alternatives: [second] },
  ],
}
const pdf = (name: string) => new File([''], name + '.pdf')

function render() {
  return mount(ResourceTags, {
    props: { file: pdf('订单'), modelValue: [8] },
    global: { plugins: [ElementPlus] },
  })
}

it('预览不改关联，切换知识点后仍保留选中的同页原文', async () => {
  vi.mocked(inspect).mockResolvedValue(inspection)
  const wrapper = render()
  await flushPromises()
  const preview = wrapper.get('[aria-label="查看关键字参数原文"]')
  await preview.trigger('click')
  expect(wrapper.emitted('update:modelValue')).toBeUndefined()
  expect(wrapper.findAll('.passage')).toHaveLength(2)
  await wrapper.get('.passages button').trigger('click')
  expect(wrapper.emitted('update:modelValue')).toEqual([[[8, 2]]])
  await wrapper.setProps({ modelValue: [8, 2] })
  await wrapper.findAll('.passage input')[1]!.setValue()
  await wrapper.get('[aria-label="查看返回值原文"]').trigger('click')
  await preview.trigger('click')
  expect(wrapper.get('.passage input:checked').attributes('value')).toBe('1')
  expect(wrapper.vm.matches()[1]?.evidence).toEqual(second)
  await wrapper.setProps({ file: pdf('另一份课件') })
  await flushPromises()
  expect(wrapper.vm.matches()[1]?.evidence).toEqual(inspection.matches[1]?.evidence)
})

it('切换文件后忽略旧结果，分析失败仍可手动关联', async () => {
  let resolveOld!: (result: Inspection) => void
  vi.mocked(inspect).mockReturnValueOnce(new Promise(resolve => { resolveOld = resolve }))
    .mockRejectedValueOnce(new Error('unavailable'))
  const wrapper = render()
  await wrapper.setProps({ file: pdf('另一份课件') })
  resolveOld(inspection)
  await flushPromises()
  expect(wrapper.vm.matches()).toEqual([])
  expect(wrapper.text()).toContain('可手动关联')
  expect(wrapper.emitted('update:modelValue')).toBeUndefined()
})
