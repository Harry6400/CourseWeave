export interface Statement {
  source: string
  claim: string
}
export interface Ruling {
  topic: string
  left: Statement
  right: Statement
  data: string
  observed: string
  conclusion: string
  condition: string
  date: string
}

export const categories = ['计划内','临时补充','推迟','待确认'] as const
export interface Memo {
  topic: string
  kind: typeof categories[number]
  origin: string
  next: string
  date: string
  done: boolean
}

export interface Sample {
  title: string
  text: string
  expected: string[]
}
export interface Measure {
  quotes: number
  nodes: number
  missing: string[]
  extra: string[]
  badCitations: string[]
  cycles: string[]
  edits: number
}
export interface Run {
  sample: Sample
  date: string
  live: boolean
  before: string
  after: string
  old: Measure
  next: Measure
}
export interface Research {
  rulings: Ruling[]
  memos: Memo[]
  samples: Sample[]
  history: Run[]
  active: string
  previous: string | null
}

export function createResearch(): Research {
  return {rulings:[],memos:[],samples:[],history:[],active:'',previous:null}
}
