import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { mount } from '@vue/test-utils'
import { ElDatePicker, ElInput, ElSelect } from 'element-plus'
import { h, nextTick } from 'vue'
import { expect, it } from 'vitest'

it('highlights the whole field once when focus moves through nested form controls', async () => {
  const sheet = document.createElement('style')
  sheet.textContent = readFileSync(resolve(import.meta.dirname, '../src/style.css'), 'utf8')
  document.head.append(sheet)
  const form = mount({
    render: () => h('div', [
      h(ElSelect, { filterable: true }),
      h(ElSelect),
      h(ElInput),
      h(ElDatePicker, { type: 'daterange' }),
      h(ElInput, { type: 'textarea' }),
      h('button', { type: 'submit' }, '搜索'),
    ]),
  }, { attachTo: document.body })
  try {
    const fields = form.element.querySelectorAll<HTMLInputElement>('.el-select__input, .el-input__inner, .el-range-input')
    expect(fields).toHaveLength(5)
    for (const input of fields) {
      input.focus()
      await nextTick()
      expect(document.activeElement).toBe(input)
      const field = input.closest('.el-select__wrapper, .el-input__wrapper')!
      expect(getComputedStyle(input).outline).not.toContain('solid')
      expect(getComputedStyle(field).outline).toContain('solid')
    }
    for (const selector of ['textarea', 'button[type=submit]']) {
      const control = form.get(selector).element as HTMLElement
      control.focus()
      expect(getComputedStyle(control).outline).toContain('solid')
    }
    expect(form.element.querySelector('.el-input__wrapper:focus-within')).toBeNull()
  } finally {
    form.unmount()
    sheet.remove()
  }
})
