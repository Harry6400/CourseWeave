import { afterEach, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import GraphImport from '../src/components/teaching/GraphImport.vue'
import { inspect, post } from '../src/api/teaching'

vi.mock('vue-router', () => ({useRoute:()=>({query:{}}), useRouter:()=>({})}))
vi.mock('../src/api/teaching', () => ({inspect:vi.fn(),post:vi.fn(),studio:'/teaching'}))
vi.mock('../src/stores/knowledgeHub', () => ({useCourseKnowledge:()=>({})}))
enableAutoUnmount(afterEach)
afterEach(()=>{
  document.body.innerHTML=''
  vi.clearAllMocks()
  vi.unstubAllGlobals()
})

async function open(files: File[]){
  vi.stubGlobal('ResizeObserver', class { observe(){} disconnect(){} unobserve(){} })
  vi.mocked(inspect).mockResolvedValue({version:1,batches:[{first:'1',last:'1',excerpt:'核对原文'}],matches:[],localModel:false})
  const wrapper=mount(GraphImport,{global:{plugins:[ElementPlus]},attachTo:document.body})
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
