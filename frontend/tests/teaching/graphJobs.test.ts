import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import ElementPlus from 'element-plus'
import GraphImportDialog from '../../src/teaching/components/GraphImportDialog.vue'
import type { GraphJob } from '../../src/teaching/api/graphJobs'
import type { GraphPreview } from '../../src/teaching/api/knowledge'

const api = vi.hoisted(() => ({ post: vi.fn(), get: vi.fn(), delete: vi.fn() }))
vi.mock('../../src/api/request', () => ({ default: api }))
const base = '/api/ai/knowledge-graph-draft/jobs'
const ready: GraphJob = {
  id: 'test-job',
  phase: 'READY',
  completed: 0,
  total: 2,
  characters: 27540,
  expiresAt: '',
  graphVersion: 3,
}
const running: GraphJob = { ...ready, phase: 'RUNNING', completed: 1 }
const preview: GraphPreview = {
  id: 'draft',
  graphVersion: 3,
  expiresAt: '',
  reused: [],
  existingEdgeIndexes: [],
  draft: {
    nodes: [
      {
        name: '多键连接',
        code: 'A',
        level: 0,
        description: '按两键连接。',
        difficulty: '基础',
        location: '第 4 页',
        quote: '同时匹配线路和日期。',
      },
    ],
    edges: [],
  },
}
const complete = { ...running, phase: 'COMPLETE', completed: 2, preview }
const render = () => {
  const screen = mount(GraphImportDialog, {
    props: { modelValue: true, courseId: 91, guidance: '区分连接方式' },
    global: {
      plugins: [ElementPlus],
      stubs: {
        ElDialog: { template: '<div><slot/><slot name="footer"/></div>' },
        GraphPreviewReview: { props: ['preview'], template: '<div>{{preview.draft.nodes[0].name}}</div>' },
      },
    },
  })
  const button = (label: string) => {
    const target = screen.findAll('button').find((b) => b.text().includes(label))
    expect(target, label).toBeDefined()
    return target!
  }
  const click = async (label: string) => {
    await button(label).trigger('click')
    await flushPromises()
  }
  const example = async () => {
    await click('粘贴内容')
    await click('试用双表案例')
  }
  return { screen, button, click, example }
}
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
  vi.resetAllMocks()
  api.get.mockResolvedValue({ data: null })
})
afterEach(() => {
  vi.useRealTimers()
})

it('keeps local extraction independent of the model service and selects only new candidates', async () => {
  const { screen, click, example } = render()
  try {
    expect(screen.get('input[type=file]').attributes('accept')).toContain('.ipynb')
    await example()
    const localReview = { units: 7, matchedUnits: 5, excluded: 1, matches: [], links: [] }
    api.post.mockResolvedValueOnce({ data: { ...preview, localReview } })
    await click('生成预览')
    expect(api.get).not.toHaveBeenCalled()
    expect(api.post.mock.calls[0][0]).toBe('/api/ai/knowledge-graph-draft/local')
    const body = api.post.mock.calls[0][1] as FormData
    expect(body.get('courseId')).toBe('91')
    expect((body.get('file') as File).name).toBe('粘贴内容.py')
    expect(body.has('guidance')).toBe(false)
    expect(screen.text()).toContain('已跳过 1 处')
    expect(screen.text()).toContain('新增 1 个知识点')
    await click('确认导入')
    expect(api.post.mock.calls[1].slice(0, 2)).toEqual([
      '/api/ai/knowledge-graph-draft/draft/confirm-selection',
      { nodeCodes: ['A'], edgeIndexes: [] },
    ])
    expect(screen.emitted('confirmed')).toHaveLength(1)
  } finally {
    screen.unmount()
  }
})

