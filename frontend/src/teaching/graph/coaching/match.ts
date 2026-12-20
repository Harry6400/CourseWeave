import { graphSearch } from '../pythonSearch'
import { code, type Index, type Node } from '../topology'

export const normal = (text = '') => text.normalize('NFKC').trim().toLowerCase()
const tidy = (text: string) => normal(text).replace(/[「」“”‘’《》"'，,。！？!?：:]/g, ' ').replace(/\s+/g, ' ').trim()
export const phrase = (text: string) => tidy(text)
  .replace(/^(?:(?:请问|麻烦|帮我|请|告诉我|我想|我要|学习|学完|学|讲解|讲|关于|介绍一下|介绍|解释一下|解释|如何教|怎么教|什么是|查一下|看看|查看|教|懂|给我)\s*)+/, '')
  .replace(/(?:的)?(?:有(?:哪些|什么)|需要(?:先|哪些)|之前|前(?:面|先|要|应|需|得|该|学|讲)|后(?:面|续|应|学|讲|先)|先修|前置|后置|下游|上游|依赖|前驱|后继|接下来|下一步|先学什么|先讲什么|怎么|如何|怎样|是什么|是啥|讲什么|相关知识点|关联知识点|资料|出处|引文|来源|原文|备课|教学路径|路径|复测|回讲|复练|的基础).*/,'')
  .replace(/(?:的|呢|吗|呀|吧|了)\s*$/,'').trim()

const aliases = new Map([
  ['merge',['表连接','多键连接']], ['groupby',['分组聚合']], ['list',['列表与字典']], ['列表',['列表与字典']],
  ['字典',['列表与字典']], ['dataframe',['数据框']], ['read_csv',['文件读取']],
])

// Consecutive CJK pairs preserve word order. Leave identifiers intact (e.g. read_csv).
function tokens(text: string) {
  const terms = new Set<string>()
  for (const word of normal(text).match(/[a-z_][a-z0-9_]*|\d+|[\p{Script=Han}]+/gu) ?? []) {
    if (/^[\p{Script=Han}]/u.test(word)) {
      for (let i=1;i<word.length;i++) terms.add(word.slice(i-1,i+1))
    } else terms.add(word)
  }
  return terms
}

export interface Hit { node: Node; score: number; why: string }

export function matcher(index: Index) {
  const lookup = graphSearch(index,code)
  const docs = new Map<string,number>()
  const rows = index.nodes.map(node => {
    const title = normal(node.nodeName), id = normal(code(node))
    const fields = [tokens(title), tokens(node.sourceQuote || ''), tokens(node.description || '')]
    const all = new Set(fields.flatMap(field=>[...field]))
    all.forEach(token=>docs.set(token,(docs.get(token)||0)+1))
    return { node, title, id, fields }
  })
  const weight = (token:string) => 1 + Math.log((rows.length+1)/((docs.get(token) || 0)+1))

  return (raw: string) => {
    const full = tidy(raw), query = phrase(raw) || full
    const term = query.replace(/^(?:(?:pd|df|pandas|dataframe)\.)+/, '').replace(/\(\)$/,'')
    const vocab = aliases.get(term)
    const dictionary = lookup(query)
    const known = new Map(dictionary.hits.map(hit=>[hit.node.id,hit]))
    const terms = [...tokens(query)]
    const total = terms.reduce((sum,t)=>sum+weight(t),0)
    const hits:Hit[] = []
    for (const { node, title, id, fields } of rows) {
      const hit = known.get(node.id)
      const push = (score:number,why:string) => hits.push({node,score,why})
      if (id===query || id===full) push(110,'编码匹配')
      else if (title===full || title===query) push(105,'名称匹配')
      else if (title.length>=2 && /[\p{Script=Han}]/u.test(title) && full.includes(title))
        push(90+Math.min(title.length,10)/2,'题中提到完整名称')
      else if (vocab?.includes(title) || hit?.hint.startsWith('课程术语')) push(84,'课程术语 · '+term)
      else if (hit?.score===1 && query.length>=2) push(73,'名称或编码包含关键词')
      else if (hit) push(hit.hint.startsWith('排查线索')?69:63, hit.hint||'关键词匹配')
      else if (total) {
        // Weak matches are offered for confirmation only. Rare terms carry more weight than common ones.
        let matched = 0
        for (const t of terms) {
          const field = fields.findIndex(set=>set.has(t))
          if (field>=0) matched += weight(t)*[1,.9,.8][field]
        }
        if (matched/total>=.52) push(60*matched/total,'名称、引文或说明中的相近用词')
      }
    }
    hits.sort((a,b)=>b.score-a.score || a.node.id-b.node.id)
    const best=hits[0]
    // A course alias such as “列表” must not obscure several literal titles on a larger map.
    const ambiguousAlias = best?.score===84 && hits.some(hit=>hit.score===73)
    const certain=best && !ambiguousAlias && best.score>=80 && (!hits[1] || best.score-hits[1].score>=6)
    return { query, selected:certain?best:undefined, hits, alternatives:dictionary.alternatives }
  }
}
