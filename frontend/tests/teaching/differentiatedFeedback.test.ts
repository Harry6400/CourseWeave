import { expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { reactive } from 'vue'
import ElementPlus from 'element-plus'
import ClassroomReview from '../../src/teaching/studio/ClassroomReview.vue'
import Differentiation from '../../src/teaching/studio/feedback/Differentiation.vue'
import { differentiate } from '../../src/teaching/studio/feedback/differentiation'
import { guides, studentPage } from '../../src/teaching/studio/feedback/cards'
import { emptyDraft, fresh, type Observation } from '../../src/teaching/studio/lesson'
import type { Retest } from '../../src/teaching/studio/review/types'

const task = '线路告警核对', topic = '多键连接'
const nodes = [{ id: 8, courseId: 2, nodeName: topic, level: 0 }]
function observation(alias: string, id = alias): Observation {
  return { alias, id, task, topic, date:'', help:'AI 解释报错', facts:'得六行，能描述来源行对',
    levels:['已展示','已展示','已展示','已展示','待核实'] }
}
function testFor(source: string, outcome: Retest['outcome']): Retest {
  return { source, outcome, date:'', due:'', variant:'门店数据', evidence:'口述列名映射' }
}
function fixture() {
  const book = fresh()
  Object.assign(book.draft,{ title:task, knowledgeNodeIds:[8], probes:'教师追问原文' })
  const b = observation('B11')
  b.help = '独立作答'
  b.facts = '得六行，只数了结果行数'
  b.levels[3] = '需练习'
  book.observations.push(observation('A07'), b)
  return book
}

it('compares the latest valid insertion per alias and ignores help, dates, older retests and unrelated observations', () => {
  const book = fixture()
  book.observations.unshift({ ...observation('C'), topic:'列表与字典' }, { ...observation('D'), task:task+'二' },
    { ...observation('E'), facts:' ' }, observation(' '))
  book.observations.push({ ...observation(' A07 ', 'old'), date:'2099' })
  book.practice.retests.push(testFor('old','独立通过'))
  const before = JSON.stringify(book)
  const { students, groups } = differentiate(book,nodes,task,topic)
  expect(JSON.stringify(book)).toBe(before)
  expect(students.map(s=>s.alias)).toEqual(['A07','B11'])
  expect(students[0]).toMatchObject({status:'未安排', group:'补证 · 独立迁移'})
  expect(students[1].focus).toBe(3)
  expect([...groups]).toEqual([['补证 · 独立迁移',1],['练习 · 可靠性判断',1]])
  for (const row of book.observations) row.help = '尚未说明'
  expect(differentiate(book,nodes,task,topic).groups).toEqual(groups)
  expect(differentiate(book,[...nodes,...nodes],task,topic).students).toHaveLength(0)
  book.designs.push({...emptyDraft(),title:task})
  expect(differentiate(book,nodes,task,topic).conflict).toBe(true)
})

it('keeps attendance, pending responses, incomplete evidence and independent results separate', () => {
  const book = fixture()
  const statuses = ['缺席','未作答','已作答待核实','待复测','独立需练习','独立通过','独立通过','独立需练习'] as const
  book.observations = statuses.map((_,i)=>observation('P'+i))
  book.practice.retests = statuses.map((status,i)=>testFor('P'+i,status))
  book.practice.retests[6].variant = ' '
  book.practice.retests[7].evidence = ''
  const { students } = differentiate(book,nodes,task,topic)
  expect(students.map(s=>s.status)).toEqual([...statuses.slice(0,6),'证据不全待核实','证据不全待核实'])
  expect(students.map(s=>s.group)).toEqual(['另约补测','另约补测','核对复测','补证 · 独立迁移',
    '练习 · 独立迁移','拓展迁移','核对复测','核对复测'])
  book.observations[5].levels[2] = '需练习'
  expect(differentiate(book,nodes,task,topic).students[5]).toMatchObject({focus:2,group:'核实单项',status:'独立通过'})
})

it('only uses a matching single-topic design pair as a lead, never as a retest', () => {
  const book = fixture()
  Object.assign(book.draft.plan.transfer,{alias:'A07',results:['','','','独立完成','部分完成']})
  const project = () => differentiate(book,nodes,task,topic).students
  expect(project()[0]).toMatchObject({status:'未安排',group:'核实迁移',comparison:'空白档 独立完成 · 迁移 B 部分完成'})
  expect(project()[1].comparison).toBe('')
  book.draft.plan.transfer.algorithm = '双键去重'
  expect(project()[0].comparison).toBe('')
  book.draft.plan.transfer.algorithm = '双键内连接'
  book.draft.knowledgeNodeIds.push(9)
  expect(project()[0].comparison).toBe('')
})

it('uses only curated exercises and sentence parts even for unrecognized or hostile topic names', () => {
  const page = studentPage('<img src=x>教师私有内容', 2, 2, 2)
  expect(page).toContain('本次作业')
  expect(page).not.toMatch(/img|教师私有内容|<script/)
  expect(studentPage('循环累加',0,0,0)).toContain('[2, -2, 5]')
  expect(studentPage(topic,3,3,3)).toContain('原行号')
  expect(studentPage(topic,3,3,3)).toContain('行数和来源行对分别相同吗')
  expect(studentPage(topic,3,3,3)).not.toContain(guides[3].oral)
})

it('selects the first explicit need before missing items and keeps verification separate from observed success', () => {
  const book = fixture()
  const choose = () => differentiate(book,nodes,task,topic).students[0]
  book.observations[0].levels = ['待核实','已展示','需练习','需练习','待核实']
  expect(choose()).toMatchObject({focus:2,group:'练习 · 边界测试'})
  book.observations[0].levels.fill('已展示')
  expect(choose()).toMatchObject({focus:4,group:'换题验证',status:'未安排'})
  book.practice.retests.push(testFor('A07','独立通过'))
  expect(choose()).toMatchObject({focus:5,group:'拓展迁移'})
})

it('opens from ClassroomReview, compares two students, filters the group and clears individual edits when evidence changes', async () => {
  const book = reactive(fixture())
  const initial = JSON.stringify(book)
  const wrapper = mount(ClassroomReview,{ props:{modelValue:book,nodes,count:40}, global:{plugins:[ElementPlus]} })
  try {
    await wrapper.findAll('label').find(l=>l.text()==='分层反馈')!.get('input').setValue(true)
    await flushPromises()
    const card = () => wrapper.get('iframe').attributes('srcdoc')
    const select = (name:string) => wrapper.get('select[aria-label="'+name+'"]')
    const click = (name:string) => wrapper.findAll('button').find(b=>b.text().includes(name))!.trigger('click')
    expect(wrapper.text()).toContain('只数了结果行数')
    expect(wrapper.text()).toContain('原观察有差异的维度 · 可靠性判断')
    expect(wrapper.findAll('tr.difference')).toHaveLength(1)
    expect(card()).toContain(guides[4].goal)
    await wrapper.get('.fragment select').setValue('2')
    expect(card()).toContain(guides[2].action)
    await click('练习 · 可靠性判断')
    expect(card()).toContain(guides[3].action)
    expect(select('对读对象').text()).toBe('A07')
    await click('全部 2 人')
    await select('制卡对象').setValue('A07')
    expect(card()).toContain(guides[2].action)
    expect(JSON.stringify(book)).toBe(initial)
    expect(wrapper.emitted('save')).toBeUndefined()
    book.observations[0].facts = '教师更正的事实'
    await flushPromises()
    expect(card()).toContain(guides[4].action)
    await wrapper.get('.fragment select').setValue('1')
    await wrapper.setProps({modelValue:fixture()})
    expect(wrapper.html()).not.toContain('教师更正的事实')
    expect(wrapper.find('iframe').exists()).toBe(false)
    await click('去一周复测')
    expect(wrapper.text()).toContain('安排 7 天后复测')
  } finally { wrapper.unmount() }
})

it('prints only the isolated preview, exports exactly that document and resets on student, class or topic changes', async () => {
  const book = reactive(fixture())
  book.practice.retests.push(testFor('A07','独立通过'))
  book.observations.push(observation('C09'))
  const wrapper = mount(Differentiation,{ attachTo:document.body,props:{book,nodes,task},global:{plugins:[ElementPlus]} })
  const create = vi.fn((_file: Blob)=> 'blob:practice')
  const download = vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{})
  const outside = vi.spyOn(window,'print').mockImplementation(()=>{})
  vi.useFakeTimers()
  vi.stubGlobal('URL', { createObjectURL:create, revokeObjectURL:vi.fn() })
  try {
    await wrapper.get('select[aria-label="对读对象"]').setValue('C09')
    expect(wrapper.get('tbody').text()).not.toContain('只数了结果行数')
    await wrapper.findAll('.fragment select')[1].setValue('1')
    const frame = wrapper.get('iframe')
    const page = frame.attributes('srcdoc')
    expect(page).toContain(guides[1].proof)
    expect(page).not.toMatch(/A07|B11|C09|AI 解释报错|得六行|教师追问原文|门店数据|口述列名映射|线路告警核对|独立通过|答案/)
    const print = vi.spyOn((frame.element as HTMLIFrameElement).contentWindow!,'print').mockImplementation(()=>{})
    await frame.trigger('load')
    await wrapper.findAll('button').find(b=>b.text()==='打印本张')!.trigger('click')
    expect(print).toHaveBeenCalledOnce()
    expect(outside).not.toHaveBeenCalled()
    await wrapper.findAll('button').find(b=>b.text()==='导出本张 HTML')!.trigger('click')
    expect(download).toHaveBeenCalledOnce()
    expect((download.mock.instances[0] as unknown as HTMLAnchorElement).download).toBe('独立练习卡.html')
    expect(await (create.mock.calls[0][0] as Blob).text()).toBe(page)
    const other = fixture()
    other.observations.push({...observation('A07','alt'), topic:'文件读取'})
    await wrapper.setProps({book:other})
    expect(wrapper.find('iframe').exists()).toBe(false)
    await wrapper.get('select[aria-label="反馈知识点"]').setValue('文件读取')
    expect(wrapper.get('iframe').attributes('srcdoc')).toContain('CSV')
    expect(wrapper.find('select[aria-label="对读对象"]').exists()).toBe(false)
    await wrapper.get('select[aria-label="反馈知识点"]').setValue(topic)
    expect(wrapper.get('iframe').attributes('srcdoc')).not.toContain(guides[1].proof)
  } finally {
    wrapper.unmount()
    vi.runOnlyPendingTimers()
    vi.useRealTimers()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  }
})
