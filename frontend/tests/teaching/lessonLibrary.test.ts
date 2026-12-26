import { selectField } from './selectField'
import { reactive } from 'vue'
import { DOMWrapper, enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { afterEach, expect, it, vi } from 'vitest'
import type { LessonPreview } from '../../src/teaching/api/lessonLibrary'
import type { CourseResource } from '../../src/teaching/api/resources'
import { fresh, emptyDraft, type Notebook } from '../../src/teaching/studio/lesson'
import {
  copy,
  prepareEditor,
  proposedTitle,
  reusableDraft,
} from '../../src/teaching/studio/library/lessonCopies'
import LessonLibrary from '../../src/teaching/studio/library/LessonLibrary.vue'

enableAutoUnmount(afterEach)

function saved(): LessonPreview {
  const draft = {
    ...emptyDraft(),
    title: '同一天的两条线路',
    goal: '说明错误的配对',
    graphVersion: 3,
    statement: '旧版要求',
    knowledgeNodeIds: [7, 8],
    resourceIds: [11, 12],
    startAt: '2026-09-01T08:00',
  }
  draft.plan.oral.reason = '不应复用的结果'
  draft.plan.oral.questions = ['口试提问']
  draft.plan.transfer.alias = '学生甲'
  draft.plan.transfer.results[0] = '不应复用的结果'
  draft.plan.coverage.push({ goal: '查重', cells: ['例子', '练习', '测试'], checked: true })
  return {
    summary: {
      id: 301,
      title: draft.title,
      type: 'HOMEWORK',
      graphVersion: 3,
      topics: ['多键连接', '缺失值'],
      fileCount: 2,
      edition: 2,
      savedAt: '2026-10-10T03:36:00Z',
    },
    graphVersion: 4,
    revision: 2,
    draft,
    topics: [
      { id: 7, name: '多键连接', currentName: '多键连接' },
      { id: 8, name: '缺失值', currentName: null },
    ],
    files: [
      { id: 11, title: '行程表', revision: 2, available: true, changed: false },
      { id: 12, title: '', revision: 1, available: false, changed: false },
    ],
  }
}

it('keeps unverified source coordinates for rechecking without aliasing the historical copy', () => {
  const state = saved()
  state.draft.citations = [{ resourceId: 12, revision: 1, version: 0, nodeId: 8, fragmentNumber: 2, quote: '原文' }]
  const draft = reusableDraft(state, '新课')
  expect(draft.citations).toEqual(state.draft.citations)
  expect(draft.resourceIds).not.toContain(12)
  draft.citations![0].quote = '改过'
  expect(state.draft.citations[0].quote).toBe('原文')
})

it('prepares a copy without deadlines, aliases, observations or old references', () => {
  const state = saved()
  const draft = reusableDraft(state, ' 一次迁移练习 ')
  expect(draft).toMatchObject({
    title: '一次迁移练习',
    knowledgeNodeIds: [7],
    resourceIds: [11],
    graphVersion: 3,
    startAt: '',
  })
  expect(draft.plan.coverage[0].checked).toBe(false)
  expect(draft.plan.oral.questions).toEqual(['口试提问'])
  expect(JSON.stringify(draft)).not.toMatch(/不应复用|学生甲/)
  draft.plan.coverage[0].cells[0] = '新例子'
  expect(state.draft.plan!.coverage[0].cells[0]).toBe('例子')
  state.files[0].changed = true
  state.topics[0].currentName = '改名'
  expect(reusableDraft(state, 'X')).toMatchObject({ knowledgeNodeIds: [], resourceIds: [] })
})

it('keeps the active lesson by name, rejects title collisions, and resumes one indexed lesson safely', () => {
  const book = fresh()
  book.draft.title = '第一课'
  book.designs.push({ ...emptyDraft(), title: '第一课（复用）' })
  const draft = { ...emptyDraft(), title: proposedTitle('第一课', book) }
  expect(draft.title).toBe('第一课（复用 2）')
  const next = prepareEditor(book, draft)
  expect(next.designs.map((item) => item.title)).toEqual(['第一课', '第一课（复用）'])
  expect(book.draft.title).toBe('第一课')
  expect(() => prepareEditor(book, book.designs[0])).toThrow(/同名/)
  expect(prepareEditor(book, book.designs[0], 0).designs).toEqual([book.draft])
  book.draft.title = ''
  book.draft.goal = '未命名草稿'
  expect(() => prepareEditor(book, draft)).toThrow(/起名/)
  book.draft = { ...emptyDraft(), graphVersion: 7 }
  expect(prepareEditor(book, draft).designs).toEqual(book.designs)
  book.designs = Array.from({ length: 200 }, (_, i) => ({ ...emptyDraft(), title: '第' + i + '课' }))
  book.draft.title = '当前一课'
  expect(() => prepareEditor(book, draft)).toThrow(/200/)
})

function mountDrawer(value = saved(), book: Notebook = reactive(fresh()), includePrior = false) {
  const items = includePrior ? [value.summary, { ...value.summary, id: 300, edition: 1 }] : [value.summary]
  const list = vi.fn().mockResolvedValue({ data: { items, limit: 240, usedChars: 1999, maxChars: 4000000 } })
  const preview = vi.fn().mockResolvedValue({ data: value })
  const api = { list, preview, capture: vi.fn() }
  const wrapper = new DOMWrapper(document.body)
  const app = mount(LessonLibrary, {
    props: {
      book,
      room: '第二班',
      revision: 2,
      version: 4,
      api,
      nodes: [{ id: 7, nodeName: '多键连接', courseId: 4, level: 1 }],
      files: [{ id: 11, resourceTitle: '行程表' } as CourseResource],
    },
    global: { plugins: [ElementPlus] },
    attachTo: document.body,
  })
  const click = async (label: string) => {
    const button = wrapper.findAll('button').find((b) => b.text() === label)
    expect(button, wrapper.text()).toBeDefined()
    await button!.trigger('click')
    await flushPromises()
  }
  return { wrapper, app, click, list, preview, api, book }
}

it('searches the metadata, displays conflicts and checks the server again before filling the editor', async () => {
  const { wrapper, app, click, book, preview, api } = mountDrawer()
  await flushPromises()
  expect(wrapper.text()).toContain('图谱已从 V3 变更至 V4')
  expect(wrapper.text()).toContain('已改名或失效')
  expect(wrapper.text()).toContain('已换版或不可见')
  const search = wrapper.get('input[aria-label="查找教案"]')
  await search.setValue('循环')
  expect(wrapper.text()).toContain('没有符合条件')
  await search.setValue('多键')
  await wrapper.get('.entry').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain('旧版要求')
  await click('以此版本新建课次')
  expect(app.emitted('apply')).toBeUndefined()
  await click('确认使用副本')
  expect(preview).toHaveBeenCalledTimes(3)
  expect(app.emitted('apply')?.[0][0]).toMatchObject({
    draft: { knowledgeNodeIds: [7], resourceIds: [11], title: '同一天的两条线路' },
    designs: [],
  })
  expect(book.draft.title).toBe('')
  expect(api.capture).not.toHaveBeenCalled()
})

it('does not replace the current draft after a source or editor change during review', async () => {
  const source = saved()
  const { wrapper, app, preview, click, book } = mountDrawer(source)
  await flushPromises()
  await click('以此版本新建课次')
  preview.mockResolvedValueOnce({ data: { ...copy(source), revision: 5 } })
  await click('确认使用副本')
  expect(wrapper.text()).toContain('原稿未修改')
  expect(app.emitted('apply')).toBeUndefined()
  await click('重新预览')
  await click('以此版本新建课次')
  book.draft.title = '最新编辑'
  await click('确认使用副本')
  expect(wrapper.text()).toContain('编辑区刚刚发生变化')
  expect(app.emitted('apply')).toBeUndefined()
  expect(book.draft.title).toBe('最新编辑')
})

it('blocks a revision conflict and keeps archived classroom activities accessible', async () => {
  const book = reactive(fresh())
  book.designs.push({ ...emptyDraft(), title: '课堂示例', graphVersion: 4, knowledgeNodeIds: [7] })
  const { wrapper, app, click } = mountDrawer({ ...saved(), revision: 10 }, book)
  await flushPromises()
  expect(wrapper.text()).toContain('重新载入本班')
  expect(wrapper.text()).not.toContain('以此版本新建')
  await wrapper
    .findAll('.el-radio-button')
    .find((item) => item.text().includes('本班课次'))!
    .trigger('click')
  await flushPromises()
  await click('继续备课')
  await click('确认切换课次')
  expect(app.emitted('apply')?.[0][0]).toMatchObject({ draft: { title: '课堂示例' }, designs: [] })
  expect(book.designs).toHaveLength(1)
})

it('fetches the previous edition on demand and compares only teaching content', async () => {
  const source = saved()
  const { wrapper, app, preview } = mountDrawer(source, reactive(fresh()), true)
  await flushPromises()
  expect(preview).toHaveBeenCalledTimes(1)
  const old = copy(source)
  old.summary.id = 300
  old.summary.edition = 1
  old.draft.goal = '旧目标'
  preview.mockResolvedValueOnce({ data: old })
  await selectField(app, '对照教案').choose('previous')
  await flushPromises()
  expect(preview).toHaveBeenLastCalledWith(300, expect.any(AbortSignal))
  expect(wrapper.text()).toContain('旧目标')
  expect(wrapper.text()).toContain('有变化的项目　学习目标')
  expect(wrapper.text()).not.toContain('不应复用的结果')
  await selectField(app, '对照教案').choose('current')
  expect(wrapper.text()).not.toContain('旧目标')
  expect(preview).toHaveBeenCalledTimes(2)
})

it('avoids attaching existing observation history to a copy with the same title', () => {
  const book = fresh()
  book.observations.push({
    task: '已复测课次',
    alias: '样例',
    topic: '多键连接',
    facts: '有误配',
    levels: [],
    help: '',
    date: '',
  })
  expect(proposedTitle('已复测课次', book)).toBe('已复测课次（复用）')
  expect(() => prepareEditor(book, { ...emptyDraft(), title: '已复测课次' })).toThrow(/同名/)
})
