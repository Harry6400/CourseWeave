import { it, expect } from 'vitest'
import { rehearsal } from './rehearsal'
import { fresh } from '../../src/teaching/studio/lesson'
import sample from './courseSample.json'
function setup() {
  const book = fresh()
  Object.assign(book.draft, { title: '对照', knowledgeNodeIds: [7], graphVersion: 3 })
  book.observations = [
    {
      id: 'one',
      alias: '测试甲',
      topic: '多键连接',
      task: '对照',
      help: 'AI 给出思路',
      facts: '说明键的作用',
      levels: ['已展示'],
      date: '2026-11-15',
    },
  ]
  book.practice.retests = [
    {
      source: 'one',
      due: '2026-11-22',
      date: '2026-11-22',
      variant: '换成订单与门店',
      outcome: '独立需练习',
      evidence: '配错门店',
    },
  ]
  return rehearsal(sample, book)
}
const request = { task: '对照', knowledgeNodeId: 7, revision: 1 }
it('applies evidence to the current class only after save without leaking aliases', () => {
  const demo = setup(),
    draft = demo.read(91)!
  expect(demo.evidence(91, request)?.withAiHelp.needsPractice).toBe(1)
  Object.assign(draft.content.practice.retests[0], { outcome: '独立通过', evidence: '换题独立找出错配' })
  expect(demo.insights(91)?.nodes[0].needsPractice).toBe(1)
  expect(demo.save(91, draft).code).toBe(200)
  expect(demo.insights(91)?.nodes[0]).toMatchObject({ needsPractice: 0, passed: 1 })
  expect(demo.insights(92)?.nodes[0]).toMatchObject({ observed: 0, passed: 0, designs: 0 })
  expect(demo.evidence(91, request)).toBeUndefined()
  const report = demo.evidence(91, { ...request, revision: 2 })
  expect(report?.withAiHelp.passed).toBe(1)
  expect(JSON.stringify(report)).not.toContain('测试甲')
  expect(demo.save(91, draft).code).toBe(409)
  expect(demo.read(93)).toBeUndefined()
})
it('rejects stale graphs and treats missing evidence as unknown', () => {
  const demo = setup(),
    draft = demo.read(91)!
  draft.content.draft.graphVersion = 2
  expect(demo.save(91, draft).code).toBe(409)
  draft.content.draft.graphVersion = 3
  draft.content.practice.retests[0].evidence = ''
  expect(demo.save(91, draft).code).toBe(200)
  expect(demo.evidence(91, { ...request, revision: 2 })?.all).toMatchObject({
    passed: 0,
    needsPractice: 0,
    unverified: 1,
  })
})
