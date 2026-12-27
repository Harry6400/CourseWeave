import { selectField } from './selectField'
import { mount, flushPromises, type VueWrapper } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import { afterEach, beforeEach, it, expect, vi } from 'vitest'
import { roomFiles } from '../../src/teaching/studio/design/materialRequest'
import Resources from '../../src/teaching/views/TeacherResourcesView.vue'
import { management, managementDetail } from './managementFixtures'
import graph from './courseSample.json'

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn(), post: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
vi.mock('../../src/stores/user', () => ({ useUserStore: () => ({ state: { user: { id: 900 } } }) }))

let screen: VueWrapper
const query = '?courseId=91&classId=91&nodeId=7&v=3'
beforeEach(() => {
  vi.stubGlobal(
    'ResizeObserver',
    class {
      observe() {}
      unobserve() {}
      disconnect() {}
    },
  )
  vi.resetAllMocks()
})
afterEach(() => {
  screen?.unmount()
  vi.unstubAllGlobals()
  document.body.replaceChildren()
})
async function start(search: string, extra: Record<string, unknown> = {}) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/teacher/resources', component: Resources },
      { path: '/:rest(.*)*', component: { template: '<main />' } },
    ],
  })
  const fixture: Record<string, unknown> = { ...management.data, '/api/knowledge/graph': graph,
    '/api/resources/v1/editions/11/citation': {
      ...managementDetail('/api/resources/v1/editions/11', {}), courseId: 91, classId: 91, graphVersion: 3,
    }, ...extra }
  api.get.mockImplementation(async (url: string, options: unknown) => ({
    data: fixture[url] ?? managementDetail(url, (options as { params: Record<string, unknown> })?.params),
  }))
  await router.push('/teacher/resources' + search)
  screen = mount(RouterView, {
    attachTo: document.body,
    global: { plugins: [router, ElementPlus], provide: { showTeacherToast: vi.fn() } },
  })
  await flushPromises()
  return router
}
it('does not open an upload in another course when a link has gone stale', async () => {
  const router = await start('?courseId=404&action=upload')
  expect(screen.text()).toContain('原课程已不可用')
  expect(api.get.mock.calls.some(([url]) => url === '/api/resources')).toBe(false)
  await selectField(screen, '重新选择资源课程').choose(91)
  await flushPromises()
  expect(router.currentRoute.value.query).toEqual({ courseId: '91' })
  expect(screen.text()).not.toContain('原课程已不可用')
  expect(api.post).not.toHaveBeenCalled()
})
const locate = query + '&action=locate&resourceId=11&edition=2'
it('opens the precise confirmed page and preserves the original class filter on close', async () => {
  const router = await start(locate + '&fragment=4')
  const reader = document.querySelector('[aria-label="已确认引文"]')
  expect(reader?.textContent).toContain('第 4 页')
  expect(reader?.textContent).toContain('按线路和日期')
  expect(reader?.textContent).not.toContain('保存引用')
  document.querySelector<HTMLButtonElement>('.el-dialog__footer button')!.click()
  await flushPromises()
  expect(router.currentRoute.value.query).toEqual({ nodeId: '7', classId: '91', courseId: '91', v: '3' })
  expect(api.post).not.toHaveBeenCalled()
  expect(api.put).not.toHaveBeenCalled()
})
it.each([
  [locate + '&fragment=4&fragment=4', '重复'],
  [locate.replace('edition=2', 'edition=3'), '换版'],
  [locate.replace('classId=91', 'classId=99'), '指定教学班'],
  [locate.replace('resourceId=11&edition=2', 'resourceId=16&edition=1'), '不可见'],
  [locate + '&fragment=3', '撤销'],
  [locate.replace('v=3', 'v=4'), '图谱版本已变化'],
])('rejects stale or ambiguous citation links %s', async (url, reason) => {
  await start(url)
  expect(document.body.textContent).toContain(reason)
  expect(document.body.textContent).not.toContain('按线路和日期同时连接')
  expect(document.querySelector('[aria-label="已确认引文"]')).toBeNull()
})
it('rejects the old edition in a full history list before asking for the original', async () => {
  await start(locate, {
    '/api/resources/v1/editions': [...management.data['/api/resources/v1/editions'],
      { id: 32, previousId: 11, version: 0, revision: 3, audience: '*' }],
  })
  expect(document.body.textContent).toContain('换版')
  expect(document.querySelector('[aria-label="已确认引文"]')).toBeNull()
  expect(api.get.mock.calls.some(([url]) => url.endsWith('/citation'))).toBe(false)
})
it('disambiguates old links using confirmed places only, even with duplicate quotes', async () => {
  const place = { nodeId: 7, location: '单元格 8', number: 8, quote: '相同片段', context: '第八段上下文' }
  await start(locate, {
    '/api/resources/v1/editions/11/citation': {
      courseId: 91, classId: 91, graphVersion: 3,
      id: 11, version: 1, revision: 2, audience: '*', fileName: '练习.ipynb',
      hits: [{ ...place, quote: '未确认的候选' }],
      confirmed: [place, { ...place, number: 12, location: '单元格 12', context: '第十二段上下文' }],
    },
  })
  const reader = document.querySelector('[aria-label="已确认引文"]')!
  expect(reader.textContent).not.toContain('未确认的候选')
  expect(reader.querySelector('blockquote')).toBeNull()
  reader.querySelectorAll('button')[1]!.click()
  await flushPromises()
  expect(reader.querySelector('blockquote')?.textContent).toBe('第十二段上下文')
})
it('filters the table by exact topic ID and visibility, and proposes a separate prerequisite-inclusive set', async () => {
  const router = await start(query)
  const titles = screen.findAll('.resource-title').map((b) => b.text())
  expect(titles).toEqual(['连接键怎么选', '行程与告警数据实训手册'])
  const area = screen.get('[aria-label="配套选材"]')
  const studio = area.get('a[href^="/teacher/studio"]').attributes('href')
  expect(router.resolve(studio).query).toEqual({
    map: '91',
    v: '3',
    topics: '3,7',
    classId: '91',
    materials: '13,14',
  })
  expect(area.get('a[href^="/teacher/knowledge-graph"]').attributes('href')).toContain('nodeId=7')
  await area.get('button[aria-label="直接先修，筛选文件读取的资料"]').trigger('click')
  await flushPromises()
  expect(router.currentRoute.value.query).toMatchObject({ nodeId: '3', classId: '91' })
  expect(screen.findAll('.resource-title').map((b) => b.text())).toEqual(['线路表与告警表说明'])
  expect(api.put).not.toHaveBeenCalled()
  expect(api.post).not.toHaveBeenCalled()
})
it('selects materials only for this lesson and shows uncovered points without borrowing earlier periods', async () => {
  const router = await start(query + '&lesson=7,74')
  const area = screen.get('.selection')
  expect(area.text()).toContain('本课已匹配 1 / 2')
  expect(area.text()).toContain('暂未匹配「表连接」')
  const link = area.get('a[href^="/teacher/studio"]').attributes('href')
  expect(router.resolve(link).query).toMatchObject({ topics: '7,74', classId: '91' })
  expect(router.resolve(link).query.materials).not.toContain('13')
  await router.replace('/teacher/resources' + query + '&lesson=7&lesson=3')
  await flushPromises()
  expect(area.text()).toContain('本课选点无效')
  expect(area.find('a[href^="/teacher/studio"]').exists()).toBe(false)
  expect(api.put).not.toHaveBeenCalled()
})

