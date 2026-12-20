import { expect, it } from 'vitest'
import { reactive } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import ClassroomReview from '../../src/teaching/studio/ClassroomReview.vue'
import { fresh, type Observation } from '../../src/teaching/studio/lesson'
import { createPracticeState } from '../../src/teaching/studio/review/types'
import { otherEdits, type ClassroomChange } from '../../src/teaching/studio/review/classroomSave'
import { coveredRoles, createTeam, explain, scheduleRetests, summary } from '../../src/teaching/studio/review/practice'

const observation = (facts: string): Observation => ({
  topic: '连接', task: '线路', alias: 'A', facts, help: 'AI 提供代码', levels: [], date: ''
})
it('explains suggested groups and allows splitting or excluding a false match', () => {
  expect(explain(observation('只按日期')).reason).toContain('只按日期')
  expect(explain(observation('未处理空值')).title).toBe('缺失值处理')
  expect(explain(observation('未答')).title).toBe('待核实')
  const row = observation('直接去重')
  expect(explain(row).title).toBe('错误去重')
  row.correction = '保留顺序错误'
  expect(explain(row)).toEqual({ title: row.correction, reason: '教师调整' })
})
it('keeps original references stable and counts only verified independent outcomes', () => {
  const { retests } = createPracticeState()
  const rows = Array.from({length:6}, () => observation('只按日期'))
  scheduleRetests(retests, rows, new Date(2026,11,29))
  scheduleRetests(retests, rows.reverse())
  expect(retests[0]).toMatchObject({ due:'2027-01-05', source:rows[5].id, outcome:'待复测' })
  expect(retests[0].variant).toContain('门店')
  Object.assign(retests[0],{outcome:'独立通过'})
  retests[1].outcome = '缺席'
  retests[2].outcome = '未作答'
  retests[3].outcome = '已作答待核实'
  retests[4].outcome = '独立需练习'
  expect(summary(retests)).toEqual({total:6, pass:1, independent:2, covered:3, pending:1, absent:1, blank:1})
})
it('checks membership per task and measures evidence across three roles', () => {
  const team = createTeam('线路',['A','B','C'],[])
  expect(()=>createTeam('线路',['A',' B','B'],[])).toThrow()
  expect(()=>createTeam('线路',['D','E','B'],[team])).toThrow()
  team.notes[0] = team.notes[3] = team.notes[6] = '观察记录'
  expect(coveredRoles(team,0)).toEqual(['驾驶员','审阅者','测试者'])
  expect(coveredRoles(team,1)).toEqual([])
})
it('refreshes drafts, opens practice tools and schedules legacy observations', async () => {
  const book = reactive({...fresh(), practice:createPracticeState()})
  book.observations.push(observation('只按日期'))
  const wrapper = mount(ClassroomReview,{props:{modelValue:book,nodes:[],count:20},global:{plugins:[ElementPlus]}})
  try {
    book.draft.title='新作业'
    await flushPromises()
    expect((wrapper.get('input[placeholder="关联任务或课堂活动"]').element as HTMLInputElement).value).toBe('新作业')
    const open = async (name:string) => {
      await wrapper.findAll('label').find(label=>label.text()===name)!.get('input').setValue(true)
      await flushPromises()
    }
    await open('错因分组')
    expect(wrapper.text()).toContain('错配键')
    await open('一周复测')
    const saved = JSON.parse(JSON.stringify(book))
    await wrapper.findAll('button').find(button=>button.text().includes('安排 7 天'))!.trigger('click')
    expect(book.practice.retests).toHaveLength(1)
    expect(wrapper.emitted('save')).toHaveLength(1)
    const change = wrapper.emitted<[ClassroomChange]>('save')![0][0]
    expect(otherEdits(saved, book, change)).toEqual([])
    book.narration.push({code:'x = 1',caption:'讲稿待核实'})
    book.observations[0].facts = '修改后的观察'
    expect(otherEdits(saved, book, change)).toEqual(['助教讲稿','课堂观察'])
    await open('同伴编程')
    expect(wrapper.text()).toContain('创建轮换小组')
  } finally {wrapper.unmount()}
})
