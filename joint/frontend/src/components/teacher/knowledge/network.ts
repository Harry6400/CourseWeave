import {forceSimulation,forceLink,forceCollide,forceX,forceY,forceManyBody} from 'd3-force'
import type {KnowledgeNodeRecord as Node,KnowledgeEdgeRecord as Edge} from '../../../api/knowledge'

export function arrange(nodes:Node[],edges:Edge[]){
  const ids=new Set(nodes.map(n=>n.id))
  const links=edges.filter(e=>ids.has(e.sourceNodeId)&&ids.has(e.targetNodeId))
  const degree=new Map<number,number>()
  for(const e of links) for(const id of [e.sourceNodeId,e.targetNodeId]) degree.set(id,(degree.get(id)??0)+1)
  const chapters=[...new Set(nodes.map(n=>n.catalogNodeId))]
  const columns=Math.ceil(Math.sqrt(chapters.length*1.7))
  const points=nodes.map((node,i)=>{
    const group=chapters.indexOf(node.catalogNodeId)
    const cx=(group%columns)*290,cy=Math.floor(group/columns)*270
    const hub=(degree.get(node.id)??0)>=5
    return {node,cx,cy,x:cx+70*Math.cos(i*2.4),y:cy+70*Math.sin(i*2.4),r:hub?46:39,hub,fan:false}
  })
  const positions=new Map(points.map(p=>[p.node.id,p]))
  const paths=links.map(e=>({edge:e,source:positions.get(e.sourceNodeId)!,target:positions.get(e.targetNodeId)!}))
  // Simulate once, so switching class or inspecting a node never rearranges the network.
  forceSimulation(points).stop()
    .force('x',forceX<typeof points[number]>(p=>p.cx).strength(.085))
    .force('y',forceY<typeof points[number]>(p=>p.cy).strength(.12))
    .force('link',forceLink(paths).distance(153).strength(.13))
    .force('charge',forceManyBody().strength(-480).distanceMax(450))
    .force('collision',forceCollide<typeof points[number]>(p=>p.r+19).iterations(2))
    .tick(125)
  return {points,paths}
}
export type Point=ReturnType<typeof arrange>['points'][number]
export function segment(a:Point,b:Point,points:Point[]=[],lane=0){
  const dx=b.x-a.x,dy=b.y-a.y,d=Math.hypot(dx,dy)
  if(d<a.r+b.r+10)return ''
  // In a chapter, bend long links around intervening labels when space allows.
  const midX=(a.x+b.x)/2,midY=(a.y+b.y)/2
  let path=''
  for(const bend of lane?[40*lane,86*lane,150*lane]:[0,65,-65,115,-115,168,-168]){
    const cx=midX-bend*dy/d,cy=midY+bend*dx/d
    const length=Math.hypot(d/2,bend)
    const startX=a.x+(cx-a.x)*a.r/length,startY=a.y+(cy-a.y)*a.r/length
    const endX=b.x+(cx-b.x)*(b.r+5)/length,endY=b.y+(cy-b.y)*(b.r+5)/length
    const curve='M'+startX+' '+startY+' Q'+cx+' '+cy+' '+endX+' '+endY
    if(!path)path=curve
    if(points.length>30||d<145)return path
    const blocked=points.some(p=>{
      if(p===a||p===b)return false
      for(let i=1;i<12;i++){
        const t=i/12,u=1-t
        const x=u*u*startX+2*t*u*cx+t*t*endX,y=u*u*startY+2*t*u*cy+t*t*endY
        if((x-p.x)**2+(y-p.y)**2<(p.r+6)**2||Math.abs(x-p.x)<55&&y>p.y+p.r&&y<p.y+p.r+32)return true
      }
      return false
    })
    if(!blocked)return curve
  }
  return path
}

