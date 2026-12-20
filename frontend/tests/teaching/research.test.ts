import { mount, flushPromises } from '@vue/test-utils'
import { expect, it, vi } from 'vitest'
import ElementPlus from 'element-plus'
import { reactive } from 'vue'
import { measure, reflect } from '../../src/teaching/studio/research/compare'
import { createResearch } from '../../src/teaching/studio/research/types'
import ResearchPanel from '../../src/teaching/studio/research/ResearchPanel.vue'
import PromptTrial from '../../src/teaching/studio/research/PromptTrial.vue'
import { restoreData } from '../../src/teaching/studio/useTeachingStudio'
import { fresh, type Draft } from '../../src/teaching/studio/lesson'
import type { studio } from '../../src/teaching/api/studio'

const sample={title:'核对',text:' 文件读取   read_csv\n\n多键连接 merge',expected:['文件读取','多键连接']}
const a={name:'文件读取',code:'a',sourceIndex:1,quote:'文件读取 read_csv'}
const b={name:'多键连接',code:'b',sourceIndex:2,quote:'merge'}

it('checks each reference against the actual non-empty line and lists omissions and extra nodes',()=>{
  const graph={nodes:[a,b],edges:[]}
  expect(measure(sample,JSON.stringify(graph))).toMatchObject({nodes:2,quotes:2,cycles:[],badCitations:[],missing:[],extra:[]})
  const changed={nodes:[{...a,sourceIndex:2},{...b,name:'虚构',quote:'没有出现'}],edges:[]}
  expect(measure(sample,JSON.stringify(changed))).toMatchObject({
    quotes:0,missing:['多键连接'],extra:['虚构'],badCitations:['文件读取','虚构'],
  })
})
it('counts a parent shortcut as containment, checks prerequisite cycles and rejects unknown endpoints',()=>{
  const back={sourceCode:'b',targetCode:'a',relationType:'CONTAINS'}
  const graph={nodes:[a,{...b,parentCode:'a'}],edges:[back]}
  expect(measure(sample,JSON.stringify(graph)).cycles).toEqual(['文件读取 → 多键连接 → 文件读取'])
  const edges=[{...back,relationType:'PREREQUISITE'},{sourceCode:'a',targetCode:'b',relationType:'PREREQUISITE'}]
  expect(measure(sample,JSON.stringify({nodes:[a,b],edges})).cycles).toHaveLength(1)
  expect(()=>measure(sample,JSON.stringify({nodes:[a],edges}))).toThrow('端点')
})
it('matches SRT, VTT and text and never selects a suggestion automatically',()=>{
  const nodes=['多键连接','空值','去重','分组'].map((nodeName,id)=>({nodeName,id:id+1}))
  for(const stamp of ['00:03:07,500','00:03:07.500']){
    const rows=reflect('WEBVTT\n1\n'+stamp+' --> 00:03:17.300\n<b>多键连接</b>\n下节讨论空值\n分组统计',nodes,[1,2,3])
    expect(rows.map(r=>r.kind)).toEqual(['计划内','推迟','待确认','临时补充'])
    expect(rows[0].origin).toBe('00:03:07')
    expect(rows.every(s=>!s.selected)).toBe(true)
  }
  expect(reflect('今天\n空值',nodes,[2])[0].origin).toBe('第 2 行')
  expect(()=>reflect('x'.repeat(250001),nodes,[1])).toThrow('25 万')
})
it('restores pre-plan archives with independent defaults while retaining their original graph version',()=>{
  const draft=fresh().draft
  const legacy=JSON.parse(JSON.stringify(draft))
  delete legacy.plan
  const result=restoreData({draft:legacy,designs:[{...legacy,graphVersion:3} as Draft]},7)
  expect(result.draft.graphVersion).toBe(7)
  expect(result.designs[0].graphVersion).toBe(3)
  result.draft.plan.transfer.alias='私有代号'
  expect(result.designs[0].plan.transfer.alias).toBe('')
  expect(result.practice.retests).toEqual([])
  expect(result.research).toEqual(createResearch())
})
it('adopts and rolls back an offline comparison with no model calls or raw responses stored',async()=>{
  const modelValue=reactive(createResearch())
  const trial=vi.fn()
  const wrapper=mount(PromptTrial,{props:{modelValue,courseId:1,api:{trial} as unknown as ReturnType<typeof studio>},
    global:{plugins:[ElementPlus],stubs:{GraphImportDialog:true}}})
  const click=async(label:string)=>{
    const button=wrapper.findAll('button').find(b=>b.text().includes(label))
    expect(button,wrapper.text()).toBeDefined()
    await button!.trigger('click')
    await flushPromises()
  }
  try{
    await click('载入离线演示')
    await click('保存并采用候选')
    expect(modelValue.active).toContain('连接键')
    expect(modelValue.history[0]).toMatchObject({live:false,old:{quotes:0},next:{quotes:2}})
    expect(JSON.stringify(modelValue.history)).not.toContain('错误引文')
    await click('撤回到上一配置')
    expect(modelValue.active).toBe('')
    expect(wrapper.emitted('save')).toHaveLength(2)
    expect(trial).not.toHaveBeenCalled()
  }finally{wrapper.unmount()}
})

it('shows the three labeled research options and switches to the correct panel',async()=>{
  const wrapper=mount(ResearchPanel,{props:{modelValue:createResearch(),nodes:[],planned:[],courseId:1,
    api:{} as ReturnType<typeof studio>},global:{plugins:[ElementPlus],stubs:{GraphImportDialog:true}}})
  try{
    const labels=wrapper.findAll('label').filter(l=>l.find('input[type=radio]').exists())
    expect(labels.map(l=>l.text())).toEqual(['课堂复盘','说法核实','图谱提取实验'])
    await labels[2].get('input').setValue()
    expect(wrapper.findComponent(PromptTrial).isVisible()).toBe(true)
  }finally{wrapper.unmount()}
})
