import { expect, it } from 'vitest'
import { catalogOf, compareMaterials, lessonDesign, readLessons, weekOf } from '../../src/teaching/planning'
import type { TeachingClass } from '../../src/teaching/api/classes'
import type { KnowledgeNodeRecord } from '../../src/teaching/api/knowledge'
import type { CourseResource } from '../../src/teaching/api/resources'

const anchor = { id: 7, courseId: 7, courseInfo: { catalogNodes: [
  { id: 101, title: '第 1 章', knowledgeNodeIds: [11, 11, 13] },
  { id: 102, parentId: 101, title: '第 1 节' },
  { id: 103, title: '第 2 章' },
] } } as TeachingClass
const classes = [anchor, { id: 8, courseId: 7 }, { id: 9, courseId: 9 }] as TeachingClass[]
const points = [
  { id: 11, status: 'CONFIRMED', courseId: 7 },
  { id: 12, status: 'CONFIRMED', courseId: 7, catalogNodeId: 102 },
  { id: 13, status: 'DRAFT', courseId: 7 },
  { id: 14, status: 'CONFIRMED', courseId: 9, catalogNodeId: 102 },
] as KnowledgeNodeRecord[]

it('keeps course, chapter and target class boundaries and counts explicit links once', () => {
  const files = [
    { id: 1, classId: 7, catalogNodeId: 103, knowledgeNodeIdsJson: '[11]' },
    { id: 2, classId: 8, knowledgeNodeIdsJson: '[12]' },
    { id: 3, classId: 8, knowledgeNodeIdsJson: 'broken' },
  ] as CourseResource[]
  const [ch, sub, empty] = compareMaterials(anchor, classes, points, files, [])
  expect(ch?.cells.map(c => c.id)).toEqual([7, 8])
  expect(ch?.cells[0]?.rows).toHaveLength(1)
  expect(ch?.cells[0]?.missing).toHaveLength(0)
  expect(ch?.cells[1]?.missing.map(p => p.id)).toEqual([11])
  expect(ch?.cells[1]?.unknown).toBe(1)
  expect(sub?.cells[0]?.missing.map(p => p.id)).toEqual([12])
  expect(sub?.cells[1]?.missing).toHaveLength(0)
  expect(empty?.cells[0]?.rows).toHaveLength(0)
})

it('uses local calendar dates across a week that spans two years', () => {
  expect(weekOf('2027-01-03')).toEqual(['2026-12-28','2026-12-29','2026-12-30','2026-12-31','2027-01-01','2027-01-02','2027-01-03'])
})

it('ignores broken schedule entries and keeps teachers separate', () => {
  const lesson = { classId: 7, chapterId: 101, time: '08:30', room: 'B102', date: '2026-12-19' }
  localStorage.setItem('a', JSON.stringify([lesson, null, { ...lesson, time: '24:00' },
    { ...lesson, date: '2026-02-30' }, { ...lesson, classId: -1 }, { ...lesson, chapterId: 0 }]))
  localStorage.setItem('b', 'broken')
  expect(readLessons('a')).toEqual([lesson])
  expect(readLessons('b')).toEqual([])
})

it('resolves versioned audiences inside each chapter without counting drafts or other classes', () => {
  const rooms = classes.map(room => ({ ...room, status: 'OPEN' }))
  const files = [1,2,3].map(id => ({ id, classId: 7, knowledgeNodeIdsJson: '[11,12]' })) as CourseResource[]
  const versions = ['DRAFT', ',8,', '*'].map((audience, i) => ({ id: i+1, audience, version: 1, revision: 1 }))
  const matrix = compareMaterials(anchor, rooms, points, files, versions)
  for (const chapter of matrix.slice(0, 2)) {
    expect(chapter.cells.map(c => c.rows[0]?.files.map(f => f.id))).toEqual([[3], [2,3]])
  }
  const archived = rooms.map(c => ({ ...c, status: 'ARCHIVED' }))
  const cell = compareMaterials(anchor, archived, points, files, versions)[0]?.cells[0]
  expect(cell?.rows[0]?.files).toEqual([])
  expect(cell?.archived).toBe(true)
  expect(matrix[0]?.cells[0]?.archived).toBe(false)
})

