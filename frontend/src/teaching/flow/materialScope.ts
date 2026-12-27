import type { TeachingClass } from '../api/classes'
import type { EditionSummary } from '../api/editions'

export type Room = Pick<TeachingClass, 'id' | 'className' | 'status'>
export type Scope = '*' | number[]

export const roomLabel = (room: Room) => `${room.className} #${room.id}`
export const isDraft = (record?: EditionSummary) => record?.draft === true || record?.audience === 'DRAFT'

/** Historical responses used previousId to retire the parent. Newer parents can still serve other classes. */
export function retiredEditionIds(records: Iterable<EditionSummary>) {
  const retired = new Set<number>()
  const live = new Set<number>()
  for (const record of records) {
    if (record.active === true) live.add(record.id)
    if (record.active === false) retired.add(record.id)
    if (record.previousId != null) retired.add(record.previousId)
  }
  for (const id of live) retired.delete(id)
  return retired
}

export function readScope(record: EditionSummary | undefined, legacyClassId: number): Scope {
  if (!record) return [legacyClassId]
  if (record.active === false || isDraft(record)) return []
  if (record.audience === '*') return '*'
  if (!/^,(?:[1-9]\d*,)+$/.test(record.audience)) return []
  return record.audience.slice(1, -1).split(',').map(Number)
}

export function scopeLabel(scope: Scope, rooms: Room[], futureClasses = false) {
  if (scope === '*') return '全部教学班'
  const labels = scope.map(id => {
    const room = rooms.find(r => r.id === id)
    if (!room) return `已失效 #${id}`
    return roomLabel(room) + (room.status === 'OPEN' ? '' : '（已归档）')
  })
  if (futureClasses) labels.push('以后新开的班级')
  return labels.join('、') || '未选择班级'
}
