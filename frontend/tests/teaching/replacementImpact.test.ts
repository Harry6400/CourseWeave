import { mount, flushPromises, enableAutoUnmount } from '@vue/test-utils'
import ElementPlus, { ElSelect } from 'element-plus'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import ReplacementImpact from '../../src/teaching/resource/ReplacementImpact.vue'
import { formatNote, localQuestion } from '../../src/teaching/studio/design/groundedNotes'
import type { EvidenceSource } from '../../src/teaching/api/grounding'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
const edition = { id: 11, revision: 2, version: 4, audience: ',91,92,93,' }
const resource = { id: 11, courseId: 91, edition }
const rooms = [91, 92, 93, 94].map(id => ({
  id, className: '测试班', status: id === 93 ? 'CLOSED' : 'OPEN',
}))
const detail = {
  ...edition,
  hits: [{ nodeId: 8, name: '未确认候选' }],
  confirmed: [
    { nodeId: 7, name: '连接键', number: 1 },
    { nodeId: 7, name: '连接键', number: 2 },
    { nodeId: 9, name: '去重', number: 2 },
  ],
}
const notebook = {
  revision: 3,
  content: {
    draft: { resourceIds: [11], title: '核对连接' },
    designs: [{ resourceIds: [11, 8], title: '旧课次' }, { resourceIds: [111], title: '无关课次' }],
    observations: [{ facts: '不应展示的观察' }],
  },
}
const studioUrl = '/api/classes/91/studio/v1/92'
enableAutoUnmount(afterEach)
beforeEach(() => {
  vi.resetAllMocks()
  api.get.mockImplementation(async (url: string) => {
    if (url === '/api/resources/11') return { data: { id: 11, classId: 91 } }
    if (url === '/api/resources/v1/editions/11') return { data: detail }
    if (url === studioUrl) return { data: notebook }
    throw Error('非预期查询')
  })
})
afterEach(() => {
  expect(api.post).not.toHaveBeenCalled()
  expect(api.put).not.toHaveBeenCalled()
})
async function open(classId?: number) {
  const wrapper = mount(ReplacementImpact, {
    props: { resource, rooms, classId, disabled: false }, global: { plugins: [ElementPlus] },
  })
  await flushPromises()
  return wrapper
}

it('groups only confirmed references and checks saved lessons for the requested room on demand', async () => {
  const wrapper = await open(92)
  expect(wrapper.text()).toContain('V2 已确认 3 处引文，涉及 2 个知识点')
  expect(wrapper.text()).toContain('连接键 #7 · 2 处')
  expect(wrapper.text()).not.toContain('未确认候选')
  expect(api.get).toHaveBeenCalledTimes(2)
  await wrapper.get('button').trigger('click')
  await flushPromises()
  expect(api.get.mock.calls.filter(([url]) => url.includes('/studio/'))).toEqual([[studioUrl]])
  expect(wrapper.text()).toContain('当前稿 · 核对连接')
  expect(wrapper.text()).toContain('存档 · 旧课次')
  expect(wrapper.text()).not.toContain('无关课次')
  expect(wrapper.text()).not.toContain('不应展示的观察')
  await wrapper.setProps({ classId: 91 })
  expect(wrapper.text()).not.toContain('存档 · 旧课次')
  await wrapper.get('button').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain('暂时无法判断')
  expect(wrapper.text()).not.toContain('有 0 份')
})

it('checks only the chosen class and edition on demand and reports partial history separately', async () => {
  const wrapper = await open(92)
  api.get.mockResolvedValueOnce({ data: { id: 11, classId: 91 } }).mockResolvedValueOnce({ data: detail })
    .mockResolvedValueOnce({ data: { revision: 5, content: { draft: { title: '口头提问', probes: '手改标题',
      resourceIds: [], citations: [{ resourceId: 11, revision: 2 }] } } } })
  await wrapper.get('button').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain('1 份设计只在追问出处')
  expect(wrapper.text()).toContain('当前稿 · 口头提问')
  expect(wrapper.text()).not.toContain('手改标题')
  expect(api.get.mock.calls.some(([url]) => url.includes('/library/'))).toBe(false)
  const row = { title: '往期训练', edition: 3, kind: 'CITATION', probes: '不应展示' }
  api.get.mockResolvedValueOnce({ data: { items: [row], partial: true } })
  await wrapper.findAll('button').find(b => b.text().includes('教案库历史'))!.trigger('click')
  await flushPromises()
  expect(api.get).toHaveBeenLastCalledWith(studioUrl + '/library/materials/11',
    expect.objectContaining({ params: { version: 4 } }))
  expect(wrapper.text()).toContain('往期训练 · 教案第 3 版 · 追问出处')
  expect(wrapper.text()).toContain('部分历史版本无法核对')
  expect(wrapper.text()).not.toContain('不应展示')
})

