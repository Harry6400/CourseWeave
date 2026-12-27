import { computed, inject, onBeforeUnmount, onMounted, ref, shallowRef, useTemplateRef } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { isPython } from '../course'
import { useTeachingContext } from '../navigation/context'
import { getKnowledgeGraph, getTeacherCourses, type TeacherCourse, type KnowledgeGraphData } from '../api/knowledge'
import { assistant, download, kinds, problem, type Action, type Detail, type Header, type Kind, type Packet, type Proposal } from './api'
import { approvalIssue, blank, fromPreview, verifyPacket } from './review'

const copy = <T>(data: T): T => JSON.parse(JSON.stringify(data))

export function useReviewDesk() {
  const router = useRouter(), route = useRoute()
  const toast = inject<(s: string) => void>('showTeacherToast', () => undefined)
  const courses = shallowRef<TeacherCourse[]>([])
  const course = shallowRef<TeacherCourse>()
  const graph = shallowRef<KnowledgeGraphData>()
  const rows = shallowRef<Header[]>([])
  const hasMore = ref(false)
  const view = ref<'ALL' | Header['state']>('ALL')
  const search = ref('')
  const classId = ref(0)
  const item = shallowRef<Detail>()
  const draft = ref<Proposal>()
  const reason = ref(''), error = ref(''), requestId = ref('')
  const ready = ref(false), busy = ref(false), active = ref(false)
  const editor = useTemplateRef<HTMLElement>('editor')
  let before: number | undefined
  const hasResults = ref(false)
  const packet = ref<Packet>()
  const brief = ref(false)
  const showPacket = ref(false)
  const connect = ref(false)
  const newDialog = ref(false)
  const newClass = ref(0)
  const newKind = ref<Kind>('TASK')
  const importProblem = ref('')
  const historical = ref<{ revision: number; proposal: Proposal }>()
  const showOld = ref(false)
  const file = shallowRef<File>()
  const construct = ref(false)
  const classes = computed(() => course.value?.classes.filter(c => c.status === 'OPEN') ?? [])
  const nodes = computed(() => {
    const live = graph.value?.nodes.filter(n => n.status === 'CONFIRMED') ?? []
    const snapshot = item.value?.referencedNodes
    if (!snapshot?.length) return live
    const ids = new Set(snapshot.map(n => n.id))
    return [...snapshot, ...live.filter(n => !ids.has(n.id))]
  })
  const head = computed(() => item.value?.header)
  const editable = computed(() => !head.value || head.value.state === 'PENDING')
  const dirty = computed(() => !!draft.value && editable.value && (!item.value || !!reason.value.trim() ||
      JSON.stringify(draft.value) !== JSON.stringify(item.value.proposal)))
  const stale = computed(() => !!draft.value && graph.value?.graphVersion !== draft.value.graphVersion)
  const task = computed(() => draft.value && ['TASK','PAPER'].includes(draft.value.kind))
  const warning = computed(() => {
    if (!graph.value || !draft.value) return ''
    if (!classes.value.some(c => c.id === draft.value?.classId)) return '教学班已关闭或不在本课'
    return approvalIssue(draft.value, graph.value)
  })
  const visible = computed(() => rows.value.filter(r => (!classId.value || r.classId === classId.value)
    && (view.value === 'ALL' || r.state === view.value)
    && (r.title + ' ' + kinds[r.kind] + ' ' + r.id).toLowerCase().includes(search.value.trim().toLowerCase())))
  const room = (id: number) => course.value?.classes.find(c=>c.id===id)?.className ?? '历史班 #' + id
  const firstClass = () => classId.value || classes.value[0]?.id || 0
  let run = 0
  let writing = false
  let ignoreRoute = false

  useTeachingContext(() => course.value && ready.value ? {
    courseId: course.value.id, classId: draft.value?.classId || classId.value || undefined, python: isPython(course.value.courseName),
  } : undefined)

  async function ask(text: string, title: string, yes: string) {
    try {
      await ElMessageBox.confirm(text,title,{confirmButtonText:yes,cancelButtonText:'取消',closeOnClickModal:false})
      return true
    } catch { return false }
  }
  async function canLeave() {
    if (writing) return false
    return !dirty.value || await ask('还有未保存的修改，离开会丢失本次编辑。','退出审阅？','放弃修改')
  }
  const beforeUnload = (event: BeforeUnloadEvent) => {
    if (dirty.value || writing) {
      event.preventDefault()
      event.returnValue = ''
    }
  }
  function select(value?: Detail, p?: Proposal, key?: string) {
    item.value = value
    draft.value = value ? copy(value.proposal) : p
    reason.value = ''
    requestId.value = key ?? ''
    hasResults.value = false
    showOld.value = showPacket.value = false
    historical.value = packet.value = undefined
    active.value = !!draft.value
    if (editor.value) editor.value.scrollTop = 0
  }
  function fail(err: unknown) {
    error.value = problem(err)
  }
  function check(value: Detail, courseId: number, id: number) {
    if (value.header?.courseId !== courseId || value.header.id !== id || value.proposal?.classId !== value.header.classId)
      throw Error('课程或班级回读不一致，请重新打开。')
    return value
  }
  async function load(prefer?: number, fromRoute = false) {
    const token = ++run
    busy.value = true
    error.value = ''
    const selected = course.value?.id
    try {
      const list = (await getTeacherCourses()).data
      if (token !== run) return
      courses.value = list
      const query = route.query.courseId
      const next = fromRoute && query != null ? list.find(c=>c.id===Number(query)) :
        list.find(c=>c.id===selected) ?? list.find(c=>isPython(c.courseName)) ?? list[0]
      if (!next) {
        course.value = graph.value = undefined
        rows.value = []
        select()
        ready.value = false
        if (query != null) throw Error('找不到指定课程。请从课程列表重新选择。')
        return
      }
      if (fromRoute) {
        classId.value = 0
        view.value = 'ALL'
        search.value = ''
        if (route.query.classId != null) {
          const room = next.classes.find(c=>c.id === Number(route.query.classId))
          if (!room) throw Error('这个班级不在当前课程中，请重新选择。')
          classId.value = room.id
        }
      }
      const client = assistant(next.id)
      const [map, inbox] = await Promise.all([getKnowledgeGraph(next.id), client.list()])
      if (token !== run) return
      if (map.data.courseId !== next.id || !Array.isArray(inbox) ||
          inbox.some(h=>h.courseId!==next.id)) throw Error('未能核对本课程的草稿和图谱。')
      course.value = next
      graph.value = map.data
      rows.value = inbox
      hasMore.value = inbox.length === 50
      before = inbox.at(-1)?.id
      ready.value = true
      const target = prefer ?? (fromRoute && route.query.draftId != null ? Number(route.query.draftId) : undefined)
      select()
      if (target != null && (!Number.isSafeInteger(target) || target < 1)) throw Error('无效的草稿编号')
      const id = target ?? visible.value.find(h=>h.state==='PENDING')?.id ?? visible.value[0]?.id
      if (id) {
        const value = check(await client.detail(id), next.id, id)
        if (token !== run) return
        if (fromRoute && classId.value && value.header.classId!==classId.value) throw Error('链接中的草稿与教学班不匹配。')
        if (!rows.value.some(row=>row.id===id)) rows.value = [...inbox,value.header]
        select(value)
        if (!target) active.value=false
      }
    } catch (err) {
      if(token===run) fail(err)
    } finally {
      if (token===run) busy.value = false
    }
  }
  async function more() {
    if (!course.value || busy.value || !hasMore.value || !before) return
    const token=++run
    busy.value=true
    try {
      const page = await assistant(course.value.id).list(before)
      if (token!==run) return
      const values = new Map([...rows.value,...page].map(h=>[h.id,h]))
      rows.value = [...values.values()].sort((a,b)=>b.id-a.id)
      hasMore.value=page.length===50
      before=page.at(-1)?.id
    } catch(err) { if(token===run) fail(err) }
    finally { if(token===run) busy.value=false }
  }
  async function refresh() {
    if (busy.value || !(await canLeave())) return
    await load(head.value?.id)
  }
  async function remember(id?: number) {
    if (!course.value || route.path !== '/teacher/assistant') return
    ignoreRoute = true
    try {
      await router.replace({ path:route.path, query:{courseId:course.value.id, classId:classId.value||undefined, draftId:id} })
    } finally { ignoreRoute = false }
  }
  async function show(row: Header) {
    if (busy.value || !course.value) return
    if (head.value?.id === row.id) { active.value=true; await remember(row.id); return }
    if (!(await canLeave())) return
    const token = ++run
    error.value = ''
    busy.value = true
    try {
      const doc = await assistant(course.value.id).detail(row.id)
      if (token===run) {
        select(check(doc,course.value.id,row.id))
        await remember(row.id)
      }
    } catch (err) { if (token===run) fail(err) }
    finally { if(token===run) busy.value=false }
  }
  async function setCourse(id: number) {
    if(busy.value || !(await canLeave())) return
    select()
    ready.value = false
    course.value = graph.value = undefined
    classId.value = 0
    ignoreRoute = true
    try { await router.replace({path:'/teacher/assistant',query:{courseId:id}}) }
    finally { ignoreRoute = false }
    await load(undefined,true)
  }
  async function setClass(id: number) {
    if (busy.value || !(await canLeave()) || !course.value) return
    select()
    classId.value=id
    ignoreRoute = true
    try { await router.replace({path:'/teacher/assistant',query:{courseId:course.value.id,classId:id||undefined}}) }
    finally { ignoreRoute=false }
    const first=visible.value[0]
    if(first) await show(first)
  }
  async function newItem() {
    if (!course.value || busy.value || !(await canLeave())) return
    importProblem.value=''
    newClass.value=classes.value.find(c=>c.id===firstClass())?.id ?? classes.value[0]?.id ?? 0
    newKind.value='TASK'
    newDialog.value=true
  }
  function mountNew(p: Proposal, key?: string) {
    view.value='ALL'
    search.value=error.value=''
    if (classId.value && p.classId!==classId.value) classId.value=p.classId
    select(undefined,p,key || 'web-'+crypto.randomUUID())
    newDialog.value=false
    showOld.value=false
  }
  function begin() {
    if (graph.value && classes.value.some(c=>c.id===newClass.value))
      mountNew(blank(newKind.value,newClass.value,graph.value.graphVersion))
  }
  function variant(p: Proposal) {
    if (!graph.value || !classes.value.some(c=>c.id===p.classId)) return
    mountNew({ ...copy(p), title: (p.title.slice(0,147)+' · 变式'), share:false })
  }
  async function importFile(event: Event) {
    const input=event.target as HTMLInputElement
    const source=input.files?.[0]
    input.value=''
    if (!source || !graph.value) return
    const current=graph.value
    importProblem.value=''
    try {
      if (source.size>2_000_000) throw Error('预览文件过大，请分章或分批。')
      const data = await source.text()
      if (graph.value !== current || !newDialog.value) return
      const imported = fromPreview(JSON.parse(data),current,classes.value.map(c=>c.id))
      mountNew(imported.proposal,imported.requestId)
    } catch(e) {
      importProblem.value=e instanceof SyntaxError?'请选择有效的预览 JSON 文件。':problem(e)
    }
  }
  async function save(action: Action) {
    if (!course.value || !draft.value || !graph.value || busy.value) return
    const courseId = course.value.id, client = assistant(courseId), h=head.value, p=copy(draft.value)
    if (action==='APPROVE' && (!h || warning.value)) return
    if ((action==='SAVE'||action==='APPROVE') && (!p.title.trim() || stale.value)) {
      error.value=stale.value?'请先核对最新图谱。':'请填写草稿标题。'
      return
    }
    if (!h && action!=='SAVE') return
    const confirm = action==='APPROVE' ? (p.kind==='MEMO' && p.share
      ? '本条经验将允许本课程的授权连接读取。可撤回并清除。'
      : '确认本班的教学内容。此操作不会发给学生、修改成绩或请求外部模型。')
      : action==='ARCHIVE' ? '归档后不能导出或作为共享经验使用。未保存的编辑会丢弃。'
      : action==='FORGET' ? '清除正文和审阅说明。授权连接将无法再次读取，已经导出的副本不受影响。'
      : action==='REOPEN' ? '重新打开后需再次核对，旧版停止交接。已下载文件不会被收回。' : ''
    if (confirm && !(await ask(confirm,room(p.classId)+' · '+p.title,
      ({APPROVE:'确认采用',ARCHIVE:'归档',FORGET:'清除偏好',REOPEN:'重新审阅',SAVE:'保存'})[action]))) return
    if (draft.value?.classId!==p.classId || head.value!==h || course.value.id!==courseId || busy.value) return
    const token = ++run
    busy.value=writing=true
    error.value=''
    try {
      let id: number
      if (h) {
        const receipt = await client.review(h.id,h.revision,action,['SAVE','APPROVE'].includes(action)?p:undefined,reason.value)
        if (receipt.id!==h.id || receipt.revision!==h.revision+1) throw Error('草稿版次有变化，先刷新核对。')
        id=receipt.id
      } else {
        const receipt=await client.create(p,requestId.value)
        id=receipt.id
      }
      if(token!==run) return
      if (action==='FORGET') {
        rows.value=rows.value.filter(row=>row.id!==id)
        select()
        await remember()
        toast('已清除这条教学偏好')
        return
      }
      const updated=check(await client.detail(id),courseId,id)
      if (token!==run) return
      rows.value=[updated.header,...rows.value.filter(row=>row.id!==id)].sort((a,b)=>b.id-a.id)
      if (view.value!=='ALL' && view.value!==updated.header.state) view.value='ALL'
      select(updated)
      await remember(id)
      toast(action==='APPROVE'?'已核对采用，未发布':action==='ARCHIVE'?'已归档':'已保存并回读')
    } catch (err) { if (token===run) fail(err) }
    finally { writing=false; if(token===run) busy.value=false }
  }
  async function sync() {
    if (!draft.value || !course.value || busy.value) return
    const previous=draft.value
    error.value=''
    try {
      const map=await getKnowledgeGraph(course.value.id)
      if(draft.value!==previous || map.data.courseId!==course.value?.id) return
      graph.value=map.data
      if (await ask('核对图谱 V'+map.data.graphVersion+' 的名称和引用后再保存。原关联编号不会自动改成其他知识点。','改用当前图谱？','按新版核对') && draft.value===previous)
        draft.value.graphVersion=map.data.graphVersion
    } catch(err){ fail(err) }
  }
  async function history(revision: number) {
    const h=head.value
    if (!h) return
    try {
      const old = await assistant(h.courseId).approved(h.id, revision)
      if (h!==head.value) return
      historical.value=old
      showOld.value=true
    } catch(e) { fail(e) }
  }
  async function prepare(learning: boolean) {
    const selected=item.value
    if (!selected || busy.value) return
    const h=selected.header
    busy.value=true
    error.value=''
    try {
      const data = await assistant(h.courseId).packet(h.id,h.revision,learning)
      if (h!==head.value) return
      packet.value=verifyPacket(data,learning,selected)
      brief.value=learning
      showPacket.value=true
    } catch(err) { fail(err) }
    finally { busy.value=false }
  }
  async function exportPacket() {
    const selected=item.value
    if (!selected || !packet.value || busy.value) return
    const h=selected.header
    busy.value=true
    try {
      const data=verifyPacket(await assistant(h.courseId).packet(h.id,h.revision,brief.value),brief.value,selected)
      if(h!==head.value || JSON.stringify(data)!==JSON.stringify(packet.value)) throw Error('交接内容发生变化，请重新核对。')
      download((brief.value?'学习要求':'教师交接')+'-'+h.id+'-V'+h.revision+'.json', data)
      showPacket.value=false
    } catch(e) { showPacket.value=false;fail(e) }
    finally { busy.value=false }
  }
  function constructGraph(f: File) { file.value=f; construct.value=true }
  function constructed() { construct.value=false; file.value=undefined; void refresh() }
  onBeforeRouteLeave(canLeave)
  onBeforeRouteUpdate(async () => {
    if (ignoreRoute) return
    if (!(await canLeave())) return false
    select()
    course.value=graph.value=undefined
    ready.value=false
    setTimeout(()=>{ if (route.path==='/teacher/assistant') void load(undefined,true) },0)
  })
  onMounted(()=>{ window.addEventListener('beforeunload',beforeUnload); void load(undefined,true) })
  onBeforeUnmount(()=>{ run++;window.removeEventListener('beforeunload',beforeUnload) })
  return { courses,course,graph,classes,nodes,rows,visible,classId,view,search,head,item,draft,hasMore,hasResults,
    reason,error,busy,ready,editable,dirty,warning,stale,active,room,task,connect,newDialog,newClass,newKind,
    packet,brief,showPacket,historical,showOld,importProblem,file,construct,
    setClass,setCourse,refresh,more,show,newItem,begin,variant,mountNew,importFile,save,sync,prepare,exportPacket,history,constructGraph,constructed }
}
