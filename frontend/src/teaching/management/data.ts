import { collectPages, getAllClasses, getClassStudents, type TeachingClass } from '../api/classes'
import { getTeacherStudents } from '../api/teacherStudents'

export const roomLabel = (room: Pick<TeachingClass, 'id' | 'className'>) => room.className + ' · #' + room.id
export const roomStatus = (status: string) => status === 'OPEN' ? '开放' : status === 'ARCHIVED' ? '已归档' : '未开放'

export function courseInfo(room: TeachingClass): Record<string, unknown> {
  if (room.courseInfo) return room.courseInfo
  try {
    return JSON.parse(room.courseInfoJson || '{}') ?? {}
  } catch {
    return {}
  }
}

export async function readRooms(withCounts = false) {
  const rows = await getAllClasses()
  if (withCounts) {
    const missing = rows.filter((r) => r.studentCount == null)
    for (let i = 0; i < missing.length; i += 8) {
      await Promise.allSettled(missing.slice(i, i + 8).map(async (r) => {
        r.studentCount = (await getClassStudents(r.id, { pageSize: 1 })).data.total
      }))
    }
  }
  return rows
}

export const readRoster = (classId?: number, allCourses = false) =>
  collectPages((page) => getTeacherStudents({ classId, page, pageSize: 1000, ...(allCourses ? { allCourses } : {}) }))

export async function readMembership(room: number) {
  let total: number | undefined
  const rows = await collectPages(async page => {
    const response = await getClassStudents(room, { page, pageSize: 1000 })
    const data = response.data
    if (!Number.isSafeInteger(data.total) || data.total < 0 || (total != null && data.total !== total))
      throw Error('班级人数发生变化')
    total = data.total
    if (data.records.some(r => r.classId !== room || !Number.isSafeInteger(r.studentId) || r.studentId <= 0))
      throw Error('无法核实班级成员')
    return response
  })
  const ids = new Set(rows.map(r => r.studentId))
  if (ids.size !== total) throw Error('名单重复，请刷新')
  return ids
}

export function download(data: Blob, filename: string) {
  const url = URL.createObjectURL(data)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

export function exportSheet(title: string, rows: (number | string)[][]) {
  const escape = (cell: string | number) => String(cell).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
  const content = rows.map((row) => '<Row>' + row.map((cell) =>
    '<Cell><Data ss:Type="String">' + escape(cell) + '</Data></Cell>').join('') + '</Row>').join('')
  const ns = 'urn:schemas-microsoft-com:office:spreadsheet'
  const xml = '<?xml version="1.0"?><?mso-application progid="Excel.Sheet"?><Workbook xmlns="' + ns +
    '" xmlns:ss="' + ns + '"><Worksheet ss:Name="' + title + '"><Table>' + content + '</Table></Worksheet></Workbook>'
  download(new Blob([xml], { type: 'application/vnd.ms-excel;charset=utf-8' }), title + '.xls')
}
