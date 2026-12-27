import type { AiKnowledgeGraphDraftNode, GraphPreview } from '../api/knowledge'

const term = (name: string) => name.normalize('NFKC').toLowerCase().replace(/[\s_·-]/g, '')
  .replace(/leftjoin|左外连接/g,'左连接').replace(/innerjoin/g,'内连接')
  .replace(/浅复制/g,'浅拷贝').replace(/联合键|组合键/g,'复合键').replace(/dataframe/g,'数据框')
const teaser = /下(?:次课|一节|周|学期)|预告|延伸阅读|本节不讲|仅供参考/
const stripPrefix = (quote: string) => quote.replace(/^(\[[^\]]{0,260}\]\s*)?(?:#+\s*|第[一二三四五六七八九十0-9]+[章节]\s*|\d+[.\d]*\s+)/,'').trim()

function rationale(node: AiKnowledgeGraphDraftNode, similar: string[], local: boolean) {
  const messages = []
  const quote=stripPrefix(node.quote || '')
  if (!quote || !node.location) messages.push('缺可核对的引文或位置')
  else if (teaser.test(quote)) messages.push('引文可能只是预告，请确认是否属于本期')
  else if (term(quote) === term(node.name) || (!local && quote.length<12 && !/[。？！]/.test(quote)))
    messages.push('引文较短或只有标题，请核对是否真的讲解过')
  if (similar.length>1) messages.push('疑似同义，和 '+similar.filter(c=>c!==node.code).slice(0,3).join('、')+' 比较后再选')
  return messages.join('。')
}

function dependency(source: string, target: string) {
  if (/左连接/.test(target) && /分组|聚合|groupby|复合键/.test(source))
    return '只用一个键，逐笔列出无匹配和多次匹配的行。完成这一步一定要先学前者吗？'
  if (/内连接/.test(source) && /重复|一对多/.test(target))
    return '不用内连接也能手工列出一个键的全部匹配。请区分例题顺序和必要先修。'
  return '没学前者时，能否独立完成后者的最小练习？如果能，考虑保留为相关内容。'
}

/** Flags are prompts to inspect, never correctness estimates. Keep original ids for confirmation. */
export function triage(preview: GraphPreview) {
  const { nodes, edges } = preview.draft
  const groups = new Map<string,string[]>()
  const names = new Map<string,string>()
  for (const n of nodes) {
    const name=term(n.name)
    names.set(n.code,name)
    groups.set(name,[...(groups.get(name)??[]),n.code])
  }
  const existing=new Set(preview.existingEdgeIndexes)
  const flags=new Map<string,string>()
  for (const n of nodes) {
    const note=rationale(n,groups.get(names.get(n.code)!)!,!!preview.localReview)
    if(note) flags.set(n.code,note)
  }
  const prompts = new Map<number,string>()
  edges.forEach((e,i) => {
    if (e.relationType==='PREREQUISITE' && !existing.has(i))
      prompts.set(i,dependency(names.get(e.sourceCode)??'',names.get(e.targetCode)??''))
  })
  return {flags, prompts, ordinary:nodes.map(n=>n.code).filter(c=>!flags.has(c))}
}

/** Spread a small sample over the ordered source. Rotating covers unflagged material without replacement per sample. */
export function reviewSample(codes: string[], round: number) {
  const size=Math.min(3,codes.length)
  return new Set(Array.from({length:size},(_,i)=>codes[(Math.floor(i*codes.length/size)+round)%codes.length]!))
}
