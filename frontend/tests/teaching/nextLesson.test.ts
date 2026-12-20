import { mount, flushPromises } from '@vue/test-utils'
import { reactive } from 'vue'
import ElementPlus from 'element-plus'
import { expect, it, vi } from 'vitest'
import { dimensions, emptyDraft, fresh } from '../../src/teaching/studio/lesson'
import { additions, nextLesson } from '../../src/teaching/studio/review/nextLesson'
import EvidenceSummary from '../../src/teaching/studio/review/EvidenceSummary.vue'
import type { EvidenceReport, studio } from '../../src/teaching/api/studio'

function sample(): EvidenceReport {
  const cohort = {people:4, passed:1, needsPractice:1, unverified:1, absent:1, blank:0, pending:0, notScheduled:0}
  return {
    schema:'courseweave.teaching.evidence.v1', courseId:2, classId:8, revision:4, graphVersion:6,
    task:'可靠连接', knowledgeNodeId:7, topic:'多键连接', observations:12,
    all:cohort, withAiHelp:{...cohort},
    dimensions:dimensions.map(name=>({name,shown:4,unknown:0,practice:0})),
  }
}

it('prioritizes verified follow-up, using only aggregate dimensions for lesson design',()=>{
  const report = sample()
  Object.assign(report.dimensions[2], {practice:2,shown:2})
  const plan = nextLesson(report)!
  expect(plan.reason).toContain('独立复测结论的 2 人中，1 人仍需练习')
  expect(plan.focus).toBe('边界测试')
  expect(plan.goal).toContain('边界反例')
  expect(plan.probes).toContain('merge(')
  expect(plan.probes).not.toContain('12 条')
  report.withAiHelp.needsPractice = 0
  expect(nextLesson(report)).toEqual(plan)
  Object.assign(report.all,{passed:4,needsPractice:0,absent:0,unverified:0})
  expect(nextLesson(report)?.action).toContain('迁移')
})

it('never treats missing evidence, absence or blanks as failure and skips broken counts',()=>{
  const report = sample()
  Object.assign(report.all,{passed:0,needsPractice:0,pending:1,blank:1})
  Object.assign(report.dimensions[3], {unknown:3,shown:1})
  expect(nextLesson(report)).toMatchObject({action:'先补齐证据',focus:'可靠性判断',verified:0})
  expect(nextLesson(report)?.reason).toContain('1 份待确认作答')
  Object.assign(report.dimensions[2], {practice:1,shown:3})
  expect(nextLesson(report)?.reason).toContain('尚无独立复测结论')
  report.all.absent = 10
  expect(nextLesson(report)).toBeUndefined()
})

it('preserves existing text and limits and avoids duplication',()=>{
  const plan = nextLesson(sample())!
  const draft = {...emptyDraft(),goal:'旧目标',probes:'旧追问',knowledgeNodeIds:[3]}
  const result = additions(draft,7,plan)
  expect(result.problem).toBe('')
  expect(result.patch.goal).toBe('旧目标\n'+plan.goal)
  expect(result.patch.knowledgeNodeIds).toEqual([3,7])
  expect(additions({...draft,...result.patch},7,plan).problem).toContain('已包含')
  expect(additions({...draft,probes:'字'.repeat(16000)},7,plan).problem).toContain('超过')
  expect(additions({...draft,knowledgeNodeIds:Array.from({length:100},(_,i)=>i+10)},7,plan).problem).toContain('100')
  expect(draft.goal).toBe('旧目标')
})

function mountSummary(evidence: ReturnType<typeof vi.fn>) {
  const book = reactive(fresh())
  book.designs.push({...emptyDraft(),title:'可靠连接',knowledgeNodeIds:[7],graphVersion:6})
  Object.assign(book.draft,{title:'复测课',knowledgeNodeIds:[3],graphVersion:6,probes:'已有追问'})
  const nodes=[{id:3,nodeName:'文件读取'},{id:7,nodeName:'多键连接'}].map(n=>({...n,status:'CONFIRMED',level:0,courseId:2}))
  const wrapper=mount(EvidenceSummary,{
    props:{book,nodes,classId:8,courseId:2,api:{evidence} as unknown as ReturnType<typeof studio>,
      task:'可靠连接',revision:4,version:6,dirty:false},global:{plugins:[ElementPlus]}
  })
  const click=async(label:string)=>{
    await wrapper.findAll('button').find(b=>b.text().includes(label))!.trigger('click')
    await flushPromises()
  }
  return {book,wrapper,click}
}

it('reuses one report, previews, revalidates the exact scope, then appends only to the editor',async()=>{
  const evidence=vi.fn().mockResolvedValue({data:sample()})
  const {book,wrapper,click}=mountSummary(evidence)
  try {
    await click('生成本班汇总')
    await click('预览备课内容')
    expect(wrapper.text()).toContain('追加到「复测课」')
    expect(evidence).toHaveBeenCalledTimes(1)
    expect(book.draft.probes).toBe('已有追问')
    await click('确认追加')
    expect(evidence.mock.calls).toEqual([[4,'可靠连接',7],[4,'可靠连接',7]])
    expect(book.draft.knowledgeNodeIds).toEqual([3,7])
    expect(book.draft.title).toBe('复测课')
    expect(book.draft.probes).toContain('已有追问\n「多键连接」')
    expect(book.designs[0].probes).toBe('')
    expect(wrapper.emitted('save')).toBeUndefined()
    expect(wrapper.emitted('design')).toHaveLength(1)
  }finally{wrapper.unmount()}
})

it('rejects another class, a stale revision or edits made while awaiting confirmation',async()=>{
  const evidence=vi.fn().mockResolvedValueOnce({data:{...sample(),classId:9}})
    .mockResolvedValueOnce({data:sample()}).mockResolvedValueOnce({data:{...sample(),revision:5}})
  const {book,wrapper,click}=mountSummary(evidence)
  try {
    await click('生成本班汇总')
    expect(wrapper.text()).toContain('班级或图谱已变化')
    expect(wrapper.text()).not.toContain('导出评估组')
    await click('生成本班汇总')
    await click('预览备课内容')
    await click('确认追加')
    expect(wrapper.text()).toContain('请重新生成')
    let finish!: (result:{data:EvidenceReport})=>void
    evidence.mockImplementationOnce(()=>new Promise(resolve=>{finish=resolve}))
    await click('确认追加')
    book.draft.probes='教师新编辑'
    await wrapper.setProps({dirty:true})
    finish({data:sample()})
    await flushPromises()
    expect(book.draft.probes).toBe('教师新编辑')
    expect(wrapper.emitted('design')).toBeUndefined()
    expect(wrapper.text()).toContain('请先保存')
  } finally {wrapper.unmount()}
})
