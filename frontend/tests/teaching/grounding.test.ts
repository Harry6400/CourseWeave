import { reactive } from 'vue'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import { afterEach, expect, it, vi } from 'vitest'
import ElementPlus from 'element-plus'
import { studio } from '../../src/teaching/api/studio'
import type {EvidenceMatches, EvidenceSource} from '../../src/teaching/api/grounding'
import { emptyDraft, type Draft } from '../../src/teaching/studio/lesson'
import GroundedPreparation from '../../src/teaching/studio/design/GroundedPreparation.vue'

const post = vi.hoisted(() => vi.fn())
const get = vi.hoisted(() => vi.fn())
const changes = vi.hoisted(() => vi.fn())
vi.mock('../../src/teaching/flow/changes', () => ({ useTeachingChanges: changes }))
vi.mock('../../src/api/request', () => ({ default: { post, get } }))
enableAutoUnmount(afterEach)
afterEach(() => { post.mockReset(); get.mockReset(); changes.mockClear() })

const base = '/api/classes/7/studio/v1/9'
const first: EvidenceSource = {
  key: 'row-1', resourceId: 11, title: '公交行程手册', revision: 2, location: '第 4 页',
  topic: '多键连接', nodeId: 41, role: 'DIRECT', quote: '核对线路与日期后再 merge()。',
  reason: '目标含有线路与日期', second: null, lexicalMatch: true,
}
const second: EvidenceSource = {
  ...first, key: 'row-2', nodeId: 40, topic: '数据框', role: 'PREREQUISITE',
  location: '片段 2', second: 0, quote: '行标签与业务键不同。', reason: '多键连接的直接先修',
}
function matches(changes: Partial<EvidenceMatches> = {}) {
  return { data: { matches: [first, second], uncovered: [], partial: false, modelReady: false,
    suggestedKey: first.key, ...changes } }
}
function setup(attachTo?: HTMLElement) {
  const draft: Draft = reactive({
    ...emptyDraft(), graphVersion: 3, knowledgeNodeIds: [41], resourceIds: [12],
    goal: '独立解释线路与日期的作用', statement: '学生要求', probes: '原有追问',
  })
  const wrapper = mount(GroundedPreparation, {
    attachTo,
    props: { modelValue: draft, api: studio(7,9).grounding, version: 3, activeCount: 1, files: [{id:11},{id:12}] },
    global: {
      plugins: [ElementPlus],
      stubs: { RouterLink: true, ElDialog: { props: ['modelValue'], template: '<div v-if="modelValue"><slot/><slot name="footer"/></div>' } },
    },
  })
  const click = async (text:string) => {
    const button = wrapper.findAll('button').find(b => b.text().includes(text))
    expect(button, text).toBeDefined()
    await button!.trigger('click')
    await flushPromises()
  }
  return { draft, wrapper, click }
}

it.each([false, undefined])('does not preselect graph-only, prerequisite or legacy evidence (%s)', async (lexicalMatch) => {
  const { draft, wrapper, click } = setup()
  draft.goal = '门店的快递费用如何计算'
  post.mockResolvedValueOnce(matches({ modelReady: true, matches: [{ ...first, lexicalMatch }, second] }))
  await click('从本班资料备课')
  expect(wrapper.text()).toContain('手动勾选')
  expect(wrapper.findAll('article')).toHaveLength(0)
  await click('用 AI 拟稿')
  await click('追加到教师追问')
  expect(post).toHaveBeenCalledTimes(1)
  expect(draft.probes).toBe('原有追问')
  await wrapper.get('input').setValue(true)
  expect(wrapper.get('article').text()).toContain('多键连接')
  expect(post).toHaveBeenCalledTimes(1)
})

it.each([
  { suggestedKey: null, selectionNote: '有多条可能的引文，请手动勾选。' },
  { suggestedKey: undefined }, { suggestedKey: 'row-2' }, { suggestedKey: 'missing' },
  { partial: true }, { matches: [{ ...first, nodeId: 6 }] },
])('keeps lexical matches manual without a verified unique direct choice %j', async (change) => {
  const { wrapper, click, draft } = setup()
  post.mockResolvedValueOnce(matches(change))
  await click('从本班资料备课')
  expect(wrapper.text()).toContain('手动勾选')
  expect(wrapper.findAll('article')).toHaveLength(0)
  expect(draft.probes).toBe('原有追问')
})

