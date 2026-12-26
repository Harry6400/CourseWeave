import { selectField } from './selectField'
import { it, expect } from 'vitest'
import { mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import course from './courseSample.json'
import {
  pickedExamples,
  lectureSteps,
  lessonSeed,
  exampleCode,
} from '../../src/teaching/studio/design/lessonExamples'
import { emptyDraft } from '../../src/teaching/studio/lesson'
import LessonSeed from '../../src/teaching/studio/design/LessonSeed.vue'
import DigitalTutor from '../../src/teaching/studio/DigitalTutor.vue'

it('keeps 112 projections aligned with real course nodes, preserving code lines and separating answers', () => {
  const topics = pickedExamples(
    course.nodes,
    course.nodes.map((n) => n.id),
  )
  expect(topics.length).toBe(112)
  for (const card of topics) {
    const cues = lectureSteps(card)
    expect(
      cues.every((c) => c.code.length <= 240 && c.caption.length <= 360),
      card.topic,
    ).toBe(true)
    expect(
      cues
        .slice(0, -2)
        .map((c) => c.code)
        .join('\n'),
    ).toBe(exampleCode(card))
    expect(cues.at(-2)?.caption).toBe(card.why)
    expect(cues.at(-1)?.caption).toBe(card.transfer)
    const seed = lessonSeed(card)
    expect(seed.statement).toContain(card.question)
    expect(seed.statement).not.toContain(card.why)
    expect(seed.probes).toContain(card.why)
  }
})
it('keeps selected order, excludes ambiguous and unconfirmed nodes', () => {
  const nodes = [
    ...course.nodes,
    { ...course.nodes[0], id: 201 },
    { ...course.nodes[1], id: 202, status: 'DRAFT', nodeName: '重复' },
  ]
  expect(pickedExamples(nodes, [7, 1, 9, 7, 202, 998]).map((c) => c.topic)).toEqual(['多键连接', '分组聚合'])
  expect(pickedExamples([{ ...course.nodes[0], status: 'DRAFT' }], [1])).toHaveLength(0)
})
it('requires a current graph, fills only blank draft fields and sends the selected topic to rehearsal', async () => {
  const modelValue = {
    ...emptyDraft(),
    title: '保留原题',
    goal: '保留原目标',
    knowledgeNodeIds: [7, 9],
    graphVersion: 2,
  }
  const screen = mount(LessonSeed, {
    props: { modelValue, nodes: course.nodes, version: 3 },
    global: { plugins: [ElementPlus] },
  })
  try {
    expect(screen.find('button').exists()).toBe(false)
    await screen.setProps({ version: 2 })
    await selectField(screen, '选择例题').choose('分组聚合')
    await screen.get('button').trigger('click')
    expect(modelValue.title).toBe('保留原题')
    expect(modelValue.goal).toBe('保留原目标')
    expect(modelValue.statement).toContain('groupby')
    expect(modelValue.statement).not.toContain('预期输出')
    expect(modelValue.probes).toContain('预期输出')
    await screen.get('.tutor').trigger('click')
    expect(screen.emitted('lecture')).toEqual([['分组聚合']])
  } finally {
    screen.unmount()
  }
})
it('appends the selected practice example without overwriting the previous transcript', async () => {
  const original = { code: 'print(1)', caption: '原讲稿' }
  const screen = mount(DigitalTutor, {
    props: { modelValue: [original], nodes: course.nodes, selected: [7, 9], initialTopic: '分组聚合' },
    global: { plugins: [ElementPlus] },
  })
  try {
    await screen.get('.use-example button').trigger('click')
    const next = screen.emitted('update:modelValue')![0][0] as (typeof original)[]
    expect(next[0]).toEqual(original)
    expect(next[1].code).toContain('groupby')
    expect(next[1].caption).not.toContain('预期输出')
    await screen.setProps({ modelValue: Array(23).fill(original) })
    expect(screen.get('.use-example button').attributes('disabled')).toBeDefined()
  } finally {
    screen.unmount()
  }
})
