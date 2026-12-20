import { flushPromises, mount } from '@vue/test-utils'
import { ElMessageBox } from 'element-plus'
import { defineComponent, ref, watch } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import type { KnowledgeGraphData } from '../../src/teaching/api/knowledge'
import { COURSE_NAME } from '../../src/teaching/course'
import { useCourseMap } from '../../src/teaching/graph/useCourseMap'
import course from './courseSample.json'
import { example } from './graphExample'

const get = vi.hoisted(() => vi.fn())
vi.mock('../../src/api/request', () => ({ default: { get } }))
const full = '/api/knowledge/graph'
const revision = '/api/knowledge/v1/graph-version'
let server: KnowledgeGraphData
let unmount: (() => void) | undefined

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
  get.mockReset().mockImplementation(async (url: string) => {
    if (url === '/api/knowledge/courses') return { data: [{ id: 91, courseName: COURSE_NAME, classes: [] }] }
    if (url === '/api/classes/91') return { data: {} }
    if (url === full) return { data: server }
    if (url === revision) return { data: { courseId: 91, graphVersion: server.graphVersion } }
    if (url === '/api/knowledge/v1/python-template') return { data: course }
    throw new Error(url)
  })
})
afterEach(() => {
  unmount?.()
  unmount = undefined
  vi.restoreAllMocks()
  vi.useRealTimers()
})

async function open(data: KnowledgeGraphData = course, route = '/') {
  server = data
  const stale = ref(false)
  const editing = ref(false)
  const surface = { fit: vi.fn(), locate: vi.fn() }
  let map!: ReturnType<typeof useCourseMap>
  let notify!: ReturnType<typeof map.syncChanges>
  const host = defineComponent({
    setup() {
      map = useCourseMap()
      map.surface.value = surface
      notify = map.syncChanges(stale, () => editing.value)
      watch(map.graph, () => { stale.value = false })
      return () => null
    },
  })
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: host }] })
  await router.push(route)
  const wrapper = mount(host, { global: { plugins: [router] } })
  unmount = () => wrapper.unmount()
  await flushPromises()
  expect(map.error.value).toBe('')
  return { map, notify, stale, editing, surface }
}
function count(url: string) {
  return get.mock.calls.filter(([path]) => path === url).length
}
async function tick() {
  vi.advanceTimersByTime(6000)
  await flushPromises()
}

it('selects a newly saved node in the course panorama and still opens an edited node in its unit', async () => {
  const { map } = await open()
  expect(map.panorama.value).toBe(true)
  const added = { ...course.nodes[0], id: 501, nodeName: '增量更新', nodeCode: 'NEW' }
  server = { ...course, graphVersion: 4, nodes: [...course.nodes, added] }
  await map.load(added.id)
  expect(map.panorama.value).toBe(true)
  expect(map.displayed.value).toHaveLength(course.nodes.length + 1)
  expect(map.active.value).toEqual(added)
  await map.load(added.id)
  expect(map.lens.value).toBe('unit')
  expect(map.selected.value).toBe(added.id)
})

it('keeps a deep-linked unit, selected point and search when the server adds relationships', async () => {
  const { map, surface } = await open(course, '/?nodeId=7&courseId=91&v=3')
  expect(map.lens.value).toBe('unit')
  const anchor = map.anchor.value
  map.keyword.value = '连接'
  surface.fit.mockClear()
  expect(count(revision)).toBe(0)
  await tick()
  expect(count(full)).toBe(1)
  expect(get).toHaveBeenCalledWith(revision, expect.objectContaining({
    params: { courseId: 91 }, signal: expect.any(AbortSignal), skipGlobalErrorMessage: true,
  }))
  const added = { ...course.nodes[6], id: 501, nodeName: '连接条件', nodeCode: 'NEW' }
  const edge = { id: 900, sourceNodeId: 7, targetNodeId: 501, relationType: 'RELATED' }
  server = { ...course, graphVersion: 4, nodes: [...course.nodes, added], edges: [...course.edges, edge] }
  await tick()
  expect(count(full)).toBe(2)
  expect(map.lens.value).toBe('unit')
  expect(map.anchor.value).toBe(anchor)
  expect(map.selected.value).toBe(7)
  expect(map.keyword.value).toBe('连接')
  expect(map.links.value).toContainEqual(edge)
  expect(surface.fit).not.toHaveBeenCalled()
})

it('preserves a chosen shortest path across broadcasts and recovers from a removed anchor', async () => {
  const { map, notify } = await open(example)
  map.explore('path', 7)
  map.from.value = 1
  map.selectBranch(1, 4)
  server = { ...example, graphVersion: 4 }
  notify(false)
  await flushPromises()
  expect(map.path.value.order).toEqual([1, 4, 7])
  expect(map.selected.value).toBe(4)
  server = { ...example, graphVersion: 5, nodes: example.nodes.filter(n => n.id !== 7) }
  notify(false)
  await flushPromises()
  expect(map.lens.value).toBe('all')
  expect(map.selected.value).toBe(4)
  expect(count(revision)).toBe(0)
})