it('selects the checked operation even when two sources share title, location and topic', async () => {
  const { wrapper, click, draft } = setup()
  draft.goal = '按馆分组求借阅时长中位数'
  const sum: EvidenceSource = { ...first, topic: '分组聚合', operation: 'SUM', quote: "books.groupby('branch').sum()" }
  const median: EvidenceSource = { ...sum, resourceId: 14, key: 'median', operation: 'MEDIAN',
    quote: "books.groupby('branch').median()" }
  post.mockResolvedValueOnce(matches({ matches: [sum, median], suggestedKey: median.key, selectionNote: '请核对字段' }))
  await click('从本班资料备课')
  const boxes = wrapper.findAll<HTMLInputElement>('input[type="checkbox"]')
  expect(boxes.map(b => b.element.checked)).toEqual([false, true])
  expect(wrapper.get('.picked').text()).toContain('资料 #14')
  expect(wrapper.get('.picked').text()).toContain('请核对字段')
  expect(wrapper.get('article').text()).toContain('median()')
  expect(wrapper.get('article').text()).toContain('中位数两次都是 4')
  expect(wrapper.get('article').text()).not.toContain('非空计数')
  await boxes[1]!.setValue(false)
  expect(wrapper.find('article').exists()).toBe(false)
  await boxes[0]!.setValue(true)
  expect(wrapper.get('article').text()).toContain('sum()')
  expect(draft.probes).toBe('原有追问')
  expect(post).toHaveBeenCalledOnce()
})

const current = { ...first, version: 0, fragmentNumber: 4 }

it('saves only the source coordinates, restores them with undo and omits them from the handoff request', async () => {
  const { draft, click, wrapper } = setup()
  post.mockResolvedValue(matches({ matches: [current, { ...second, version: 0, fragmentNumber: 6 }] }))
  await click('从本班资料备课')
  await click('追加到教师追问')
  const proof = { resourceId: 11, revision: 2, version: 0, nodeId: 41, fragmentNumber: 4, quote: first.quote }
  expect(draft.citations).toEqual([proof])
  await click('撤销追加')
  expect(draft).not.toHaveProperty('citations')
  expect(draft.probes).toBe('原有追问')
  await click('追加到教师追问')
  await wrapper.findAll('input')[1].setValue(true)
  await click('追加到教师追问')
  expect(draft.citations).toHaveLength(2)
  await click('撤销追加')
  expect(draft.citations).toEqual([proof])
  expect(draft.probes).not.toContain(second.quote)
  await studio(7,9).handoff(3, draft)
  const [path, sent] = post.mock.calls.at(-1)!
  expect(path).toBe(base + '/handoff')
  expect(sent).toMatchObject({ probes: draft.probes, revision: 3 })
  expect(sent).not.toHaveProperty('citations')
  expect(sent).not.toHaveProperty('plan')
})

it('refuses a partially specified source rather than silently dropping its version', async () => {
  const { draft, click, wrapper } = setup()
  post.mockResolvedValue(matches({ matches: [{ ...first, version: 0 }] }))
  await click('从本班资料备课')
  expect(wrapper.text()).toContain('出处不完整')
  await click('追加到教师追问')
  expect(post).toHaveBeenCalledTimes(1)
  expect(draft.probes).toBe('原有追问')
})

it.each(['追加到教师追问', '关联本班附件'])('rechecks all sources before %s when another device revoked just one', async action => {
  const { wrapper, click, draft } = setup()
  post.mockResolvedValueOnce(matches({ matches: [current, second] }))
    .mockResolvedValueOnce(matches({ matches: [current] }))
  await click('从本班资料备课')
  await wrapper.findAll('input')[1]!.setValue(true)
  await click(action)
  expect(draft.probes).toBe('原有追问')
  expect(draft.resourceIds).toEqual([12])
  expect(wrapper.text()).not.toContain(second.quote)
  expect(wrapper.text()).toContain('重新检索')
  expect(post.mock.calls.map(call => call[0])).toEqual(Array(2).fill(base + '/evidence-search'))
  expect(post.mock.calls[1]![1]).toEqual(post.mock.calls[0]![1])
})

