import { selectField } from './selectField'
import { mount, flushPromises, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import ElementPlus from 'element-plus'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import Resources from '../../src/teaching/views/TeacherResourcesView.vue'
import { COURSE_NAME } from '../../src/teaching/course'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
vi.mock('../../src/stores/user', () => ({ useUserStore: () => ({ state: { user: { id: 31 } } }) }))

const path = '/api/resources/v1/editions'
const rooms = [92, 93, 91, 90].map(id => ({
  id,
  className: id === 93 ? '归档班' : '同名班',
  status: id === 93 ? 'ARCHIVED' : 'OPEN',
  courseInfo: { courseName: id === 90 ? '其他课程' : COURSE_NAME },
}))
const item = {
  id: 21, classId: 91, resourceTitle: '分组聚合', fileName: 'group.py', resourceType: 'CODE',
  fileUrl: path + '/21/content', previewStatus: 'READY', knowledgeNodeIdsJson: '[3]', downloadEnabled: true,
}
const detail = {
  ...item, version: 8, revision: 3, audience: ',92,', hits: [], changes: [], confirmed: [],
}
const draft = { ...detail, audience: 'DRAFT', draft: true }
const toast = vi.fn()
let wrapper: VueWrapper

beforeEach(() => {
  vi.stubGlobal('ResizeObserver', class { observe() {} unobserve() {} disconnect() {} })
  vi.resetAllMocks()
  api.post.mockResolvedValue({ data: detail })
  api.put.mockResolvedValue({})
  api.delete.mockResolvedValue({})
})
afterEach(() => {
  wrapper?.unmount()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  document.body.replaceChildren()
})

async function mountPage(query = '', record?: object, resource = item, classes = rooms, related: object[] = []) {
  const fixtures: Record<string, unknown> = {
    '/api/classes': { records: classes },
    '/api/resources': { records: record ? [resource] : [] },
    ['/api/resources/' + resource.id]: resource,
    '/api/knowledge/graph': { nodes: [{ id: 3, nodeName: '分组聚合', status: 'CONFIRMED' }] },
    [path]: record ? [record, ...related] : [],
    [path + '/21']: record,
  }
  api.get.mockImplementation(async (url: string) => {
    if (!(url in fixtures)) throw Error('Unexpected fixture ' + url)
    return { data: fixtures[url] }
  })
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/teacher/resources', component: Resources },
      { path: '/:other(.*)*', component: { template: '<main />' } },
    ],
  })
  await router.push('/teacher/resources' + query)
  wrapper = mount(RouterView, {
    attachTo: document.body,
    global: { plugins: [router, ElementPlus], provide: { showTeacherToast: toast } },
  })
  await flushPromises()
  return { router, fixtures }
}
function dialog() {
  const dialog = document.querySelector<HTMLElement>('.el-dialog')
  expect(dialog).toBeTruthy()
  return dialog!
}
function button(name: string, root: ParentNode = document) {
  const button = Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === name)
  expect(button, name).toBeDefined()
  return button!
}
async function click(name: string, root: ParentNode = document) {
  button(name, root).click()
  await flushPromises()
}
function classroom(id: number) {
  return dialog().querySelector<HTMLInputElement>(`fieldset input[value="${id}"]`)!
}
function recipients() {
  return Array.from(dialog().querySelectorAll<HTMLInputElement>('fieldset input:checked')).map(el => el.value)
}
async function selectFiles(...names: string[]) {
  const input = dialog().querySelector<HTMLInputElement>('.el-upload input[type=file]')!
  const files = names.map(name => new File(['x = 1'], name, { type: 'text/plain' }))
  Object.defineProperty(input, 'files', { value: files, configurable: true })
  input.dispatchEvent(new Event('change', { bubbles: true }))
  await flushPromises()
}
const form = (index = 0) => api.post.mock.calls[index]![1] as FormData

