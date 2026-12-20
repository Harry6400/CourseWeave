import { it, expect } from 'vitest'
import { createDesignPlan } from '../../src/teaching/studio/design/types'
import { exercise, matrix, oralCard, oralStep, pairError, reasons } from '../../src/teaching/studio/design/rules'

it('只统计已复核行遗漏率，换目标后保留旧行',()=>{
  const entries=[{goal:'验证',cells:['a','b',' '],checked:true}]
  expect(matrix('验证\n建模\n验证',entries)).toMatchObject({missing:4,rate:'33.3%',checked:1})
  expect(matrix('建模',entries)).toMatchObject({missing:3,rate:'待确认',detached:entries})
})
it('按解释选择同一知识点的追问',()=>{
  const card=oralCard('双键连接')
  expect(card[0]).toContain('双键连接')
  expect(reasons.map(oralStep)).toEqual([1,2,3])
  expect(card[oralStep(reasons[2])]).toContain('反例')
  expect(oralStep('')).toBe(0)
})
it('同算法换列名，逐步撤去答案，检查题对',()=>{
  const t=createDesignPlan().transfer
  expect(pairError(t)).toBe('')
  const a=exercise(t,0), b=exercise(t,1)
  expect(a.task).toContain('线路')
  expect(b.task).toContain('门店')
  expect(a.hints[1]).toContain('___')
  expect(a.hints[2]).toMatch(/^assert/)
  expect(b.hints[3]).toBe('')
  t.algorithm='双键去重'
  expect(exercise(t,1).hints[0]).toContain('drop_duplicates')
  t.columns[2]=t.columns[0]
  expect(pairError(t)).toBeTruthy()
})
it('草稿独立，匿名对照随设计保存',()=>{
  const plan=createDesignPlan()
  plan.transfer.results[4]='部分完成'
  expect(JSON.parse(JSON.stringify(plan))).toEqual(plan)
  expect(createDesignPlan().transfer.results[4]).toBe('')
})