it.each(['change-room', 'edit', 'save', 'material'])('cancels a pending application on %s, even if the old reply arrives', async cause => {
  const { wrapper, click, draft } = setup()
  let reply!: (result: ReturnType<typeof matches>) => void
  post.mockResolvedValueOnce(matches()).mockImplementationOnce(() => new Promise(done => { reply = done }))
  await click('从本班资料备课')
  await click('追加到教师追问')
  expect(wrapper.text()).toContain('正在复核')
  await click('关联本班附件')
  expect(post).toHaveBeenCalledTimes(2)
  if (cause === 'change-room') await wrapper.setProps({ api: studio(7,10).grounding })
  if (cause === 'edit') { draft.probes += '改动'; draft.probes = '原有追问' }
  if (cause === 'save') await wrapper.setProps({ revision: 4 })
  if (cause === 'material') changes.mock.calls[0]![0](new Set(['materials']))
  expect(post.mock.calls[1]![2].signal.aborted).toBe(true)
  reply(matches())
  await flushPromises()
  expect(draft.probes).toBe('原有追问')
  expect(draft.resourceIds).toEqual([12])
  expect(wrapper.text()).not.toContain('撤销追加')
})

it.each([{ key: 'new-key' }, { quote: '不同引文' }, { version: 1 }])('rejects changed source metadata at adoption %j', async change => {
  const { wrapper, click, draft } = setup()
  post.mockResolvedValueOnce(matches({matches:[current]}))
    .mockResolvedValueOnce(matches({matches:[{...current,...change}]}))
  await click('从本班资料备课')
  await click('追加到教师追问')
  expect(draft.probes).toBe('原有追问')
  expect(wrapper.text()).toContain('重新检索')
})

it('preserves checked sources across a failed connection and tolerates a reordered retry without duplicating the note', async () => {
  const { wrapper, click, draft } = setup(document.body)
  post.mockResolvedValueOnce(matches()).mockRejectedValueOnce(new Error('Network Error'))
    .mockResolvedValueOnce(matches({matches:[second, first]}))
  await click('从本班资料备课')
  await wrapper.findAll('input')[1]!.setValue(true)
  await click('追加到教师追问')
  expect(wrapper.text()).toContain('本次没有写入')
  expect(document.activeElement).toBe(wrapper.get('.content').element)
  expect(wrapper.findAll('.picked')).toHaveLength(2)
  expect(draft.probes).toBe('原有追问')
  await click('追加到教师追问')
  expect(draft.probes.split(first.quote)).toHaveLength(2)
  expect(draft.probes.indexOf(second.quote)).toBeGreaterThan(draft.probes.indexOf(first.quote))
  expect(wrapper.text()).not.toContain('本次没有写入')
  expect(document.activeElement).toBe(wrapper.get('.content').element)
  wrapper.findAll('button').find(b => b.text().includes('撤销追加'))!.element.focus()
  await click('撤销追加')
  expect(draft.probes).toBe('原有追问')
  expect(document.activeElement).toBe(wrapper.get('.content').element)
  expect(post.mock.calls.map(call => call[0])).toEqual(Array(3).fill(base + '/evidence-search'))
})

it('withdraws a revoked class selection when it is about to become an attachment', async () => {
  const { wrapper, click, draft } = setup()
  post.mockResolvedValueOnce(matches()).mockRejectedValueOnce({response:{status:403}})
  await click('从本班资料备课')
  await click('关联本班附件')
  expect(wrapper.text()).not.toContain(first.quote)
  expect(wrapper.text()).toContain('刷新本班记录')
  expect(draft.resourceIds).toEqual([12])
})

const edition = {
  courseId: 7, classId: 9, graphVersion: 3, id: 11, revision: 2, version: 0,
  fileName: '行程.ipynb', fileUrl: '', confirmed: [4,8].map(number => ({
    nodeId: first.nodeId, number, quote: first.quote, context: '完整原文第' + number + '格',
    location: first.location, second: null, name: first.topic,
  })),
}