it('keeps the correct destination for ordinary courses without passing those rooms to Python-only tools', async () => {
  const { directory } = await import('../../src/teaching/navigation/catalog')
  const items = directory({ ordinary: true, courseId: 7, classId: 8 })
  const link = (id: string) => items.find(item => item.id === id)?.to
  expect(link('coverage')).toEqual({ path: '/teacher/compare', query: { courseId: 7, classId: 8 } })
  expect(link('graph')?.query).toEqual({ courseId: 7, lessonClass: 8 })
  expect(link('upload')?.query).toEqual({ courseId: 7, classId: 8, action: 'upload' })
  expect(link('planner')).toBeUndefined()
})

it('offers the studio only a complete, current set of chapter topics for review', () => {
  expect(lessonDesign(7, 8, 4, [9, 2])).toEqual({
    path: '/teacher/studio', query: { map: 7, classId: 8, v: 4, topics: '9,2' },
  })
  for (const ids of [[], [1, 1], [-1], [0], Array.from({ length: 101 }, (_, i) => i + 1)]) {
    expect(lessonDesign(7, 8, 4, ids)).toBeUndefined()
  }
  expect(lessonDesign(7, 8, NaN, [1])).toBeUndefined()
})

it('omits only redundant editor-generated numbers from schedule and comparison labels', () => {
  const nodes = [
    { id: 1, code: '3', title: '第3章 表连接' },
    { id: 2, code: '3.12', parentId: 1, title: '3.12 第十二节 复合键' },
    { id: 3, code: '4', title: '第4章' },
    { id: 4, code: '5', title: '第2章 复习题' },
    { id: 5, code: '3.2', parentId: 1, title: '3.2 版本更新' },
  ]
  const course = { ...anchor, courseInfo: { catalogNodes: nodes } } as TeachingClass
  expect(catalogOf(course).map(c => c.title)).toEqual(['表连接', '复合键', '第4章', '第2章 复习题', '3.2 版本更新'])
  expect(nodes[0].title).toBe('第3章 表连接')
})

it('shows an imported number only once beside its code without changing standalone headings', () => {
  const nodes = [
    { id: 1, code: '1', title: '第1章 多表合并' },
    { id: 2, parentId: 1, code: '1.2', title: '1.2 内连接与左连接' },
    { id: 3, parentId: 1, code: '1.3', title: '1.3　分组计数' },
    { id: 4, parentId: 1, code: '1.4', title: '1.40 版本更新' },
    { id: 5, parentId: 1, code: '1.5', title: '1.5' },
  ]
  const course = { ...anchor, courseInfo: { catalogNodes: nodes } } as TeachingClass
  const rows = compareMaterials(course, classes, points, [], [])
  expect(rows.map(c => c.titleBesideCode)).toEqual(['多表合并','内连接与左连接','分组计数','1.40 版本更新','1.5'])
  expect(rows[1]?.title).toBe('1.2 内连接与左连接')
  expect(nodes[1].title).toBe('1.2 内连接与左连接')
})

it('keeps the active chapter in feature search without putting a chapter into unrelated tools', async () => {
  const { directory } = await import('../../src/teaching/navigation/catalog')
  const items = directory({ courseId: 7, classId: 8, catalogNodeId: 106 })
  const link = (id: string) => items.find(item => item.id === id)?.to
  expect(link('coverage')?.query).toEqual({ courseId: 7, classId: 8, catalogNodeId: 106 })
  expect(link('catalog')?.query).toEqual({ classId: 8, catalogNodeId: 106 })
  expect(link('students')?.query).toEqual({ classId: 8 })
})
