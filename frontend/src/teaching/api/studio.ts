import request from '../../api/request'
import { grounding } from './grounding'
import type { Report } from '../studio/inspection/checks'
import type { Draft, Notebook } from '../studio/lesson'
export type Mode = 'OFF'|'SHORT'|'LONG'
export interface FollowUpCounts {
  people:number; notScheduled:number; pending:number; absent:number; blank:number
  unverified:number; passed:number; needsPractice:number
}
export interface EvidenceReport {
  schema:'courseweave.teaching.evidence.v1'; courseId:number; classId:number; revision:number
  task:string; graphVersion:number; knowledgeNodeId:number; topic:string; observations:number
  dimensions:{name:string;shown:number;practice:number;unknown:number}[]
  all:FollowUpCounts; withAiHelp:FollowUpCounts
}
export interface State {revision:number; content: Partial<Notebook>; mode:Mode; preference:string; expiresAt?:string}
interface PromptRequest { topic:string; goal:string; includeMemory:boolean; revision:number; graphVersion:number }
type Result<T> = { data:T }
export function studio(courseId:number,classId:number) {
  const url = '/api/classes/'+courseId+'/studio/v1/'+classId
  return {
    grounding:grounding(url, courseId, classId),
    load:()=>request.get<unknown,Result<State>>(url),
    save:(revision:number,content:Notebook)=>request.put<unknown,Result<State>>(url,{revision,content}),
    remember:(revision:number,mode:Mode,preference:string)=>request.put<unknown,Result<State>>(url+'/memory',{revision,mode,preference}),
    validate:(content:Notebook)=>request.post(url+'/backup/validate',{content}),
    handoff:(revision:number,draft:Draft)=>{
      const {plan: _private, citations: _sources, ...design}=draft
      return request.post<unknown,Result<{referenceId:number}>>(url+'/handoff',{...design,revision})
    },
    evidence:(revision:number,task:string,knowledgeNodeId:number)=>
      request.post<unknown,Result<EvidenceReport>>(url+'/evidence',{revision,task,knowledgeNodeId}),
    prompts:(input:PromptRequest,signal:AbortSignal)=>request.post<unknown,Result<string>>(
      url+'/prompts',input,{timeout:120000,signal,skipGlobalErrorMessage:true}),
    trial:(text:string,before:string,after:string)=>request.post<unknown,Result<{before:string;after:string}>>(
      url+'/trial',{text,before,after},{timeout:190000}),
    releases:(project:string)=>request.get<unknown,Result<{title:string;url:string;published:string}[]>>(url+'/releases',{params:{project}}),
    inspectWorkbook:(file:File)=>{
      const form=new FormData()
      form.append('file',file,'data.xlsx')
      return request.post<unknown,Result<Report[]>>(url+'/inspection',form)
    },
    instructions:(file:File)=>{
      const form=new FormData()
      form.append('file',file)
      return request.post<unknown,Result<{location:string;text:string}[]>>(url+'/instructions',form)
    },
  }
}
export function downloadJson(name:string,value:unknown) {
  const url=URL.createObjectURL(new Blob([JSON.stringify(value,null,2)],{type:'application/json'}))
  const a=document.createElement('a')
  a.href=url
  a.download=name+'.json'
  a.click()
  setTimeout(()=>URL.revokeObjectURL(url),1000)
}