it('checks the selected fragment without leaving the draft, prefetching files or sending the goal', async () => {
  const { wrapper, click, draft } = setup()
  post.mockResolvedValueOnce(matches({matches:[current]}))
  get.mockResolvedValueOnce({data: edition})
  await click('从本班资料备课')
  expect(get).not.toHaveBeenCalled()
  await click('核对上下文')
  expect(get).toHaveBeenCalledWith('/api/resources/v1/editions/11/citation', {
    params: {courseId:7, classId:9, graphVersion:3, nodeId:41, revision:2, version:0},
    signal:expect.any(AbortSignal), skipGlobalErrorMessage:true,
  })
  expect(wrapper.text()).toContain('完整原文第4格')
  expect(wrapper.text()).not.toContain('完整原文第8格')
  await click('返回备课')
  expect(wrapper.text()).not.toContain('完整原文第4格')
  expect(wrapper.find('.picked').exists()).toBe(true)
  expect(draft.probes).toBe('原有追问')
  expect(draft.resourceIds).toEqual([12])
  expect(post).toHaveBeenCalledOnce()
})

it.each([
  { classId:10 }, { version:1 }, { confirmed:[{...edition.confirmed[0], quote:'错引'}] },
])('withdraws the selected suggestion if its source cannot be revalidated %j', async change => {
  const { wrapper, click, draft } = setup()
  post.mockResolvedValueOnce(matches({ matches:[current] }))
  get.mockResolvedValueOnce({ data: { ...edition, ...change } })
  await click('从本班资料备课')
  await click('核对上下文')
  expect(wrapper.text()).not.toContain('完整原文')
  expect(wrapper.text()).not.toContain('追加到教师追问')
  expect(wrapper.text()).toContain('重新检索')
  expect(draft.probes).toBe('原有追问')
  expect(post).toHaveBeenCalledOnce()
})

it('retrieves only on request, previews local suggestions and explicitly appends deduplicated sources', async () => {
  const { draft, wrapper, click } = setup()
  expect(post).not.toHaveBeenCalled()
  post.mockResolvedValue(matches())
  await click('从本班资料备课')
  expect(post).toHaveBeenCalledWith(base+'/evidence-search', {
    graphVersion: 3, knowledgeNodeIds: [41], goal: draft.goal,
  }, expect.objectContaining({signal: expect.any(AbortSignal)}))
  expect(wrapper.text()).toContain('未配置模型')
  expect(wrapper.text()).not.toContain('核对上下文')
  expect(wrapper.text()).not.toContain('用 AI 拟稿')
  expect(wrapper.text()).toContain(second.reason)
  expect(wrapper.get('article').text()).toContain('匹配键')
  await wrapper.findAll('input')[1].setValue(true)
  expect(wrapper.findAll('article')).toHaveLength(2)
  expect(draft.probes).toBe('原有追问')
  await click('追加到教师追问')
  expect(draft.probes.startsWith('原有追问')).toBe(true)
  expect(draft.probes).toContain('公交行程手册 · 第 2 版 · 第 4 页')
  expect(draft.probes).toContain(second.quote)
  expect(draft.probes).toContain('片段 2 · 0 秒')
  expect(draft.statement).toBe('学生要求')
  expect(draft.resourceIds).toEqual([12])
  await click('关联本班附件')
  expect(draft.resourceIds).toEqual([12,11])
  expect(wrapper.text()).toContain('已关联附件')
  expect(wrapper.text()).toContain('已加入教师追问')
  expect(post.mock.calls.map(call => call[0])).toEqual(Array(3).fill(base + '/evidence-search'))
})

it('undoes the last batch independently after closing, preserving earlier edits without a request', async () => {
  const { draft, wrapper, click } = setup(document.body)
  post.mockResolvedValue(matches())
  await click('从本班资料备课')
  await click('追加到教师追问')
  const earlier = draft.probes
  await wrapper.findAll('input')[1].setValue(true)
  await click('追加到教师追问')
  await click('关联本班附件')
  expect(draft.probes).toContain(second.quote)
  draft.goal = '改写目标'
  await flushPromises()
  expect(wrapper.text()).not.toContain('已确认引文 2')
  expect(post).toHaveBeenCalledTimes(4)
  await click('撤销追加')
  expect(draft.probes).toBe(earlier)
  expect(draft.resourceIds).toEqual([12, 11])
  await click('撤销关联')
  expect(draft.resourceIds).toEqual([12])
  expect(document.activeElement).toBe(wrapper.get('.entry').element)
  expect(draft.goal).toBe('改写目标')
  expect(wrapper.text()).not.toContain('撤销')
  expect(post.mock.calls.map(call => call[0])).toEqual(Array(4).fill(base + '/evidence-search'))
})

