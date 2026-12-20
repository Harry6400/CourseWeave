import type { LocationQuery } from 'vue-router'
import type { GraphInsight } from '../../api/graphInsight'
import type { Index } from '../../graph/topology'
import { durations, schedule } from './schedule'

const fields = ['duration', 'period', 'start', 'target', 'focus', 'lesson', 'revision']

function positive(value: unknown) {
  if (typeof value !== 'string' || !/^[1-9]\d*$/.test(value)) return
  const id = Number(value)
  return Number.isSafeInteger(id) ? id : undefined
}

/** IDs are only hints. Regenerate the lesson from authorized, current data before restoring it. */
export function readBookmark(query: LocationQuery, index: Index, report: GraphInsight) {
  if (!fields.some((key) => query[key] !== undefined)) return
  if (query.courseId !== String(report.courseId) || query.classId !== String(report.classId) ||
      query.v !== String(report.graphVersion)) {
    return { issue: '课程、班级或图谱版本已变化，原课次未恢复。' }
  }
  const changed = query.revision !== String(report.revision)
  const update = '本班备课记录已更新，复练所需时间可能改变，请重新核对课次。'
  const budget = durations.find((d) => String(d) === query.duration)
  const target = positive(query.target)
  const start = positive(query.start)
  const number = positive(query.period)
  const focus = positive(query.focus)
  if (!budget || !target || !index.byId.has(target) ||
      (query.start !== undefined && (!start || !index.byId.has(start)))) {
    return { issue: changed ? update : '课次参数不完整或重复，请重新安排。' }
  }
  const plan = schedule(index, report, budget, target, start)
  // A notebook revision can redistribute the same steps across lessons. Never reuse
  // the old lesson or ordinal. Offer the new position only after teacher confirmation.
  if (changed) {
    const period = plan.lessons.findIndex(part => focus && part.order.includes(focus))
    const ids = typeof query.lesson === 'string' ? query.lesson.split(',') : []
    const offset = plan.order.indexOf(Number(ids[0]))
    if (typeof query.revision !== 'string' || !/^(0|[1-9]\d*)$/.test(query.revision) ||
        Number(query.revision) >= report.revision || !number || number > plan.order.length ||
        !focus || period < 0 || !ids.includes(String(focus)) || offset < 0 ||
        ids.length > plan.order.length - offset ||
        !ids.every((id, i) => id === String(plan.order[offset + i]))) return { issue: update }
    return {
      issue: update + ' 保留起点、目标和每课 ' + budget + ' 分钟，重新计算后「' +
        index.byId.get(focus)?.nodeName + '」在第 ' + (period + 1) + ' 课。',
      replan: { budget, target, start, period, focus },
    }
  }
  // An unreachable pair is a valid teacher selection, but it has no lesson to carry over.
  if (plan.issue && [query.period, query.focus, query.lesson].every(value => value === undefined))
    return { settings: { budget, target, start, period: 0, focus: undefined } }
  if (!number || !focus) return { issue: '课次参数不完整或重复，请重新安排。' }
  const period = number - 1
  const lesson = plan.lessons[period]
  if (!lesson || lesson.order.join(',') !== query.lesson || !lesson.order.includes(focus)) {
    return { issue: '找不到原第 ' + number + ' 课，或本课的选点与顺序已变更。请重新核对。' }
  }
  return { settings: { budget, target, start, period, focus } }
}
