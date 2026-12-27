import { describe, expect, it } from 'vitest'
import { audit, samplePath, sourceBundle, joinRows } from '../../src/teaching/assistant/coverage'
import { approvalIssue, blank, blankQuestion, fromPreview, inspect, summarize, verifyPacket } from '../../src/teaching/assistant/review'
import type { Detail, Packet, Question, Source } from '../../src/teaching/assistant/api'
import type { KnowledgeGraphData } from '../../src/teaching/api/knowledge'

const graph: KnowledgeGraphData = {
  courseId: 31, graphVersion: 4,
  nodes: ['分组计数','左连接','复合键','核对结果'].map((name,idx)=>({id:idx+1,courseId:31,nodeName:name,status:'CONFIRMED',level:1})),
  edges: [[1,2],[3,2],[2,4]].map(([sourceNodeId,targetNodeId],i)=>({
    id:i+10,sourceNodeId:sourceNodeId!,targetNodeId:targetNodeId!,relationType:'PREREQUISITE',
  })),
}
const source = (role: Source['role'], text: string, file = String(role)): Source =>
  ({ source:file+'.md', location:'第4行', role, text, fingerprint:file.repeat(64).slice(0,64) })
const goal=source('SYLLABUS','目标 1 画出左连接的结果。')
const lecture=source('LESSON','左连接保留未匹配的左表记录。')
const activity=source('EXERCISE','独立计算左连接会产生多少行，并写出每个配对。')

describe('teaching goal audit',()=>{
  it('distinguishes a mention, preview, missing exercise, missing explanation and both',()=>{
    const items=[goal,source('LESSON','左连接'),source('LESSON','下次课将讲解左连接保留未匹配行。'),
      source('CODE','pd.merge(left,right,how="left")'),source('HISTORY',activity.text),source('DEFERRED',lecture.text)]
    const result=audit(items)
    expect(result.goalCount).toBe(1)
    expect(result.complete).toBe(0)
    expect(result.teasers).toHaveLength(1)
    expect(result.checks[0]?.old[0]?.line.text).toBe(activity.text)
    expect(result.checks[0]?.status).toBe('两类待补')
    expect(audit([...items,lecture]).checks[0]?.status).toBe('缺验证活动')
    expect(audit([...items,activity]).checks[0]?.status).toBe('缺讲解')
    const both=audit([...items,lecture,activity])
    expect(both.complete).toBe(1)
    expect(both.differing?.exercise[0]?.line.location).toBe('第4行')
    expect(both.ordinary.every(p=>!['HISTORY','DEFERRED'].includes(p.line.role))).toBe(true)
    expect(sourceBundle(items)).not.toContain('下次课')
    expect(sourceBundle(items)).not.toContain('独立计算')
    expect(sourceBundle([goal,lecture])).toContain('第4行')
  })
  it('does not count half of a two-part objective, old scope, or chapters as covered',()=>{
    const result=audit([source('SYLLABUS','# 第 2 章 数据分析'),source('SYLLABUS','目标 2 比较左连接与内连接的结果'),
      source('SYLLABUS','下节课将讲内连接'),lecture,activity,source('HISTORY','机器学习为必修，使用历史教材。')])
    expect(result.goalCount).toBe(1)
    expect(result.complete).toBe(0)
    expect(result.oldOnly).toHaveLength(1)
  })
  it('supports aliases and exact terms outside the Python vocabulary',()=>{
    expect(audit([goal,source('LESSON','左外连接即使没有匹配也保留整行。'),activity]).complete).toBe(1)
    expect(audit([source('SYLLABUS','理解二叉树'),source('LESSON','二叉树是每个节点至多有两个子节点的树。'),
      source('EXERCISE','请独立画出五个节点的二叉树。')]).complete).toBe(1)
  })
  it('flags a suspect prerequisite, counts downstream nodes, and ignores non-prerequisite edges',()=>{
    const result=samplePath(graph)
    expect(result[0]).toMatchObject({questionable:true,downstream:2})
    expect(samplePath({...graph,edges:[{...graph.edges[0]!,relationType:'RELATED'}]})).toHaveLength(0)
    expect(samplePath({...graph,edges:[...graph.edges,{sourceNodeId:4,targetNodeId:1,relationType:'PREREQUISITE',id:101}]})).toHaveLength(4)
  })
  it('distinguishes equal counts with different pairs and handles nobody submitting',()=>{
    const sample=joinRows([1,0,2])
    expect(sample.inner).toEqual(['甲·1','丙·1','丙·2'])
    expect(sample.firstOnly).toEqual(['甲·1','乙·空','丙·1'])
    expect(sample.left).toHaveLength(4)
    expect(sample.counts).toEqual(['甲 1','乙 0','丙 2'])
    expect(sample.wrongCounts).not.toEqual(sample.counts)
    expect(joinRows([1,1,1]).inner).toEqual(joinRows([1,1,1]).firstOnly)
    expect(joinRows([0,0,0]).left).toHaveLength(3)
  })
})