it('never overwrites later typing or file selections, even if a value changes back', async () => {
  const { draft, wrapper, click } = setup()
  post.mockResolvedValue(matches())
  await click('从本班资料备课')
  await click('追加到教师追问')
  await click('关联本班附件')
  expect(wrapper.text()).toContain('撤销追加')
  expect(wrapper.text()).toContain('撤销关联')
  const after = draft.probes
  draft.probes += '教师手改'
  draft.probes = after
  await flushPromises()
  expect(wrapper.text()).not.toContain('撤销追加')
  expect(wrapper.text()).toContain('撤销关联')
  draft.resourceIds.push(17)
  await flushPromises()
  expect(wrapper.text()).not.toContain('撤销关联')
  expect(draft.resourceIds).toEqual([12,11,17])
})

it('retires both undo actions after a save or notebook revision change', async () => {
  const { draft, wrapper, click } = setup()
  post.mockResolvedValue(matches())
  await click('从本班资料备课')
  await click('追加到教师追问')
  await click('关联本班附件')
  expect(wrapper.text()).toContain('撤销追加')
  await wrapper.setProps({ revision: 7 })
  expect(wrapper.text()).not.toContain('撤销')
  expect(draft.probes).toContain(first.quote)
  expect(draft.resourceIds).toEqual([12,11])
})

it('shows only selected quotes and goal for review, requires separate consent and sends only identifiers', async () => {
  const { draft, wrapper, click } = setup()
  post.mockResolvedValueOnce(matches({modelReady:true}))
  await click('从本班资料备课')
  await click('用 AI 拟稿')
  expect(wrapper.get('.review').text()).toContain(draft.goal)
  expect(wrapper.get('.review').text()).toContain(first.quote)
  expect(wrapper.get('.review').text()).not.toContain(second.quote)
  await click('返回选择')
  expect(post).toHaveBeenCalledTimes(1)
  await click('用 AI 拟稿')
  post.mockResolvedValueOnce({data:{questions:[{key:first.key,prompt:'解释重复键',expected:'明确基数',variation:'增加一条记录'}]}})
  await click('确认发送并拟稿')
  expect(post.mock.calls[1].slice(0,2)).toEqual([base+'/grounded-prompts', {
    graphVersion:3, knowledgeNodeIds:[41], goal:draft.goal, keys:['row-1'],
  }])
  expect(wrapper.get('article').text()).toContain('明确基数')
  expect(draft.probes).toBe('原有追问')
  post.mockResolvedValueOnce(matches())
  await click('追加到教师追问')
  expect(post.mock.calls[2]![0]).toBe(base + '/evidence-search')
  expect(draft.probes).toContain('增加一条记录')
  expect(draft.probes).toContain(first.quote)
  await wrapper.findAll('input')[1].setValue(true)
  expect(wrapper.text()).not.toContain('明确基数')
})

it('rejects unmatched model citations and keeps local prompts usable', async () => {
  const { draft, wrapper, click } = setup()
  post.mockResolvedValueOnce(matches({modelReady:true}))
    .mockResolvedValueOnce({data:{questions:[{key:second.key,prompt:'未选引用',expected:'x',variation:'y'}]}})
  await click('从本班资料备课')
  await click('用 AI 拟稿')
  await click('确认发送并拟稿')
  expect(wrapper.text()).toContain('未能逐项对应')
  expect(wrapper.text()).not.toContain('未选引用')
  post.mockResolvedValueOnce(matches())
  await click('追加到教师追问')
  expect(draft.probes).toContain('本地追问')
})

it.each(['graph', 'materials', 'classes'])('withdraws old choices on a %s change without touching the notebook', async (cause) => {
  const { wrapper, click, draft } = setup()
  post.mockResolvedValueOnce(matches({modelReady:true}))
  await click('从本班资料备课')
  const notify = changes.mock.calls[0][0]
  notify(new Set(['studio']))
  await flushPromises()
  expect(wrapper.text()).toContain(first.quote)
  await click('用 AI 拟稿')
  notify(new Set([cause, 'studio']))
  await flushPromises()
  expect(wrapper.text()).not.toContain(first.quote)
  expect(wrapper.text()).not.toContain('确认发送')
  expect(wrapper.text()).toContain('重新检索')
  expect(post).toHaveBeenCalledOnce()
  post.mockResolvedValueOnce(matches({ matches: [second], suggestedKey: null }))
  await click('重新检索')
  expect(wrapper.text()).toContain(second.quote)
  expect(wrapper.text()).not.toContain(first.quote)
  expect(draft.probes).toBe('原有追问')
  expect(draft.resourceIds).toEqual([12])
})

