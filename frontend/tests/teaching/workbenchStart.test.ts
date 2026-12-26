import { selectField } from './selectField'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import Workbench from '../../src/teaching/views/TeacherWorkbenchView.vue'

const get = vi.hoisted(() => vi.fn())
vi.mock('../../src/api/request', () => ({ default: { get } }))
enableAutoUnmount(afterEach)
beforeEach(() => get.mockReset())

const rooms = [10, 20, 21].map((id) => ({
  id,
  className: '实训班',
  status: id === 10 ? 'ARCHIVED' : 'OPEN',
  semester: id === 21 ? '春季' : '秋季',
  studentCount: 0,
}))
const empty = {
  rooms,
  studentCount: 0,
  resourceCount: 0,
  confirmedCount: 0,
  graph: { courseId: 10, graphVersion: 1, nodes: [], edges: [] },
  recent: [],
  linked: [],
  partial: false,
}
const node = { id: 1, courseId: 10, status: 'CONFIRMED', nodeName: '双表连接' }
const selector = '切换工作台教学班'

async function render(data: unknown, hint = '') {
  get.mockResolvedValueOnce({ data })
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/teacher/workbench', component: Workbench },
      { path: '/:path(.*)*', component: { template: '<main />' } },
    ],
  })
  await router.push('/teacher/workbench' + hint)
  const screen = mount(RouterView, {
    global: {
      plugins: [router],
      stubs: { ElIcon: true, ElSkeleton: true, ElButton: true, ElResult: true, ElEmpty: true },
    },
  })
  await flushPromises()
  function checkLinks(id: number) {
    const links = screen.findAll('a').map((a) => router.resolve(a.attributes('href')))
    const scoped = links.filter((link) => link.query.action === 'upload' ||
      link.path === '/teacher/studio' || link.path === '/teacher/knowledge-graph')
    expect(scoped.map((link) => link.query.panel || link.query.action || link.path)).toEqual(
      expect.arrayContaining(['upload', 'library', '/teacher/studio', '/teacher/knowledge-graph']),
    )
    expect(scoped.every((link) => link.query.classId === String(id))).toBe(true)
  }
  return { screen, router, checkLinks }
}

it('guides a first lesson on an empty map and keeps every same-name class link in sync', async () => {
  const { screen, router, checkLinks } = await render(empty, '?classId=21')
  expect(screen.text()).toContain('使用此模板')
  expect(screen.get('details').text()).toContain('试用双表案例')
  expect(screen.text()).not.toContain('全课资料关联')
  expect(screen.get('.term').text()).toBe('春季')
  expect(selectField(screen, selector).labels).toEqual(['#20 · 实训班', '#21 · 实训班'])
  checkLinks(21)
  await selectField(screen, selector).choose(20)
  await flushPromises()
  expect(router.currentRoute.value.query.classId).toBe('20')
  expect(screen.get('.term').text()).toBe('秋季')
  checkLinks(20)
  await router.push('/teacher/workbench?classId=10')
  await flushPromises()
  expect(screen.find('a[href*="action=upload"],a[href*="/studio"]').exists()).toBe(false)
  await router.push('/teacher/workbench?classId=21')
  await flushPromises()
  checkLinks(21)
  expect(get).toHaveBeenCalledOnce()
})

it.each(['10', '99', '20&classId=21', ''])('requires a new selection for an unusable class hint %s', async (id) => {
  const { screen, checkLinks } = await render(empty, '?classId=' + id)
  expect(screen.find('a[href*="action=upload"],a[href*="/studio"]').exists()).toBe(false)
  expect(screen.text()).not.toContain('准备第一课')
  await selectField(screen, '重新选择工作台教学班').choose(21)
  await flushPromises()
  checkLinks(21)
})

it('never silently changes a default class that was archived between refreshes', async () => {
  const { screen, checkLinks } = await render(empty)
  checkLinks(20)
  get.mockResolvedValueOnce({ data: { ...empty, rooms: rooms.filter((r) => r.id !== 20) } })
  await screen.get('[aria-label="刷新工作台"]').trigger('click')
  await flushPromises()
  expect(screen.text()).toContain('原教学班已不可用')
  expect(screen.find('a[href*="action=upload"],a[href*="/studio"]').exists()).toBe(false)
})

it('offers management of the original course when all classes are archived', async () => {
  const { screen } = await render({ ...empty, rooms: rooms.slice(0, 1) }, '?classId=10')
  expect(screen.text()).toContain('没有开放的教学班')
  expect(screen.get('header a.primary').attributes('href')).toBe('/teacher/courses/10/classes')
  expect(screen.find('.teaching-select,a[href*="action=upload"],a[href*="/studio"]').exists()).toBe(false)
})

it.each([
  { confirmedCount: 4001, graph: null },
  { confirmedCount: 1, graph: { nodes: [node] } },
  { confirmedCount: 1, graph: { ...empty.graph, nodes: [node], edges: undefined } },
  { confirmedCount: 2, graph: { ...empty.graph, nodes: [node] } },
  { confirmedCount: 1, graph: { ...empty.graph, nodes: [node], courseId: 21 } },
  { confirmedCount: undefined, graph: { nodes: [{ ...node, status: undefined }] } },
])('keeps class tools when the graph is incomplete ($confirmedCount)', async (patch) => {
  const { screen, checkLinks } = await render({ ...empty, ...patch, linked: undefined })
  expect(screen.text()).not.toContain('准备第一课')
  expect(screen.text()).not.toContain('待关联')
  expect(screen.find('[aria-label="本班备课建议"]').exists()).toBe(false)
  await selectField(screen, selector).choose(21)
  await flushPromises()
  checkLinks(21)
  expect(get).toHaveBeenCalledOnce()
})

it('does not pass an oversized legacy map to the class recommendation panel', async () => {
  const nodes = Array.from({ length: 4001 }, (_, i) => ({ ...node, id: i + 1 }))
  const { screen, checkLinks } = await render({
    ...empty,
    confirmedCount: undefined,
    graph: { ...empty.graph, nodes },
  })
  expect(screen.get('nav').text()).toContain('已确认知识点4001')
  expect(screen.find('[aria-label="本班备课建议"]').exists()).toBe(false)
  checkLinks(20)
  expect(get).toHaveBeenCalledOnce()
})
