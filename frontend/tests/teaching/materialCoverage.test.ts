import { describe, expect, it, vi } from 'vitest'
import { linkedIds, materialCoverage, reusableFiles } from '../../src/teaching/materialCoverage'
import { getAllResources } from '../../src/teaching/api/resources'
import request from '../../src/api/request'
vi.mock('../../src/api/request', () => ({ default: { get: vi.fn() } }))

describe('按班核对资料', () => {
  it('课程首班存储的草稿和其他班版本不计作首班材料，也不通过旧接口复制', () => {
    const classes = [{ id: 2, className: '一班' }, { id: 5, className: '二班' }]
    const points = [{ id: 8, nodeName: '合并' }]
    const files = [1, 2, 3].map(id => ({ id, classId: 2, resourceType: 'PDF',
      fileUrl: '/uploads/' + id, updatedAt: '2026-01-02', knowledgeNodeIdsJson: '[8]' } as import('../../src/teaching/api/resources').CourseResource))
    const editions = ['DRAFT', ',5,', '*'].map((audience, i) => ({ id: i + 1, version: 1, revision: 1, audience }))
    const result = materialCoverage(classes, points, files, editions)
    expect(result.map(group => group.rows[0]?.files.map(f => f.id))).toEqual([[3], [2, 3]])
    expect(reusableFiles(files, 5, 8, editions)).toEqual([])
  })
  it('按 ID 匹配，区分同名、未关联和无法读取', () => {
    const classes = [{ id: 2, className: '一班' }, { id: 5, className: '二班' }]
    const points = [{ id: 1, nodeName: '合并' }, { id: 2, nodeName: '合并' }]
    const data = materialCoverage(classes, points, [
      { id: 9, classId: 2, knowledgeNodeIdsJson: '[1,1]', resourceTitle: '示例' },
      { id: 10, classId: 5, knowledgeNodeIdsJson: 'bad', resourceTitle: '合并' },
    ])
    expect(data[0]?.missing).toEqual([points[1]])
    expect(data[1]?.unknown).toBe(1)
    expect(data[1]?.missing).toHaveLength(2)
    expect(linkedIds('["12",12]')).toEqual([12])
    expect(linkedIds('[null]')).toBeNull()
    expect(linkedIds('[true]')).toBeNull()
    expect(linkedIds('[[1]]')).toBeNull()
  })
  it('复用仅显示同课程集合中未加入本班、且明确关联该点的文件', () => {
    const file = { id: 1, classId: 1, fileUrl: '/uploads/a.pdf', resourceType: 'PDF', updatedAt: '2026-01-02', knowledgeNodeIdsJson: '[8]' } as import('../../src/teaching/api/resources').CourseResource
    const list = [file, { ...file, id: 2, fileUrl: 'https://example.org/', resourceType: 'LINK' }]
    expect(reusableFiles(list, 2, 8)).toEqual([file])
    expect(reusableFiles(list, 2, 9)).toEqual([])
    expect(reusableFiles([...list, { ...file, id: 3, classId: 2 }], 2, 8)).toEqual([])
  })
  it('全量读取不漏后页，遇到重复页明确失败', async () => {
    const get = vi.mocked(request.get)
    const page = (id: number) => ({ data: { total: 2, records: [{ id }] } })
    get.mockResolvedValueOnce(page(2)).mockResolvedValueOnce(page(1))
    expect(await getAllResources({ courseId: 7 })).toEqual([{ id: 2 }, { id: 1 }])
    expect(get).toHaveBeenLastCalledWith('/api/resources', { params: { courseId: 7, page: 2, pageSize: 200 } })
    get.mockResolvedValue(page(2))
    await expect(getAllResources()).rejects.toThrow('资源列表已变化')
  })
})
