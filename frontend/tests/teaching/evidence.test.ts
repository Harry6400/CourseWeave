import { mount, flushPromises } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { it, expect, vi } from 'vitest'
import EvidenceSummary from '../../src/teaching/studio/review/EvidenceSummary.vue'
import type { studio } from '../../src/teaching/api/studio'
import type { KnowledgeNodeRecord } from '../../src/teaching/api/knowledge'
import { fresh } from '../../src/teaching/studio/lesson'

const cohort={people:4,passed:1,needsPractice:1,unverified:1,absent:1,blank:0,pending:0,notScheduled:0}
const sample={data:{task:'合并',topic:'多键连接',observations:6,dimensions:[],all:cohort,
  withAiHelp:{...cohort,people:1,passed:0,needsPractice:0,absent:0}}}
function fixture(evidence:ReturnType<typeof vi.fn>){
  const book=fresh()
  Object.assign(book.draft,{title:'合并',knowledgeNodeIds:[10],graphVersion:5})
  const nodes=[{id:10,nodeName:'多键连接'} as KnowledgeNodeRecord]
  return mount(EvidenceSummary,{props:{book,nodes,version:5,revision:9,task:'合并',dirty:false,
    api:{evidence} as unknown as ReturnType<typeof studio>},global:{plugins:[ElementPlus]}})
}
it('uses the independent subset, then clears the report on a new revision',async()=>{
  const evidence=vi.fn().mockResolvedValue(sample)
  const wrapper=fixture(evidence)
  try{
    await wrapper.get('button').trigger('click')
    await flushPromises()
    expect(evidence).toHaveBeenCalledWith(9,'合并',10)
    expect(wrapper.text()).toContain('独立复测通过 1 / 2 人')
    expect(wrapper.text()).toContain('暂无独立复测结论')
    await wrapper.setProps({revision:10})
    expect(wrapper.text()).not.toContain('导出评估组')
    await wrapper.setProps({version:6})
    expect(wrapper.text()).toContain('图谱已更新')
  }finally{wrapper.unmount()}
})
it('ignores stale results while editing or switching assignments',async()=>{
  let resolve!:(v:typeof sample)=>void
  const evidence=vi.fn().mockReturnValue(new Promise<typeof sample>(r=>{resolve=r}))
  const wrapper=fixture(evidence)
  try{
    await wrapper.get('button').trigger('click')
    await wrapper.setProps({task:'新作业',dirty:true})
    resolve(sample)
    await flushPromises()
    expect(wrapper.text()).toContain('请先保存')
    expect(wrapper.text()).not.toContain('导出评估组')
  }finally{wrapper.unmount()}
})
