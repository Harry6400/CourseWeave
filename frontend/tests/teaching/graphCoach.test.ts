import { expect, it } from 'vitest'
import { DOMWrapper, flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { coach, designIds } from '../../src/teaching/graph/coaching/coach'
import GraphCoach from '../../src/teaching/graph/coaching/GraphCoach.vue'
import { indexGraph, type Node } from '../../src/teaching/graph/topology'
import type { GraphInsight } from '../../src/teaching/api/graphInsight'
import { example } from './graphExample'
import course from './courseSample.json'

const nodes=example.nodes.map(n=>n.id===7?{...n,sourceQuote:'同时核对线路与日期。',sourceLocation:'第 4 页'}:n)
const index=indexGraph(nodes,example.edges,[])
const ask=coach({index,preview:false})
const full=indexGraph(course.nodes,course.edges,[])
const custom=(id:number,nodeName:string):Node=>({id,courseId:91,nodeName,status:'CONFIRMED',level:0})
const report:GraphInsight={
  courseId:91,classId:93,graphVersion:3,revision:9,partialMaterials:false,partialNotebook:false,
  nodes:[
    { nodeId:10,quotes:0,designs:1,observed:9,passed:6,needsPractice:2,pending:0 },
    { nodeId:7,quotes:1,designs:2,observed:8,passed:3,needsPractice:2,pending:2 },
    { nodeId:8,quotes:2,designs:3,observed:20,passed:0,needsPractice:0,pending:18 },
  ],
}

it('uses course terminology and directed prerequisites only, and remembers the target for follow-ups',()=>{
  const prior=ask({text:'学 merge 前先讲什么？'})
  expect(prior.focus).toBe(7)
  expect(prior.rows.map(r=>r.node.id)).toEqual([3,4])
  expect(prior.design).toEqual([3,4,7])
  expect(prior.basis).toContain('课程术语')
  expect(ask({text:'它的后续呢',context:prior.focus}).rows.map(r=>r.node.id)).toEqual([10,11])
  expect(ask({text:'它的出处呢',context:prior.focus})).toMatchObject({quoted:true,focus:7,rows:[]})
  expect(ask({text:'ＰＹ０７ 的先修',context:8}).focus).toBe(7)
  expect(ask({text:'不存在的海底火山',context:7}).focus).toBeUndefined()
  expect(ask({text:'gruopby'}).alternatives).toContain('groupby')
})
it('uses a real shortest directed chain rather than related, reversed or explanatory edges',()=>{
  const result=ask({text:'从列表到分组聚合怎么教'})
  expect(result.rows.map(s=>s.node.id)).toEqual([2,5,9])
  expect(result.link).toEqual({start:2,target:9})
  expect(result.design).toEqual([2,5,9])
  for(const text of ['从分组聚合到列表与字典','从数据去重到多键连接','从告警分析到数据去重']){
    expect(ask({text}).title).toContain('没有从起点到目标的先修路径')
    expect(ask({text}).link).toBeUndefined()
    expect(ask({text}).design).toBeUndefined()
  }
})
it('offers troubleshooting leads, never an automatic diagnosis or an invented topic',()=>{
  const result=ask({text:'KeyError 怎么排查'})
  expect(result.basis).toContain('首尾空格')
  expect(result.rows.map(r=>r.node.id)).toEqual([2,4,7])
  expect(result.tip).toContain('排查线索')
  expect(ask({text:'UnknownOtherError 怎么办'}).rows).toHaveLength(0)
})
it('confirms ambiguous merge and list, ranks literal errors first and follows the complete course graph',()=>{
  expect(full.nodes).toHaveLength(126)
  const ask=coach({index:full,preview:false})
  const join={text:'学 merge 前先讲什么？'}
  const route={text:'从列表到分组聚合怎么教'}
  expect(ask(join).choose).toBe('target')
  expect(ask(join).rows.map(r=>r.node.id)).toEqual([7,74])
  expect(ask({...join,target:74}).design).toEqual([73,74])
  expect(ask({...join,target:7}).design).toEqual([3,74,7])
  expect(ask(route).choose).toBe('start')
  expect(ask(route).rows.map(r=>r.node.id)).toEqual([2,22,33])
  expect(ask({...route,start:2}).design).toEqual([2,66,4,9])
  expect(ask({text:'从列表与字典到分组聚合怎么教'}).design).toEqual([2,66,4,9])
  expect(ask({text:'从列表与字典到它怎么教',context:9}).design).toEqual([2,66,4,9])
  const error=ask({text:'KeyError 怎么排查'})
  expect(error.rows.map(s=>s.node.id)).toEqual([24,56,2,4,7])
  expect(error.rows[0].why).toContain('row.keys()')
  expect(error.rows[3].why).toContain('df.columns')
  expect(ask({text:'虚拟环境与依赖'}).title).toBe('虚拟环境与依赖')
  expect(ask({text:'它的后续呢'}).title).toContain('指定知识点')
})
it('makes teachers resolve ambiguous terms, including duplicate endpoints in larger custom graphs',()=>{
  const extra=[...Array.from({length:115},(_,i)=>custom(100+i,'传感器'+i)),custom(74,'表连接'),custom(50,'站点摘要'),custom(51,'站点摘要')]
  const index=indexGraph([...nodes,...extra],[...example.edges,{id:200,sourceNodeId:51,targetNodeId:7,relationType:'PRECEDES'}],[])
  const ask=coach({index,preview:false})
  const q={text:'从站点摘要到 pd.merge() 怎么教'}
  expect(ask(q).choose).toBe('start')
  expect(ask({...q,start:51}).choose).toBe('target')
  expect(ask({...q,start:51}).rows.map(n=>n.node.id)).toEqual([7,74])
  expect(ask({...q,start:51,target:7}).design).toEqual([51,7])
  expect(ask({text:'介绍传感器111'}).focus).toBe(211)
  expect(ask({text:'站点摘要'}).focus).toBeUndefined()
})
it('does not infer a usable path across cycles, missing dependencies or unconfirmed nodes',()=>{
  const cycle=indexGraph(nodes,[...example.edges,{id:80,sourceNodeId:7,targetNodeId:4,relationType:'PREREQUISITE'}],[])
  const broken=indexGraph(nodes,[...example.edges,{id:80,sourceNodeId:98,targetNodeId:4,relationType:'PREREQUISITE'}],[])
  expect(coach({index:cycle,preview:false})({text:'从列表到多键连接'}).title).toContain('存在环')
  expect(coach({index:broken,preview:false})({text:'学多键连接前先讲什么'}).design).toBeUndefined()
  const pending=indexGraph(nodes.map(n=>n.id===5?{...n,status:'DRAFT'}:n),example.edges,[])
  const answer=ask({text:'从列表到分组聚合怎么教'})
  expect(designIds(pending,false,answer)).toEqual([])
  expect(designIds(index,true,answer)).toEqual([])
  expect(designIds(index,false,answer)).toEqual([2,5,9])
  expect(coach({index:indexGraph([],[],[]),preview:false})({text:'如何教'}).rows).toHaveLength(0)
})
it('separates node citations, sparse class evidence, missing data and actual review priorities',()=>{
  const local=coach({index,preview:false,report,version:3,courseId:91})
  const q={text:'当前班最需要回讲什么'}
  const priority=local(q)
  expect(priority.rows.map(r=>r.node.id)).toEqual([7,10])
  expect(priority.rows[0].count).toEqual({need:2,verified:5})
  expect(priority.basis).toContain('人次')
  expect(local({text:'哪些点待复测'}).focus).toBe(8)
  const follow=local({text:'它的复测呢',context:8})
  expect(follow.focus).toBe(8)
  expect(follow.basis).toContain('待复测 18，无独立结论 2。')
  expect(follow.rows[0].count).toBeUndefined()
  expect(local({text:'结果校验需要回讲吗',context:8}).rows[0].count).toEqual({need:2,verified:8})
  const files={text:'哪些内容没资料'}
  expect(local(files).rows.map(r=>r.node.id)).not.toContain(8)
  expect(ask(files).rows.map(r=>r.node.id)).toContain(8)
  expect(ask(files).basis).toContain('仅检查图谱')
  expect(ask(q).rows).toHaveLength(0)
  const partial={...report,partialMaterials:true,partialNotebook:true}
  expect(coach({index,preview:false,report:partial})(q).rows).toHaveLength(0)
  expect(coach({index,preview:false,report:partial})(files).title).toContain('不完整')
  expect(coach({index,preview:false,report,version:4})(q).rows).toHaveLength(0)
  expect(coach({index,preview:false,report,courseId:9})(q).rows).toHaveLength(0)
  expect(coach({index,preview:true,report})(q).rows).toHaveLength(0)
})
async function dialog(initial:string,extra:Node[]=[],graph=indexGraph([...nodes,...extra],example.edges,[])){
  const wrapper=mount(GraphCoach,{attachTo:document.body,props:{
    index:graph,preview:false,active:graph.byId.get(7),initial
  },global:{plugins:[ElementPlus]}})
  await flushPromises()
  const body=new DOMWrapper(document.body)
  async function click(label:string){
    const button=body.findAll('button').find(b=>b.text().includes(label) || b.attributes('aria-label')===label)
    expect(button,label).toBeDefined()
    await button!.trigger('click')
    await flushPromises()
  }
  return {wrapper,body,click}
}
it('shows citations, follows local context, goes back, locates a node and emits the exact path',async()=>{
  const {wrapper,body,click}=await dialog('学 merge 前先讲什么')
  try{
    expect(body.text()).toContain('同时核对线路与日期')
    await click('它的后续呢')
    expect(body.get('h3').text()).toContain('直接后续')
    await click('上一问')
    await click('定位 文件读取')
    expect(wrapper.emitted('locate')).toEqual([[3]])
    await body.get('input[type=search]').setValue('从列表到分组聚合怎么教')
    await body.get('form').trigger('submit')
    await click('查看先修路径')
    expect(wrapper.emitted('path')).toEqual([[9,2]])
    await click('带入备课')
    expect(wrapper.emitted('design')).toEqual([[[2,5,9]]])
    await wrapper.setProps({preview:true})
    expect(body.text()).not.toContain('带入备课')
    expect(body.text()).not.toContain('上一问')
  } finally { wrapper.unmount() }
})
it('walks both disambiguation and follow-up controls on the 126-point course, including the correct design IDs', async()=>{
  const {wrapper,body,click}=await dialog('学 merge 前先讲什么',[],full)
  try{
    await click('选择 表连接 PY74')
    expect(body.get('h3').text()).toContain('直接先修 · 1 个')
    await click('它的后续呢')
    expect(body.text()).toContain('连接基数与校验')
    await body.get('input[type=search]').setValue('从列表到分组聚合怎么教')
    await body.get('form').trigger('submit')
    expect(body.text()).toContain('请选择起点')
    await click('选择 列表与字典 PY02')
    expect(body.get('.sequence').text()).toContain('Series 与索引')
    await click('带入备课')
    expect(wrapper.emitted('design')).toEqual([[[2,66,4,9]]])
    await click('KeyError 怎么排查')
    expect(body.text()).toContain('row.keys()')
    await click('定位 字典取值与更新')
    expect(wrapper.emitted('locate')).toEqual([[24]])
  }finally{wrapper.unmount()}
})
it('makes the candidate choice explicit and discards previous class answers',async()=>{
  const {wrapper,body,click}=await dialog('学 merge 前先讲什么',[custom(74,'表连接')])
  try{
    expect(body.text()).toContain('请确认知识点')
    expect(body.text()).not.toContain('带入备课')
    await click('选择 多键连接 PY07')
    expect(body.text()).toContain('直接先修 · 2 个')
    await wrapper.setProps({initial:'当前班最需要回讲什么',report})
    expect(body.text()).toContain('班级 #93')
    await wrapper.setProps({report:{...report,classId:94,nodes:[]}})
    expect(body.text()).not.toContain('班级 #93')
    expect(body.text()).not.toContain('带入备课')
  } finally { wrapper.unmount() }
})
