import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import ElementPlus, { ElMessageBox } from 'element-plus'
import { afterEach, it, expect, vi } from 'vitest'
import MaterialReview from '../../src/teaching/components/MaterialReview.vue'

const api = vi.hoisted(() => ({ post: vi.fn(), get: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
const hit = (number: number) => ({
  nodeId: 7, number, name: '连接键', location: '单元格 ' + number, quote: '示例 ' + number,
})
const record = {
  id: 11, revision: 2, version: 4, audience: '*', fileName: '示例.ipynb',
  fileUrl: '/api/resources/v1/editions/11/content', changes: [],
  hits: [hit(1), hit(2), hit(3)], confirmed: [hit(1), hit(2), hit(4)],
}
let screen: VueWrapper
async function start(item = record) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: MaterialReview, props: { courseId: 91, record: item } },
      { path: '/other', component: { template: '<main />' } },
    ],
  })
  await router.push('/')
  screen = mount(RouterView, {
    attachTo: document.body,
    global: {
      plugins: [router, ElementPlus],
      stubs: { GraphImportDialog: {
        template: `<button @click="$emit('update:modelValue', false); $emit('confirmed')">确认构图</button>`,
      } },
    },
  })
  await flushPromises()
  return router
}
afterEach(() => {
  screen?.unmount()
  document.body.replaceChildren()
  vi.restoreAllMocks()
  vi.resetAllMocks()
})
async function click(label: string) {
  await screen.findAll('button').find(button => button.text().startsWith(label))!.trigger('click')
  await flushPromises()
}
function unloadBlocked() {
  return !window.dispatchEvent(new Event('beforeunload', { cancelable: true }))
}

it('shows video hits chronologically while saving the original server positions', async () => {
  const hits = [11, 2, 4].map(second => ({ ...hit(second), second, location: second + ' 秒' }))
  const video = { ...record, fileName: '片段.mp4', hits, confirmed: [] }
  await start(video)
  expect(screen.get('.match-summary').text()).toContain('推荐 3 处，已确认 0 处')
  expect(screen.get('.match-summary').text()).toContain('相同摘录会合并，每个知识点最多推荐 4 处')
  expect(screen.findAll('.hits button').map(button => button.text())).toEqual(
    ['2 秒 · 定位原片', '4 秒 · 定位原片', '11 秒 · 定位原片'],
  )
  await screen.get('.hits input[type=checkbox]').setValue(true)
  expect(screen.get('details').text()).toContain('新增 · 连接键 · 2 秒')
  api.post.mockResolvedValueOnce({ data: { ...video, confirmed: [hits[1]] } })
  await click('保存引用')
  expect(api.post.mock.lastCall?.[1].positions).toEqual([1])
  expect(video.hits[0]!.second).toBe(11)
})

it('retries only matching after graph import, then only the read if the updated edition failed to load', async () => {
  api.post.mockRejectedValueOnce(new Error('匹配超时')).mockResolvedValueOnce({ data: { resultJson: '{"source":"LOCAL"}' } })
  api.get.mockRejectedValueOnce(new Error('读取超时')).mockResolvedValueOnce({ data: { ...record, version: 5 } })
  await start()
  const dialog = screen.getComponent(MaterialReview)
  await click('从本课件构图')
  await click('确认构图')
  expect(screen.text()).toContain('图谱已导入')
  expect(screen.text()).toContain('匹配超时')
  expect(screen.text()).not.toContain('从本课件构图')
  expect(screen.text()).not.toContain('保存引用')
  await click('仅重试资料匹配')
  expect(screen.text()).toContain('读取超时')
  await click('重新读取匹配结果')
  expect(api.post).toHaveBeenCalledTimes(2)
  expect(api.post).toHaveBeenLastCalledWith('/api/ai/knowledge-extract', { resourceId: 11 }, { params: { courseId: 91, version: 4 } })
  expect(api.get).toHaveBeenCalledTimes(2)
  expect(dialog.emitted('graph')).toHaveLength(1)
  expect(dialog.emitted('updated')).toHaveLength(1)
  expect(screen.text()).toContain('已重新匹配本版原文')
})

it('includes dropped hits in the preview and keeps edits after a failed save', async () => {
  await start()
  expect(screen.get('summary').text()).toContain('新增 0 处，移除 1 处，保留 2 处')
  expect(unloadBlocked()).toBe(false)
  const checkboxes = screen.findAll('input[type=checkbox]')
  await checkboxes[0]!.setValue(false)
  await checkboxes[2]!.setValue(true)
  expect(screen.get('summary').text()).toContain('新增 1 处，移除 2 处，保留 1 处')
  expect(screen.get('details').text()).toContain('单元格 4（原确认引用已不再命中）')
  expect(unloadBlocked()).toBe(true)
  api.post.mockRejectedValueOnce(new Error('确认失败')).mockResolvedValueOnce({ data: { ...record, confirmed: [hit(2), hit(3)] } })
  await click('保存引用')
  expect(screen.text()).toContain('确认失败')
  expect(unloadBlocked()).toBe(true)
  await click('保存引用')
  expect(api.post.mock.lastCall?.[1]).toEqual({ version: 4, purpose: '课堂示范', positions: [1, 2] })
  expect(screen.getComponent(MaterialReview).emitted('close')).toHaveLength(1)
  expect(unloadBlocked()).toBe(false)
})

it('guards purpose-only edits on footer close, title close, Escape, browser unload and navigation', async () => {
  const router = await start()
  const confirm = vi.spyOn(ElMessageBox, 'confirm').mockRejectedValue('cancel')
  await screen.findAll('input[type=radio]')[1]!.setValue()
  expect(screen.get('details').text()).toContain('改为「仅提及」')
  expect(unloadBlocked()).toBe(true)
  await click('关闭')
  await screen.get('.el-dialog__headerbtn').trigger('click')
  document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape' }))
  await flushPromises()
  await router.push('/other')
  expect(router.currentRoute.value.path).toBe('/')
  expect(confirm).toHaveBeenCalledTimes(4)
  expect(screen.getComponent(MaterialReview).emitted('close')).toBeUndefined()
  await click('撤销修改')
  expect(unloadBlocked()).toBe(false)
  await router.push('/other')
  expect(router.currentRoute.value.path).toBe('/other')
  expect(confirm).toHaveBeenCalledTimes(4)
  expect(api.post).not.toHaveBeenCalled()
})

it('allows explicit discard without saving and releases the browser guard when leaving', async () => {
  const router = await start()
  const confirm = vi.spyOn(ElMessageBox, 'confirm').mockResolvedValue('confirm')
  await screen.findAll('input[type=checkbox]')[2]!.setValue(true)
  expect(unloadBlocked()).toBe(true)
  await router.push('/other')
  await flushPromises()
  expect(confirm).toHaveBeenCalledTimes(1)
  expect(router.currentRoute.value.path).toBe('/other')
  expect(unloadBlocked()).toBe(false)
  expect(api.post).not.toHaveBeenCalled()
})
