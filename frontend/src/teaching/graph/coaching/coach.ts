import type { GraphInsight } from '../../api/graphInsight'
import { isCurrent, noConclusion, prerequisiteReach } from '../insight'
import { isPrior, kind, learningPath, opposite, relations, type Index, type Node } from '../topology'
import { matcher, normal, phrase, type Hit } from './match'

export interface CoachScope {
  index: Index
  preview: boolean
  report?: GraphInsight
  courseId?: number
  version?: number
}
export interface Question {
  text: string
  context?: number
  start?: number
  target?: number
}
export interface Step {
  node: Node
  why: string
  count?: { need: number; verified: number }
}
export interface Answer {
  title: string
  basis: string
  rows: Step[]
  focus?: number
  choose?: 'start'|'target'
  link?: { target: number; start?: number }
  design?: number[]
  tip?: string
  alternatives?: string[]
  quoted?: boolean
}

function empty(title:string, basis:string):Answer {
  return { title, basis, rows:[] }
}

const contextOnly = /^(?:它|它们|这个|这一点|这个点|该点|当前点|当前|这里|上一个|本知识点|当前知识点|这个知识点|该知识点|此处|这|那|还有|呢|请问)?$/
const keyChecks = new Map([
  ['列表与字典','先用 key in row 检查键是否存在，再区分缺键和值为 None。'],
  ['字典取值与更新','打印 row.keys()，比较缺键与已有键的取值。'],
  ['数据框','用 df.columns.tolist() 核对真实列名，留意多余空格。'],
  ['多键连接','分别检查左右表的连接列，核对连接后是否添加了列名后缀。'],
  ['异常回溯','找到最后一条触发取值的语句，只保留这一条输入进行复现。'],
])

function errorHint(term:string) {
  if (term==='keyerror') return '核对最后一帧。先看取值对象，再逐字比较请求的键和实际键，注意大小写与首尾空格。'
  if (term==='indexerror') return '核对报错行的下标和实际序列长度，再试一次空序列。'
  if (term==='typeerror') return '打印各操作数的类型，核对函数签名和实参。'
  if (term==='valueerror') return '对照实际输入和允许的值域，保留最小失败样例。'
  if (term==='filenotfounderror') return '检查运行目录和文件路径。用同一相对路径在目标环境复现。'
  if (term==='mergeerror') return '先核对两侧连接键，再按业务约束检查键是否唯一。'
  return '从最后一帧核对触发语句、实际输入和类型，建立最小复现。'
}

