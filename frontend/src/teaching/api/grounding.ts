import request from '../../api/request'

export interface EvidenceQuery {
  graphVersion: number
  knowledgeNodeIds: number[]
  goal: string
}

export type EvidenceOperation = 'SUM' | 'MEAN' | 'MEDIAN' | 'MAX' | 'MIN' | 'IS_MISSING' | 'DROP_MISSING'
  | 'FILL_ZERO' | 'FORWARD' | 'BACKWARD' | 'MARK_DUPLICATES' | 'KEEP_FIRST' | 'KEEP_LAST' | 'MULTIPLE_KEYS'

export interface EvidenceSource {
  key: string
  resourceId: number
  title: string
  revision: number
  version?: number
  fragmentNumber?: number
  nodeId: number
  topic: string
  quote: string
  location: string
  second: number | null
  reason: string
  lexicalMatch?: boolean
  operation?: EvidenceOperation | null
  role: 'DIRECT' | 'PREREQUISITE'
}

export type ProbeCitation = Required<Pick<EvidenceSource,
  'resourceId' | 'revision' | 'version' | 'nodeId' | 'fragmentNumber' | 'quote'>>

export interface EvidenceMatches {
  matches: EvidenceSource[]
  partial: boolean
  uncovered: string[]
  modelReady: boolean
  suggestedKey?: string | null
  selectionNote?: string
}

export interface GroundedQuestion {
  key: string
  prompt: string
  expected: string
  variation: string
}

export function grounding(url: string, courseId: number, classId: number) {
  return {
    courseId, classId,
    search: (query: EvidenceQuery, signal: AbortSignal) =>
      request.post<unknown, { data: EvidenceMatches }>(url + '/evidence-search', query, {
        signal, skipGlobalErrorMessage: true,
      }),
    generate: (query: EvidenceQuery & { keys: string[] }, signal: AbortSignal) =>
      request.post<unknown, { data: { questions: GroundedQuestion[] } }>(url + '/grounded-prompts', query, {
        signal, timeout: 120000, skipGlobalErrorMessage: true,
      }),
  }
}
