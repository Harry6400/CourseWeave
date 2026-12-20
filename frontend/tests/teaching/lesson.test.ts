import { expect, it } from 'vitest'
import { compareJoin, tally, attachments, coverage, feedback, pace, poll, questions, type Round } from '../../src/teaching/studio/lesson'
import { pythonClasses } from '../../src/teaching/course'
import type { TeachingClass } from '../../src/teaching/api/classes'

it('selects the correct teacher course even when the first class is unrelated',()=>{
  const rows=[{id:1,courseInfoJson:'{"courseName":"Java"}'},{id:9,courseInfo:{courseName:'PYTHON 编程与数据分析基础'}},
    {id:8,courseInfoJson:'{"courseName":"Python编程与数据分析基础"}'},{id:2,courseInfoJson:'{' }]
  expect(pythonClasses(rows as TeachingClass[]).map(c=>c.id)).toEqual([8,9])
})
it('identifies equal-sized but different joins from row identities',()=>{
  const left='线路,日期\nA,1\nB,1\nC,2\nD,3'
  const right='线路,日期,告警\nA,1,"a,b"\nA,1,d\nB,1,c\nB,1,d\nC,2,e\nD,3,f'
  const result=compareJoin(left,right,'线路','日期',true)
  expect(result).toMatchObject({correct:6,wrong:6})
  expect(result.missing).toEqual(['左 1 行 × 右 2 行','左 2 行 × 右 4 行'])
  expect(result.extra).toEqual(['左 2 行 × 右 1 行','左 1 行 × 右 3 行'])
  expect(compareJoin(left,right,'线路','日期',false).wrong).toBe(10)
  expect(()=>compareJoin(left,right,'线路','线路',false)).toThrow()
  expect(()=>compareJoin('a,b\n1',right,'线路','日期',false)).toThrow()
})
it('distinguishes extension mismatch, missing files and present inputs',()=>{
  expect(attachments('read_csv("data.csv")\n请加载 results.xlsx\n处理 records.csv',['data.xlsx','records.CSV']))
    .toMatchObject([{index:1,file:'data.csv',problem:'实际为 data.xlsx，请核对读取函数和格式'},{index:2,file:'results.xlsx',problem:'未找到附件'}])
})
it('retains only final choices and rejects invalid votes',()=>{
  expect(tally('s1,错误\ns2,不确定,举例\ns1,正确')).toEqual({correct:1,wrong:0,unsure:1,extra:1,duplicates:1})
  expect(()=>tally('s1,3')).toThrow()
})
it('does not treat nonresponse as wrong, or tiny samples as reliable',()=>{
  const r={total:40,correct:5,wrong:0,unsure:0,extra:0} as Round
  expect(poll(r)).toMatchObject({answered:5,rate:'100%',absent:35})
  expect(poll(r)?.suggestion).toContain('回应不足')
  expect(poll({...r,correct:36})?.suggestion).toContain('可以继续')
  expect(poll({...r,correct:41})).toBeNull()
  expect(poll({...r,extra:6})).toBeNull()
})
it('keeps unknown self-study evidence separate from explicit gaps',()=>{
  expect(coverage(['A','B','C'],['A','D'],['B','A'])).toEqual({targets:['A','B','C'],covered:['A'],missing:['B'],unknown:['C']})
  expect(questions('多键连接')).toContain('门店')
  const f=feedback(['已展示','已展示','需练习','待核实','待核实'])
  expect(f.weak).toEqual(['边界测试'])
  expect(f.missing).toEqual(['可靠性判断','独立迁移'])
  expect(f.teacher).toContain('反例')
  expect(f.student).toContain('断言')
})
it('suggests adjustments in both directions while rejecting impossible schedules',()=>{
  const p={plan:12,done:8,weeks:4,total:24,action:'',date:''}
  expect(pace(p)).toContain('落后 4 课时')
  expect(pace({...p,done:13})).toContain('超前 1 课时')
  expect(pace({...p,weeks:0})).toBe('')
})