export function coach(scope:CoachScope) {
  const {index:g, preview, report} = scope
  const find = matcher(g)
  const courseId = scope.courseId ?? g.nodes[0]?.courseId
  const valid = !preview && report && g.nodes.every(n=>n.courseId===courseId)
    && isCurrent(report,courseId,report.classId,scope.version??report.graphVersion,g) ? report : undefined
  const records = new Map(valid?.nodes.map(r=>[r.nodeId,r]))
  const confirmed = g.nodes.filter(n=>n.status==='CONFIRMED')
  let reach:ReturnType<typeof prerequisiteReach>|undefined
  function downstream(id:number) {
    reach ??= prerequisiteReach(g)
    return reach.totals?.get(id)
  }
  function evidence(pending:boolean,only?:Node):Answer {
    if (!valid) return empty('暂无可用的班级证据',preview?'预览只分析图谱结构。':'请先打开当前班级的学情，核对班级和图谱版本。')
    if (valid.partialNotebook) return empty('本班记录尚不完整','请先核对备课记录再排序。缺失记录不能当作零次。')
    if (only) {
      const row=records.get(only.id)
      if(!row?.observed)return { ...empty('「'+only.nodeName+'」暂无本班观察','尚无独立复测依据。可先用一组新输入做口试。'), focus:only.id }
      const verified=row.needsPractice+row.passed
      return { title:'「'+only.nodeName+'」的独立复测',focus:only.id,design:[only.id],
        basis:'班级 #'+valid.classId+' · '+row.observed+' 观察人次中，待复测 '+row.pending+'，无独立结论 '+noConclusion(row)+'。',
        rows:[{node:only,why:verified?'需练习 '+row.needsPractice+' / 已核实 '+verified+' 人次':'暂无已核实的独立作答',
          count:verified?{need:row.needsPractice,verified}:undefined}],
        tip:row.needsPractice?'已有独立需练习记录。回看具体证据，优先讲清第一处出错的步骤。':
          row.pending||noConclusion(row)?'先补齐独立验证，未答或未核实不计作错误。':'已核实记录均通过。可换一个情境检验迁移。' }
    }
    const key = pending ? 'pending' : 'needsPractice'
    const eligible = valid.nodes.filter(r=>r[key]>0)
    const rows = eligible.sort((a,b)=> b[key]-a[key] ||
      (downstream(b.nodeId)??0)-(downstream(a.nodeId)??0) || a.nodeId-b.nodeId).map(r=>{
      const node = g.byId.get(r.nodeId)!
      const verified = r.passed+r.needsPractice
      const impact = downstream(r.nodeId)
      return { node, why:(pending?'待复测 '+r.pending+' 人次':'需练习 '+r.needsPractice+' / 已核实 '+verified+' 人次')
        +(impact==null?'':' · 关联 '+impact+' 个后续点'),
        count:pending?undefined:{need:r.needsPractice,verified} }
    })
    if (!rows.length) return empty(pending?'没有待复测记录':'暂无已核实的复练需求',
      pending?'缺席、未答和未核实都未计入。':'只看独立复测，不据未答、缺席或缺少观察判断掌握程度。')
    return {
      title: pending?'优先核对「'+rows[0].node.nodeName+'」':'建议先回讲「'+rows[0].node.nodeName+'」',
      basis:'班级 #'+valid.classId+' · 按'+(pending?'待复测':'独立需练习')+'人次从多到少排列，持平时优先覆盖更多后续点。人次可能重复。',
      rows, focus:rows[0].node.id, design:[rows[0].node.id],
      tip:pending?'先核对变式与到场情况，再安排独立验证。':'换一组输入，先请学生预测和解释，再撤去提示独立验证。',
    }
  }

  function missing(materials:boolean):Answer {
    if (materials && valid?.partialMaterials)
      return empty('资料读取不完整','不能把未返回的记录当作缺项。请核对资料状态后再检查。')
    const byRoom = materials && !!valid
    const pool = byRoom ? confirmed : g.nodes
    const nodes = pool.filter(n=>byRoom ? !records.get(n.id)?.quotes : !n.sourceQuote?.trim())
    const basis = byRoom ? '班级 #'+valid!.classId+' · 按已确认知识点关联的资料引文数检查，不能推断完全没有资料。'
      : (materials?'没有可用的本班资料统计。':'')+'仅检查图谱节点的原文引句，不代表班级资料覆盖。'
    const rows = nodes.map(node=>({node,why:(byRoom?'本班引文 0 条':'未附原文')+' · '+(g.after.get(node.id)?.length||0)+' 个直接后续'}))
      .sort((a,b)=>(g.after.get(b.node.id)?.length||0)-(g.after.get(a.node.id)?.length||0)||a.node.id-b.node.id)
    return {title:rows.length+' / '+pool.length+' 个点'+(byRoom?'未见本班引文':'未附原文'),basis,rows,
      tip:rows.length?'直接后续较多的点排在前面。定位后优先核对材料原句与页码。':undefined}
  }

  function resolve(raw:string,q:Question,slot:'target'|'start'):Hit|Answer {
    const forced=q[slot]
    const referring=contextOnly.test(phrase(raw)) && !g.nodes.some(n=>normal(n.nodeName)===normal(raw))
    const current=forced??(referring ? q.context : undefined)
    if(current!=null) {
      const node=g.byId.get(current)
      if(node)return {node,score:110,why:forced!=null?'已选知识点':'沿用当前知识点'}
      return empty('知识点已变化','请重新选择当前图谱中的知识点。')
    }
    if(referring)return empty('请先指定知识点','输入名称或编码后，就能继续追问它的先修、后续和出处。')
    const found=find(raw)
    if(found.selected)return found.selected
    if(!found.hits.length)return {
      ...empty('没有可靠匹配','请换用图谱中的名称、知识点编码或函数名。'),
      alternatives:found.alternatives.map(word=>q.text.replace(new RegExp(found.query.replace(/[.*+?^$()|[\]\\]/g,'\\$&'),'i'),word)),
    }
    const top=found.hits[0].score
    const rows=found.hits.filter(hit=>hit.score>=(top>=100?100:Math.max(top-18,top*.65)))
    return { title:(slot==='start'?'请选择起点':'请确认知识点')+' · '+found.query,
      basis:rows.length>1?'有多个可能的知识点，按名称、课程术语与原文线索排序。':'仅找到相近用词。请先核对下方候选。',rows,choose:slot }
  }

  function answer(q:Question):Answer {
    if(!g.nodes.length)return empty('图谱还没有知识点','请先导入材料或添加知识点。')
    const text=normal(q.text)
    if(!text)return empty('想准备哪一节课？','可查先修关系、教学路径、报错线索和资料出处。')
    const classroom=text.match(/待复测|待测|复测|回讲|补讲|弱项|薄弱|复练|重讲|重新讲|最需要练习/)
    if(classroom){
      const pending=/复测|待测/.test(classroom[0])
      const subject=text.slice(0,classroom.index).replace(/(?:是否需要|需不需要|要不要|需要|应该|是否|该|要|的|还有|还没|还)$/,'').trim()
      if(!subject||/全班|本班|当前班|哪些|哪里|哪一|哪个|重点|优先|最|还没|还要/.test(subject))
        return evidence(pending)
      const selected=resolve(subject,q,'target')
      return 'node' in selected?evidence(pending,selected.node):selected
    }
    if(/(?:没|无|缺|补齐|缺少|未关联|没有|还缺).{0,6}(?:资料|材料|引文|原文|来源)|(?:资料|材料|引文|原文|来源).{0,5}(?:不足|缺|空白)/.test(text))
      return missing(/资料|材料/.test(text))
    const error=text.match(/[a-z_]\w*error\b/)?.[0]
    if(error){
      const found=find(error)
      const mentions=(n:Node)=>normal([n.nodeName,n.description,n.sourceQuote].join(' ')).includes(error)
      const rows=found.hits.filter(h=>h.score>=63).sort((a,b)=>Number(mentions(b.node))-Number(mentions(a.node)))
        .map(({node,why})=>{
          const check=error==='keyerror'?keyChecks.get(node.nodeName):undefined
          return {node,why:check?(mentions(node)?'图谱提及':'排查线索')+' · '+check:why}
        })
      return {title:'排查 '+(q.text.normalize('NFKC').match(/[a-z_]\w*error\b/i)?.[0]||error),basis:errorHint(error),rows,
        focus:rows.length===1?rows[0].node.id:undefined,
        tip:rows.length?'这些知识点是排查线索，需用实际报错与数据核实。':'当前图谱未找到对应知识点。以上为通用排查建议。'}
    }

    const route=text.match(/从\s*(.+?)\s*(?:到|至|→|->)\s*(.+)/) ?? text.match(/^(.+?)\s*(?:→|->)\s*(.+)/)
    if(route){
      const start=resolve(route[1],q,'start')
      if(!('node' in start))return start
      const end=resolve(route[2],q,'target')
      if(!('node' in end))return end
      const a=start.node.id, b=end.node.id
      if(a===b)return empty('起点和目标相同','请选择两个不同的知识点。')
      const path=learningPath(g,b,a)
      if(path.cycle)return empty('先修关系存在环','请先核对目标及其上游的先修关系。')
      if(!path.order.length)return { title:'没有从起点到目标的先修路径',basis:'只沿先修方向查找，不用相关或包含关系补出路径。',
        rows:[{node:start.node,why:'起点'},{node:end.node,why:'目标'}],focus:b }
      const broken=path.missing
      return {title:'从「'+start.node.nodeName+'」到「'+end.node.nodeName+'」',focus:b,
        basis:'沿先修方向找到一条最短路径，共 '+(path.order.length-1)+' 步。'+(broken?'部分其他先修点缺失，请先核对。':'其他并行先修仍需单独核对。'),
        rows:path.order.map((id,i)=>({node:g.byId.get(id)!,why:i===0?'起点 · '+start.why:id===b?'目标 · '+end.why:'先修衔接'})),
        link:{target:b,start:a},design:broken?undefined:path.order,
        tip:'先让学生解释起点，再沿每条边问“上一步的结果怎样用在这里？”最后换题独立验证。'}
    }

    const result=resolve(text,q,'target')
    if(!('node' in result))return result
    const node=result.node, id=node.id
    const cue=text.replace(normal(node.nodeName),'')
    const prior=/先修|前置|前驱|上游|依赖|先讲|先学|先掌握|要先|之前|前(?:面|要|应|需|得|该|学|讲)|基础|路径/.test(cue)
    const later=/后续|后置|后继|下游|之后|下一步|接下来|学完|后(?:面|应|学|讲)/.test(cue)
    if(prior||later){
      const before=prior&&!later
      const neighbors=[...new Set((before?g.before:g.after).get(id)??[])]
      const path=learningPath(g,id)
      if(path.cycle)return empty('先修关系存在环','当前点或上游未形成有效的教学顺序，请核对先修关系。')
      const broken=path.missing
      const rows=neighbors.map(n=>({node:g.byId.get(n)!,why:before?'直接先修':'直接后续'}))
      const ids=before?[...neighbors,id]:[id,...neighbors]
      return {title:'「'+node.nodeName+'」的'+(before?'直接先修':'直接后续')+' · '+neighbors.length+' 个',
        basis:result.why+'。'+(broken?'上游存在失效先修，请核对图谱。':neighbors.length?'只展示直接先修边，列表顺序不代表彼此依赖。':'当前图谱未记录对应先修边，请核对是否需要补充。'),
        rows,focus:id,design:broken||!neighbors.length?undefined:ids,link:before&&!broken&&neighbors.length?{target:id}:undefined,
        tip:neighbors.length?(before?'先逐项口述或小测，优先回顾没有通过验证的先修点。':'任选一个后续情境，请学生解释如何复用当前知识。'):undefined}
    }
    const rows:Step[]=[]
    const seen=new Set<number>()
    for(const e of g.incident.get(id)??[]){
      const next=opposite(e,id)
      if(seen.has(next)||next===id)continue
      seen.add(next)
      const why=isPrior(e)?(e.targetNodeId===id?'直接先修':'直接后续'):relations[kind(e)]||'关联'
      rows.push({node:g.byId.get(next)!,why})
    }
    const quote=/材料|资料|来源|原文|引文|出处/.test(cue)
    const count=records.get(id)?.quotes??0
    const source=valid && !valid.partialMaterials && node.status==='CONFIRMED'?'本班关联引文 '+count+' 条。':''
    return { title:node.nodeName,focus:id,basis:result.why+'。'+source+(node.description||'此点暂无图谱说明。'),
      rows:quote?[]:rows,quoted:quote,design:[id],
      tip:quote?undefined:'让学生先解释「'+node.nodeName+'」，再只改一个条件，举例检验原来的判断是否仍成立。' }
  }
  return answer
}

export function designIds(g:Index,preview:boolean,answer:Answer) {
  const ids=answer.design||[]
  return !preview && ids.length<=100 && ids.every(id=>g.byId.get(id)?.status==='CONFIRMED') ? ids : []
}
