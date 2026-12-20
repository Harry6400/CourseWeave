import type { Notebook } from '../lesson'

export type ClassroomChange =
  | { kind: 'observations'; removed?: string }
  | { kind: 'retests'; sources: string[]; scheduled?: boolean }
  | { kind: 'prediction' | 'teams' }

// A classroom action writes the entire notebook. Exclude only its own changes from the warning.
export function otherEdits(saved: Notebook, current: Notebook, change: ClassroomChange | {kind: 'all'} = {kind: 'all'}) {
  const sources = new Set(change.kind === 'retests' ? change.sources : [])
  if (change.kind === 'observations' && change.removed) sources.add(change.removed)

  function sections(book: Notebook) {
    const { draft, designs, research, narration, surveys, updates, observations, rounds, timeline, practice, ...rest } = book
    const { retests, teams, ...otherPractice } = practice
    // Scheduling also assigns a link ID to an existing observation for the first time.
    const rows = change.kind === 'retests' && change.scheduled
      ? observations.map((row, index) =>
          row.id && sources.has(row.id) && !saved.observations[index]?.id ? { ...row, id: undefined } : row,
        )
      : observations
    return {
      教案草稿: draft,
      本班课次: designs,
      教研复盘: research,
      助教讲稿: narration,
      自学与课程更新: [surveys, updates],
      预测与进度: change.kind === 'prediction' ? undefined : [rounds, timeline],
      同伴编程: change.kind === 'teams' ? undefined : teams,
      [change.kind === 'all' ? '复测记录' : '其他复测']: retests.filter((r) => !sources.has(r.source)),
      课堂观察: change.kind === 'observations' ? undefined : rows,
      本班其他内容: [rest, otherPractice],
    }
  }

  const before = sections(saved)
  const after = sections(current)
  return (Object.keys(after) as (keyof typeof after)[]).filter(
    (key) => JSON.stringify(before[key]) !== JSON.stringify(after[key]),
  )
}
