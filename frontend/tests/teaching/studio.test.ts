import { mount, flushPromises } from '@vue/test-utils'
import { expect, it, vi } from 'vitest'
import ElementPlus from 'element-plus'
import { createRouter, createMemoryHistory } from 'vue-router'
import TeachingStudio from '../../src/teaching/views/TeachingStudio.vue'
import { fresh } from '../../src/teaching/studio/lesson'
const api=vi.hoisted(()=>({get:vi.fn(),put:vi.fn(),post:vi.fn()}))
vi.mock('../../src/api/request',()=>({default:api}))
it('renders a real class notebook and persists to the open class rather than the anchor',async()=>{
  const router=createRouter({history:createMemoryHistory(),routes:[{path:'/',component:TeachingStudio}]})
  await router.push('/')
  const book=fresh()
  Object.assign(book.draft,{title:'线路告警',knowledgeNodeIds:[50],goal:'解释键',probes:'隐藏验收细节'})
  api.get.mockImplementation(async(url:string)=>{
    const data=url.endsWith('/courses')?[{id:7,courseName:'Python编程与数据分析基础',classes:[{id:7,className:'旧班',status:'ARCHIVED'},{id:9,className:'二班',status:'OPEN'}]}]:
      url.endsWith('/graph')?{nodes:[{id:50,nodeName:'多键连接',status:'CONFIRMED'}],edges:[],graphVersion:4}:
      url.endsWith('/editions')?[]:url.endsWith('/studio/v1/9')?{revision:2,mode:'OFF',preference:'',content:book}:{records:[]}
    return {data}
  })
  api.put.mockResolvedValue({data:{revision:3}})
  const wrapper=mount(TeachingStudio,{global:{plugins:[ElementPlus,router]},attachTo:document.body})
  try {
    await flushPromises()
    const click=async(label:string)=>{
      const btn=wrapper.findAll('button').find(b=>b.text()===label)
      expect(btn,wrapper.text()).toBeDefined()
      await btn!.trigger('click')
      await flushPromises()
    }
    expect(wrapper.text()).toContain('图谱 V4')
    await click('生成分层追问')
    expect(wrapper.text()).toContain('为什么同时按线路与日期匹配')
    await click('追加到追问')
    await click('保存本班记录')
    expect(api.put).toHaveBeenCalledWith('/api/classes/7/studio/v1/9',expect.objectContaining({revision:2,
      content:expect.objectContaining({draft:expect.objectContaining({graphVersion:4,probes:expect.stringContaining('独立变式')})})}))
    await click('学生视角')
    const dialog=document.body.querySelector('[role="dialog"]')
    expect(dialog?.textContent).toContain('线路告警')
    expect(dialog?.textContent).not.toContain('隐藏验收细节')
    for(const [label,expected] of [['课堂与学情','课堂预测'],['自学与课程更新','课程更新审核']]){
      await wrapper.findAll('[role="tab"]').find(t=>t.text()===label)!.trigger('click')
      await flushPromises()
      expect(wrapper.text()).toContain(expected)
    }
    await wrapper.findAll('[role="tab"]').find(t=>t.text()==='数字助教试讲')!.trigger('click')
    await flushPromises()
    await click('试用告警示例')
    await click('已核稿，开始试讲')
    expect(wrapper.find('.source .active').text()).toContain('keys')
    expect(wrapper.find('.source').text()).not.toContain('unique')
    await click('下一步')
    expect(wrapper.find('.source .active').text()).toContain('drop_duplicates')
  }finally{wrapper.unmount()}
})
