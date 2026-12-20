import type { LessonPreview } from '../../api/lessonLibrary'
import { emptyDraft, type Draft, type Notebook } from '../lesson'
import { createDesignPlan } from '../design/types'

export function copy<T>(value: T): T {
  return JSON.parse(JSON.stringify(value)) as T
}

export function hasDraft(draft: Draft) {
  const initial = { ...emptyDraft(), graphVersion: draft.graphVersion }
  return Object.entries(initial).some(
    ([key, value]) => JSON.stringify(value) !== JSON.stringify(draft[key as keyof Draft]),
  )
}

function reservedTitles(book: Notebook) {
  return new Set([
    ...[book.draft, ...book.designs].map((item) => item.title.trim()),
    ...book.observations.map((row) => row.task.trim()),
    ...book.practice.teams.map((team) => team.task.trim()),
  ])
}

export function proposedTitle(original: string, book: Notebook): string {
  const used = reservedTitles(book)
  let title = original.trim()
  for (let n = 1; used.has(title); ++n) {
    const suffix = n === 1 ? '（复用）' : '（复用 ' + n + '）'
    const stem = original
      .trim()
      .slice(0, 120 - suffix.length)
      .replace(/[\uD800-\uDBFF]$/, '')
    title = stem + suffix
  }
  return title
}

/** Old lessons still back the evidence summary by title. Do not orphan them when switching. */
export function prepareEditor(book: Notebook, draft: Draft, resumeIndex?: number) {
  const designs = book.designs.filter((_, i) => i !== resumeIndex)
  if (hasDraft(book.draft)) {
    const previous = book.draft.title.trim()
    if (!previous) throw new Error('请先给当前草稿起名，切换后才能从本班课次找回。')
    if (designs.some((entry) => entry.title.trim() === previous))
      throw new Error('当前标题与已归档课次重复，请先改名以保留课堂证据。')
    designs.unshift(book.draft)
  }
  const title = draft.title.trim()
  if (!title || title.length > 120) throw new Error('请填写 1 到 120 字的新课次标题。')
  if (
    designs.some((entry) => entry.title.trim() === title) ||
    (resumeIndex == null && reservedTitles(book).has(title))
  )
    throw new Error('本班已有同名课次，请更换标题，避免混淆课堂证据。')
  if (designs.length > 200) throw new Error('本班已有 200 份归档设计，请备份并整理后再新建。')
  if (JSON.stringify({ ...book, draft, designs }).length > 400000)
    throw new Error('切换后本班记录将超过 40 万字符，请先备份并整理本班记录。')
  return { draft: copy(draft), designs }
}

/** No past deadlines, review flags, learner aliases, responses or oral results on a new lesson. */
export function reusableDraft(item: LessonPreview, title: string): Draft {
  const plan = createDesignPlan()
  const archived = item.draft.plan
  if (archived) {
    plan.coverage = archived.coverage.map((row) => ({ goal: row.goal, cells: [...row.cells], checked: false }))
    plan.oral.topic = archived.oral.topic
    plan.oral.questions = [...archived.oral.questions]
    plan.transfer.algorithm = archived.transfer.algorithm
    plan.transfer.scenes = [...archived.transfer.scenes]
    plan.transfer.columns = [...archived.transfer.columns]
    plan.transfer.hints = [...archived.transfer.hints]
  }
  return {
    ...emptyDraft(),
    plan,
    title: title.trim(),
    type: item.draft.type,
    goal: item.draft.goal,
    aiPolicy: item.draft.aiPolicy,
    probes: item.draft.probes,
    ...(item.draft.citations?.length ? { citations: copy(item.draft.citations) } : {}),
    statement: item.draft.statement,
    graphVersion: item.draft.graphVersion,
    knowledgeNodeIds: item.topics.filter((t) => t.currentName && t.name === t.currentName).map((t) => t.id),
    resourceIds: item.files.filter((f) => f.available && !f.changed).map((f) => f.id),
  }
}