export type Lens='all'|'near'|'before'
/** The path view follows incoming prerequisites only, even across chapter boundaries. */
export function explore(nodes:Node[],edges:Edge[],root:number|undefined,lens:Lens){
  if(lens==='all'||!root||!nodes.some(n=>n.id===root))return {nodes,edges}
  const allowed=new Set(nodes.map(n=>n.id)),ids=new Set([root])
  const relevant=edges.filter(e=>allowed.has(e.sourceNodeId)&&allowed.has(e.targetNodeId))
  if(lens==='near'){
    for(const e of relevant){
      if(e.sourceNodeId===root)ids.add(e.targetNodeId)
      if(e.targetNodeId===root)ids.add(e.sourceNodeId)
    }
  }else{
    for(const id of ids)for(const e of relevant)
      if(e.relationType==='PREREQUISITE'&&e.targetNodeId===id)ids.add(e.sourceNodeId)
  }
  return {nodes:nodes.filter(n=>ids.has(n.id)),edges:relevant.filter(e=>ids.has(e.sourceNodeId)&&ids.has(e.targetNodeId)&&(lens==='near'||e.relationType==='PREREQUISITE'))}
}

export const columnWidth=194

// A wide fork needs its own space. Keep each branch on one side of the hub,
// and park unrelated components below it without inventing any new links.
function placeFork(points:Point[],paths:ReturnType<typeof arrange>['paths']){
  const outgoing=new Map(points.map(p=>[p,new Set<Point>()]))
  for(const e of paths)outgoing.get(e.source)!.add(e.target)
  const [hub,children]=[...outgoing].sort((a,b)=>b[1].size-a[1].size)[0]!
  if(children.size<6||children.size>12||children.has(hub))return false
  const incoming=new Set(paths.filter(e=>e.target===hub).map(e=>e.source))
  if(incoming.size>1)return false
  const [parent]=incoming
  if(parent&&(children.has(parent)||outgoing.get(parent)!.size!==1))return false
  const used=new Set([hub,...children,...incoming])
  const leaves=new Map<Point,Point>()
  for(const child of children){
    const next=outgoing.get(child)!
    if(next.size>1)return false
    for(const leaf of next){
      if(used.has(leaf)||outgoing.get(leaf)!.size)return false
      used.add(leaf)
      leaves.set(child,leaf)
    }
  }
  const rest=points.filter(p=>!used.has(p))
  if(rest.length>5)return false
  const separate=paths.filter(e=>!used.has(e.source)&&!used.has(e.target))
  const unique=new Set(paths.map(e=>e.source.node.id+':'+e.target.node.id))
  if(unique.size!==used.size-1+separate.length)return false
  // Small separate chains, pairs converging on a common goal, and isolated points.
  const row:Point[]=[]
  const nearby=(p:Point)=>separate.flatMap(e=>e.source===p?[e.target]:e.target===p?[e.source]:[])
  for(const start of rest){
    if(row.includes(start)||nearby(start).length!==1)continue
    let p:Point|undefined=start
    while(p){
      row.push(p)
      p=nearby(p).find(n=>!row.includes(n))
    }
  }
  row.push(...rest.filter(p=>!row.includes(p)))
  if(separate.some(e=>Math.abs(row.indexOf(e.source)-row.indexOf(e.target))!==1))return false

  const step=points.some(p=>p.node.nodeName.length>12)?116:96
  hub.fan=true
  hub.x=hub.y=0
  if(parent){parent.x=0;parent.y=-Math.max(148,(Math.ceil(children.size/2)-1)*step/2)}
  const all=[...children]
  const split=Math.ceil(all.length/2)
  for(const [i,side] of [all.slice(0,split),all.slice(split)].entries()){
    const dir=i===0?-1:1
    const reach=side.some(p=>leaves.has(p))?258:348
    side.forEach((p,j)=>{
      p.x=dir*reach
      p.y=(j-(side.length-1)/2)*step
      const leaf=leaves.get(p)
      if(leaf){leaf.x=p.x+dir*columnWidth;leaf.y=p.y}
    })
  }
  row.forEach((p,j)=>{p.x=(j-(row.length-1)/2)*columnWidth;p.y=(split-1)*step/2+step+14})
  return true
}

