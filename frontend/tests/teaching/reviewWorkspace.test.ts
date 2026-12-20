import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { reactive } from 'vue'
import ElementPlus from 'element-plus'
import { expect, it, vi } from 'vitest'
import { fresh } from '../../src/teaching/studio/lesson'
import type { studio } from '../../src/teaching/api/studio'
import Prediction from '../../src/teaching/studio/review/Prediction.vue'
import SourceReview from '../../src/teaching/studio/SourceReview.vue'
import InspectionPanel from '../../src/teaching/studio/inspection/InspectionPanel.vue'
import RecapReview from '../../src/teaching/studio/research/RecapReview.vue'

const nodes = ['多键连接','文件读取','分组聚合'].map((nodeName,i)=>({ id:i+1,courseId:1,nodeName,level:0 }))
const global = {plugins:[ElementPlus]}
const click = async (w:VueWrapper, text:string) => {
  const b=w.findAll('button').find(b=>b.text()===text)
  expect(b,text).toBeDefined()
  await b!.trigger('click')
  await flushPromises()
}
const switchTo = async (w:VueWrapper, value:string) => {
  await w.findAll('label').find(l=>l.text()===value)!.get('input').setValue(true)
  await flushPromises()
}

it('compares only the same question, task and topic with distinct answer denominators and reversible input', async () => {
  const book=reactive(fresh())
  book.draft.title='核对告警'
  const w=mount(Prediction,{props:{modelValue:book,topics:['多键连接'],topic:'多键连接',active:true,count:4},global})
  const vote=async (answers:string)=>{
    await w.get('textarea[aria-label="匿名回答"]').setValue(answers)
    await click(w,'按代号去重并填入')
  }
  try {
    await click(w,'填入示例题')
    await vote('甲,正确\n乙,错误\n丙,不确定')
    await click(w,'采用建议')
    await click(w,'保存本轮，准备再投')
    expect(book.rounds).toHaveLength(1)
    expect(book.rounds[0]).toMatchObject({total:4,correct:1,wrong:1,unsure:1})
    book.rounds.unshift({...book.rounds[0],task:'另一份作业',correct:4,wrong:0,unsure:0})
    await vote('甲,错误\n甲,正确\n乙,正确\n丙,正确\n丁,不确定')
    expect(w.text()).toContain('上升 41.7 个百分点')
    expect(w.text()).toContain('答对 1 / 已答 3')
    expect(w.text()).toContain('答对 3 / 已答 4')
    await click(w,'恢复填入前的本轮')
    expect(w.text()).not.toContain('个百分点')
    await vote('甲,正确')
    await w.get('textarea[aria-label="预测题"]').setValue('换题')
    expect(w.text()).not.toContain('个百分点')
    expect(w.emitted('save')).toHaveLength(1)
  } finally { w.unmount() }
})

it('keeps missing and unknown self-study targets separate, and restores a removed survey', async () => {
  const book=reactive(fresh())
  book.draft.knowledgeNodeIds=[1,2,3]
  const releases=vi.fn().mockRejectedValue(new Error('offline'))
  const w=mount(SourceReview,{props:{modelValue:book,nodes,files:[],api:{releases} as unknown as ReturnType<typeof studio>},global})
  try {
    const rows=w.findAll('.topic-list .line')
    await rows[0].findAll('label')[0].get('input').setValue(true)
    await rows[1].findAll('label')[1].get('input').setValue(true)
    await w.get('input[placeholder*="课程视频"]').setValue('合成讲义')
    await click(w,'按当前缺项起草')
    await rows[2].findAll('label')[0].get('input').setValue(true)
    expect(w.text()).toContain('覆盖结果有变化')
    expect((w.get('textarea').element as HTMLTextAreaElement).value).toBe('')
    await rows[2].findAll('label')[2].get('input').setValue(true)
    await click(w,'按当前缺项起草')
    await click(w,'确认本次对照')
    expect(book.surveys[0]).toMatchObject({covered:['多键连接'],missing:['文件读取'],unknown:['分组聚合']})
    await click(w,'移除')
    expect(book.surveys).toHaveLength(0)
    await click(w,'撤销移除')
    expect(book.surveys).toHaveLength(1)
    expect(releases).not.toHaveBeenCalled()
    await switchTo(w,'课程更新审核')
    await click(w,'查找发布记录')
    expect(releases).toHaveBeenCalledWith('pandas')
    expect(w.text()).toContain('暂时无法获取发布记录')
    expect(w.find('input[placeholder="https://"]').exists()).toBe(true)
  } finally { w.unmount() }
})

it('restores inspection input on undo, invalidates edited confirmations and clears both on class changes', async () => {
  const w=mount(InspectionPanel,{props:{courseId:1,classId:42},global})
  try {
    await w.get('textarea').setValue('>>> print(7)\n7')
    await w.get('input[type=checkbox]').setValue(true)
    await click(w,'载入合成样例')
    expect(w.text()).toContain('append')
    await switchTo(w,'数据集遮盖预览')
    expect(w.text()).toContain('列 · 字段')
    expect(w.text()).not.toContain('demo@example')
    await click(w,'撤销载入样例')
    await switchTo(w,'讲义复现')
    expect(w.get('textarea').element.value).toContain('print(7)')
    expect((w.get('input[type=checkbox]').element as HTMLInputElement).checked).toBe(true)
    await w.get('textarea').setValue('>>> print(2)')
    expect((w.get('input[type=checkbox]').element as HTMLInputElement).checked).toBe(false)
    await click(w,'载入合成样例')
    await w.setProps({classId:43})
    expect(w.get('textarea').element.value).toBe('')
    expect(w.text()).not.toContain('撤销载入样例')
  } finally { w.unmount() }
})

it('saves only explicitly selected next steps and clears the transcript after confirmation', async () => {
  const items=reactive(fresh().research.memos)
  const w=mount(RecapReview,{props:{modelValue:items,nodes,planned:[1,2]},global})
  try {
    await w.get('input[type=checkbox]').setValue(true)
    await w.get('textarea').setValue('多键连接课堂测试私有原文\n再讨论分组聚合')
    await click(w,'在本页对照')
    expect(w.get('[role=img]').attributes('aria-label')).toContain('待确认 1')
    expect(w.text()).toContain('共选 0 项')
    await w.findAll('input[type=checkbox]')[2].setValue(true)
    await click(w,'填入建议')
    await click(w,'确认 1 项并清空转写')
    expect(items).toHaveLength(1)
    expect(items[0]).toMatchObject({topic:'文件读取',kind:'待确认',done:false})
    expect(JSON.stringify(items)).not.toContain('私有原文')
    expect(w.get('textarea').element.value).toBe('')
    expect(w.emitted('save')).toHaveLength(1)
  } finally { w.unmount() }
})

it('discards a late file read if permission is withdrawn before it finishes', async () => {
  const w=mount(RecapReview,{props:{modelValue:[],nodes,planned:[1]},global})
  try {
    await w.get('input[type=checkbox]').setValue(true)
    let finish!:(value:string)=>void
    const file=w.get('input[type=file]')
    Object.defineProperty(file.element,'files',{value:[{size:10,text:()=>new Promise<string>(resolve=>{finish=resolve})}]})
    await file.trigger('change')
    await w.get('input[type=checkbox]').setValue(false)
    finish('不应出现的转写')
    await flushPromises()
    await w.get('input[type=checkbox]').setValue(true)
    expect(w.get('textarea').element.value).toBe('')
  } finally { w.unmount() }
})
