import { selectField } from './selectField'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import ElementPlus, { ElMessageBox } from 'element-plus'
import { afterEach, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import TeachingStudio from '../../src/teaching/views/TeachingStudio.vue'
import { fresh, emptyDraft, type Notebook } from '../../src/teaching/studio/lesson'
import LessonDesigner from '../../src/teaching/studio/LessonDesigner.vue'
import LessonLibrary from '../../src/teaching/studio/library/LessonLibrary.vue'
import EvidenceSummary from '../../src/teaching/studio/review/EvidenceSummary.vue'
import FollowUp from '../../src/teaching/studio/review/FollowUp.vue'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
enableAutoUnmount(afterEach)
afterEach(() => {
  vi.restoreAllMocks()
  vi.clearAllMocks()
})

const base = '/api/classes/7/studio/v1/9'
const archive = {
  ...emptyDraft(),
  title: '第一课',
  graphVersion: 4,
  knowledgeNodeIds: [3, 4],
  goal: '核对缺失值',
}
const summary = {
  id: 2,
  title: '第一课',
  type: 'HOMEWORK',
  graphVersion: 4,
  topics: ['缺失值', '多键连接'],
  fileCount: 0,
  savedAt: '2026-09-01T08:10:00Z',
  edition: 1,
}
const nodes = [
  { id: 3, nodeName: '缺失值', status: 'CONFIRMED' },
  { id: 4, nodeName: '多键连接', status: 'CONFIRMED' },
]

function notebook() {
  const book = fresh()
  Object.assign(book.draft, { title: '第二课', graphVersion: 4, knowledgeNodeIds: [3], goal: '讲解缺失值' })
  book.designs.push({ ...archive })
  return book
}
async function start(query: string, book: Notebook = notebook()) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/teacher/studio', component: TeachingStudio },
      { path: '/:pathMatch(.*)*', component: { template: '<div/>' } },
    ],
  })
  await router.push('/teacher/studio?' + query)
  const classes = [
    { id: 7, className: '一班', status: 'OPEN' },
    { id: 9, className: '二班', status: 'OPEN' },
  ]
  api.get.mockImplementation(async (url: string) => {
    if (url.endsWith('/courses')) return { data: [{ id: 7, courseName: 'Python编程与数据分析基础', classes }] }
    if (url.endsWith('/graph')) return { data: { graphVersion: 4, nodes, edges: [] } }
    if (url.endsWith('/editions')) return { data: [] }
    if (url === base) return { data: { content: book, revision: 3, mode: 'OFF', preference: '' } }
    if (url === base + '/library')
      return { data: { items: [summary], limit: 240, usedChars: 999, maxChars: 4000000 } }
    if (url === base + '/library/2')
      return {
        data: {
          summary,
          draft: archive,
          graphVersion: 4,
          revision: 3,
          topics: nodes.map((n) => ({ id: n.id, name: n.nodeName, currentName: n.nodeName })),
          files: [],
        },
      }
    return { data: { records: [] } }
  })
  const wrapper = mount(RouterView, { global: { plugins: [router, ElementPlus] }, attachTo: document.body })
  await flushPromises()
  const click = async (label: string) => {
    const button = wrapper.findAll('button').find((b) => b.text() === label)
    expect(button, wrapper.text()).toBeDefined()
    await button!.trigger('click')
    await flushPromises()
  }
  const editor = () => wrapper.getComponent(LessonDesigner).props('modelValue')
  return { wrapper, editor, click, router }
}

const linked = 'courseId=7&classId=9&nodeId=4&v=4&panel='

const alias = 'input[placeholder="学生代号，如 A07"]'
const facts = 'textarea[placeholder*="能口述两个键"]'

it('records an observation against the linked saved lesson without altering the current plan', async () => {
  const { wrapper, editor, click, router } = await start(linked + 'observations')
  expect(wrapper.text()).toContain('作业 · 第一课')
  expect(wrapper.text()).toContain('记录学习证据')
  expect(api.put).not.toHaveBeenCalled()
  await wrapper.get(alias).setValue(' S03 ')
  await wrapper.get(facts).setValue('能按日期和线路核对来源')
  api.put.mockResolvedValueOnce({data: {revision: 4}})
  await click('记录本次证据')
  expect(api.put).toHaveBeenCalledOnce()
  const [url, request] = api.put.mock.calls[0]
  expect(url).toBe(base)
  expect(request.revision).toBe(3)
  expect(request.content.observations[0]).toMatchObject({
    task:'第一课',topic:'多键连接',alias:'S03',facts:'能按日期和线路核对来源',
    levels: Array(5).fill('待核实'),
  })
  expect(request.content.practice.retests).toEqual([])
  expect(editor()).toMatchObject({title:'第二课',knowledgeNodeIds:[3]})
  expect(decodeURIComponent(router.currentRoute.value.fullPath)).not.toMatch(/S03|第一课|核对来源/)
  expect(wrapper.text()).not.toContain('观察尚未登记')
})

