import { type Measure, type Sample, type Memo } from './types'
import type { KnowledgeNodeRecord } from '../../api/knowledge'

type Topic = Pick<KnowledgeNodeRecord, 'id' | 'nodeName'>
export type Suggestion = Pick<Memo,'topic'|'kind'|'origin'> & {excerpt:string;selected:boolean;next:string}

const clock = /((?:\d{1,3}:)?\d{2}:\d{2})[.,]\d{3}\s*-->/
function fragments(raw:string) {
  if (raw.length > 250000) throw Error('转写内容超过 25 万字符，请按课堂分段核对')
  const rows=raw.replace(/^\uFEFF/,'').replace(/\r/g,'').split('\n')
  let time=''
  return rows.flatMap((line,i)=>{
    const stamp=line.match(clock)
    if (stamp) {time=stamp[1];return []}
    const text=line.replace(/<[^>]*>/g,'').trim()
    if (!text || /^\d+$/.test(text) || text==='WEBVTT') return []
    return [{text,origin: time || '第 '+(i+1)+' 行'}]
  })
}

/** A mention is a lead for verification, never evidence that the topic was understood. */
export function reflect(raw:string, nodes:Topic[], plan:number[]): Suggestion[] {
  const lines=fragments(raw)
  if (!lines.length || !plan.length) throw Error('请选择计划知识点并提供有正文的课堂转写')
  const inPlan=new Set(plan)
  const results:Suggestion[]=[]
  const words=lines.map(row=>row.text.toLowerCase())
  for (const node of nodes) {
    const name=node.nodeName.toLowerCase().trim()
    if(!name)continue
    const index=words.findIndex(text=>text.includes(name))
    const row=lines[index]
    if(!inPlan.has(node.id)&&!row)continue
    const pos=row?words[index].indexOf(name):0
    const excerpt=row?.text.slice(Math.max(0,pos-34),pos+name.length+34) || ''
    const deferred=/下次|下节|下周|推迟|留到|暂缓|暂不讲|以后再/.test(excerpt)
    const kind=deferred?'推迟':!row?'待确认':inPlan.has(node.id)?'计划内':'临时补充'
    results.push({topic:node.nodeName,kind,origin:row?.origin||'未找到原词',excerpt,selected:false,next:''})
  }
  return results
}

interface Vertex { name:string; code:string; quote?:string; sourceIndex?:number; parentCode?:string }
interface Link {sourceCode:string;targetCode:string;relationType:string}
function cycle(edges: Link[], type: string, nodes: Map<string,string>) {
  const outgoing=new Map<string,string[]>()
  for (const e of edges) if(e.relationType===type) {
    const next=outgoing.get(e.sourceCode)??[]
    next.push(e.targetCode)
    outgoing.set(e.sourceCode,next)
  }
  const done=new Set<string>()
  const path:string[]=[]
  function visit(v:string):string {
    if(done.has(v))return ''
    const at=path.indexOf(v)
    if(at>=0)return [...path.slice(at),v].map(k=>nodes.get(k)).join(' → ')
    path.push(v)
    for(const w of outgoing.get(v)??[]) {
      const found=visit(w)
      if(found)return found
    }
    path.pop()
    done.add(v)
    return ''
  }
  for(const k of nodes.keys()){
    const found=visit(k)
    if(found)return found
  }
  return ''
}

export function measure(sample: Sample, json:string):Measure {
  if (json.length>120000) throw Error('每份输出限 12 万字符')
  const graph=JSON.parse(json.trim().replace(/^```(?:json)?\s*/i,'').replace(/\s*```$/,'')) as {nodes:Vertex[];edges:Link[]}
  if (!graph || !Array.isArray(graph.nodes)||!Array.isArray(graph.edges)||!graph.nodes.length||graph.nodes.length>150||graph.edges.length>600)
    throw Error('每份输出应含 1 到 150 个 nodes 和不超过 600 条 edges')
  const names=new Map<string,string>()
  const lines=sample.text.split(/\r?\n/).map(v=>v.replace(/\s+/g,' ').trim()).filter(Boolean)
  const badCitations:string[]=[]
  const edges=[...graph.edges]
  for(const v of graph.nodes) {
    if(!v || typeof v.name!=='string'||!v.name.trim()||v.name.length>128||typeof v.code!=='string'||!v.code.trim()||names.has(v.code))
      throw Error('请核对节点名称和唯一编码')
    names.set(v.code,v.name.trim())
    const quote=typeof v.quote==='string'?v.quote.replace(/\s+/g,' ').trim():''
    const location=Number.isInteger(v.sourceIndex)?Number(v.sourceIndex)-1:-1
    if(!quote||quote.length>180||!lines[location]?.includes(quote))badCitations.push(v.name)
    if(v.parentCode)edges.push({sourceCode:v.parentCode,targetCode:v.code,relationType:'CONTAINS'})
  }
  if(edges.some(e=>!e||!names.has(e.sourceCode)||!names.has(e.targetCode)||!['PREREQUISITE','CONTAINS','RELATED','EXPLAINS'].includes(e.relationType)))
    throw Error('关系端点或类型无效')
  const actual=new Set(names.values())
  const missing=sample.expected.filter(s=>!actual.has(s))
  const extra=[...actual].filter(s=>!sample.expected.includes(s))
  const cycles=['PREREQUISITE','CONTAINS'].map(k=>cycle(edges,k,names)).filter(Boolean)
  return {nodes:names.size,quotes:names.size-badCitations.length,badCitations,missing,extra,cycles,edits:0}
}