it('目录预填同一课程、班级、章节和知识点，提交前可以修改', async () => {
  const withChapters = rooms.map(room => ({ ...room, courseInfo: { ...room.courseInfo,
    catalogNodes: [{ id: 5, title: '分组聚合', nodeType: '节' }] } }))
  const { router } = await mountPage('?courseId=91&classId=92&action=upload&catalogNodeId=5&nodeId=3', undefined, item, withChapters)
  expect(router.currentRoute.value.query).toEqual({ courseId: '91' })
  expect(recipients()).toEqual(['92'])
  expect(api.post).not.toHaveBeenCalled()
  await selectFiles('chapter.md')
  await click('上传并发布')
  expect(form().get('courseId')).toBe('91')
  expect(form().get('catalogNodeId')).toBe('5')
  expect(form().getAll('audience')).toEqual(['92'])
  expect(form().getAll('knowledgeNodeIds')).toEqual(['3'])
})

it('拒绝过期的目录跳转，不自动打开上传或写入关联', async () => {
  await mountPage('?courseId=91&classId=92&action=upload&catalogNodeId=999&nodeId=3')
  expect(wrapper.text()).toContain('请返回目录刷新核对')
  expect(document.querySelector('.el-dialog')).toBeNull()
  expect(api.post).not.toHaveBeenCalled()
})

it('点击查找正文不保存文件，勾选建议才将编号写入版本', async () => {
  api.post.mockResolvedValueOnce({ data: [{ nodeId: 3, name: '分组聚合', quote: '正文示例', location: '第1段', fragmentCount: 1 }] })
  await mountPage('?action=upload&classId=92')
  await selectFiles('data.md')
  await click('查找正文中的知识点')
  expect(api.post).toHaveBeenCalledTimes(1)
  expect(api.post.mock.calls[0]![0]).toBe('/api/resources/mentions')
  expect(form().get('courseId')).toBe('91')
  const check = dialog().querySelector<HTMLInputElement>('section[aria-label="从原文核对知识点"] input')!
  expect(check.checked).toBe(false)
  check.click()
  await flushPromises()
  await click('上传并发布')
  expect(api.post.mock.calls[1]![0]).toBe(path)
  expect(form(1).getAll('knowledgeNodeIds')).toEqual(['3'])
})

it('单班外链沿用可见范围和旧接口，不创建文件草稿', async () => {
  await mountPage('?action=upload&classId=92')
  await click('添加外部链接')
  for (const [placeholder, value] of [['请输入资源标题', '教程'], ['请输入 HTTP 或 HTTPS 链接', 'https://example.org/lesson']]) {
    const field = dialog().querySelector<HTMLInputElement>('input[placeholder="' + placeholder + '"]')!
    field.value = value!
    field.dispatchEvent(new Event('input', { bubbles: true }))
  }
  await flushPromises()
  expect(dialog().textContent).not.toContain('保存草稿')
  await click('发布链接')
  expect(api.post.mock.calls[0]![0]).toBe('/api/resources')
  expect(form().get('linkUrl')).toBe('https://example.org/lesson')
  expect(form().get('classId')).toBe('92')
  expect(form().has('file')).toBe(false)
})

it('切换课程只显示当前课的班级，重置既有筛选', async () => {
  const { router } = await mountPage('?classId=92', detail)
  await selectField(wrapper, '切换资源课程').choose(90)
  await flushPromises()
  expect(router.currentRoute.value.query).toEqual({ courseId: '90' })
  expect(wrapper.find('table').exists()).toBe(false)
  await click('上传资源')
  expect(classroom(90)).toBeTruthy()
  expect(classroom(91)).toBeNull()
  expect(classroom(92)).toBeNull()
})

it('从其他课程资料直达时按资料所属班选课，不预选 Python 课', async () => {
  await mountPage('?resourceId=21', detail, { ...item, classId: 90 })
  expect(dialog().textContent).toContain('其他课程')
  expect(api.post).not.toHaveBeenCalled()
})