it('requires an explicit lesson choice and preserves an unfinished observation when leaving is cancelled', async () => {
  const { wrapper, router, editor } = await start(linked.replace('nodeId=4', 'nodeId=3') + 'observations')
  expect(wrapper.find(alias).exists()).toBe(false)
  await selectField(wrapper, '选择关联作业').choose('第一课')
  await wrapper.get(alias).setValue('S04')
  await wrapper.get(facts).setValue('未登记内容')
  expect(wrapper.get('[aria-label="选择关联作业"]').attributes('disabled')).toBeDefined()
  const confirm = vi.spyOn(ElMessageBox, 'confirm').mockRejectedValueOnce('cancel')
  const reload = new Event('beforeunload', { cancelable: true })
  window.dispatchEvent(reload)
  expect(reload.defaultPrevented).toBe(true)
  await router.push('/teacher/workbench')
  expect(String(confirm.mock.calls[0][0])).toContain('观察尚未登记')
  expect(confirm.mock.calls[0][2]).toMatchObject({
    autofocus: false, confirmButtonText: '放弃修改并离开', cancelButtonText: '继续编辑',
  })
  expect(router.currentRoute.value.path).toBe('/teacher/studio')
  editor().title='改过的教案'
  await flushPromises()
  expect(wrapper.get<HTMLTextAreaElement>(facts).element.value).toBe('未登记内容')
  expect(api.put).not.toHaveBeenCalled()
})

it('never opens an unrelated observation form on a stale, missing or ambiguous target', async () => {
  for (const path of [linked.replace('v=4','v=3'), linked.replace('courseId=7','courseId=8'), linked]) {
    const book = notebook()
    if (path === linked) book.draft.title = '第一课'
    const { wrapper } = await start(path + 'observations', book)
    expect(wrapper.text()).toMatch(/已失效|同名或未命名/)
    expect(wrapper.find(alias).exists()).toBe(false)
  }
  expect(api.put).not.toHaveBeenCalled()
})

it('keeps a typed observation out of a separately confirmed notebook save and can resume it', async () => {
  const { wrapper, click, editor } = await start(linked + 'observations')
  await wrapper.get(alias).setValue('S05')
  await wrapper.get(facts).setValue('稍后登记的观察')
  await wrapper.get('#tab-design').trigger('click')
  editor().goal='独立解释缺失值'
  await flushPromises()
  expect(wrapper.get('.studio-head').text()).not.toContain('已同步')
  const confirm = vi.spyOn(ElMessageBox, 'confirm').mockRejectedValueOnce('cancel').mockResolvedValueOnce('confirm')
  await click('保存本班记录')
  expect(String(confirm.mock.calls[0][0])).toContain('尚未登记')
  expect(api.put).not.toHaveBeenCalled()
  api.put.mockResolvedValueOnce({data:{revision:4}})
  await click('保存本班记录')
  expect(api.put).toHaveBeenCalledOnce()
  expect(api.put.mock.calls[0][1].content.draft.goal).toBe('独立解释缺失值')
  expect(JSON.stringify(api.put.mock.calls[0][1].content)).not.toMatch(/S05|稍后登记/)
  await click('返回表单')
  expect(wrapper.get<HTMLTextAreaElement>(facts).element.value).toBe('稍后登记的观察')
  expect(document.activeElement?.textContent).toBe('记录学习证据')
})

it('locates a design by topic without copying it into the current draft or merging unrelated topics', async () => {
  const { wrapper, editor } = await start(linked + 'design&map=7&topics=4')
  const section = wrapper.get('[aria-label="关联教学设计"]')
  expect(section.get('details').element.open).toBe(true)
  expect(section.text()).toContain('核对缺失值')
  expect(editor()).toMatchObject({ title: '第二课', knowledgeNodeIds: [3] })
  expect(api.put).not.toHaveBeenCalled()
  expect(api.post).not.toHaveBeenCalled()
})

it('only exposes latest valid observations for the requested retest, including an archived lesson', async () => {
  const book = notebook()
  const row = { alias: 'A', task: '第一课', topic: '多键连接', facts: '最新', date: '', levels: [], help: '' }
  book.observations.push(
    { ...row, id: 'a', facts: ' ' }, { ...row, id: 'b' }, { ...row, id: 'c', alias: ' A ', facts: '旧' },
    { ...row, id: 'd', topic: '缺失值' }, { ...row, id: 'e', task: '第二课' },
  )
  const { wrapper } = await start(linked + 'retests', book)
  expect(wrapper.getComponent(FollowUp).props('rows').map((r) => r.id)).toEqual(['b'])
  expect(api.put).not.toHaveBeenCalled()
})