export function routeLink(a:Point,b:Point,points:Point[],lane=0,compact=false){
  if(a.fan&&Math.abs(b.x-a.x)>155){
    const dir=Math.sign(b.x-a.x)
    const start=a.x+dir*(a.r+2),end=b.x-dir*(b.r+7)
    const bend=dir*Math.min(118,Math.abs(end-start)*.47)
    const offset=lane*8
    return 'M'+start+' '+(a.y+offset)+' C'+(start+bend)+' '+(a.y+offset)+' '+(end-bend)+' '+(b.y+offset)+' '+end+' '+(b.y+offset)
  }
  if(b.fan&&a.x===b.x&&b.y-a.y>120){
    const start=a.y+a.r+34,end=b.y-b.r-8
    const x=a.x+lane*8
    return 'M'+x+' '+start+' V'+end
  }
  if(!compact&&!lane&&Math.abs(b.x-a.x)===columnWidth)return branchPath(a,b)
  return segment(a,b,points,lane)
}

// Place compact topic maps on reading rows. Reserve space below each icon for its caption.
export function readingMap(nodes:Node[],edges:Edge[],root?:number,lens:Lens='all',compact=false,spine?:Set<number>){
  const graph=arrange(nodes,edges)
  const {points}=graph
  // Use the same coordinates and full degrees in both density modes.
  const paths=spine ? graph.paths.filter(p=>spine.has(p.edge.id)) : graph.paths
  if(!points.length)return graph
  for(const p of points)p.r=p.hub?25:21
  if(points.length>24)return graph
  if(!compact&&lens==='all'&&placeFork(points,paths))return graph
  const center=points.find(p=>p.node.id===root)
  if(lens==='near'&&center&&points.length<=11){
    const others=points.filter(p=>p!==center)
    center.x=center.y=0
    others.forEach((p,i)=>{
      const angle=2*Math.PI*i/others.length-Math.PI/2
      p.x=Math.cos(angle)*(others.length>6?308:214)
      p.y=Math.sin(angle)*(others.length>6?207:150)
    })
    return graph
  }
  const rank=new Map(points.map(p=>[p,0]))
  const ranked=paths.filter(p=>p.edge.relationType!=='RELATED')
  for(let i=0;i<points.length;i++){
    let changed=false
    for(const {source:a,target:b} of ranked){
      if(rank.get(b)!<=rank.get(a)!){rank.set(b,rank.get(a)!+1);changed=true}
    }
    if(!changed)break
  }
  const depth=Math.max(...rank.values())
  // Move short independent prerequisites next to their first consumer. This
  // avoids long arrows across the whole preview when several paths converge.
  if(depth>1&&depth<=5&&ranked.length===paths.length){
    for(let i=depth-2;i>=0;i--){
      for(const point of points.filter(p=>rank.get(p)===i)){
        const next=ranked.filter(e=>e.source===point).map(e=>rank.get(e.target)!)
        if(next.length)rank.set(point,Math.min(...next)-1)
      }
    }
  }
  const groups=Array.from({length:Math.min(6,depth+1)},(_,i)=>points.filter(p=>rank.get(p)===i))
  if(depth>5||depth===0||groups.some(col=>col.length>5)){
    const cols=Math.ceil(Math.sqrt(points.length*1.38))
    const sorted=[...points].sort((a,b)=>rank.get(a)!-rank.get(b)!||a.x-b.x)
    groups.splice(0,groups.length,...Array.from({length:cols},(_,i)=>sorted.slice(Math.floor(i*points.length/cols),Math.floor((i+1)*points.length/cols))))
  }
  // Order each column by the vertical positions of its neighbours.
  for(const group of groups)group.forEach((p,i)=>{p.y=i-(group.length-1)/2})
  for(let pass=0;pass<4;pass++){
    for(const group of pass%2?[...groups].reverse():groups){
      const weight=(p:typeof points[number])=>{
        const neighbours=paths.filter(e=>pass%2?e.source===p:e.target===p)
        return neighbours.length?neighbours.reduce((sum,e)=>sum+(pass%2?e.target:e.source).y,0)/neighbours.length:p.y
      }
      group.sort((a,b)=>weight(a)-weight(b))
      group.forEach((p,i)=>{p.y=i-(group.length-1)/2})
    }
  }
  // Keep siblings together. With one parent per child this eliminates crossings
  // between consecutive columns even when several children have equal weights.
  if(!compact&&depth>0&&depth<=5&&ranked.length===paths.length&&new Set(paths.map(e=>e.target)).size===paths.length){
    const parent=new Map(paths.map(e=>[e.target,e.source]))
    for(const group of groups){
      group.sort((a,b)=>(parent.get(a)?.y??a.y)-(parent.get(b)?.y??b.y))
      group.forEach((p,j)=>{p.y=j-(group.length-1)/2})
    }
  }
  if(compact && groups.some(group=>group.length>3)){
    const ordered=groups.flat()
    const rows=Math.ceil(ordered.length/3)
    groups.splice(0,groups.length,...Array.from({length:rows},(_,i)=>
      ordered.slice(Math.floor(i*ordered.length/rows),Math.floor((i+1)*ordered.length/rows))))
  }
  const rowHeight=points.some(p=>p.node.nodeName.length>9)?126:110
  groups.forEach((group,i)=>{
    group.forEach((p,j)=>{
      if(compact){p.x=(j-(group.length-1)/2)*151;p.y=i*116}
      else {p.x=i*columnWidth;p.y*=rowHeight}
    })
  })
  return graph
}

