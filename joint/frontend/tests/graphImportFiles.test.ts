import { afterEach, expect, it, vi } from 'vitest'
import { ref } from 'vue'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import GraphImport from '../src/components/teaching/GraphImport.vue'
import { inspect, post } from '../src/api/teaching'

vi.mock('vue-router', () => ({useRoute:()=>({query:{}}), useRouter:()=>({})}))
vi.mock('../src/api/teaching', () => ({inspect:vi.fn(),post:vi.fn(),studio:'/teaching'}))
vi.mock('../src/stores/knowledgeHub', () => ({useCourseKnowledge:()=>({
  confirmed:ref([{id:47,nodeName:'形参',catalogNodeId:804}]),edges:ref([]),refreshKnowledge:vi.fn(),
})}))
vi.mock('../src/stores/teaching',()=>({teaching:{course:{canEdit:true,catalogNodes:[{id:804,title:'函数'}]}}}))
enableAutoUnmount(afterEach)
afterEach(()=>{
  document.body.innerHTML=''
  vi.clearAllMocks()
  vi.unstubAllGlobals()
})

async function open(files: File[]){
  vi.stubGlobal('ResizeObserver', class { observe(){} disconnect(){} unobserve(){} })
  vi.mocked(inspect).mockResolvedValue({version:1,batches:[{first:'1',last:'1',excerpt:'核对原文'}],matches:[],localModel:false})
  const wrapper=mount(GraphImport,{global:{plugins:[ElementPlus],stubs:{KnowledgeNetwork:true}},attachTo:document.body})
  await wrapper.find('button').trigger('click')
  await flushPromises()
  const input=document.querySelector<HTMLInputElement>('.cw-import input[type=file]')!
  expect(input.multiple).toBe(true)
  Object.defineProperty(input,'files',{value:files})
  input.dispatchEvent(new Event('change',{bubbles:true}))
  await flushPromises()
}
const button=(name:string)=>[...document.querySelectorAll<HTMLButtonElement>('.cw-import button')].find(el=>el.textContent?.trim()===name)!
it('preflights a single file without running extraction',async()=>{
  const item=new File(['# 函数'],'函数.md')
  await open([item])
  expect(inspect).toHaveBeenCalledWith(item)
  expect(post).not.toHaveBeenCalled()
})
it('queues multiple materials locally and inspects only the one opened',async()=>{
  const files=['讲义.pdf','上课.pptx','练习.md'].map(n=>new File(['正文'],n))
  await open(files)
  expect(document.body.textContent).not.toContain('示例课件')
  expect(inspect).not.toHaveBeenCalled()
  button('上课.pptx').click()
  await flushPromises()
  expect(inspect).toHaveBeenCalledExactlyOnceWith(files[1])
  button('返回课件列表').click()
  await flushPromises()
  expect(button('讲义.pdf')).toBeDefined()
  button('练习.md').click()
  await flushPromises()
  expect(inspect).toHaveBeenLastCalledWith(files[2])
  expect(post).not.toHaveBeenCalled()
})

it('reviews one candidate at a time, preserves its source term and omits deselected links on confirmation',async()=>{
  const evidence={location:'第1页',text:'形参和实参按位置绑定'}
  vi.mocked(post).mockResolvedValueOnce({ticket:'review',preview:{
    method:'rules',omitted:0,
    nodes:[
      {name:'形参',code:'a',description:'参数',reuse:47,evidence},
      {name:'实参',code:'b',description:'调用参数',evidence},
      {name:'print',code:'c',description:'输出',warning:'疑似代码符号',evidence},
    ],
    edges:[{from:'a',type:'RELATED',to:'b'}],
  }})
  await open([new File(['# 参数'],'参数.md')])
  button('生成本地候选').click()
  await flushPromises()
  const tab=async(id:string)=>{
    document.querySelector<HTMLButtonElement>('.review-header [data-value="'+id+'"]')!.click()
    await flushPromises()
  }
  await tab('nodes')
  const rows=document.querySelectorAll('.node-row')
  expect(rows.length).toBe(3)
  expect(rows[2]!.querySelector('input')?.checked).toBe(false)
  expect(document.querySelectorAll('.review .source-excerpt')).toHaveLength(1)
  expect(document.querySelector('.review textarea')).toBeNull()
  rows[1]!.querySelector('button')!.click()
  await flushPromises()
  const name=document.querySelector<HTMLInputElement>('.review input[aria-label="名称"]')!
  name.value='实际参数'
  name.dispatchEvent(new Event('input',{bubbles:true}))
  await flushPromises()
  expect(rows[1]!.textContent).toContain('实际参数')
  expect(document.querySelector('.review mark')?.textContent).toBe('实参')
  await tab('links')
  expect(document.querySelectorAll('button.relation')).toHaveLength(1)
  expect(document.querySelectorAll('.review .source-excerpt')).toHaveLength(2)
  await tab('nodes')
  document.querySelector<HTMLInputElement>('.node-row input')!.click()
  await flushPromises()
  expect(document.querySelector('.node-row.current')?.textContent).toContain('实际参数')
  await tab('links')
  expect(document.querySelectorAll('button.relation')).toHaveLength(0)
  button('确认采用 1 个知识点').click()
  await flushPromises()
  expect(post).toHaveBeenLastCalledWith('/teaching/confirm',{
    ticket:'review',shareSources:false,edges:[],
    nodes:[{code:'b',name:'实际参数',description:'调用参数',chapterId:804,existingId:undefined}],
  })
})
