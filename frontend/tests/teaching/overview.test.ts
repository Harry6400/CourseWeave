import { selectField } from './selectField'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import { beforeEach, expect, it, vi } from 'vitest'
import Workbench from '../../src/teaching/views/TeacherWorkbenchView.vue'
import { loadOverview } from '../../src/teaching/workbench/loadOverview'
import { example } from './graphExample'
import { localSample } from './localSample'
import { initialSelection, importCounts } from '../../src/teaching/components/graphReview'

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
const rooms = [91, 92].map((id) => ({
  id,
  className: '同名班级',
  semester: '冬季',
  status: 'OPEN',
  studentCount: 30,
}))
const recent = [{ id: 9, resourceTitle: '新讲义', fileName: '例子.pdf', createdAt: '2026-10-11' }]
const data = {
  rooms,
  graph: example,
  studentCount: 50,
  confirmedCount: 12,
  resourceCount: 86,
  recent,
  linked: [7],
  partial: false,
}
const summary = '/api/knowledge/v1/overview'
const insights = '/api/knowledge/v1/insights'

beforeEach(() => {
  api.get.mockReset()
  api.get.mockImplementation(async (path: string, options) => {
    if (path === summary) return { data }
    if (path === insights)
      return {
        data: { ...options.params, revision: 1, partialMaterials: false, partialNotebook: false, nodes: [] },
      }
    throw Error(path)
  })
})

async function render(hint = '') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/teacher/workbench', component: Workbench },
      { path: '/:other(.*)*', component: { template: '<main>其他页面</main>' } },
    ],
  })
  await router.push('/teacher/workbench' + hint)
  const screen = mount(RouterView, { global: { plugins: [router], stubs: { ElIcon: true, ElSkeleton: true } } })
  await flushPromises()
  return { screen, router }
}

it('loads two summaries and scopes a direct upload to the selected class, even when names match', async () => {
  const { screen, router } = await render('?classId=92')
  try {
    expect(api.get.mock.calls.map((call) => call[0])).toEqual([summary, insights])
    expect(api.get.mock.calls[1][1].params.classId).toBe(92)
    expect(screen.text()).toContain('86')
    expect(screen.text()).toContain('50')
    expect(screen.text()).toContain('新讲义')
    const upload = () => screen.get('a[href*="action=upload"]').attributes('href')
    expect(upload()).toContain('classId=92')
    await selectField(screen, '切换工作台教学班').choose(91)
    await flushPromises()
    expect(router.currentRoute.value.query.classId).toBe('91')
    expect(upload()).toContain('classId=91')
    expect(api.get.mock.calls.map((call) => call[0])).toEqual([summary, insights, insights])
  } finally {
    screen.unmount()
  }
})

it('never shows another class evidence or opens an all-class upload on a stale room link', async () => {
  const { screen } = await render('?classId=95')
  try {
    expect(screen.get('[role=alert]').text()).toContain('原教学班已不可用')
    expect(api.get).toHaveBeenCalledOnce()
    expect(screen.find('a[href*="action=upload"]').exists()).toBe(false)
    await selectField(screen, '重新选择工作台教学班').choose(92)
    await flushPromises()
    expect(api.get).toHaveBeenCalledTimes(2)
    expect(api.get.mock.calls[1][1].params.classId).toBe(92)
  } finally {
    screen.unmount()
  }
})

it('does not turn unreadable historical links into missing material claims', async () => {
  api.get.mockResolvedValueOnce({ data: { ...data, partial: true } })
  const { screen } = await render()
  try {
    expect(screen.text()).toContain('部分历史标记无法核实')
    expect(screen.text()).not.toContain('待关联 11 个')
    expect(screen.text()).toContain('至少 1 / 12')
  } finally {
    screen.unmount()
  }
})

it('does not use a legacy fallback after an authorization error', async () => {
  const denied = { response: { status: 403 } }
  api.get.mockRejectedValueOnce(denied)
  await expect(loadOverview()).rejects.toBe(denied)
  expect(api.get).toHaveBeenCalledOnce()
})

it('replays the local script with explicit origin and two optional prerequisites on an empty map', () => {
  const sample = localSample(true)
  expect(sample.localReview?.matchedUnits).toBe(7)
  expect(sample.draft.nodes).toHaveLength(6)
  expect(initialSelection(sample).edgeIndexes).toEqual([0, 1, 2, 3, 4, 5])
  const merged = localSample()
  expect(importCounts(merged, initialSelection(merged))).toEqual({
    newNodes: 1,
    reusedNodes: 5,
    newEdges: 6,
    reusedEdges: 2,
  })
})