it('discards a late history result after switching classrooms', async () => {
  const wrapper = await open(92)
  await wrapper.get('button').trigger('click')
  await flushPromises()
  let done!: (value: unknown) => void
  api.get.mockReturnValueOnce(new Promise(resolve => { done = resolve }))
  await wrapper.findAll('button').find(b => b.text().includes('教案库历史'))!.trigger('click')
  const signal = api.get.mock.calls.at(-1)![1].signal
  await wrapper.setProps({ classId: 91 })
  expect(signal.aborted).toBe(true)
  done({ data: { items: [{ title: '旧班历史', edition: 4, kind: 'ATTACHMENT' }], partial: false } })
  await flushPromises()
  expect(wrapper.text()).not.toContain('旧班历史')
  expect(wrapper.text()).not.toContain('教案库历史')
})

it('warns separately for note-only references, without disclosing text or counting an attached lesson twice', async () => {
  const source: EvidenceSource = {
    key: 'row', resourceId: 11, title: '不可展示的标题', revision: 2, location: '第 4 页',
    topic: '多键连接', nodeId: 7, role: 'DIRECT', quote: '不可展示的引文', reason: '', second: 0,
  }
  const note = formatNote(source, localQuestion(source), false)
  const generated = formatNote(source, localQuestion(source), true).replaceAll('\n', '\r\n')
  const lesson = (title: string, probes: string, resourceIds: number[] = []) => ({title, probes, resourceIds})
  const content = {
    draft: lesson('双键预测', note + '\n' + note),
    designs: [
      lesson('重复附件', note, [11]), lesson('迁移练习', generated),
      lesson('编号相似', note.replace('#11', '#111')), lesson('另一版本', note.replace('第 2 版', '第 1 版')),
      lesson('随手写的', '参考资料 #11\n引文 · 教师私有'), lesson('残缺标记', note.split('\n')[0]),
    ],
  }
  const wrapper = await open(92)
  api.get.mockResolvedValueOnce({ data: { id: 11, classId: 91 } }).mockResolvedValueOnce({ data: detail })
    .mockResolvedValueOnce({ data: {revision: 4, content} })
  await wrapper.get('button').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain('有 1 份设计')
  expect(wrapper.text()).toContain('另有 2 份设计')
  expect(wrapper.text()).toContain('当前稿 · 双键预测')
  expect(wrapper.text()).toContain('存档 · 迁移练习')
  expect(wrapper.text().split('存档 · 重复附件')).toHaveLength(2)
  expect(wrapper.text()).not.toMatch(/不可展示|编号相似|另一版本|随手写的|残缺标记/)
})

it.each([93, 94, 999])('does not look up archived, invisible or unknown class %i', async classId => {
  const wrapper = await open(classId)
  expect(wrapper.find('button').exists()).toBe(false)
  expect(wrapper.text()).toContain('没有可核对')
  expect(api.get).toHaveBeenCalledTimes(2)
})

it('allows one class to be chosen when no class filter was set', async () => {
  const wrapper = await open()
  const select = wrapper.getComponent(ElSelect)
  select.vm.$emit('update:modelValue', 92)
  await flushPromises()
  expect(api.get).toHaveBeenCalledTimes(2)
  expect(wrapper.get('button').text()).toContain('#92')
  await wrapper.get('button').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain('有 2 份设计')
})

it('rejects a stale edition before showing lesson data', async () => {
  const wrapper = await open(92)
  api.get.mockResolvedValueOnce({ data: { id: 11, classId: 91 } })
    .mockResolvedValueOnce({ data: { ...detail, version: 5 } })
  await wrapper.get('button').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain('版次或可见范围已变化')
  expect(wrapper.text()).not.toContain('连接键')
  expect(api.get.mock.calls.some(([url]) => url.includes('/studio/'))).toBe(false)
})

it('does not show historical edition details after the live resource is removed', async () => {
  api.get.mockRejectedValueOnce(new Error('404'))
  const wrapper = await open(92)
  expect(wrapper.text()).toContain('未能核对当前资料')
  expect(wrapper.text()).not.toContain('连接键')
  await wrapper.get('button').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain('连接键')
})

it('skips a previously selected room if the filter changes during verification', async () => {
  const wrapper = await open(92)
  let resolveEdition!: (value: { data: typeof detail }) => void
  api.get.mockResolvedValueOnce({ data: { id: 11, classId: 91 } })
    .mockReturnValueOnce(new Promise(resolve => { resolveEdition = resolve }))
  await wrapper.get('button').trigger('click')
  await wrapper.setProps({ classId: 91 })
  resolveEdition({ data: detail })
  await flushPromises()
  expect(wrapper.text()).not.toContain('旧课次')
  expect(wrapper.get('button').text()).toContain('#91')
  expect(api.get.mock.calls.some(([url]) => url.includes('/studio/'))).toBe(false)
})

it('discards a late notebook response after switching rooms', async () => {
  const wrapper = await open(92)
  let resolveNotebook!: (value: { data: typeof notebook }) => void
  api.get.mockResolvedValueOnce({ data: { id: 11, classId: 91 } })
    .mockResolvedValueOnce({ data: detail })
    .mockReturnValueOnce(new Promise(resolve => { resolveNotebook = resolve }))
  await wrapper.get('button').trigger('click')
  await flushPromises()
  await wrapper.setProps({ classId: 91 })
  resolveNotebook({ data: notebook })
  await flushPromises()
  expect(wrapper.text()).not.toContain('旧课次')
  expect(wrapper.get('button').text()).toContain('#91')
})
