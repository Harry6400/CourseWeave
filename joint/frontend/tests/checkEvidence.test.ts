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
