import { describe, expect, it } from 'vitest'
import type { GraphPreview } from '../../src/teaching/api/knowledge'
import { triage, reviewSample } from '../../src/teaching/components/graphTriage'
import { initialSelection } from '../../src/teaching/components/graphReview'

const fixture = (): GraphPreview => ({
  id:'g', graphVersion:2, expiresAt:'', reused:[], existingEdgeIndexes:[1],
  draft:{
    nodes:['按人分组','左连接','LEFT JOIN','数据透视'].map((name,i)=>({
      name,code:'n'+i,level:0,description:'',difficulty:'入门',location:'第'+i+'段',
      quote:['# 按人分组','无匹配的记录也要保留一行。','左表每个匹配会产生对应的结果行。','下周预告，使用透视表切换查看维度。'][i]!,
    })),
    edges:[
      {sourceCode:'n0',targetCode:'n1',relationType:'PREREQUISITE'},
      {sourceCode:'n1',targetCode:'n3',relationType:'PREREQUISITE'},
      {sourceCode:'n2',targetCode:'n1',relationType:'RELATED'},
    ],
  },
})
describe('按教学影响核对图谱',()=>{
  it('只提示同义、短引文和预告，无自动合并',()=>{
    const p=fixture(), original=JSON.stringify(p)
    const checks=triage(p)
    expect(checks.flags.get('n0')).toContain('标题')
    expect(checks.flags.get('n2')).toContain('同义')
    expect(checks.flags.get('n3')).toContain('预告')
    expect(JSON.stringify(p)).toBe(original)
  })
  it('区分可能相关和必要条件，保留原有关系，不自动接受新增先修',()=>{
    const p=fixture()
    expect(initialSelection(p)).toEqual({nodeCodes:['n0','n1','n2','n3'],edgeIndexes:[1,2]})
    expect(triage(p).prompts.get(0)).toContain('逐笔')
    expect(triage(p).prompts.has(1)).toBe(false)
  })
  it('不同位置轮换抽查，单轮不重复，短列表和空列表都可用',()=>{
    for (let size=0; size<50; size++) {
      const codes=Array.from({length:size},(_,i)=>String(i)), all=new Set<string>()
      for(let i=0;i<=Math.ceil(size/3);i++) {
        const selected=reviewSample(codes,i)
        expect(selected.size).toBe(Math.min(3,size))
        selected.forEach(code=>all.add(code))
      }
      expect(all).toEqual(new Set(codes))
    }
  })
})