// Pick one incoming link per node for the reading view. The complete graph remains
// available for relationship editing, path queries and the "all links" view.
export function spineEdges(nodes:Node[],edges:Edge[]){
  const ids=new Set(nodes.map(n=>n.id))
  const links=edges.filter(e=>ids.has(e.sourceNodeId)&&ids.has(e.targetNodeId))
  const rank=new Map(nodes.map(n=>[n.id,0]))
  const directed=links.filter(e=>e.relationType!=='RELATED')
  for(let pass=0;pass<nodes.length;pass++){
    let changed=false
    for(const e of directed){
      const step=rank.get(e.sourceNodeId)!+1
      if(step>rank.get(e.targetNodeId)!){changed=true;rank.set(e.targetNodeId,step)}
    }
    if(!changed)break
  }
  const priority=(e:Edge)=>(e.relationType==='PREREQUISITE'?2:e.relationType==='CONTAINS'?1:0)*(nodes.length+1)+
    Math.min(nodes.length,rank.get(e.sourceNodeId)!)
  const parent=new Map<number,number>()
  const ordered=links.sort((a,b)=>priority(b)-priority(a)||a.id-b.id)
  const spine=ordered.filter(e=>{
    const {sourceNodeId:a,targetNodeId:b}=e
    if(parent.has(b))return false
    for(let id:number|undefined=a;id!=null;id=parent.get(id))if(id===b)return false
    parent.set(b,a)
    return true
  })
  // Retain bridges when several otherwise separate topics lead to the same goal.
  const group=new Map(nodes.map(n=>[n.id,n.id]))
  for(const e of [...spine,...ordered]){
    const a=group.get(e.sourceNodeId)!,b=group.get(e.targetNodeId)!
    if(a===b)continue
    for(const [key,value] of group)if(value===b)group.set(key,a)
    if(!spine.includes(e))spine.push(e)
  }
  return spine
}

export function branchPath(a:Point,b:Point){
  const sign=Math.sign(b.x-a.x)
  if(Math.abs(a.x-b.x)<a.r+b.r+38)return segment(a,b)
  const start=a.x+sign*(a.r+2),end=b.x-sign*(b.r+7)
  const half=(end-start)*.52
  return 'M'+start+' '+a.y+' C'+(start+half)+' '+a.y+' '+(end-half)+' '+b.y+' '+end+' '+b.y
}
