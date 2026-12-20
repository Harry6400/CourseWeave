export interface CoverageRow {
  goal: string
  cells: string[]
  checked: boolean
}

export interface DesignPlan {
  coverage: CoverageRow[]
  oral: {
    topic: string
    questions: string[]
    seconds: number
    reason: string
    outcome: string
  }
  transfer: {
    algorithm: string
    scenes: string[]
    columns: string[]
    hints: string[]
    level: number
    alias: string
    results: string[]
  }
}

export function createDesignPlan(): DesignPlan {
  return {
    coverage: [],
    oral: {topic:'',questions:[],seconds:0,reason:'',outcome:''},
    transfer: {
      algorithm:'双键内连接', scenes:['公交客流','门店库存'],
      columns:['线路','日期','门店','批次'], hints:['','','',''], level:0,
      alias:'', results:['','','','',''],
    },
  }
}
