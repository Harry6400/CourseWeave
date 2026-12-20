export const COURSE_NAME = 'Python编程与数据分析基础'

import type { TeachingClass } from './api/classes'

export const isPython = (title: unknown) =>
  String(title ?? '').replace(/\s/g, '').toLowerCase() === COURSE_NAME.toLowerCase()

export function pythonClasses(records: TeachingClass[]) {
  return records.filter(item => {
    try {
      return isPython(item.courseInfo?.courseName ?? JSON.parse(item.courseInfoJson || '{}').courseName)
    } catch { return false }
  }).sort((a,b) => a.id - b.id)
}