const a: Question = {...blankQuestion(),type:'SINGLE',stem:'逐笔连接会有几行？',points:4,options:['三','四'],answer:'B',knowledgeNodeIds:[2],estimatedMinutes:3}
const valid = new Set([2,3])
describe('safe review',()=>{
  it('keeps same-stem variants out of bulk picks and blocks two answers',()=>{
    const b={...a,answer:'A',stem:' 逐笔连接会有几行? '}
    expect(summarize([a,b],valid).items.every(r=>r.conflict && !r.ready)).toBe(true)
    expect(summarize([{...a,selected:true},{...b,selected:true}],valid).chosen.every(row=>row.issues.length)).toBe(true)
    expect(summarize([{...a,selected:true},b],valid)).toMatchObject({total:4,estimate:3,unknown:0})
  })
  it('detects problems even after clearing advisory notes',()=>{
    for (const override of [{answer:'C'},{answer:'AB'},{options:['A.甲','B.甲']},{points:0},{source:''},
      {knowledgeNodeIds:[44]},{reviewNote:'需核图像'},{points:0.001}])
      expect(inspect({...a,...override},valid).length).toBeGreaterThan(0)
    expect(inspect({...a,type:'MULTIPLE',answer:'A、B'},valid)).toEqual([])
    expect(inspect({...a,type:'MULTIPLE',answer:'AA'},valid)).toContain('答案和选项不符')
  })
  it('requires valid task topics and fresh graph, prevents overtime',()=>{
    const p={...blank('TASK',31,4),title:'课堂任务',description:'给出反例'}
    expect(approvalIssue(p,graph)).toContain('知识点')
    expect(approvalIssue({...p,knowledgeNodeIds:[2]},graph)).toBe('')
    expect(approvalIssue({...p,graphVersion:3},graph)).toContain('图谱')
    expect(approvalIssue({...p,kind:'PAPER',minutes:2,questions:[{...a,selected:true}]},graph)).toContain('限时')
  })
  it('filters unrecognized fields and rejects material from other classes',()=>{
    const data={schema:'wenshu.preview.v1',courseId:31,requestId:'cli-'+'a'.repeat(64),
      proposal:{...blank('PAPER',31,4),title:'小测',questions:[{...a,hidden:'local'}]},localReport:'private'}
    const imported=fromPreview(data,graph,[31])
    expect(JSON.stringify(imported)).not.toMatch(/private|hidden|localReport/)
    expect(()=>fromPreview(data,graph,[30])).toThrow()
    expect(()=>fromPreview({...data,courseId:91},graph,[31])).toThrow()
    expect(()=>fromPreview({...data,proposal:{...data.proposal,share:true}},graph,[31])).toThrow()
  })
  const brief: Packet = {
    schema:'wenshu.learning-brief.v1', published:false, draftId:3, revision:2, courseId:31, classId:32,
    graphVersion:4, knowledgeNodeIds:[2], learningGoals:['左连接'], taskType:'EXAM',
    title:'课堂任务', aiPolicy:'独立作答', independentCheck:'说明验证方法',
  }
  const approved: Detail = {
    header:{ id:3, revision:2, state:'APPROVED', origin:'WEB', courseId:31, classId:32, graphVersion:4,
      title:'课堂任务', kind:'PAPER', referenceId:18, changedAt:'2026-12-27T08:00:00Z' },
    proposal:{...blank('PAPER',32,4), title:'课堂任务', taskType:'EXAM', aiPolicy:'独立作答', knowledgeNodeIds:[2]},
    history:[],
  }
  it('explicitly limits the learning brief to its public schema',()=>{
    const p={...brief,questions:[a],answer:'teacher',secret:'x'}
    expect(verifyPacket(p,true,approved)).toEqual(brief)
    expect(()=>verifyPacket(p,false,approved)).toThrow()
    expect(()=>verifyPacket({...p,revision:4},true,approved)).toThrow()
  })
  it('rejects a mismatched classroom or graph even when draft number and revision agree',()=>{
    const teacher={...brief, schema:'wenshu.teacher-candidate.v1', referenceId:18, questions:[a]}
    expect(verifyPacket(teacher,false,approved)).toEqual(teacher)
    expect(()=>verifyPacket({...teacher,referenceId:19},false,approved)).toThrow()
    for (const changed of [{courseId:91}, {classId:33}, {graphVersion:5}, {knowledgeNodeIds:[1]}, {aiPolicy:'已改动'}]) {
      expect(()=>verifyPacket({...brief,...changed},true,approved)).toThrow()
      expect(()=>verifyPacket({...teacher,...changed},false,approved)).toThrow()
    }
  })
  it('rejects nested private data in public fields of a learning brief',()=>{
    for (const invalid of [{learningGoals:[{answer:'private'}]}, {learningGoals:[]}, {aiPolicy:{answer:'private'}}, {independentCheck:['private']}])
      expect(()=>verifyPacket({...brief,...invalid} as unknown as Packet,true,approved)).toThrow()
  })
})
