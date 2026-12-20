import { afterEach, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import FeatureIndex from '../../src/teaching/navigation/FeatureIndex.vue'
import { courseItems, directory, groups, nextTask } from '../../src/teaching/navigation/catalog'
import { makeIndex } from '../../src/teaching/navigation/search'
import { isShortcut } from '../../src/teaching/navigation/shortcut'
import { routes } from '../../src/teaching/routes'
import sample from './courseSample.json'

enableAutoUnmount(afterEach)
const overview = {
  rooms: [91, 92].map(id => ({ id, status: 'OPEN', studentCount: id === 91 ? 0 : 21, className: '同名班', semester: '春' })),
  graph: sample, confirmedCount: sample.nodes.length, resourceCount: 3, linked: [1], partial: false,
  recent: [{ id: 801, resourceTitle: '回归讲义', fileName: 'line.pdf', createdAt: '' }],
}
const scope = { courseId: 91, classId: 92, overview, requireClass: true }
const tools = directory(scope)
const search = makeIndex([...tools, ...courseItems(scope)])
it('ignores hidden overlays but never opens a second dialog above a visible one', () => {
  const event = new KeyboardEvent('keydown', { key: 'k', ctrlKey: true })
  const overlay = document.createElement('div')
  overlay.setAttribute('aria-modal', 'true')
  document.body.append(overlay)
  try {
    expect(isShortcut(event)).toBe(true)
    vi.spyOn(overlay, 'getClientRects').mockReturnValue([new DOMRect(0, 0, 320, 240)] as unknown as DOMRectList)
    expect(isShortcut(event)).toBe(false)
    expect(isShortcut(new KeyboardEvent('keydown', { key: 'k', metaKey: true, isComposing: true }))).toBe(false)
  } finally {
    overlay.remove()
  }
})
it.each([
  ['我要导花名册', 'roster'], ['怎么导入名单', 'roster'], ['学生导入', 'roster'], ['导入 学生', 'roster'],
  ['排一节课', 'planner'], ['怎么安排课时', 'planner'], ['课堂观察', 'observe'], ['课堂预演', 'walk'],
  ['课程目绿', 'catalog'], ['知 识 图 普', 'graph'], ['zStP', 'graph'], ['课时规划', 'planner'],
  ['上船资料', 'upload'], ['试讲', 'tutor'], ['一周复测', 'retests'], ['资料换版', 'resources'],
  ['ＡＩ１４', 'node-124'], ['RAG', 'node-124'], ['line.pdf', 'file-801'], ['同伴编程', 'peers'],
])('finds the intended destination for %s', (phrase, id) => {
  expect(search(phrase)[0]?.entry.id).toBe(id)
})
it('resolves every directory link within the teaching router, with no writes or unknown actions', () => {
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/teacher', children: routes }] })
  expect(new Set(tools.map(t => t.id)).size).toBe(tools.length)
  for (const entry of tools) {
    expect(groups).toContain(entry.group)
    expect(router.resolve(entry.to).matched.length).toBeGreaterThan(1)
    expect([undefined, 'import', 'upload']).toContain(entry.to.query?.action)
    expect(search(entry.name)[0].entry.id).toBe(entry.id)
  }
  expect(search('')).toEqual([])
  expect(search('没有这个功能')).toEqual([])
  expect(search('知识').length).toBeLessThanOrEqual(8)
})
it('only indexes validated topics and links with v and the selected class', () => {
  expect(search('RAG')[0].entry.to.query).toEqual({ nodeId: 124, courseId: 91, classId: 92, v: sample.graphVersion })
  expect(courseItems({ ...scope, stale: true })).toEqual([])
  expect(courseItems({ ...scope, courseId: 12 }).some(t => t.id.startsWith('node-'))).toBe(false)
  const mixed = { ...sample, nodes: sample.nodes.map(n => ({ ...n, status: 'DRAFT' })) }
  expect(courseItems({ ...scope, overview: { ...overview, graph: mixed } }).map(t => t.id)).toEqual(['file-801'])
  const invalid = { ...scope, classId: undefined }
  expect(directory(invalid).some(t => t.id === 'upload' || t.to.path === '/teacher/studio')).toBe(false)
  expect(nextTask(invalid)).toBeUndefined()
})
it('bases one recommendation on class state, without claiming a gap from incomplete data', () => {
  expect(nextTask(scope)?.id).toBe('match')
  expect(nextTask({ ...scope, classId: 91 })?.id).toBe('roster')
  expect(nextTask({ ...scope, stale: true })).toBeUndefined()
  expect(nextTask({ ...scope, overview: { ...overview, partial: true } })?.id).not.toBe('match')
})
async function open() {
  const router = createRouter({ history: createMemoryHistory(), routes: [
    { path: '/:all(.*)*', component: { template: '<main />' } },
  ] })
  await router.push('/teacher/workbench')
  const page = mount(FeatureIndex, {
    attachTo: document.body, props: { scope }, global: { plugins: [router], stubs: { ElIcon: true } },
  })
  const field = page.get('input')
  return { router, page, field }
}
it('keeps the short list legible and expands every shortcut on request', async () => {
  const { page, field } = await open()
  expect(page.findAll('.groups .tool')).toHaveLength(12)
  await page.get('.more').trigger('click')
  expect(page.findAll('.groups .tool')).toHaveLength(tools.length)
  await field.setValue('找不到的功能')
  expect(page.text()).toContain('没有匹配项')
  await field.trigger('keydown', { key: 'Escape' })
  expect(field.attributes('aria-expanded')).toBe('false')
  expect(page.findAll('.groups .tool')).toHaveLength(tools.length)
})
it('supports arrows and enter without invoking an IME confirmation or an old class link', async () => {
  const { page, field, router } = await open()
  const push = vi.spyOn(router, 'push')
  await field.setValue('资料')
  const first = field.attributes('aria-activedescendant')
  await field.trigger('keydown', { key: 'ArrowDown' })
  expect(field.attributes('aria-activedescendant')).not.toBe(first)
  await field.trigger('keydown', { key: 'ArrowUp' })
  expect(field.attributes('aria-activedescendant')).toBe(first)
  await field.setValue('导入名单')
  await field.trigger('keydown', { key: 'Enter', isComposing: true })
  expect(push).not.toHaveBeenCalled()
  await page.setProps({ scope: { ...scope, classId: 91 } })
  await field.trigger('keydown', { key: 'Enter' })
  await flushPromises()
  expect(router.currentRoute.value.query).toEqual({ classId: '91', action: 'import' })
})
