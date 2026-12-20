import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { expect, it, vi } from 'vitest'
import NodeUsage from '../../src/teaching/graph/NodeUsage.vue'
import { citationChoices, usageMatches } from '../../src/teaching/flow/citation'

const get = vi.hoisted(() => vi.fn())
vi.mock('../../src/api/request', () => ({ default: { get } }))
const response = (nodeId: number, title: string) => ({
  data: { courseId: 1, nodeId, graphVersion: 3, partial: false, references: [], designs: [],
    materials: [{ title, id: 9, revision: 1, visibleTo: [{ id: 1, name: '实验班' }],
      confirmed: [{ location: '00:00:00', second: 0, quote: 'left.merge(right)' }] }] }
})

it('rejects a response scoped to another classroom and a class-only response for the course editor', async () => {
  const result = { ...response(7,'错误班级').data, classId: 2 }
  get.mockResolvedValueOnce({data:result})
  const props = { courseId:1, nodeId:7, graphVersion:3, classId:1 }
  const wrapper = mount(NodeUsage, { props, global:{ plugins:[ElementPlus] } })
  try {
    await flushPromises()
    expect(get).toHaveBeenCalledWith('/api/knowledge/v1/nodes/7/usage',
      expect.objectContaining({params:{courseId:1,graphVersion:3,classId:1}}))
    expect(wrapper.get('[role="alert"]').text()).toContain('刷新图谱')
    expect(wrapper.text()).not.toContain('错误班级')
    expect(usageMatches(result, {courseId:1,graphVersion:3}, 7)).toBe(false)
    expect(citationChoices(result, props)).toEqual([])
  } finally { wrapper.unmount() }
})

it('uses the per-file truncation flag even when another part of the report is incomplete', () => {
  const data = response(7, '四条引文').data
  const file = data.materials[0]
  file.confirmed = [1,2,3,4].map(n => ({...file.confirmed[0],fragmentNumber:n}))
  const scope = {courseId:1,classId:1,graphVersion:3}
  for (const moreConfirmed of [true, false, undefined]) {
    const choices = citationChoices({...data, partial:true, materials:[{...file,moreConfirmed}]}, scope)
    expect(choices).toHaveLength(4)
    expect(choices.filter(item => item.more)).toHaveLength(moreConfirmed === false ? 0 : 1)
  }
})

it('discards stale responses, preserves second zero and retries failures', async () => {
  let finish!: (payload: unknown) => void
  get.mockImplementationOnce(() => new Promise(resolve => { finish = resolve }))
    .mockResolvedValueOnce(response(8,'新节点资料'))
    .mockRejectedValueOnce(new Error('加载失败'))
    .mockResolvedValueOnce(response(9,'重新加载的资料'))
  const wrapper = mount(NodeUsage, { props:{ courseId:1, nodeId:7, graphVersion:3 }, global:{ plugins:[ElementPlus] } })
  try {
    await wrapper.setProps({ nodeId:8 })
    await flushPromises()
    expect(get).toHaveBeenCalledWith('/api/knowledge/v1/nodes/8/usage',
      expect.objectContaining({params:{courseId:1,graphVersion:3}}))
    finish(response(7,'旧节点资料'))
    await flushPromises()
    expect(wrapper.text()).toContain('新节点资料')
    expect(wrapper.text()).toContain('0 秒')
    expect(wrapper.text()).not.toContain('旧节点资料')
    await wrapper.setProps({ nodeId:9 })
    await flushPromises()
    expect(wrapper.text()).not.toContain('新节点资料')
    await wrapper.get('[role="alert"] button').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('重新加载的资料')
  } finally { wrapper.unmount() }
})