it('discards a late search after replacement and rejects ambiguous keys on retry', async () => {
  const { wrapper, click } = setup()
  let reply!: (res:ReturnType<typeof matches>) => void
  post.mockImplementationOnce(() => new Promise(done => { reply = done }))
  await click('从本班资料备课')
  changes.mock.calls[0][0](new Set(['materials']))
  expect(post.mock.calls[0][2].signal.aborted).toBe(true)
  reply(matches())
  await flushPromises()
  expect(wrapper.text()).not.toContain(first.quote)
  post.mockResolvedValueOnce(matches({ matches:[first, {...second, key: first.key}] }))
  await click('重新检索')
  expect(wrapper.text()).toContain('无法核对')
  expect(wrapper.find('input').exists()).toBe(false)
})

it('clears stale citations when the server reports a subsequent edition as a business error', async () => {
  const { draft, wrapper, click } = setup()
  post.mockResolvedValueOnce(matches({modelReady:true}))
    .mockRejectedValueOnce(Error('备课范围或资料已变化，请重新检索并核对引文'))
  await click('从本班资料备课')
  await click('用 AI 拟稿')
  await click('确认发送并拟稿')
  expect(wrapper.text()).toContain('刷新本班记录')
  expect(wrapper.text()).not.toContain(first.quote)
  expect(wrapper.text()).not.toContain('追加到教师追问')
  expect(draft.probes).toBe('原有追问')
})

it('does not attach stale data after class or draft changes', async () => {
  const { draft, wrapper, click } = setup()
  let resolve!: (value:ReturnType<typeof matches>)=>void
  post.mockImplementationOnce(() => new Promise(done => { resolve=done }))
  await click('从本班资料备课')
  await wrapper.setProps({api:studio(7,10).grounding})
  expect(post.mock.calls[0][2].signal.aborted).toBe(true)
  resolve(matches())
  await flushPromises()
  expect(wrapper.text()).not.toContain(first.quote)
  post.mockResolvedValueOnce(matches({modelReady:true}))
  await click('从本班资料备课')
  await click('用 AI 拟稿')
  draft.goal = '已改变的目标'
  await flushPromises()
  expect(wrapper.find('.review').exists()).toBe(false)
  expect(post).toHaveBeenCalledTimes(2)
  post.mockResolvedValueOnce(matches())
  await click('从本班资料备课')
  draft.knowledgeNodeIds = [42]
  await flushPromises()
  expect(wrapper.text()).not.toContain(first.quote)
})

it('explains partial coverage and missing material without invented questions', async () => {
  const { wrapper, click } = setup()
  post.mockResolvedValueOnce(matches({matches:[], uncovered:['多键连接'], partial:true}))
  await click('从本班资料备课')
  expect(wrapper.text()).toContain('仅查到部分结果')
  expect(wrapper.text()).toContain('多键连接')
  expect(wrapper.text()).toContain('班级可见范围')
  expect(wrapper.find('article').exists()).toBe(false)
})

it('enforces four sources, class file scope, note length, attachment capacity and the current graph', async () => {
  const { wrapper, draft, click } = setup()
  draft.resourceIds=Array.from({length:50},(_,i)=>i+100)
  draft.probes='问'.repeat(15999)
  draft.goal=''
  post.mockResolvedValueOnce(matches({modelReady:true, matches: Array.from({length:5},(_,i)=>({...first,key:'r'+i}))}))
  await click('从本班资料备课')
  const inputs=wrapper.findAll('input')
  for(const box of inputs.slice(1,4)) await box.setValue(true)
  expect(inputs[4].attributes('disabled')).toBeDefined()
  expect(wrapper.text()).toContain('附件最多 50 份')
  expect(wrapper.text()).toContain('追问超过 16,000 字')
  expect(wrapper.text()).toContain('填写教学目标')
  await wrapper.setProps({files:[]})
  post.mockResolvedValueOnce(matches())
  await click('从本班资料备课')
  expect(wrapper.text()).toContain('刷新本班资料清单')
  await wrapper.setProps({version:4})
  expect(wrapper.get('.entry').attributes('disabled')).toBeDefined()
})
