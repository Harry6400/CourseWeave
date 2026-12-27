import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createMemoryHistory, createRouter } from 'vue-router'
import { COURSE_NAME } from '../../src/teaching/course'
import type { Lesson } from '../../src/teaching/planning'
import { delayBy, localRows, sameLesson, saveLocal } from '../../src/teaching/schedule/calendar'
import TeacherSchedule from '../../src/teaching/views/TeacherSchedule.vue'
import type { ScheduleRequest } from '../../src/teaching/api/schedule'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
vi.mock('../../src/stores/user', () => ({ useUserStore: () => ({ state: { user: { id: 42 } } }) }))
enableAutoUnmount(afterEach)

const path = '/api/classes/v1/schedule'
const key = 'courseweave:lessons:42'
const chapters = ['连接键', '左连接', '实验'].map((title, i) => ({ id: i + 1, title, code: String(i + 1) }))
const classes = [31, 32].map(id => ({
  id, courseId: 31, className: id === 31 ? '一班' : '二班', status: 'OPEN', teacherId: 42,
  courseInfo: { courseName: COURSE_NAME, catalogNodes: chapters },
}))
const first = { date: '2027-03-01', time: '08:30', classId: 32, chapterId: 1, room: '205' }
const second = { ...first, date: '2027-03-08', chapterId: 2 }
const lab = { ...first, date: '2027-03-22', chapterId: 3 }
const control = { ...first, date: '2027-03-02', classId: 31 }

let rows: Lesson[], errors: string[], warnings: string[], version: number
let unavailable: number
beforeEach(() => {
  localStorage.clear()
  vi.clearAllMocks()
  vi.stubGlobal('ResizeObserver', class { observe() {} unobserve() {} disconnect() {} })
  rows = []
  errors = []
  warnings = []
  unavailable = 0
  version = 4
  api.get.mockImplementation(async (url: string) => {
    if (url === '/api/classes') return { data: { total: classes.length, records: classes } }
    if (url === path) {
      if (unavailable) throw { isAxiosError: true, response: { status: unavailable } }
      return { data: { version, lessons: rows } }
    }
    if (url === '/api/knowledge/graph') return { data: { courseId: 31, graphVersion: 2, nodes: [] } }
    if (url === '/api/resources') return { data: { total: 0, records: [] } }
    if (url === '/api/resources/v1/editions') return { data: [] }
    throw Error(url)
  })
  api.post.mockImplementation(async (url: string, body: ScheduleRequest & { fingerprint?: string }) => {
    if (url === path + '/preview') return { data: {
      version, graphVersion: 2, fingerprint: 'checked', conflicts: errors, cautions: warnings,
      cautionCount: warnings.length, prerequisitesChecked: 1, unlinkedChapters: 0,
    } }
    if (url !== path + '/apply' || body.fingerprint !== 'checked' || body.version !== version)
      throw Error('调课预览已过期')
    rows = rows.filter(l => !body.changes.some(c => c.before && sameLesson(l, c.before)))
    for (const c of body.changes) if (c.after) rows.push(c.after)
    return { data: { version: ++version, lessons: rows } }
  })
})
afterEach(() => {
  localStorage.clear()
  vi.unstubAllGlobals()
})

async function render() {
  const empty = { template: '<div />' }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/teacher/workbench', name: 'teacher-workbench', component: TeacherSchedule },
      ...['compare', 'knowledge-graph', 'students'].map(name => ({
        name: 'teacher-' + name, path: '/teacher/' + name, component: empty,
      })),
      { path: '/:anything(.*)*', component: empty },
    ],
  })
  await router.push('/teacher/workbench?view=schedule&courseId=31&classId=32&date=2027-03-01')
  const view = mount(TeacherSchedule, {
    global: {
      plugins: [router, ElementPlus], provide: { showTeacherToast: vi.fn() },
      stubs: {
        FindButton: true, TeachingSelect: true, ElDatePicker: true, ElTimePicker: true,
        ElDialog: { props: ['modelValue'], template: '<section v-if="modelValue"><slot /><slot name="footer" /></section>' },
      },
    },
  })
  await flushPromises()
  const button = (label: string) => {
    const result = view.findAll('button').find(b => b.text() === label)
    expect(result, label).toBeDefined()
    return result!
  }
  const click = async (label: string) => {
    const b = button(label)
    if (b.attributes('type') === 'submit') await view.get('.lesson-form').trigger('submit')
    else await b.trigger('click')
    await flushPromises()
  }
  return { view, button, click }
}

it('previews a subset of one class and discards approval when the selection changes', async () => {
  rows = [first, control, second, lab]
  const { view, click, button } = await render()
  await click('顺延本班课次')
  const options = view.findAll('input[type="checkbox"]')
  expect(options).toHaveLength(3)
  await options[0]!.setValue(true)
  errors = ['03-08 已有左连接']
  await click('预览变更')
  expect(button('预览变更').attributes()).toHaveProperty('disabled')
  expect(view.text()).toContain('03-08 已有左连接')
  errors = []
  await options[1]!.setValue(true)
  await click('预览变更')
  expect(view.text()).toContain('确认顺延 2 节')
  await options[2]!.setValue(true)
  expect(view.text()).not.toContain('确认顺延')
  await options[2]!.setValue(false)
  await click('预览变更')
  expect(rows).toEqual([first, control, second, lab])
  await click('确认顺延 2 节')
  expect(api.post.mock.calls.at(-1)?.[1]).toEqual({
    version: 4, courseId: 31, classId: 32, fingerprint: 'checked',
    changes: [{ before: first, after: delayBy(first, 7) }, { before: second, after: delayBy(second, 7) }],
  })
  expect(rows).toEqual([control, lab, delayBy(first, 7), delayBy(second, 7)])
  expect(localStorage.getItem(key)).toBeNull()
  expect(localStorage.getItem(key + ':revision')).toBe('5')
})

