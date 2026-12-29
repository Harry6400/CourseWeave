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
