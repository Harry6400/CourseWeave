import { compareJoinKeys, joinKeys } from '../lesson'
import { minimumJoin, type JoinSource } from './joinWitness'

export const trips = '线路,日期\nA,1\nB,1\nC,2\nD,3'
export const alerts = '线路,日期,告警\nA,1,甲\nA,1,乙\nB,1,丙\nB,1,丁\nC,2,戊\nD,3,己'
export const original = { ...joinKeys(trips, alerts, '线路', '日期'), drop: true }

/** Keep original one-based row IDs through reduction and masking, including non-contiguous IDs. */
export function activityRows(source: JoinSource, stage: 'all' | 'minimum' | 'mask') {
  const witness = stage === 'all' ? undefined : minimumJoin(source)
  const hidden = stage === 'mask' && witness?.extra && witness.missing ? witness.extra.right : undefined
  const left = source.left.flatMap((key, i) =>
    !witness || witness.left.includes(i + 1) ? [{ key, id: i + 1 }] : [])
  const right = source.right.flatMap((key, i) =>
    (!witness || witness.right.includes(i + 1)) && i + 1 !== hidden ? [{ key, id: i + 1 }] : [])
  return { left, right, hidden, drop: source.drop }
}

export function revealPairs(rows: ReturnType<typeof activityRows>) {
  const bothKeys: string[] = []
  const secondOnly: string[] = []
  const keys = { left: rows.left.map((r) => r.key), right: rows.right.map((r) => r.key) }
  compareJoinKeys(keys, rows.drop, (i, j, both, single) => {
    const pair = 'L' + rows.left[i].id + ' × R' + rows.right[j].id
    if (both) bothKeys.push(pair)
    if (single) secondOnly.push(pair)
  })
  return { bothKeys, secondOnly }
}
