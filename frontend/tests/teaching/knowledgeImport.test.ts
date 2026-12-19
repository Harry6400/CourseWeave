import { beforeEach, expect, it, vi } from 'vitest'
import { generateKnowledgeGraphDraft, confirmKnowledgeGraph } from '../../src/teaching/api/knowledge'
import { generateCourseCatalogDraft } from '../../src/teaching/api/courses'

const post = vi.hoisted(() => vi.fn())
vi.mock('../../src/api/request', () => ({ default: { post } }))
beforeEach(() => post.mockReset())

it.each([
  ['knowledge-graph-draft', generateKnowledgeGraphDraft],
  ['course-catalog-draft', generateCourseCatalogDraft],
] as const)('sends course and material together for %s', async (path, generate) => {
  const source = new File(['Python'], 'course.md')
  await generate(12, source)
  expect(post).toHaveBeenCalledOnce()
  const [url, body, config] = post.mock.calls[0]
  expect(url).toBe('/api/ai/' + path)
  expect(body.get('file')).toBe(source)
  expect(body.get('courseId')).toBe('12')
  expect(config.timeout).toBeGreaterThan(180000)
})

it('confirms by preview identifier without resending mutable graph data', async () => {
  await confirmKnowledgeGraph('preview-1', 12)
  expect(post).toHaveBeenCalledWith('/api/ai/knowledge-graph-draft/preview-1/confirm', null,
    expect.objectContaining({ params: { courseId: 12 } }))
})

it('opts into append explicitly and sends only selected preview codes on confirmation', async () => {
  await generateKnowledgeGraphDraft(8, new File(['merge'], 'lesson.md'), true)
  expect(post.mock.calls[0][1].get('append')).toBe('true')
  await confirmKnowledgeGraph('preview/2', 8, ['C-2'])
  expect(post).toHaveBeenLastCalledWith('/api/ai/knowledge-graph-draft/preview%2F2/confirm',
    { nodeCodes: ['C-2'] }, expect.objectContaining({ params: { courseId: 8 } }))
})
