import {it,expect} from 'vitest'
import {paths,type Mark} from '../src/components/teaching/checkEvidence'

it('separates equal marginal totals, pending work and skipped support',()=>{
  const mark=(correct:boolean):Mark=>({correct,value:1,confidence:'SURE',example:false})
  const yes=mark(true),no=mark(false)
  const groups=paths([[no,yes,yes],[no,no,yes],[yes,undefined,no],[no,yes,no],[yes,undefined,no],[],[no]]
    .map(([first,support,retest],studentId)=>({first,support,retest,studentId,name:''})))
  expect(Object.fromEntries(groups.map(([k,v])=>[k,v.map(l=>l.studentId)]))).toEqual({
    '错 → 对 → 对':[0],'错 → 错 → 对':[1],'对 → 跳过 → 错':[2,4],'错 → 对 → 错':[3],
    '未首答':[5],'错 → 待提示后作答 → 未复测':[6]
  })
})

import {contrast,focus} from '../src/components/teaching/checkEvidence'
it('distinguishes the same count and keeps unobserved steps unknown',()=>{
  const learners=['第 2 步起不符，零也计为正数','第 3 步起不符，非零都计数',undefined].map((evidence,studentId)=>{
    const attempt={value:3,correct:false,confidence:'SURE',example:false,evidence}
    return {name:'',studentId,first:attempt,retest:attempt}
  })
  expect(contrast(learners,'POSITIVE')[0]).toContain('非零都计数 1 人')
  const summary=focus({learners,enrolled:32,opened:'',first:{submitted:3,correct:0},retest:{submitted:3,correct:0},
    preview:{nodeId:1,node:'条件',title:'练习',stamp:'a',draft:{type:'POSITIVE'}}})
  expect(summary).toContain('第 2 步 1 人')
  expect(summary).toContain('1 人缺少过程记录')
})

import {followUp,recentEvidence,seenInputs,type CheckSummary} from '../src/components/teaching/checkEvidence'
it('keeps prior evidence and pairs only earlier retests with fresh independent first answers',()=>{
  const mark=(time:string,correct:boolean):Mark=>({time,correct,value:1,confidence:'SURE',example:false})
  const old:CheckSummary={opened:'01',enrolled:5,first:{submitted:4,correct:0},retest:{submitted:4,correct:1},
    preview:{nodeId:1,title:'A',node:'点',stamp:'old',draft:{type:'SUM',first:[1,2],retest:[3,4]}},
    learners:[1,2,3,4].map(studentId=>({studentId,name:'S',retest:mark(studentId===4?'05':'02',studentId===3)}))}
  const next={...old,opened:'03',retest:{submitted:0,correct:0},
    preview:{...old.preview,stamp:'next',draft:{type:'SUM',first:[4,3],retest:[5,6]}},
    learners:[5,4,3,2,1].map(studentId=>({studentId,name:'S',first:mark('06',studentId===1)}))}
  const rows=[next,old]
  expect(recentEvidence(rows).get(1)).toBe(old)
  expect(seenInputs(rows,'JOIN').size).toBe(0)
  expect(followUp(next,rows)).toMatchObject({count:3,missed:2,improved:1,still:'S #2',slipped:'S #3'})
  next.preview.nodeId=2
  expect(followUp(next,rows)).toBeUndefined()
  next.preview.nodeId=1
  next.preview.draft.first=[3,4]
  expect(followUp(next,rows)).toBeUndefined()
})
