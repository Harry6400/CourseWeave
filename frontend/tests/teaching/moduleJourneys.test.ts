import { afterEach, expect, it } from 'vitest'
import { nextTick, reactive } from 'vue'
import { enableAutoUnmount, mount, RouterLinkStub } from '@vue/test-utils'
import sample from './courseSample.json'
import { indexGraph } from '../../src/teaching/graph/topology'
import { chapters } from '../../src/teaching/brain/topics'
import TopicLaunch from '../../src/teaching/workbench/TopicLaunch.vue'
import RadarView from '../../src/teaching/brain/RadarView.vue'
import CourseAsk from '../../src/teaching/brain/ask/CourseAsk.vue'
import { durations, oneLessonStarts, schedule } from '../../src/teaching/brain/planner/schedule'
import { pickedExamples } from '../../src/teaching/studio/design/lessonExamples'
import { lessonRoutes } from '../../src/teaching/studio/design/walkthrough'
import { emptyDraft } from '../../src/teaching/studio/lesson'
import LessonWalkthrough from '../../src/teaching/studio/design/LessonWalkthrough.vue'
import TopicShelf from '../../src/teaching/resource/TopicShelf.vue'
import { materialCoverage, type TaggedMaterial } from '../../src/teaching/resource/materialPath'

enableAutoUnmount(afterEach)
const global = { stubs: { RouterLink: RouterLinkStub, ElIcon: true } }
const { courseId, nodes, edges, graphVersion } = sample
const index = indexGraph(nodes, edges, [])
const rag = nodes.find(n => n.nodeCode === 'AI14')!
const card = pickedExamples(nodes, [rag.id])[0]
const report = {
  courseId, classId: 3, graphVersion, revision: 4,
  partialMaterials: false, partialNotebook: false, nodes: [],
}

it('projects the same units from overview parents and graph edges, retaining ungrouped additions', async () => {
  const loose = { ...rag, id: 900, nodeName: '新知识点', parentId: undefined }
  const overview = indexGraph([...nodes, loose], edges.filter(e => e.relationType === 'PREREQUISITE'), [])
  const full = chapters(index)
  const groups = chapters(overview)
  expect(full.groups).toHaveLength(14)
  expect(groups.groups).toEqual(full.groups)
  expect(groups.byPoint.get(rag.id)?.number).toBe('14')
  expect(groups.ungrouped).toEqual([loose])
  const page = mount(TopicLaunch, { global, props: { index: overview, topic: rag, report } })
  expect(page.findAllComponents(RouterLinkStub).map(l => l.props('to'))).toEqual(
    ['radar', 'ask', 'planner'].map(p => ({
      path: '/teacher/' + p, query: { courseId, classId: 3, nodeId: rag.id, v: graphVersion },
    })),
  )
  await page.get('[aria-label="工作台选择单元"]').setValue('')
  expect(page.emitted('select')).toEqual([[loose.id]])
})

it('filters follow-up rows without changing the active lesson target or guessing missing coverage', async () => {
  const page = mount(RadarView, {
    global, props: { index, graph: { index, courseId, version: graphVersion }, rooms: [], notebookChange: 0,
      report: { ...report, partialNotebook: true }, initialNode: rag.id },
  })
  const unit = page.findAll('.tiles button').find(b => b.text().includes('大模型与检索问答'))!
  await unit.trigger('click')
  expect(page.get('.matrix h2').text()).toContain('8 / 8')
  expect(page.get('.advice h2').text()).toContain(rag.nodeName)
  await page.get('[aria-label="覆盖依据"] button:nth-child(2)').trigger('click')
  expect(unit.text()).toContain('待核对')
  expect(unit.findAll('.unknown')).toHaveLength(8)
  await unit.trigger('click')
  expect(page.get('.advice h2').text()).toContain(rag.nodeName)
  expect(page.get('.matrix h2').text()).toContain('126 / 126')
})

it('opens a chosen example, checks predictions locally and clears the previous answer on change', async () => {
  const page = mount(CourseAsk, { global, props: { index, report } })
  const picker = page.get('[aria-label="选择 Python 课堂例题"]')
  await picker.setValue(String(rag.id))
  expect(page.get('.worked details').attributes('open')).toBeDefined()
  expect(page.find('samp').exists()).toBe(false)
  await page.get('textarea').setValue(card.result)
  await page.get('.reveal').trigger('click')
  expect(page.text()).toContain('预测文本与示例一致')
  expect(page.get('samp').text()).toBe(card.result.trim())
  await picker.setValue(String(nodes[0].id))
  expect((page.get('textarea').element as HTMLTextAreaElement).value).toBe('')
  expect(page.find('samp').exists()).toBe(false)
})

