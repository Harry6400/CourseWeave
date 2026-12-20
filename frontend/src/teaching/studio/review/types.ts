export const outcomes = ['待复测', '缺席', '未作答', '已作答待核实', '独立通过', '独立需练习'] as const
export interface Retest {
  source: string
  due: string
  variant: string
  outcome: typeof outcomes[number]
  evidence: string
  date: string
}
export interface Team {
  task: string
  members: string[]
  round: number
  notes: string[]
  explanations: string[]
}
export interface PracticeState {
  retests: Retest[]
  teams: Team[]
}
export const createPracticeState = (): PracticeState => ({ retests: [], teams: [] })
