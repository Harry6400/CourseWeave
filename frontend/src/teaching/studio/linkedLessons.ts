import type { KnowledgeNodeRecord } from '../api/knowledge'
import type { Notebook, Observation } from './lesson'

export interface LessonTarget {
  id?: number
  version?: number
  problem?: string
}

export function linkedLessons(book: Notebook, nodes: KnowledgeNodeRecord[], target?: LessonTarget) {
  const topic = nodes.find((n) => n.id === target?.id)?.nodeName
  const all = [book.draft, ...book.designs]
  const matches = topic && target?.id && !target.problem
    ? all.filter((d) => d.graphVersion === target.version && d.knowledgeNodeIds.includes(target.id!))
    : []
  // Legacy observations carry only a title and topic. Include old versions in the ambiguity check.
  const tasks = nodes.filter((n) => n.nodeName === topic).length === 1
    ? matches.filter((d) => d.title.trim() && all.filter((a) => a.title === d.title).length === 1).map((d) => d.title)
    : []
  return { topic, matches, tasks }
}

// Match the latest-first semantics of LearningEvidence.project. Retain row identities for edits.
export function latestForTopic(rows: Observation[], task: string, topic: string) {
  const seen = new Set<string>()
  return rows.filter((row) => {
    if (row.task !== task || row.topic !== topic || !row.facts.trim()) return false
    const alias = row.alias.trim()
    if (!alias || seen.has(alias)) return false
    seen.add(alias)
    return true
  })
}