it('imports only explicitly selected old rows and never sends unknown local fields or overwrites the original', async () => {
  rows = [first]
  const old = JSON.stringify([control, first, { ...second, privateNote: '私人的备课提醒' }, { ...lab, chapterId: 999 }])
  localStorage.setItem(key, old)
  const { view, click } = await render()
  expect(api.post).not.toHaveBeenCalled()
  await click('本机记录（3）')
  const options = view.findAll('input[type="checkbox"]')
  expect(options).toHaveLength(3)
  expect(options[0]!.attributes()).toHaveProperty('disabled')
  expect(options[2]!.attributes()).toHaveProperty('disabled')
  expect(view.text()).toContain('原章节已变更')
  await click('全选可用课次')
  await click('预览变更')
  expect(rows).toEqual([first])
  expect(api.post.mock.calls[0]?.[1].changes).toEqual([{ before: null, after: second }])
  await click('确认导入 1 节')
  expect(rows).toEqual([first, second])
  expect(localStorage.getItem(key)).toBe(old)
})

it('shows prerequisite warnings before saving, invalidates an edited preview and rechecks removal', async () => {
  warnings = ['左连接的先修课尚未排入日程']
  const { view, click } = await render()
  await click('安排课次')
  await click('保存课次')
  expect(view.text()).toContain(warnings[0])
  expect(rows).toEqual([])
  await view.get('input[name="room"]').setValue('205')
  expect(view.text()).not.toContain('核对后保存')
  await click('保存课次')
  await click('核对后保存')
  expect(rows).toEqual([first])
  await click('移除')
  await click('确认移除')
  expect(rows).toEqual([first])
  await click('核对后移除')
  expect(rows).toEqual([])
  expect(localStorage.getItem(key)).toBeNull()
})

it('blocks a stale approval from a sibling tab before sending the write', async () => {
  rows = [first]
  const { view, click } = await render()
  await click('顺延本班课次')
  await click('全选可用课次')
  await click('预览变更')
  window.dispatchEvent(new StorageEvent('storage', { key: key + ':revision', newValue: '5' }))
  await flushPromises()
  expect(view.text()).toContain('请关闭并重新核对')
  expect(view.text()).not.toContain('确认顺延')
  expect(api.post).toHaveBeenCalledTimes(1)
})

it('allows old servers to save locally, reconnects without silently importing and keeps the teacher boundary', async () => {
  unavailable = 404
  localStorage.setItem('courseweave:lessons:7', JSON.stringify([first]))
  const { view, click } = await render()
  expect(view.text()).toContain('账号日程暂不可用')
  await click('安排课次')
  await click('保存课次')
  expect(localRows(key)).toEqual([{ ...first, room: '' }])
  expect(localRows('courseweave:lessons:7')).toEqual([first])
  unavailable = 0
  await click('重新连接')
  expect(view.text()).toContain('本机记录（1）')
  expect(view.find('.slot').exists()).toBe(false)
  expect(api.post).not.toHaveBeenCalled()
})

it('does not fall back to the browser for a permission error, malformed server response or stale write', async () => {
  unavailable = 403
  const { view, click } = await render()
  expect(view.text()).toContain('教学日程加载失败')
  unavailable = 0
  version = -1
  await click('重新加载')
  expect(view.text()).toContain('教学日程加载失败')
  version = 8
  await click('重新加载')
  await click('安排课次')
  api.post.mockRejectedValueOnce(Error('日程已变化'))
  await click('保存课次')
  expect(view.text()).toContain('日程已变化')
  expect(localStorage.getItem(key)).toBeNull()
})

it('advances by calendar day over month boundaries and keeps damaged local archives intact', () => {
  expect(delayBy({ ...first, date: '2028-02-28' }, 1).date).toBe('2028-02-29')
  expect(delayBy({ ...first, date: '2027-12-31' }, 1).date).toBe('2028-01-01')
  const visible = new Set([31, 32])
  const opaque = { ...control, oldProperty: 1 }
  localStorage.setItem(key, JSON.stringify([opaque, null, first]))
  expect(() => saveLocal(key, { before: first, after: { ...first, date: control.date } }, visible)).toThrow('已有课次')
  expect(() => saveLocal(key, { before: second, after: null }, visible)).toThrow('其他窗口')
  saveLocal(key, { before: first, after: null }, visible)
  expect(JSON.parse(localStorage.getItem(key)!)).toEqual([opaque, null])
  localStorage.setItem(key, '{broken')
  expect(() => saveLocal(key, { before: null, after: first }, visible)).toThrow('已保留原数据')
  expect(localStorage.getItem(key)).toBe('{broken')
})
