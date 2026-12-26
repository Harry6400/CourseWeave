import { selectField } from './selectField'
import { DOMWrapper, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { describe, expect, it } from 'vitest'
import { nextTick } from 'vue'
import { defaults, topics, type TopicId } from '../../src/teaching/studio/lab/catalog'
import { trace } from '../../src/teaching/studio/lab/traces'
import { narration, challenge, describeChanges } from '../../src/teaching/studio/lab/practice'
import { worksheet } from '../../src/teaching/studio/lab/worksheet'
import PythonLab from '../../src/teaching/studio/lab/PythonLab.vue'

describe('Python projection examples', () => {
  it('tracks source pairs even when the final row counts are equal', () => {
    const result = trace('join', defaults('join'))
    expect(result.first).toBe(2)
    expect(result.steps.filter((s) => s.different).map((s) => [s.label, s.pair])).toEqual([
      ['L1 × R2', [false, true]],
      ['L1 × R3', [true, false]],
    ])
    expect(result.steps.at(-1)?.values).toEqual(['3 行', '3 行'])
    expect(trace('join', { first: 'a1，A1', second: 'A1, A1', mode: 'all' }).steps.at(-1)?.values).toEqual([
      '4 行',
      '4 行',
    ])
  })
  it('observes each loop iteration including cancellation, not just the final value', () => {
    const result = trace('loop', defaults('loop'))
    expect(result.first).toBe(2)
    expect(result.steps.map((s) => s.values)).toEqual([
      ['2', '2'],
      ['0', '-2'],
      ['5', '5'],
    ])
    expect(trace('loop', { first: '-99', second: '', mode: '' }).first).toBe(0)
  })
  it('tracks shallow and deep copies without retroactively changing earlier snapshots', () => {
    const base = defaults('alias')
    const result = trace('alias', base)
    expect(result.first).toBe(2)
    expect(result.initial?.values).toEqual(['[[1],[2]]', '[[1],[2]]'])
    expect(result.steps[0].values).toEqual(['[[1,3],[2]]', '[[1,3],[2]]'])
    expect(result.steps[1].values).toEqual(['[[1,3],[8]]', '[[1,3],[2]]'])
    expect(trace('alias', { ...base, mode: 'deep' }).first).toBe(1)
    expect(trace('alias', { ...base, mode: 'ref' }).first).toBe(0)
    expect(trace('alias', { ...base, second: '3,2' }).first).toBe(0)
  })
  it('distinguishes duplicate IDs in the same group from missing values and repetitions across groups', () => {
    const result = trace('group', defaults('group'))
    expect(result.first).toBe(3)
    expect(result.steps.at(-1)?.groups).toEqual([
      [3, 1],
      [2, 1],
    ])
    expect(trace('group', { ...defaults('group'), mode: 'missing' }).first).toBe(4)
    expect(trace('group', { first: 'A-,B-,A-', second: '', mode: 'unique' }).first).toBe(0)
  })
  it('rejects malformed and oversized inputs before building a code view', () => {
    for (const first of [
      '1,,2',
      '1,',
      '',
      ' ',
      '1.1',
      'print(1)',
      '1,2,3,4,5,6,7',
      '100',
      '-100',
      '1'.repeat(100),
    ]) {
      expect(() => trace('loop', { ...defaults('loop'), first })).toThrow()
    }
    for (const first of ['A-', 'C2,D3', '<img>', 'A1,A2,A3,A4']) {
      expect(() => trace('join', { ...defaults('join'), first })).toThrow()
    }
    expect(() => trace('alias', { ...defaults('alias'), second: '3' })).toThrow()
    expect(() => trace('loop', { ...defaults('loop'), mode: 'unknown' })).toThrow()
  })
  it('tries to make the chosen checkpoint observable, then avoids repeating an identical explanation', () => {
    const input = defaults('loop')
    const next = challenge('loop', input, 3)
    expect(trace('loop', next).first).toBe(3)
    expect(describeChanges('loop', input, next)).toContain('第 1 笔')
    const single = { ...input, first: '0' }
    expect(trace('loop', challenge('loop', single, 0)).first).toBe(2)
    const nested = { ...defaults('alias'), mode: 'ref' }
    expect(challenge('alias', nested, 1).mode).toBe('deep')
  })
  it('exports a print worksheet with the learning target, no answers and only escaped text', () => {
    for (const topic of Object.keys(topics) as TopicId[]) {
      const sample = trace(topic, defaults(topic))
      sample.code.push('</code><script>unexpected()</script>')
      sample.steps[0].label = '<img src="unexpected">'
      sample.steps[0].note = '私有解释'
      sample.followUp = '教师追问'
      const html = worksheet(sample)
      const page = new DOMParser().parseFromString(html, 'text/html')
      expect(page.querySelectorAll('script,img,iframe,link,a,form')).toHaveLength(0)
      expect(page.querySelector('code')?.textContent).toEqual(sample.code.join('\n'))
      expect(page.querySelector('meta[http-equiv]')?.getAttribute('content')).toContain("default-src 'none'")
      expect(page.querySelector('tbody')?.rows.length).toBe(sample.steps.length)
      expect([...page.querySelectorAll('td')].every((c) => !c.textContent)).toBe(true)
      expect(html).toContain('学习目标')
      expect(html).toContain(sample.question)
      expect(html).not.toMatch(/私有解释|教师追问|首次分歧在/)
    }
  })
  it('derives independent variations and bounded narration for each preset', () => {
    for (const topic of Object.keys(topics) as TopicId[]) {
      for (const sample of topics[topic].presets) {
        const { first, second, mode } = sample
        const input = { first, second, mode }
        const result = trace(topic, input)
        const next = challenge(topic, input)
        expect([next.first, next.second]).not.toEqual([input.first, input.second])
        const variation = trace(topic, next)
        expect(variation.steps.length).toBeGreaterThan(0)
        expect(variation.first, topic + ' · ' + sample.title).not.toBe(result.first)
        expect(describeChanges(topic, input, next)).not.toBe('')
        const cues = narration(result)
        expect(cues.map((c) => c.code)).toEqual(result.code)
        expect(cues.every((c) => c.caption && c.caption.length <= 360 && c.code.length <= 240)).toBe(true)
        expect(cues.length).toBeLessThanOrEqual(24)
      }
    }
  })
})

function project(start: TopicId, remaining = 24) {
  const wrapper = new DOMWrapper(document.body)
  const app = mount(PythonLab, {
    props: { start, remaining },
    global: {
      plugins: [ElementPlus],
    },
  })
  const click = async (name: string) => {
    const button = wrapper.findAll('button').find((item) => item.text() === name)
    expect(button, name + ' · ' + wrapper.text()).toBeDefined()
    await button!.trigger('click')
  }
  return { wrapper, app, click }
}

describe('Python classroom stage', () => {
  it('requires a prediction, keeps results hidden until reached, and clears them on a transfer question', async () => {
    const { wrapper, app, click } = project('join')
    try {
      await nextTick()
      expect(wrapper.get('.predict .lab-primary').attributes('disabled')).toBeDefined()
      expect(wrapper.text()).not.toContain('仅乙')
      await click('L1 × R2')
      await click('开始推演')
      expect(wrapper.text()).not.toContain('仅乙')
      await click('定位首次分歧')
      expect(wrapper.text()).toContain('预测吻合')
      expect(wrapper.text()).toContain('仅乙')
      expect(wrapper.text()).not.toContain('仅甲')
      await wrapper.get('.lab-stage').trigger('keydown', { key: 'ArrowRight' })
      expect(wrapper.text()).toContain('仅甲')
      await click('上一步')
      expect(wrapper.text()).not.toContain('仅甲')
      await click('查看最终输出')
      await wrapper.get('.lab-stage').trigger('keydown', { key: 'Home' })
      expect(wrapper.text()).not.toContain('仅乙')
      await wrapper.get('.lab-stage').trigger('keydown', { key: 'End' })
      expect(wrapper.text()).toContain('两种输出行数相同')
      const original = wrapper.get('.code-panel').text()
      await click('换一组独立验证')
      expect(wrapper.get('.code-panel').text()).not.toEqual(original)
      expect(wrapper.get('.predict .lab-primary').attributes('disabled')).toBeDefined()
      expect(wrapper.text()).not.toContain('仅甲')
      expect(wrapper.text()).toContain('独立验证 1')
      expect(wrapper.find('.board').exists()).toBe(false)
      expect(wrapper.text()).toContain('先在纸上写出预测')
      await click('始终一致')
      await click('开始推演')
      expect(wrapper.find('.board').exists()).toBe(true)
    } finally {
      app.unmount()
    }
  })
  it('handles invalid edits, changing topics, and content equality distinctly from object identity', async () => {
    const { wrapper, app, click } = project('loop')
    try {
      await nextTick()
      await click('修改输入')
      await wrapper.get('.lab-editor input:not([role=combobox])').setValue('abc')
      expect(wrapper.get('[role="alert"]').text()).toContain('整数')
      expect(wrapper.get('.lab-editor .lab-primary').attributes('disabled')).toBeDefined()
      await wrapper.get('.lab-editor input:not([role=combobox])').setValue('0, -9')
      await wrapper.get('form').trigger('submit')
      expect(wrapper.text()).toContain('0, -9')
      await click('始终一致')
      await click('开始推演')
      await click('定位首次分歧')
      expect(wrapper.text()).toContain('各步观察结果始终一致')
      await selectField(app, '实验主题').choose('alias')
      expect(wrapper.get('.objects svg').attributes('aria-label')).toContain('对象 1')
      expect(wrapper.find('.explain').exists()).toBe(false)
      await click('追加后')
      await click('开始推演')
      expect(wrapper.text()).toContain('到预测位置仍未分歧')
      await click('下一步')
      expect(wrapper.text()).toContain('预测与推演不同')
      await selectField(app, '实验主题').choose('group')
      expect(wrapper.find('.group').exists()).toBe(true)
      expect(app.emitted('append')).toBeUndefined()
    } finally {
      app.unmount()
    }
  })
  it.each([0, 24])(
    'only appends narration on explicit confirmation with room for all steps (%d)',
    async (remaining) => {
      const { wrapper, app, click } = project('group', remaining)
      try {
        await nextTick()
        await click('生成讲稿')
        expect(app.emitted('append')).toBeUndefined()
        if (!remaining) {
          expect(wrapper.get('.cue .lab-primary').attributes('disabled')).toBeDefined()
          expect(wrapper.text()).toContain('最多 24 步')
        } else {
          await click('确认追加到讲稿')
          expect(app.emitted('append')).toEqual([[narration(trace('group', defaults('group')))]])
        }
      } finally {
        app.unmount()
      }
    },
  )
})
