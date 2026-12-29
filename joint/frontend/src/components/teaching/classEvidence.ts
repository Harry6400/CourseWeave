import {get,studio} from '../../api/teaching'
import {recentEvidence,type CheckSummary} from './checkEvidence'

export type Counts=Record<string,number>
export interface ClassEvidence {
  homework:{taskId:number;title:string;nodes:Record<number,Counts>}[]
  usedIds:number[];usedStems:string[];unavailable:number
}
export function classEvidence(room:number){return get<ClassEvidence>(studio+'/evidence?classId='+room)}
export function classChecks(room:number){return get<CheckSummary[]>(studio+'/checks?classId='+room)}
export function coverage(data:ClassEvidence|undefined,node:number){
  const totals:Counts={}
  for(const item of data?.homework??[]){
    const row=item.nodes[node]
    if(row)for(const [key,n] of Object.entries(row))totals[key]=(totals[key]??0)+n
  }
  const get=(k:string)=>totals[k]??0
  const weak=get('ERROR')+get('PARTIAL')+get('MISSING')
  const dimensions=['内容相关性','逻辑结构','知识点覆盖度','创新性'].flatMap((name,i)=>{
    const code='RLKI'[i]!,count=get(code+'Count')
    return count?[name+' '+(get(code)/count).toFixed(1)+'（'+count+' 份）']:[]
  })
  return {weak,correct:get('CORRECT'),unknown:get('UNCERTAIN'),total:get('CORRECT')+weak+get('UNCERTAIN'),dimensions,
    error:get('ERROR'),partial:get('PARTIAL'),missing:get('MISSING')}
}
export const stemKey=(s:string)=>s.trim().replace(/\s+/gu,' ')
export function unseen(history:ClassEvidence){
  const ids=new Set(history.usedIds),stems=new Set(history.usedStems.map(stemKey))
  return (q:{id:number;stem:string})=>!ids.has(q.id)&&!stems.has(stemKey(q.stem))
}
// Only fixed teaching prompts may reach generation. Never forward student text or scores.
export function targetFor(node:number,history:ClassEvidence|undefined,checks:CheckSummary[]){
  const report=recentEvidence(checks).get(node)
  const errors=report?.learners.flatMap(l=>l.retest&&!l.retest.correct?[l.retest.evidence??'']:[])??[]
  const rules=[
    ['漏留','加入零匹配的左表行，要求写明占位行'],['漏展开','设置一对多匹配，要求逐行展开'],
    ['覆盖累加','对照累加和覆盖赋值'],['零也计','区分零与正数'],['非零都计','区分负数和正数'],
    ['重复值','加入非相邻重复元素'],['忽略门店','设置跨门店同号订单'],['只记一次','安排同一订单多笔退款'],
    ['头部删除','比较首尾删除后的列表'],['记录列表长度','区分末项与长度'],['连续重复','穿插出现相同字典键'],
    ['字典键数','对照单键频次和不同键数量']
  ] as const
  const tips:string[]=rules.filter(([key])=>errors.some(e=>e.includes(key))).map(([,tip])=>tip)
  const hw=coverage(history,node)
  if(hw.missing)tips.push('要求显式写出知识点的应用步骤')
  if(hw.error||hw.partial)tips.push('要求用反例解释规则成立的条件')
  if(!tips.length&&errors.length)tips.push('逐步记录中间结果，再解释第一次偏差')
  return tips.slice(0,3).join('；')
}