it('defers broadcasts in editing and preview dialogs and rejects an aborted read that finishes late', async () => {
  const { map, notify, stale, editing } = await open()
  let release!: (response: unknown) => void
  get.mockReturnValueOnce(new Promise(resolve => { release = resolve }))
  notify(false)
  const signal = get.mock.calls.at(-1)![1].signal
  editing.value = true
  expect(signal.aborted).toBe(true)
  server = { ...course, graphVersion: 4 }
  release({ data: server })
  notify(false)
  await tick()
  expect(map.version.value).toBe(3)
  expect(count(full)).toBe(2)
  map.importOpen.value = true
  editing.value = false
  await tick()
  map.referencesOpen.value = true
  map.importOpen.value = false
  await tick()
  expect(count(full)).toBe(2)
  map.referencesOpen.value = false
  await flushPromises()
  expect(map.version.value).toBe(4)
  expect(stale.value).toBe(false)
})

it('does not let an older in-flight refresh undo a local save or select a different node', async () => {
  const { map } = await open()
  let release!: (response: unknown) => void
  get.mockResolvedValueOnce({ data: { courseId: 91, graphVersion: 4 } })
    .mockReturnValueOnce(new Promise(resolve => { release = resolve }))
  await tick()
  const signal = get.mock.calls.at(-1)![1].signal
  const added = { ...course.nodes[0], id: 501, nodeName: '本地新增', nodeCode: 'NEW' }
  server = { ...course, graphVersion: 5, nodes: [...course.nodes, added] }
  await map.load(501)
  expect(signal.aborted).toBe(true)
  release({ data: { ...course, graphVersion: 4 } })
  await flushPromises()
  expect(map.version.value).toBe(5)
  expect(map.selected.value).toBe(501)
  expect(map.panorama.value).toBe(true)
})

it('keeps the original template and version during confirmation, then checks deferred changes on cancel', async () => {
  const { map, notify } = await open({ ...course, nodes: [], edges: [] })
  let cancel!: () => void
  vi.spyOn(ElMessageBox, 'confirm').mockReturnValueOnce(new Promise<never>((_, reject) => {
    cancel = () => reject('cancel')
  }))
  const confirmation = map.accept()
  server = { ...example, graphVersion: 4 }
  notify(false)
  await tick()
  expect(count(full)).toBe(1)
  expect(map.preview.value).toBe(true)
  expect(map.version.value).toBe(3)
  cancel()
  await confirmation
  await flushPromises()
  expect(map.preview.value).toBe(false)
  expect(map.version.value).toBe(4)
})

it('keeps a known stale graph explicit until a matching or later course snapshot arrives', async () => {
  const { map, stale } = await open()
  server = { ...course, graphVersion: 4 }
  get.mockResolvedValueOnce({ data: { courseId: 91, graphVersion: 5 } })
  await tick()
  expect(map.version.value).toBe(3)
  expect(stale.value).toBe(true)
  server = { ...course, graphVersion: 5, courseId: 92 }
  await tick()
  expect(map.version.value).toBe(3)
  server = { ...course, graphVersion: 6 }
  await tick()
  expect(map.version.value).toBe(6)
  expect(stale.value).toBe(false)
})

it('never clears a class invalidation through a graph-only request', async () => {
  const { map, notify, stale } = await open()
  notify(true)
  notify(false)
  server = { ...course, graphVersion: 4 }
  await tick()
  expect(stale.value).toBe(true)
  expect(count(full)).toBe(1)
  await map.load()
  await flushPromises()
  expect(stale.value).toBe(false)
  expect(map.version.value).toBe(4)
})

it('suspends hidden tabs, refreshes an empty preview on return and removes timers on unmount', async () => {
  const { map } = await open({ ...course, nodes: [], edges: [] })
  expect(map.preview.value).toBe(true)
  const hidden = vi.spyOn(document, 'hidden', 'get').mockReturnValue(true)
  server = { ...course, graphVersion: 4 }
  await tick()
  expect(count(revision)).toBe(0)
  hidden.mockReturnValue(false)
  document.dispatchEvent(new Event('visibilitychange'))
  await flushPromises()
  expect(map.preview.value).toBe(false)
  expect(map.version.value).toBe(4)
  unmount!()
  unmount = undefined
  window.dispatchEvent(new Event('focus'))
  await tick()
  expect(count(revision)).toBe(1)
})

it('stops polling unsupported version endpoints and still handles tab notifications', async () => {
  const { map, notify } = await open()
  get.mockRejectedValueOnce({ response: { status: 404 } })
  await tick()
  await tick()
  expect(count(revision)).toBe(1)
  expect(map.error.value).toBe('')
  server = { ...course, graphVersion: 4 }
  notify(false)
  await flushPromises()
  expect(map.version.value).toBe(4)
})

it('ignores revisions for a different course and retries after a failed full read', async () => {
  const { map, stale } = await open()
  server = { ...course, graphVersion: 4 }
  get.mockResolvedValueOnce({ data: { courseId: 90, graphVersion: 4 } })
  await tick()
  expect(count(full)).toBe(1)
  get.mockResolvedValueOnce({ data: { courseId: 91, graphVersion: 4 } })
    .mockRejectedValueOnce({ response: { status: 404 } })
  await tick()
  expect(map.version.value).toBe(3)
  expect(map.error.value).toBe('')
  expect(stale.value).toBe(true)
  await tick()
  expect(map.version.value).toBe(4)
  expect(stale.value).toBe(false)
})
