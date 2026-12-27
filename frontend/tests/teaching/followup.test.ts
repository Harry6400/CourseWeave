import { describe, expect, it } from 'vitest'
import { nextLesson, focusFor, makeRetest } from '../../src/teaching/assistant/followup'
import type { Header, Outcome } from '../../src/teaching/assistant/api'

const o:Outcome={courseId:1,classId:2,draftRevision:2,referenceId:9,graphVersion:4,externalTaskId:'external-test',
  taskVersion:'v1',roundId:'r1',stage:'OBSERVED',knowledgeNodeId:7,enrolled:40,responded:35,assessed:33,
  correct:21,missedUnmatched:4,missedRepeat:7,action:'私有备注'}
const h:Header={id:3,courseId:1,classId:2,graphVersion:4,referenceId:9,state:'APPROVED',revision:2,kind:'TASK',origin:'WEB',title:'原题',changedAt:''}
describe('课堂复测准备',()=>{
  it('先看可判断的分母，再按主要错误选例',()=>{
    expect(focusFor(o)).toBe('multiple')
    expect(focusFor({...o,assessed:16,correct:5})).toBe('collect')
    expect(focusFor({...o,assessed:0,correct:0,missedUnmatched:0,missedRepeat:0})).toBe('collect')
    expect(focusFor({...o,missedUnmatched:7,missedRepeat:4})).toBe('missing')
    expect(focusFor({...o,missedUnmatched:5,missedRepeat:5})).toBe('both')
    expect(focusFor({...o,correct:33,missedUnmatched:0,missedRepeat:0})).toBe('transfer')
    expect(focusFor({...o,correct:7})).toBe('inspect')
  })
  it('把讲解和复测放在不同时间，变式只携带题目来源与知识点',()=>{
    expect(nextLesson({...o,stage:'GUIDED'},'左连接').opening).toContain('撤去提示')
    const p=makeRetest(o,h,'左连接')
    expect(p.questions).toHaveLength(2)
    expect(p.questions.map(q=>q.estimatedMinutes)).toEqual([2,3])
    expect(p.minutes).toBe(5)
    expect(p.questions[1]!.answer).toContain('22 和 23')
    expect(p.questions[0]!.source).toContain('#3 V2')
    expect(p.questions[0]!.knowledgeNodeIds).toEqual([7])
    expect(JSON.stringify(p)).not.toMatch(/私有备注|external-test|assessed|enrolled/)
    const revised=makeRetest({...o,missedUnmatched:7,missedRepeat:4},h,'左连接')
    expect(revised.questions[1]!.answer).toContain('非空')
  })
  it('不将连接模板套在其他学科，不跨班或回写已归档版本',()=>{
    expect(nextLesson(o,'递归').isJoin).toBe(false)
    expect(()=>makeRetest(o,h,'递归')).toThrow()
    for (const patch of [{classId:9},{graphVersion:5},{referenceId:12},{draftRevision:4},{courseId:5}])
      expect(()=>makeRetest({...o,...patch},h,'左连接')).toThrow()
    expect(()=>makeRetest(o,{...h,state:'ARCHIVED'},'左连接')).toThrow()
  })
})
