import type { TeachingClass } from '../api/classes'
import type { EditionSummary } from '../api/editions'

export type Room = Pick<TeachingClass, 'id' | 'className' | 'status'>
export type Scope = '*' | number[]

export const roomLabel = (room: Room) => `${room.className} #${room.id}`
export const isDraft = (record?: EditionSummary) => record?.draft === true || record?.audience === 'DRAFT'

export function readScope(record: EditionSummary | undefined, legacyClassId: number): Scope {
  if (!record) return [legacyClassId]
  if (isDraft(record)) return []
  if (record.audience === '*') return '*'
  if (!/^,(?:[1-9]\d*,)+$/.test(record.audience)) return []
  return record.audience.slice(1, -1).split(',').map(Number)
}

export function scopeLabel(scope: Scope, rooms: Room[]) {
  if (scope === '*') return '全部教学班'
  return scope.map(id => {
    const room = rooms.find(r => r.id === id)
    if (!room) return `已失效 #${id}`
    return roomLabel(room) + (room.status === 'OPEN' ? '' : '（已归档）')
  }).join('、') || '未选择班级'
}

export function publication(scope: Scope, rooms: Room[], draft: boolean) {
  const available = rooms.filter(r => r.status === 'OPEN')
  if (!available.length) throw new Error('请先开放一个教学班')
  if (draft || scope === '*') return { draft, audience: undefined }
  if (!scope.length) throw new Error('请指定发布班级，或选择保存草稿')
  if (scope.some(id => !available.some(r => r.id === id))) throw new Error('所选班级已不可用，请重新选择')
  return { draft, audience: [...new Set(scope)] }
}