it('从工作台选择重名班 #92，保留课程锚点 #91，连点发布只发一次', async () => {
  const { router } = await mountPage('?action=upload&classId=92&from=workbench')
  expect(dialog().textContent).toContain('同名班 #91')
  expect(dialog().textContent).toContain('同名班 #92')
  expect(dialog().textContent).not.toContain('归档班')
  expect(classroom(90)).toBeNull()
  expect(recipients()).toEqual(['92'])
  expect(router.currentRoute.value.query).toEqual({ from: 'workbench' })
  await selectFiles('分组练习.ipynb')
  expect(dialog().textContent).toContain('发布会共享整个原件')
  const post = button('上传并发布')
  post.click()
  post.click()
  await flushPromises()
  expect(api.post).toHaveBeenCalledOnce()
  expect(api.post.mock.calls[0]![0]).toBe(path)
  expect(Object.fromEntries(form())).toMatchObject({
    courseId: '91', draft: 'false', audience: '92', resourceType: 'CODE', resourceTitle: '分组练习',
  })
  expect(form().getAll('audience')).toEqual(['92'])
  expect(form().has('uploaderId')).toBe(false)
})

it.each(['93', '999', '90', '91&classId=92'])('归档、失效或含混班级链接 %s 不能退回全班发布', async id => {
  await mountPage('?action=upload&classId=' + id)
  expect(document.querySelector('.el-dialog')).toBeNull()
  expect(wrapper.get('[role=alert]').text()).toContain('原教学班已不可用')
  await click('重新选择上传范围')
  expect(recipients()).toEqual([])
  expect(button('上传并发布').disabled).toBe(true)
  expect(api.post).not.toHaveBeenCalled()
})

it('预选班级后保存草稿不提交 audience，草稿确认引用也不发布', async () => {
  const hit = { nodeId: 3, name: '分组聚合', number: 1, location: '第 1 行', context: 'df.groupby()', quote: 'groupby' }
  api.post.mockResolvedValueOnce({ data: { ...draft, hits: [hit] } })
  await mountPage('?action=upload&classId=92')
  await selectFiles('example.py')
  await click('保存草稿')
  expect(form().get('draft')).toBe('true')
  expect(form().has('audience')).toBe(false)
  expect(document.body.textContent).toContain('确认引用后仍仅教师可见')
  const select = document.querySelector<HTMLInputElement>('.hits input')!
  select.click()
  await flushPromises()
  await click('保存引用（1）')
  expect(api.post.mock.calls[1]!.slice(0, 2)).toEqual([
    path + '/21/confirm', { version: 8, positions: [0], purpose: '课堂示范' },
  ])
  expect(api.put).not.toHaveBeenCalled()
})

it('已上传草稿首次发布需重新指定班级，PUT 携带版本和明确决定', async () => {
  await mountPage('?resourceId=21', draft)
  expect(dialog().textContent).toContain('草稿 · 仅教师可见')
  await click('编辑与发布')
  expect(recipients()).toEqual([])
  expect(button('发布草稿').disabled).toBe(true)
  classroom(92).click()
  await flushPromises()
  await click('发布草稿')
  expect(api.put).toHaveBeenCalledOnce()
  expect(api.put.mock.calls[0]).toMatchObject([path + '/21', {
    version: 8, draft: false, audience: [92], metadata: { knowledgeNodeIds: [3] },
  }, { params: { courseId: 91 } }])
  expect(api.put.mock.calls[0]![1].metadata).not.toHaveProperty('fileUrl')
})

it('批量发布仅保留失败文件及原因，重试不会重复成功项', async () => {
  api.post.mockRejectedValueOnce({ response: { data: { message: '文件过大，请取消自动分析' } } })
  await mountPage()
  await click('批量上传')
  expect(button('批量上传并发布').disabled).toBe(true)
  classroom(91).click()
  await flushPromises()
  classroom(92).click()
  await selectFiles('large.py', 'ok.py')
  await click('批量上传并发布')
  expect(api.post).toHaveBeenCalledTimes(2)
  expect(form().getAll('audience')).toEqual(['91', '92'])
  expect(form(1).get('draft')).toBe('false')
  expect(dialog().querySelector('[role=alert]')?.textContent).toContain('large.py · 文件过大')
  expect(dialog().textContent).not.toContain('ok.py')
  await click('重试发布')
  expect(api.post).toHaveBeenCalledTimes(3)
  expect(form(2).get('resourceTitle')).toBe('large')
  expect(form(2).getAll('audience')).toEqual(['91', '92'])
})