it('separates preflight, explicit approval and polling, freezing the exact teaching focus at preflight', async () => {
  api.post.mockResolvedValueOnce({ data: ready }).mockResolvedValueOnce({ data: running })
  const { screen, button, click, example } = render()
  try {
    await click('AI 构图')
    expect(screen.get('input[type=file]').attributes('accept')).not.toContain('.ipynb')
    await example()
    await click('预检材料')
    expect(api.post.mock.calls[0][0]).toBe(base)
    expect(api.post.mock.calls[0][1].get('guidance')).toBe('区分连接方式')
    expect(button('确认发送并构图').attributes('disabled')).toBeDefined()
    expect(screen.text()).toContain('尚未请求模型')
    await screen.setProps({ guidance: '别的主题' })
    expect(screen.text()).toContain('区分连接方式')
    await vi.advanceTimersByTimeAsync(4500)
    expect(api.post).toHaveBeenCalledOnce()
    await screen.get('input[type=checkbox]').setValue(true)
    await click('确认发送并构图')
    expect(api.post.mock.calls[1]).toEqual([
      base + '/test-job/start',
      null,
      expect.objectContaining({ params: { courseId: 91, approvedBatches: 2 } }),
    ])
    expect(screen.get('progress').attributes('value')).toBe('1')
    api.get.mockResolvedValueOnce({ data: complete })
    await vi.advanceTimersByTimeAsync(1600)
    expect(screen.text()).toContain('多键连接')
    await vi.advanceTimersByTimeAsync(4000)
    expect(api.get).toHaveBeenCalledTimes(2)
    expect(api.post).toHaveBeenCalledTimes(2)
    expect(screen.emitted('confirmed')).toBeUndefined()
  } finally {
    screen.unmount()
  }
})

it('resumes an existing preview without uploading a file or starting another job', async () => {
  api.get.mockResolvedValueOnce({ data: complete })
  const { screen, click } = render()
  try {
    await click('AI 构图')
    expect(screen.text()).toContain('新增 1 个知识点')
    await click('确认导入')
    expect(api.post).toHaveBeenCalledOnce()
    expect(api.post.mock.calls[0][0]).toContain('draft/confirm-selection')
    expect(screen.emitted('confirmed')).toHaveLength(1)
  } finally {
    screen.unmount()
  }
})

it('stops polling when cancelled and ignores in-flight completion for the abandoned task', async () => {
  let finish!: (data: unknown) => void
  api.get.mockResolvedValueOnce({ data: running }).mockImplementationOnce(
    () =>
      new Promise((resolve) => {
        finish = resolve
      }),
  )
  api.delete.mockResolvedValueOnce({ data: { ...running, phase: 'CANCELLED' } })
  const { screen, click } = render()
  try {
    await click('AI 构图')
    await vi.advanceTimersByTimeAsync(1500)
    const active = api.get.mock.calls[1][1].signal as AbortSignal
    await click('停止后续批次')
    expect(active.aborted).toBe(true)
    expect(api.delete.mock.calls[0][0]).toBe(base + '/test-job')
    finish({ data: complete })
    await vi.advanceTimersByTimeAsync(5000)
    expect(api.get).toHaveBeenCalledTimes(2)
    expect(screen.findAll('button').map((item) => item.text())).not.toContain('确认导入')
    expect(screen.text()).toContain('生成预览')
  } finally {
    screen.unmount()
  }
})

it('recovers a lost start response by reading status, never by resending material', async () => {
  api.post.mockResolvedValueOnce({ data: ready }).mockRejectedValueOnce(new Error('response lost'))
  const { screen, click, example } = render()
  try {
    await click('AI 构图')
    await example()
    await click('预检材料')
    await screen.get('input[type=checkbox]').setValue(true)
    await click('确认发送并构图')
    expect(screen.text()).toContain('不会自动重新发送')
    await vi.advanceTimersByTimeAsync(5000)
    expect(api.post).toHaveBeenCalledTimes(2)
    api.get.mockResolvedValueOnce({ data: running })
    await click('刷新进度')
    expect(screen.text()).toContain('后台继续')
    await screen.setProps({ modelValue: false })
    await vi.advanceTimersByTimeAsync(4500)
    expect(api.get).toHaveBeenCalledTimes(2)
    expect(api.delete).not.toHaveBeenCalled()
    expect(api.post).toHaveBeenCalledTimes(2)
  } finally {
    screen.unmount()
  }
})

it('rejects a preview from a different version, without offering a write', async () => {
  api.get.mockResolvedValueOnce({ data: { ...complete, graphVersion: 4 } })
  const { screen, click } = render()
  try {
    await click('AI 构图')
    expect(screen.text()).toContain('图谱版本不符')
    expect(screen.findAll('button').map((item) => item.text())).not.toContain('确认导入')
    expect(api.post).not.toHaveBeenCalled()
  } finally {
    screen.unmount()
  }
})