it('offers only starts that the real scheduler can fit with practice and discloses skipped topics', () => {
  for (const budget of durations) {
    const full = schedule(index, report, budget, rag.id)
    const offers = oneLessonStarts(index, full.lessons.flatMap(l => l.steps), rag.id, budget)
    expect(offers.length).toBeGreaterThan(0)
    for (const offer of offers) {
      const plan = schedule(index, report, budget, rag.id, offer.id)
      expect(plan.lessons).toHaveLength(1)
      expect(plan.lessons[0].spare).toBe(budget - offer.minutes)
      expect(plan.lessons[0].spare).toBeGreaterThanOrEqual(3)
      expect(plan.order).toHaveLength(offer.count)
      expect(plan.order.at(-1)).toBe(rag.id)
      expect(plan.omitted.map(n => n.id)).toEqual(full.order.filter(id => !plan.order.includes(id)))
    }
  }
})

it('keeps the same final verification across both teaching routes for all three durations', () => {
  for (const budget of [15, 30, 45] as const) {
    const paths = lessonRoutes(card, budget)
    expect(paths[0].steps[0].name).not.toBe(paths[1].steps[0].name)
    expect(paths[0].steps[2]).toEqual(paths[1].steps[2])
    for (const path of paths) {
      expect(path.steps.map(s => s.from)).toEqual([0, path.steps[0].to, path.steps[1].to])
      expect(path.steps[2].to).toBe(budget)
      expect(path.text).toContain(card.transfer)
    }
  }
})

it('previews a stale lesson without editing and appends a current linked route only once', async () => {
  const draft = reactive({ ...emptyDraft(), graphVersion, knowledgeNodeIds: [rag.id], statement: '原始题面' })
  const page = mount(LessonWalkthrough, { global, props: { draft, nodes, version: graphVersion + 1, locked: false } })
  await page.get('.heading').trigger('click')
  await page.get('.apply').trigger('click')
  expect(page.emitted('append')).toBeUndefined()
  expect(page.emitted('locate')).toHaveLength(1)
  expect(page.get('footer').text()).not.toContain('试讲')
  await page.setProps({ version: graphVersion })
  await page.get('footer button:not(.apply)').trigger('click')
  expect(page.emitted('rehearse')).toEqual([[rag.nodeName]])
  await page.get('[aria-label="预演时长"]').setValue('30')
  await page.get('.modes button:nth-child(2)').trigger('click')
  await page.get('.apply').trigger('click')
  const text = lessonRoutes(card, 30)[1].text
  expect(page.emitted('append')).toEqual([[text]])
  expect(draft.statement).toBe('原始题面')
  draft.probes = text
  await nextTick()
  expect(page.get('.apply').attributes('disabled')).toBeDefined()
  await page.setProps({ draft: { ...emptyDraft(), graphVersion } })
  expect(page.text()).toContain('例题未关联到草稿')
  expect(page.get('.modes button:first-child').attributes('aria-pressed')).toBe('true')
})

it('prioritises the selected resource gap and hides upload when the evidence or class is incomplete', async () => {
  const material: TaggedMaterial = {
    id: 8, classId: courseId, title: '示例', knowledgeIds: [rag.id], status: 'published', scope: [4],
  }
  const coverage = materialCoverage(index, [material, { ...material, id: 9, status: 'draft', scope: [3] }], [3])
  const page = mount(TopicShelf, {
    props: { graph: index, coverage, selected: rag.id, scoped: true, scope: '演示班', partial: false },
  })
  await page.get('footer button').trigger('click')
  expect(page.emitted('upload')).toEqual([[rag.id]])
  await page.setProps({ partial: true })
  expect(page.find('footer button').exists()).toBe(false)
  await page.setProps({ partial: false, scoped: false, coverage: materialCoverage(index, [material], [3, 4]) })
  expect(page.get('.found').text()).toContain(rag.nodeName)
  expect(page.find('footer button').exists()).toBe(false)
})