it.each(['91', '93', '90', '92&classId=92'])('无权查看、归档或含混的详情链接不代选其他班 %s', async id => {
  const { router } = await mountPage('?resourceId=21&classId=' + id, detail)
  expect(router.currentRoute.value.query).toEqual({})
  expect(wrapper.text()).toContain('请重新选班')
  expect(document.querySelector('.el-dialog')).toBeNull()
  expect(api.get.mock.calls.some(([url]) => url.includes('/studio/'))).toBe(false)
})

it('从功能索引批量上传只预选指定开放班，清除一次性操作且不自动提交', async () => {
  const { router } = await mountPage('?tool=batch&classId=92')
  expect(dialog().textContent).toContain('批量上传资源')
  expect(recipients()).toEqual(['92'])
  expect(router.currentRoute.value.query).toEqual({ classId: '92' })
  expect(api.post).not.toHaveBeenCalled()
})

it('单份发布资料按开放班显示权限，不提前读取文件或把归档班算入可见范围', async () => {
  await mountPage('?classId=92', detail)
  const panel = wrapper.get('.single-summary')
  expect(panel.text()).toContain('group.py')
  const rows = panel.findAll('.audience-list > span').map(row => row.text())
  expect(rows).toHaveLength(2)
  expect(rows.some(text => /#92\s*可见/.test(text))).toBe(true)
  expect(rows.some(text => /#91\s*不可见/.test(text))).toBe(true)
  expect(api.get.mock.calls.some(([url]) => String(url).includes('/content'))).toBe(false)
  expect(api.post).not.toHaveBeenCalled()
})

it('在按班级找资料后清除筛选，刷新时不恢复已清除的班级', async () => {
  const { router } = await mountPage('?classId=92', detail)
  await click('清除筛选')
  expect(router.currentRoute.value.query).toEqual({})
})

it('选中替换文件后可依次核对课次和教案版本，核对失败与重试都不发布', async () => {
  const { fixtures } = await mountPage('?resourceId=21&classId=92', detail)
  const studio = '/api/classes/91/studio/v1/92'
  fixtures[studio] = { revision: 1, content: { draft: { title: '门店账单', resourceIds: [21] } } }
  await click('编辑')
  await selectFiles('new-version.py')
  const panel = dialog().querySelector<HTMLElement>('[aria-label="换版影响"]')!
  await click('核对当前稿和存档 · #92', panel)
  expect(panel.textContent).toContain('当前稿 · 门店账单')
  await click('核对本班教案库历史版本', panel)
  expect(panel.textContent).toContain('历史版本未核对')
  expect(panel.textContent).not.toContain('找到 0 个')
  fixtures[studio + '/library/materials/21'] = {
    items: [{ title: '上周统计', edition: 3, kind: 'CITATION' }], partial: false,
  }
  await click('核对本班教案库历史版本', panel)
  expect(panel.textContent).toContain('上周统计 · 教案第 3 版 · 追问出处')
  expect(panel.textContent).not.toContain('历史版本未核对')
  expect(dialog().textContent).toContain('new-version.py')
  expect(recipients()).toEqual(['92'])
  expect(api.post).not.toHaveBeenCalled()
  expect(api.put).not.toHaveBeenCalled()
})

it('换版随原班发布，冲突时保留待上传文件与表单，不能直接覆盖', async () => {
  api.post.mockRejectedValueOnce({ response: { status: 409, data: { message: '资料已更新，请刷新' } } })
  await mountPage('?resourceId=21', detail)
  await click('编辑')
  expect(recipients()).toEqual(['92'])
  await selectFiles('revised.py')
  expect(dialog().querySelector('[aria-label="换版影响"]')?.textContent).toContain('V3 已确认 0 处引文')
  await click('按原范围发布新版')
  expect(Object.fromEntries(form())).toMatchObject({ previousId: '21', previousVersion: '8', audience: '92', draft: 'false' })
  expect(dialog().querySelector('[role=alert]')?.textContent).toContain('资料已更新')
  expect(dialog().textContent).toContain('revised.py')
  expect(recipients()).toEqual(['92'])
  expect(api.put).not.toHaveBeenCalled()
})

it('批量上传可不选班直接存为多份草稿', async () => {
  await mountPage()
  await click('批量上传')
  await selectFiles('a.py', 'b.ipynb')
  await click('批量保存草稿')
  expect(api.post).toHaveBeenCalledTimes(2)
  for (const i of [0, 1]) {
    expect(form(i).get('draft')).toBe('true')
    expect(form(i).has('audience')).toBe(false)
  }
})

it('草稿换版保持私有，版本号零也要送出', async () => {
  await mountPage('?resourceId=21', { ...draft, version: 0 })
  await click('编辑与发布')
  await selectFiles('v2.py')
  await click('保存草稿')
  expect(Object.fromEntries(form())).toMatchObject({ previousId: '21', previousVersion: '0', draft: 'true' })
  expect(form().has('audience')).toBe(false)
})

it('改为全部教学班需主动点选，显示影响后才提交', async () => {
  await mountPage('?resourceId=21', detail)
  await click('编辑')
  dialog().querySelector<HTMLInputElement>('fieldset label:last-child input')!.click()
  await flushPromises()
  expect(recipients()).toEqual(['on'])
  expect(dialog().textContent).toContain('以后新开的班级')
  expect(dialog().textContent).toContain('当前范围为同名班 #92')
  await click('保存并更新范围')
  expect(api.put.mock.calls[0]![1]).toMatchObject({ version: 8, draft: false, audience: undefined })
})

it('已归档课程的资料仅允许查看，编辑与上传都不可用', async () => {
  await mountPage('?resourceId=21', detail, item, rooms.map(room => ({ ...room, status: 'ARCHIVED' })))
  expect(dialog().textContent).toContain('已归档')
  expect(dialog().textContent).not.toContain('编辑')
  expect(button('上传资源').disabled).toBe(true)
  expect(button('批量上传').disabled).toBe(true)
})

it('旧版公开链接显示撤回限制，二次确认后仅改为草稿', async () => {
  await mountPage('?resourceId=21', detail, { ...item, fileUrl: '/uploads/files/group.py' })
  expect(dialog().textContent).toContain('已知公开链接不受班级授权保护')
  await click('撤回为草稿')
  expect(api.put).not.toHaveBeenCalled()
  expect(document.body.textContent).toContain('无法通过撤回作废')
  await click('确认撤回')
  expect(api.put.mock.calls[0]![1]).toMatchObject({ draft: true, audience: undefined, version: 8 })
})

it('筛选到空结果时支持清除，避免对上次选择的隐藏行执行操作', async () => {
  await mountPage('', draft)
  await wrapper.get('input[aria-label="选择本页全部资源"]').setValue(true)
  expect(wrapper.text()).toContain('本页已选 1 份')
  await wrapper.get('input[aria-label="搜索资源"]').setValue('错误关键词')
  expect(wrapper.text()).toContain('没有符合当前筛选条件的资料')
  expect(wrapper.text()).not.toContain('本页已选')
  await click('显示全部资源')
  expect(wrapper.get('table').text()).toContain('仅教师可见')
})

it('只有点击预览才请求受控原件，关闭时释放会话', async () => {
  const ticket = 'a'.repeat(32)
  api.post.mockResolvedValueOnce({ data: { id: ticket } })
  await mountPage('', detail)
  expect(api.post).not.toHaveBeenCalled()
  await click('预览')
  const url = item.fileUrl + '/preview/' + ticket
  expect(api.post).toHaveBeenCalledWith(item.fileUrl + '/preview')
  const frame = dialog().querySelector('iframe')!
  expect(frame.getAttribute('src')).toBe(url)
  expect(frame.getAttribute('sandbox')).toBe('')
  await click('关闭', dialog())
  expect(api.delete.mock.calls[0]![0]).toBe(url)
})

it('预览接口在关闭后才返回时，仍释放会话且不显示过期原件', async () => {
  let release!: (value: object) => void
  api.post.mockImplementationOnce(() => new Promise(resolve => { release = resolve }))
  await mountPage('', detail)
  await click('预览')
  expect(dialog().textContent).toContain('正在获取原件')
  await click('关闭', dialog())
  const ticket = 'b'.repeat(32)
  release({ data: { id: ticket } })
  await flushPromises()
  expect(api.delete.mock.calls[0]![0]).toBe(item.fileUrl + '/preview/' + ticket)
  expect(document.querySelector('iframe')).toBeNull()
})

it('引用原文和历史原件各自获取授权，切换版本时释放旧预览', async () => {
  const current = { ...detail, fileName: '课件.pdf', previousId: 20, hits: [
    { number: 5, nodeId: 3, name: '分组聚合', context: 'groupby', location: '第 5 页', quote: 'groupby' },
  ] }
  const oldUrl = path + '/20/content'
  const { fixtures } = await mountPage('', current)
  fixtures[path + '/20'] = { ...detail, id: 20, revision: 2, fileName: '旧版.mp4', fileUrl: oldUrl }
  const first = 'c'.repeat(32)
  const second = 'd'.repeat(32)
  api.post.mockResolvedValueOnce({ data: { id: first } }).mockResolvedValueOnce({ data: { id: second } })
  await click('引用')
  await click('第 5 页 · 查看原文')
  expect(dialog().querySelector('.citation-page img')?.getAttribute('src')).toBe(item.fileUrl + '/preview/' + first + '/pages/5')
  await click('翻阅完整 PDF')
  expect(dialog().querySelector('object')?.getAttribute('data')).toBe(item.fileUrl + '/preview/' + first + '#page=5')
  await click('上一版')
  expect(api.delete.mock.calls[0]![0]).toBe(item.fileUrl + '/preview/' + first)
  expect(dialog().textContent).toContain('只读')
  await click('查看原文件')
  expect(dialog().querySelector('video')?.getAttribute('src')).toBe(oldUrl + '/preview/' + second + '#t=0')
  await click('返回所选版')
  expect(api.delete.mock.calls[1]![0]).toBe(oldUrl + '/preview/' + second)
})

it('未知网页文件不执行内嵌预览，旧上传链接仍可预览程序文本', async () => {
  await mountPage('', detail, { ...item, fileName: '未知.html', resourceType: 'PDF', fileUrl: '/uploads/未知.html' })
  await click('预览')
  expect(dialog().querySelector('iframe,object')).toBeNull()
  expect(dialog().textContent).toContain('暂不支持在线预览')
  expect(api.post).not.toHaveBeenCalled()
})

it('旧上传链接解析到原件，无需申请新版会话', async () => {
  await mountPage('', detail, { ...item, fileUrl: '/uploads/files/group.py' })
  await click('预览')
  expect(dialog().querySelector('iframe')?.getAttribute('src')).toBe(window.location.origin + '/uploads/files/group.py')
  expect(api.post).not.toHaveBeenCalled()
})

it('只收到一段汇总时保留服务端实际值，不按均值推算片段', async () => {
  const { fixtures } = await mountPage('', detail, { ...item, resourceType: 'VIDEO', fileName: '录课.mp4', fileUrl: '' })
  fixtures['/api/resources/21/tracking'] = {
    resourceId: 21, learnerCount: 5, averageWatchedSeconds: 12, durationSeconds: 90, averageCompletionRate: 13,
    heatmap: [{ label: '00:00-01:30', watchIntensity: 78, startSecond: 0, endSecond: 90 }],
  }
  await click('预览')
  expect(dialog().textContent).toContain('暂时没有可访问的原件')
  await click('学习追踪')
  expect(dialog().querySelectorAll('.segments button')).toHaveLength(1)
  expect(dialog().textContent).toContain('观看覆盖 78%')
  expect(dialog().textContent).toContain('重播强度 —')
})

it('没有学生记录时不显示虚构时间或热力图', async () => {
  const { fixtures } = await mountPage('', detail, { ...item, resourceType: 'VIDEO', fileName: '录课.mp4', fileUrl: '' })
  fixtures['/api/resources/21/tracking'] = { resourceId: 21, learnerCount: 0, durationSeconds: 90, heatmap: [] }
  await click('预览')
  await click('学习追踪')
  expect(dialog().textContent).toContain('暂无学生播放记录')
  expect(dialog().querySelector('.segments')).toBeNull()
})

const series = { seriesId: 20, seriesVersion: 'stamp-v3', active: true, restorable: true }
const current = { ...detail, ...series, previousId: 20, audience: '*', futureClasses: true }
const old = { ...current, id: 20, revision: 2, fileName: '旧例.py', previousId: undefined, active: false }
const privateEdition = { ...current, id: 22, revision: 4, fileName: '未公开.py', draft: true, audience: 'DRAFT', restorable: false }
function assignments() {
  const region = dialog().querySelector<HTMLElement>('[aria-label="按班采用版本"]')!
  expect(region).toBeTruthy()
  return region
}
function assignment(id: number) {
  const row = Array.from(assignments().querySelectorAll('li')).find(row => row.textContent?.includes('#' + id))
  expect(row).toBeDefined()
  return row!
}

it('从全班版另存新版草稿，预览仅切换所选班，保存时不提交发布范围', async () => {
  await mountPage('?resourceId=21', current)
  await click('编辑')
  await selectFiles('新例.py')
  classroom(92).click()
  await flushPromises()
  expect(assignment(91).textContent).toMatch(/V3 · group\.py\s*（不变）/)
  expect(assignment(92).textContent).toMatch(/V3 · group\.py\s*→ V4 · 新例\.py/)
  expect(assignments().textContent).toContain('以后新开班默认采用 V3')
  expect(assignments().textContent).not.toContain('归档班')
  expect(api.post).not.toHaveBeenCalled()
  await click('保存新版草稿')
  expect(Object.fromEntries(form())).toMatchObject({
    previousId: '21', previousVersion: '8', seriesVersion: 'stamp-v3', draft: 'true',
  })
  expect(form().has('audience')).toBe(false)
  expect(form().has('keepScope')).toBe(false)
  expect(api.put).not.toHaveBeenCalled()
})

it('分班草稿发布先选班，版本冲突仍保留班级和原始版本校验值', async () => {
  const candidate = { ...draft, ...series, restorable: false, previousId: 20 }
  const { fixtures } = await mountPage('?resourceId=21', candidate, item, rooms, [{ ...old, active: true }])
  fixtures[path + '/20'] = { ...old, active: true, fileUrl: path + '/20/content' }
  await click('编辑与发布')
  expect(button('发布草稿').disabled).toBe(true)
  classroom(92).click()
  await flushPromises()
  expect(assignment(91).textContent).toMatch(/V2 · 旧例\.py\s*（不变）/)
  expect(assignment(92).textContent).toMatch(/V2 · 旧例\.py\s*→ V3 · group\.py/)
  await click('查看原引文', assignment(92))
  expect(document.body.textContent).toContain('只读')
  expect(api.put).not.toHaveBeenCalled()
  document.querySelector<HTMLButtonElement>('.el-dialog:has(.edition) .el-dialog__headerbtn')!.click()
  await flushPromises()
  expect(recipients()).toEqual(['92'])
  api.put.mockRejectedValueOnce({ response: { status: 409, data: { message: '采用班级已变化' } } })
  await click('发布草稿')
  expect(api.put.mock.calls[0]![1]).toMatchObject({
    draft: false, audience: [92], version: 8, seriesVersion: 'stamp-v3',
  })
  expect(recipients()).toEqual(['92'])
  expect(dialog().textContent).toContain('采用班级已变化')
})

it('原全班版被拆开后按原范围换文件保留新开班默认值，不能扩大到其他班', async () => {
  await mountPage('?resourceId=21', { ...current, audience: ',92,' }, item, rooms, [
    { ...old, active: true, audience: ',91,', futureClasses: false },
  ])
  await click('编辑')
  await selectFiles('新例.py')
  expect(assignment(91).textContent).toMatch(/V2 · 旧例\.py\s*（不变）/)
  expect(assignment(92).textContent).toContain('→ V4 · 新例.py')
  expect(assignments().textContent).toContain('以后新开班默认采用 V4')
  expect(recipients()).toEqual(['92'])
  await click('按原范围发布新版')
  expect(Object.fromEntries(form())).toMatchObject({
    draft: 'false', previousId: '21', seriesVersion: 'stamp-v3', previousVersion: '8', keepScope: 'true',
  })
  expect(form().has('audience')).toBe(false)
})

it('恢复旧版只影响选中班，排除私稿、其他系列、已删除原件，确认前可以只读核对', async () => {
  const { fixtures } = await mountPage('?resourceId=21', current, item, rooms, [
    old, privateEdition, { ...old, id: 17, restorable: false }, { ...old, id: 10, seriesId: 10 },
  ])
  fixtures[path + '/20'] = { ...old, fileUrl: path + '/20/content' }
  await click('改用其他版', assignment(92))
  const picker = selectField(wrapper, '改用已发布版本')
  expect(picker.labels).toEqual(['V2 · 旧例.py'])
  await picker.choose(20)
  await flushPromises()
  expect(assignments().textContent).toContain('仅此班从「V3 · group.py」改为「V2 · 旧例.py」')
  await click('查看原件和引文')
  expect(document.body.textContent).toContain('只读')
  expect(document.body.textContent).not.toContain('保存引用')
  const review = Array.from(document.querySelectorAll('.el-dialog')).find(node => node.querySelector('.edition'))!
  expect(review).toBeTruthy()
  review.querySelector<HTMLButtonElement>('.el-dialog__headerbtn')!.click()
  await flushPromises()
  expect(api.post).not.toHaveBeenCalled()
  const adopted = { ...old, active: true, audience: ',92,', futureClasses: false, seriesVersion: 'updated' }
  fixtures[path] = [adopted, { ...current, audience: ',91,', seriesVersion: 'updated' }]
  api.post.mockResolvedValueOnce({ data: fixtures[path] })
  const confirm = button('确认改用 V2')
  confirm.click()
  confirm.click()
  await flushPromises()
  expect(api.post).toHaveBeenCalledOnce()
  expect(api.post.mock.calls[0]).toMatchObject([path + '/20/adopt',
    { seriesVersion: 'stamp-v3', classIds: [92] }, { params: { courseId: 91 } }])
  expect(toast).toHaveBeenCalledWith(expect.stringContaining('#92 已改用 V2'))
  expect(api.put).not.toHaveBeenCalled()
})

it('冲突时不改选其他版、不显示成功提示，保留恢复前的班级和版次供核对', async () => {
  await mountPage('?resourceId=21', current, item, rooms, [old])
  await click('改用其他版', assignment(91))
  await selectField(wrapper, '改用已发布版本').choose(20)
  await flushPromises()
  api.post.mockRejectedValueOnce({ response: { status: 409, data: { message: '版本已变化，请重新核对' } } })
  await click('确认改用 V2')
  expect(dialog().textContent).toContain('版本已变化')
  expect(assignment(91).textContent).toContain('V3')
  expect(selectField(wrapper, '改用已发布版本').value).toBe(20)
  expect(toast).not.toHaveBeenCalled()
  expect(api.post).toHaveBeenCalledOnce()
})

it('只改资料信息时保留归档班原有采用关系，不把归档班当作新发布目标', async () => {
  await mountPage('?resourceId=21', { ...current, audience: ',92,93,', futureClasses: false })
  await click('编辑')
  expect(recipients()).toEqual(['92'])
  expect(classroom(93)).toBeNull()
  await click('保存')
  expect(api.put.mock.calls[0]![1]).toMatchObject({ keepScope: true, seriesVersion: 'stamp-v3', audience: undefined })
})
