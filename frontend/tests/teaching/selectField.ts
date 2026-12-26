import { ElOption, ElSelect } from 'element-plus'
import type { VueWrapper } from '@vue/test-utils'

// Locate the named picker in this view, including lists teleported outside it.
export function selectField(view: VueWrapper, label: string) {
  const field = view.findAllComponents(ElSelect).find(item => item.props('ariaLabel') === label)
  if (!field) throw new Error('找不到选择框 ' + label)
  return {
    get value() { return field.props('modelValue') },
    get labels() { return field.findAllComponents(ElOption).map(item => item.props('label')) },
    async choose(value: string | number) {
      await field.get('.el-select__wrapper').trigger('click')
      const item = field.findAllComponents(ElOption).find(option => option.props('value') === value)
      if (!item) throw new Error(label + ' 没有可选值 ' + value)
      await item.trigger('click')
    },
  }
}
