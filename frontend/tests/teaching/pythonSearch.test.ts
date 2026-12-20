import { it, expect } from 'vitest'
import { graphSearch } from '../../src/teaching/graph/pythonSearch'
import { code, indexGraph } from '../../src/teaching/graph/topology'
import { example } from './graphExample'
import course from './courseSample.json'

const items = example.nodes.map((n) =>
  n.id === 6 ? { ...n, sourceQuote: '阅读 pd.merge 前要核对空值。', sourceLocation: '第4页' } : n,
)
const index = indexGraph(items, example.edges, [{ id: 2, title: '数据分析' }])
const lookup = graphSearch(index, code)
it('finds the two AI units and technical terms only when the course includes them', () => {
  const search = graphSearch(indexGraph(course.nodes, course.edges, []), code)
  for (const [term, id] of [['knn', 'AI05'], ['embedding', 'AI10'], ['RAG', 'AI14'], ['LLM', 'PU14']]) {
    expect(search(term).hits[0].node.nodeCode).toBe(id)
    expect(lookup(term).hits).toHaveLength(0)
  }
  expect(search('人工智能').hits.map(h => h.node.nodeCode)).toEqual(['PU13', 'PU14'])
})
it('ranks names and codes first, preserves multi-word AND and distinguishes a quote from an alias', () => {
  expect(lookup('ｐｙ０７').hits.map((r) => r.node.id)).toEqual([7])
  expect(lookup('pd.merge').hits.map((r) => [r.node.id, r.hint])).toEqual([
    [6, '原文 · 第4页'],
    [7, '课程术语 · merge'],
  ])
  expect(lookup('数据分析 pandas.DataFrame.merge()').hits.map((r) => r.node.id)).toEqual([7])
  expect(lookup('第4页 空值').hits[0].node.id).toBe(6)
  expect(lookup('PY07 错配 数据分析').hits.map((r) => r.node.id)).toEqual([7])
  expect(lookup('read_csv groupby').hits).toHaveLength(0)
})
it('keeps troubleshooting hints separate from diagnoses and never auto-selects a guessed spelling', () => {
  expect(lookup('KeyError').hits.map((r) => r.node.id)).toEqual([2, 4, 7])
  expect(lookup('KeyError').hits.every((r) => r.hint.startsWith('排查线索'))).toBe(true)
  expect(lookup('pd.gruopby()')).toEqual({ hits: [], alternatives: ['groupby'] })
  expect(lookup('readcsv').alternatives).toContain('read_csv')
  expect(lookup('a.*').hits).toEqual([])
  expect(lookup('df').alternatives).toHaveLength(0)
  expect(graphSearch(indexGraph([], [], []), code)('gruopby').alternatives).toHaveLength(0)
})