it('keeps selected topic when changing from pooled materials to a specific classroom', async () => {
  const router = await start('')
  expect(screen.find('[role=combobox][aria-label="选择备课班级"]').exists()).toBe(false)
  await screen.get('button.match-toggle').trigger('click')
  const picker = selectField(screen, '选择备课班级')
  expect(screen.find('.selection a[href^="/teacher/studio"]').exists()).toBe(false)
  await picker.choose(92)
  await flushPromises()
  expect(router.currentRoute.value.query).toEqual({ nodeId: '7', classId: '92', courseId: '91', v: '3' })
  expect(screen.get('.selection a[href^="/teacher/studio"]').text()).toContain('带 2 份资料备课')
})
it('blocks stale links without listing another class or leaking a queued upload', async () => {
  const router = await start(query + '&v=2&action=upload')
  expect(screen.find('table').exists()).toBe(false)
  expect(screen.get('[role=alert]').text()).toContain('图谱版本已变化')
  expect(document.querySelector('.el-dialog')).toBeNull()
  await screen.get('.library-notice button').trigger('click')
  await flushPromises()
  expect(router.currentRoute.value.query).toEqual({})
  expect(document.querySelector('.el-dialog')).toBeNull()
  expect(api.post).not.toHaveBeenCalled()
})
it('prefills a missing point only on request and forecasts its coverage in the requested room', async () => {
  await start(query.replace('nodeId=7', 'nodeId=74'))
  expect(screen.find('table').exists()).toBe(false)
  await screen.get('.selection button.action').trigger('click')
  await flushPromises()
  const modal = document.querySelector('.el-dialog')!
  expect(modal.querySelector('[aria-label="资料覆盖变化"]')?.textContent).toContain('首次覆盖 表连接')
  expect(modal.querySelector('[aria-label="资料覆盖变化"]')?.textContent).toContain('#91')
  expect(modal.querySelector('[aria-label="资料覆盖变化"]')?.textContent).not.toContain('#92')
  expect(api.post).not.toHaveBeenCalled()
})
it('derives optional tags from the title, waiting for the teacher before projecting the change', async () => {
  await start('?action=upload&classId=91')
  const modal = document.querySelector('.el-dialog')!
  const input = modal.querySelector<HTMLInputElement>('input[placeholder="请输入资源标题"]')!
  input.value = 'pd.merge 入门'
  input.dispatchEvent(new Event('input', { bubbles: true }))
  await flushPromises()
  expect(modal.querySelector('[aria-label="资料覆盖变化"]')).toBeNull()
  const hint = modal.querySelector<HTMLButtonElement>('button[aria-label^="添加知识点 表连接"]')!
  expect(hint.textContent).toContain('标题 · merge')
  hint.click()
  await flushPromises()
  expect(modal.querySelector('[aria-label="资料覆盖变化"]')?.textContent).toContain('首次覆盖 表连接')
  expect(api.post).not.toHaveBeenCalled()
})

it('分班换版后未切换班级仍可定位旧版原文和备课附件，另一班只读到新版', async () => {
  const editions = management.data['/api/resources/v1/editions'].map(row =>
    row.id === 11 ? { ...row, active: true, audience: ',91,', citationVersion: 1, version: 2 } : row)
  const newer = { id: 32, previousId: 11, active: true, version: 0, revision: 3, audience: ',92,' }
  const files = [...management.resources, { ...management.resources.find(file => file.id === 11)!, id: 32, fileName: '新例.pdf' }]
  await start(locate + '&fragment=4', {
    '/api/resources/v1/editions': [...editions, newer],
    '/api/resources': { records: files, total: files.length, page: 1, pageSize: 1000 },
  })
  expect(document.querySelector('[aria-label="已确认引文"]')?.textContent).toContain('按线路和日期')
  expect(api.get.mock.calls.find(([url]) => url.endsWith('/citation'))?.[1].params).toMatchObject({
    courseId: 91, classId: 91, revision: 2, version: 1,
  })
  const adopted = async (room: number) => (await roomFiles(91, room)).files.map(file => file.id).filter(id => id === 11 || id === 32)
  expect(await adopted(91)).toEqual([11])
  expect(await adopted(92)).toEqual([32])
})
