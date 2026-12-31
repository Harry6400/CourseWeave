import {expect,it} from 'vitest'
import {arrange,segment,spineEdges,branchPath} from '../src/components/teacher/knowledge/network'
const nodes=Array.from({length:12},(_,i)=>({id:i+1,nodeName:'概念'+i,courseId:7,status:'CONFIRMED' as const,level:0,catalogNodeId:i%2}))
const edges=nodes.slice(1).map(n=>({id:n.id,sourceNodeId:1,targetNodeId:n.id,relationType:'PREREQUISITE'}))
it('keeps isolated nodes, scopes links to visible endpoints and does not mutate course data',()=>{
  const graph=arrange(nodes.slice(0,6),edges)
  expect(graph.paths).toHaveLength(5)
  expect(graph.points[0]?.hub).toBe(true)
  expect(arrange(nodes,[]).points).toHaveLength(12)
  expect(nodes[0]).not.toHaveProperty('x')
  expect(edges[0]).not.toHaveProperty('source')
})
it('reflows edges on drag without moving the other endpoint',()=>{
  const {source,target}=arrange(nodes,edges).paths[0]!
  const before=segment(source,target),x=target.x
  source.x+=220
  expect(segment(source,target)).not.toBe(before)
  expect(target.x).toBe(x)
  expect(segment(source,source)).toBe('')
})

import {explore,readingMap} from '../src/components/teacher/knowledge/network'
it('traces incoming prerequisites across chapters, stopping at hidden nodes and cycles',()=>{
  const links=[
    ...edges.slice(0,2),
    {id:20,sourceNodeId:2,targetNodeId:4,relationType:'PREREQUISITE'},
    {id:21,sourceNodeId:4,targetNodeId:1,relationType:'PREREQUISITE'},
    {id:22,sourceNodeId:5,targetNodeId:4,relationType:'RELATED'},
  ]
  expect(explore(nodes,links,4,'before').nodes.map(n=>n.id)).toEqual([1,2,4])
  expect(explore(nodes,links,4,'near').nodes.map(n=>n.id)).toEqual([1,2,4,5])
  expect(explore(nodes.filter(n=>n.id!==2),links,4,'before').nodes.map(n=>n.id)).toEqual([4])
})
it('keeps captions on distinct coordinates and centers local exploration',()=>{
  const map=readingMap(nodes.slice(0,9),edges,1,'near')
  expect(map.points[0]).toMatchObject({x:0,y:0})
  expect(new Set(map.points.map(p=>p.x+','+p.y)).size).toBe(9)
})
it('packs narrow previews into at most three columns',()=>{
  const map=readingMap(nodes,edges,undefined,'all',true)
  const xs=map.points.map(n=>n.x)
  expect(Math.max(...xs)-Math.min(...xs)).toBeLessThanOrEqual(302)
})

it('prefers immediate prerequisites and keeps the complete course degree in reading mode',()=>{
  const full=[...edges.slice(0,5),
    {id:20,sourceNodeId:1,targetNodeId:2,relationType:'CONTAINS'},
    {id:21,sourceNodeId:2,targetNodeId:3,relationType:'PREREQUISITE'}]
  const original=structuredClone(full)
  const spine=spineEdges(nodes,full)
  expect(spine.map(e=>e.id).sort((a,b)=>a-b)).toEqual([2,4,5,6,21])
  const layout=readingMap(nodes.slice(0,6),full,undefined,'all',false,new Set(spine.map(e=>e.id)))
  expect(layout.paths).toHaveLength(full.length)
  expect(layout.points[0]?.hub).toBe(true)
  expect(full).toEqual(original)
})
it('keeps bridges into a common target without cycles, self links or hidden endpoints',()=>{
  const links=[[1,3],[2,3],[3,1],[3,4],[4,4],[4,5],[6,7]].map(([a,b],id)=>({
    id,sourceNodeId:a!,targetNodeId:b!,relationType:'PREREQUISITE'}))
  const spine=spineEdges(nodes.slice(0,4),links)
  expect(spine).toHaveLength(3)
  expect(new Set(spine.flatMap(e=>[e.sourceNodeId,e.targetNodeId]))).toEqual(new Set([1,2,3,4]))
})
it('separates parallel arrows and routes branches from the icon edge',()=>{
  const {source:a,target:b}=readingMap(nodes.slice(0,2),edges).paths[0]!
  expect(branchPath(a,b)).toContain(' C')
  expect(segment(a,b,[],-1)).not.toEqual(segment(a,b,[],1))
  expect(branchPath(a,a)).toBe('')
})

it('splits a wide fork to either side while keeping converging and isolated topics separate',()=>{
  const list=Array.from({length:15},(_,i)=>({...nodes[0]!,id:i+1}))
  const links=[[1,2],...[3,4,5,6,7,8,9,10].map(n=>[2,n]),[9,11],[12,14],[13,14]]
    .map(([a,b],id)=>({id,sourceNodeId:a!,targetNodeId:b!,relationType:'PREREQUISITE'}))
  const {points,paths}=readingMap(list,links)
  const hub=points[1]!
  expect(hub.fan).toBe(true)
  expect(points.filter(p=>p.x<hub.x && p.node.id<11)).toHaveLength(4)
  expect(points.filter(p=>p.x>hub.x && p.node.id<11)).toHaveLength(4)
  expect(points[10]!.y).toEqual(points[8]!.y)
  expect(points[13]!.x).toBeGreaterThan(points[11]!.x)
  expect(points[13]!.x).toBeLessThan(points[12]!.x)
  expect(points[14]!.y).toBeGreaterThan(points[9]!.y)
  expect(paths).toHaveLength(links.length)
  expect(readingMap(list,links,undefined,'all',true).points.some(p=>p.fan)).toBe(false)
})
