import { COURSE_NAME } from '../../src/teaching/course'

function section(id: number, code: string, title: string, parentId: number | null = null, published = true) {
  return { id, code, title, parentId, published, nodeType: parentId ? '节' : '章', resources: [], knowledgePoints: [] }
}
const info = {
  courseName: COURSE_NAME,
  courseCode: 'PY-102',
  department: '计算机学院',
  credit: '3',
  hours: '48',
  teacher: '示例教师',
  examType: '考查',
  textbook: 'Python 数据分析实训讲义',
  courseDescription: '从行程、告警和门店数据出发，学习选择连接键、核对来源、设计边界测试和解释数据。',
  catalogNodes: [
    section(1, '1', 'Python 基础'),
    section(3, '1.1', '变量与数据类型', 1),
    section(4, '1.2', '列表、字典与循环', 1),
    section(2, '2', '数据处理与分析'),
    section(5, '2.1', '读取文件与检查缺失值', 2),
    section(6, '2.2', '多键连接与行对核验', 2),
    section(7, '2.3', '分组聚合与可视化', 2, false),
    section(8, '3', '综合实验与独立复测', null, false),
  ],
}

export const room = {
  id: 91, teacherId: 900, teacherName: '示例教师', className: 'Python 实训二班', semester: '2026 秋季学期',
  startDate: '2026-09-01', endDate: '2027-01-15', inviteCode: 'DEMO02', status: 'OPEN', studentCount: 32,
  courseInfo: info, courseInfoJson: JSON.stringify(info), createdAt: '2026-09-01T08:00:00',
}
export const third = { ...room, id: 92, className: 'Python 实训三班', inviteCode: 'DEMO03', studentCount: 28 }
const rooms = [room, third]

const people = Array.from({ length: room.studentCount + third.studentCount }, (_, i) => {
  const group = i < room.studentCount ? room : third
  const id = i + 1
  const alias = String(id).padStart(2, '0')
  return {
    id, boundUserId: id, status: 'ACTIVE', className: group.className, classId: group.id,
    studentNo: 'DEMO' + alias, name: '学员 ' + alias, email: 'student' + id + '@example.invalid',
    school: '示范大学', college: info.department, major: i % 3 ? '数据科学' : '软件工程',
    joinedAt: '2026-09-0' + (i % 6 + 1) + 'T08:00:00', lastLogin: '2026-12-1' + (i % 7) + 'T14:25:00',
  }
})

function material(id: number, title: string, file: string, kind: string, size: number, topics: number[], audience: string, chapter: number) {
  return {
    id, classId: room.id, catalogNodeId: chapter, fileName: file, resourceTitle: title, resourceType: kind,
    fileSize: size, uploaderName: room.teacherName, previewStatus: 'READY', knowledgeNodeIdsJson: JSON.stringify(topics),
    downloadEnabled: false, fileUrl: '', createdAt: '2026-12-' + (id + 1) + 'T09:30:00',
    edition: { id, audience, revision: id === 11 ? 2 : 1, draft: audience === 'DRAFT', version: 1 },
  }
}

const resources = [
  material(16, '交叉核对与复测任务', '复测任务.ipynb', 'CODE', 12712, [7,10], 'DRAFT', 8),
  material(15, '分组统计的三个陷阱', '分组与统计.pptx', 'PPT', 2710800, [9], ',91,', 7),
  material(14, '连接键怎么选', '连接键示范.mp4', 'VIDEO', 48300000, [4,7], '*', 6),
  material(13, '线路表与告警表说明', '实验说明.docx', 'DOC', 548001, [3], ',91,92,', 5),
  material(12, '第一次实验准备', '环境搭建.md', 'CODE', 8904, [], ',92,', 3),
  material(11, '行程与告警数据实训手册', '行程示例.pdf', 'PDF', 2401500, [7], '*', 6),
]

const page = <T>(records: T[]) => ({ records, total: records.length, page: 1, pageSize: 1000 })
export const management = {
  rooms, resources, recent: resources.slice(0, 5), linked: [3,4,7,9,10],
  data: {
    '/api/classes': page(rooms),
    '/api/classes/91': room,
    '/api/classes/92': third,
    '/api/classes/imported': [],
    '/api/foundation/options': { schools: ['示范大学'], colleges: [info.department], majors: ['数据科学','软件工程'],
      classNames: rooms.map((r) => r.className), teacherDepartments: [info.department] },
    '/api/resources': page(resources),
    '/api/resources/v1/editions': resources.map((r) => r.edition),
    '/api/teacher/students/search-all': [],
  },
}

export function managementDetail(path: string, params: Record<string, unknown> = {}) {
  if (path === '/api/teacher/students') {
    const key = String(params.keyword || '').toLowerCase()
    return page(people.filter(p =>
      (!params.classId || Number(params.classId) === p.classId) && (!params.major || params.major === p.major) &&
      (!params.status || params.status === p.status) &&
      [p.name, p.email, p.studentNo, p.major].join(' ').toLowerCase().includes(key)))
  }
  const person = path.match(/^\/api\/teacher\/students\/(\d+)$/)
  if (person) return people.find(p => p.id === Number(person[1]))
  const roster = path.match(/^\/api\/classes\/(\d+)\/students$/)
  if (roster) return page(people.filter(p => p.classId === Number(roster[1])).map(p =>
    ({ ...p, studentId: p.id, studentName: p.name, realName: p.name })))
  const edition = path.match(/^\/api\/resources\/v1\/editions\/(\d+)$/)
  if (edition) {
    const file = resources.find(r => r.id === Number(edition[1]))
    if (!file) return
    const line = '先按线路和日期同时连接，再用告警编号检查重复与遗漏。'
    const hits = file.id === 11 ? [{ number: 4, location: '第 4 页', nodeId: 7, name: '多键连接',
      text: line, term: '连接', context: line, quote: line }] : []
    return { ...file.edition, fileName: file.fileName, hits, confirmed: hits, changes: [], purpose: '课堂示范' }
  }
}
