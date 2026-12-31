import { expect, it } from 'vitest'
import { lessonPlan } from '../src/components/teaching/lessonPlan'

const note = `依据 · 连接 · 结果核验 · 2026-12-30 · 复测正确 22 / 28 人（在班 30 人）
2 分钟 · 先核对对象。
复测错误 6 人中，漏留 3 人，漏展开 4 人（可重叠），另有 0 人待核对。请逐行追问。
4 分钟 · 展示。
3 分钟 · 重做。
1 分钟 · 总结。`
it('keeps the enrolled and tested populations separate and never sums overlapping errors', () => {
  const plan = lessonPlan(note)!
  expect(plan.source).toMatchObject({title:'连接 · 结果核验',correct:'22',submitted:'28',enrolled:'30'})
  expect(plan.diagnosis[0]).toEqual({text:'请逐行追问。',counts:{wrong:'6',missing:'3',repeated:'4',pending:'0'}})
  expect(plan.steps.map(s=>s.text)).toEqual(['先核对对象。','展示。','重做。','总结。'])
})
it('preserves unrecognized notes and additional teaching prompts', () => {
  expect(lessonPlan('自定义内容')).toBeNull()
  expect(lessonPlan(note+'\n另加练习')).toBeNull()
  expect(lessonPlan(note.replace('请逐行追问。','请逐行追问。\n比较两个门店。'))?.diagnosis[1]?.text).toBe('比较两个门店。')
})
