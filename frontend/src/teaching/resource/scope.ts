import type { Room, Scope } from '../flow/materialScope'

export { isDraft, readScope, retiredEditionIds, roomLabel, scopeLabel, type Room, type Scope } from '../flow/materialScope'

export function publication(scope: Scope, rooms: Room[], draft: boolean) {
  const available = rooms.filter(r => r.status === 'OPEN')
  if (!available.length) throw new Error('请先开放一个教学班')
  if (draft || scope === '*') return { draft, audience: undefined }
  if (!scope.length) throw new Error('请指定发布班级，或选择保存草稿')
  if (scope.some(id => !available.some(r => r.id === id))) throw new Error('所选班级已不可用，请重新选择')
  return { draft, audience: [...new Set(scope)] }
}
