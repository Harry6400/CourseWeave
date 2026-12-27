import { afterEach, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { ElSelect } from 'element-plus'
import VideoCaptions from '../../src/teaching/components/VideoCaptions.vue'
import TeachingSelect from '../../src/teaching/components/TeachingSelect.vue'
import { selectField } from './selectField'

afterEach(() => document.body.replaceChildren())

it('keeps the empty filter and zero distinct from numeric teaching IDs', async () => {
  const view = mount(TeachingSelect, {
    attachTo: document.body,
    props: {
      label: '查看范围', modelValue: '',
      options: [{ value: '', label: '全部' }, { value: 0, label: '未归类' }, { value: 7, label: '七班' }],
    },
  })
  try {
    await flushPromises()
    const filter = selectField(view, '查看范围')
    expect(view.get('input[role="combobox"]').attributes('aria-label')).toBe('查看范围')
    expect(view.getComponent(ElSelect).props('filterable')).toBe(false)
    expect(view.get('.el-select__placeholder').text()).toBe('全部')
    await filter.choose(0)
    await view.setProps({ modelValue: 0 })
    await filter.choose(7)
    await view.setProps({ modelValue: 7 })
    await filter.choose('')
    expect(view.emitted('update:modelValue')).toEqual([[0], [7], ['']])
    expect(view.emitted('change')).toEqual([[0], [7], ['']])
  } finally { view.unmount() }
})

it('supports search, no results, keyboard selection and repeated use of an example launcher', async () => {
  const view = mount(TeachingSelect, {
    attachTo: document.body,
    props: {
      label: '选择例题', placeholder: '搜索例题',
      options: Array.from({ length: 12 }, (_, i) => ({ value: i + 1, label: i === 8 ? '多键连接' : '练习' + i })),
    },
  })
  const input = view.get('input[role="combobox"]')
  const menu = () => document.getElementById(input.attributes('aria-controls')!)!
  const open = async () => {
    await view.get('.el-select__wrapper').trigger('click')
    await flushPromises()
    expect(input.attributes('aria-expanded')).toBe('true')
  }
  try {
    await open()
    await input.setValue('并不存在的题目')
    await vi.waitFor(() => expect(document.body.textContent).toContain('没有匹配项'))
    await input.trigger('keydown', { key: 'Enter', code: 'Enter' })
    expect(view.emitted('change')).toBeUndefined()
    expect(input.attributes('aria-expanded')).toBe('true')
    for (let i = 0; i < 2; i++) {
      if (i) await open()
      await input.setValue('多键')
      await vi.waitFor(() => {
        const shown = [...menu().querySelectorAll<HTMLElement>('[role=option]')].filter(el => el.style.display !== 'none')
        expect(shown.map(option => option.textContent)).toEqual(['多键连接'])
      })
      await flushPromises()
      await input.trigger('keydown', { key: 'Enter', code: 'Enter' })
      await flushPromises()
      expect(input.attributes('aria-expanded')).toBe('false')
    }
    expect(view.emitted('change')).toEqual([[9], [9]])
    await open()
    await input.trigger('keydown', { key: 'Escape', code: 'Escape' })
    expect(input.attributes('aria-expanded')).toBe('false')
    expect(view.emitted('change')).toHaveLength(2)
  } finally { view.unmount() }
})

it('does not open or emit changes for a disabled picker', async () => {
  const view = mount(TeachingSelect, {
    attachTo: document.body,
    props: { label: '班级', disabled: true, options: [{ value: 7, label: '七班' }] },
  })
  try {
    await view.get('.el-select__wrapper').trigger('click')
    expect(view.get('input').attributes('aria-expanded')).toBe('false')
    expect(view.emitted('change')).toBeUndefined()
  } finally { view.unmount() }
})

it('offers an explicit choice of local transcription or a valid, removable subtitle file', async () => {
  const view = mount(VideoCaptions, {
    props: { subtitle: undefined, transcribe: true, disabled: false },
  })
  const choose = async (file: File) => {
    const input = view.get('input[type=file]')
    Object.defineProperty(input.element, 'files', { value: [file], configurable: true })
    await input.trigger('change')
  }
  try {
    expect(view.text()).toContain('本地 Whisper')
    await choose(new File([''], 'empty.srt'))
    await choose(new File(['内容'], 'wrong.txt'))
    await choose(new File([new Uint8Array(2000001)], 'large.vtt'))
    expect(view.get('[role=alert]').text()).toContain('不超过 2 MB')
    expect(view.emitted('update:subtitle')).toBeUndefined()
    const file = new File(['WEBVTT\n\n00:02.000 --> 00:04.000\n左连接'], '校正.VTT')
    await choose(file)
    expect(view.emitted('update:subtitle')).toEqual([[file]])
    expect(view.emitted('update:transcribe')).toEqual([[false]])
    await view.setProps({ subtitle: file, transcribe: false })
    expect(view.text()).toContain('校正.VTT')
    expect(view.find('[role=alert]').exists()).toBe(false)
    expect(view.find('input[type=checkbox]').exists()).toBe(false)
    await view.get('button.is-link').trigger('click')
    expect(view.emitted('update:subtitle')?.at(-1)).toEqual([undefined])
    await view.setProps({ subtitle: undefined })
    expect(view.get('[role=status]').text()).toContain('只上传视频')
  } finally { view.unmount() }
})