it('requires a task choice for multiple matches and never guesses from a stale link or duplicate title', async () => {
  const multi = await start(linked.replace('nodeId=4', 'nodeId=3') + 'retests')
  expect(multi.wrapper.findComponent(FollowUp).exists()).toBe(false)
  await selectField(multi.wrapper, '选择关联作业').choose('第一课')
  expect(multi.wrapper.findComponent(FollowUp).exists()).toBe(true)
  const duplicate = notebook()
  duplicate.draft.title = '第一课'
  const ambiguous = await start(linked + 'retests', duplicate)
  expect(ambiguous.wrapper.text()).toContain('同名或未命名')
  expect(ambiguous.wrapper.findComponent(FollowUp).exists()).toBe(false)
  for (const bad of ['v=4', 'courseId=7', 'nodeId=4']) {
    const stale = await start(linked.replace(bad, '') + 'retests')
    expect(stale.wrapper.text()).toContain('知识点、图谱版本或班级已失效')
    expect(stale.wrapper.findComponent(FollowUp).exists()).toBe(false)
  }
  expect(api.put).not.toHaveBeenCalled()
})

it('restricts class links and selects the single matching assignment and knowledge point', async () => {
  const { wrapper } = await start('classId=9&panel=evidence&nodeId=4&v=4')
  await vi.waitFor(() => expect(wrapper.findComponent(EvidenceSummary).exists()).toBe(true))
  expect(wrapper.getComponent(EvidenceSummary).props('task')).toBe('第一课')
  expect(api.get).not.toHaveBeenCalledWith('/api/classes/7/studio/v1/7')
  expect(api.post).not.toHaveBeenCalled()
  api.post.mockRejectedValueOnce(new Error('示例'))
  const button = wrapper.findAll('button').find((b) => b.text() === '生成本班汇总')!
  await button.trigger('click')
  expect(api.post).toHaveBeenCalledWith(base + '/evidence', { task: '第一课', knowledgeNodeId: 4, revision: 3 })
})

it('avoids selecting an arbitrary task when more than one class design matches the point', async () => {
  const { wrapper } = await start('classId=9&panel=evidence&nodeId=3&v=4')
  await vi.waitFor(() => expect(wrapper.findComponent(EvidenceSummary).exists()).toBe(true))
  expect(wrapper.getComponent(EvidenceSummary).props('task')).toBe('')
  expect(wrapper.text()).toContain('关联多份作业')
})

it('ignores outdated graph links and does not silently fall back from an invalid class link', async () => {
  const stale = await start('classId=9&panel=evidence&nodeId=4&v=2')
  expect(stale.wrapper.text()).toContain('知识点、图谱版本或班级已失效')
  api.get.mockClear()
  const invalid = await start('classId=17&panel=library')
  expect(invalid.wrapper.text()).toContain('链接中的教学班未开放')
  expect(api.get.mock.calls.map((args) => args[0]).join(' ')).not.toContain('/studio/v1/')
})

it('leaves edits intact on archive conflict and clears the draft only after the server confirms', async () => {
  const { wrapper, editor, click } = await start('classId=9')
  vi.spyOn(ElMessageBox, 'confirm').mockResolvedValue('confirm')
  api.post.mockRejectedValueOnce(Error('本班记录已更新'))
  await click('归档并新建')
  expect(editor().title).toBe('第二课')
  expect(wrapper.text()).toContain('本班记录已更新')
  api.post.mockResolvedValueOnce({ data: { revision: 5, reused: false, summary } })
  await click('归档并新建')
  expect(api.post).toHaveBeenLastCalledWith(
    base + '/library',
    expect.objectContaining({ revision: 3, mode: 'NEXT' }),
    expect.objectContaining({ skipGlobalErrorMessage: true }),
  )
  expect(editor().title).toBe('')
  expect(wrapper.text()).toContain('本班课次 · 2')
  expect(wrapper.text()).toContain('已同步')
  expect(api.put).not.toHaveBeenCalled()
})

it('previews a version, creates a safe copy, and undoes the switch without saving', async () => {
  const { wrapper, editor, click } = await start('classId=9&panel=library')
  await vi.waitFor(() => expect(wrapper.findComponent(LessonLibrary).exists()).toBe(true))
  await flushPromises()
  async function drawer(label: string) {
    const button = Array.from(document.querySelectorAll('.lesson-shelf button')).find(
      (btn) => btn.textContent?.trim() === label,
    ) as HTMLButtonElement | undefined
    expect(button, document.querySelector('.lesson-shelf')?.textContent).toBeDefined()
    button!.click()
    await flushPromises()
  }
  await drawer('以此版本新建课次')
  expect(editor().title).toBe('第二课')
  await drawer('确认使用副本')
  expect(editor().title).toBe('第一课（复用）')
  expect(wrapper.text()).toContain('尚未保存')
  await click('撤销切换')
  expect(editor().title).toBe('第二课')
  expect(wrapper.text()).toContain('已同步')
  expect(api.post).not.toHaveBeenCalled()
  expect(api.put).not.toHaveBeenCalled()
})
