// Run with Node 22.22+ from frontend. Measures local lookup only, excluding Vue rendering and network.
import { performance } from 'node:perf_hooks'
import { directory } from '../../src/teaching/navigation/catalog.ts'
import { makeIndex } from '../../src/teaching/navigation/search.ts'

const tasks = directory({ classId: 2, courseId: 1 })
for (const size of [127, 4000]) {
  const entries = [...tasks, ...Array.from({ length: size }, (_, i) => ({
    id: String(i), name: '样例知识点' + i + ' 程序设计与课程分析',
    place: '知识图谱', terms: 'PY' + i, to: { path: '/teacher/knowledge-graph' },
  }))]
  const started = performance.now()
  const find = makeIndex(entries)
  const setup = performance.now() - started
  const queries = ['导花名册', '课程目绿', '数据', '程序设计', 'PY' + (size - 1), '样例', '试讲', '不存在的入口']
  const times = []
  for (let i = 0; i < 440; i++) {
    const start = performance.now()
    const results = find(queries[i % queries.length])
    const elapsed = performance.now() - start
    if (results.length > 8) throw new Error('Too many rendered results')
    if (i >= 40) times.push(elapsed)
  }
  times.sort((a, b) => a - b)
  console.log({ size, tasks: tasks.length, samples: times.length, setupMs: setup.toFixed(2),
    medianMs: times[199].toFixed(2), p95Ms: times[379].toFixed(2), maxMs: times.at(-1).toFixed(2) })
}
