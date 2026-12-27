import { dateKey, isLesson, readLessons, type Lesson } from '../planning'
import type { ScheduleChange } from '../api/schedule'

export function sameLesson(a: Lesson, b: Lesson) {
  return a.classId === b.classId && a.date === b.date && a.time === b.time &&
    a.chapterId === b.chapterId && a.room === b.room
}

export function inOrder(rows: Lesson[]) {
  return [...rows].sort((a, b) => a.date.localeCompare(b.date) || a.time.localeCompare(b.time))
}

export function delayBy(row: Lesson, days: number) {
  const date = new Date(row.date + 'T12:00:00')
  date.setDate(date.getDate() + days)
  return { ...row, date: dateKey(date) }
}

// Old browser records are read on this device only. Ignore any fields outside the lesson contract.
export function localRows(key: string) {
  return inOrder(readLessons(key).map(({ date, time, classId, chapterId, room }) => ({ date, time, classId, chapterId, room })))
}

export function saveLocal(key: string, { before, after }: ScheduleChange, visible: Set<number>) {
  // Preserve original rows and unknown fields. Never replace a damaged archive with an empty list.
  let saved: unknown[]
  try {
    const raw: unknown = JSON.parse(localStorage.getItem(key) ?? '[]')
    if (!Array.isArray(raw)) throw new Error()
    saved = raw
  } catch {
    throw new Error('本机记录无法读取，已保留原数据，请先检查浏览器存储。')
  }
  const index = before ? saved.findIndex(l => isLesson(l) && sameLesson(l, before)) : -1
  if (before && index < 0)
    throw new Error('课次已在其他窗口变更，请关闭后重新选择。')
  if (after && saved.some((l, i) => i !== index && isLesson(l) && visible.has(l.classId)
      && l.time === after.time && l.date === after.date))
    throw new Error('本机在这个时间已有课次，请选择其他时间。')
  if (after && index >= 0) saved[index] = { ...saved[index] as Lesson, ...after }
  else if (after) saved.push(after)
  else if (index >= 0) saved.splice(index, 1)
  try {
    localStorage.setItem(key, JSON.stringify(saved))
  } catch {
    throw new Error('浏览器未能保存课次，请检查本地存储空间。')
  }
  return localRows(key)
}
