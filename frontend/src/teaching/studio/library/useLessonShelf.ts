import { computed, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import type { CourseResource } from '../../api/resources'
import type { KnowledgeNodeRecord } from '../../api/knowledge'
import {
  type lessonLibrary,
  lessonLibraryError,
  type LessonPreview,
  type LessonShelf,
} from '../../api/lessonLibrary'
import { taskTypes, type Draft, type Notebook } from '../lesson'
import { hasDraft, prepareEditor, proposedTitle, reusableDraft } from './lessonCopies'
import type { Selection } from './useLessonHistory'

export interface LibraryScope {
  api: ReturnType<typeof lessonLibrary>
  initialTab?: 'versions' | 'lessons'
  room: string
  revision: number
  book: Notebook
  nodes: KnowledgeNodeRecord[]
  files: CourseResource[]
  version: number
}

type Entry = {
  key: string
  title: string
  type: string
  graphVersion: number
  topics: string[]
  fileCount: number
  savedAt?: string
  edition?: number
  id: number
}

function matches(text: string, term: string) {
  return text.normalize('NFKC').toLowerCase().includes(term.normalize('NFKC').trim().toLowerCase())
}

export function useLessonShelf(props: LibraryScope, apply: (selection: Selection) => void) {
  const tab = ref<'versions' | 'lessons'>(props.initialTab ?? 'versions')
  const keyword = ref('')
  const type = ref('')
  const latest = ref(false)
  const shelf = shallowRef<LessonShelf>()
  const detail = shallowRef<LessonPreview>()
  const previousDetail = shallowRef<LessonPreview>()
  const comparisonError = ref('')
  const comparing = ref(false)
  const active = ref('')
  const pending = ref<'list' | 'preview' | 'check'>()
  const loadingError = ref('')
  const problem = ref('')
  const checking = ref(false)
  const title = ref('')
  const names = computed(() => new Map(props.nodes.map((n) => [n.id, n.nodeName])))
  const sources = computed(() => new Map(props.files.map((f) => [f.id, f.resourceTitle])))
  const rows = computed(() => {
    const seen = new Set<string>()
    const entries: Entry[] =
      tab.value === 'lessons'
        ? props.book.designs.map((item, index) => ({
            key: 'l' + index,
            id: index,
            title: item.title || '未命名课次',
            type: item.type,
            graphVersion: item.graphVersion,
            topics: item.knowledgeNodeIds.map((id) => names.value.get(id) || '#' + id),
            fileCount: item.resourceIds.length,
          }))
        : (shelf.value?.items ?? []).map((item) => ({ ...item, key: 'v' + item.id }))
    return entries.filter((item) => {
      if (type.value && type.value !== item.type) return false
      if (latest.value && tab.value === 'versions') {
        if (seen.has(item.title)) return false
        seen.add(item.title)
      }
      return matches([item.title, taskTypes[item.type], ...item.topics].join(' '), keyword.value)
    })
  })
  const selected = computed(() => rows.value.find((item) => item.key === active.value))
  const previousVersion = computed(() => {
    const edition = selected.value?.edition
    if (!edition || edition < 2) return
    return shelf.value?.items.find(
      (item) => item.title === selected.value?.title && item.edition === edition - 1,
    )
  })
  const archived = computed(() =>
    tab.value === 'lessons' && selected.value ? props.book.designs[selected.value.id] : undefined,
  )
  const draft = computed(() => archived.value ?? detail.value?.draft)
  const warnings = computed(() => {
    const source = draft.value
    if (!source) return []
    const issues: string[] = []
    if (source.graphVersion !== props.version)
      issues.push('图谱已从 V' + source.graphVersion + ' 变更至 V' + props.version + '，回到设计后需重新核对。')
    if (detail.value) {
      const removed = detail.value.topics.filter((t) => !t.currentName || t.currentName !== t.name)
      const skipped = detail.value.files.filter((f) => !f.available || f.changed)
      if (removed.length) issues.push(removed.length + ' 个知识点已改名或失效，副本不沿用这些编号。')
      if (skipped.length) issues.push(skipped.length + ' 个附件已换版、变更或本班不可见，副本不带入。')
      if (removed.length || skipped.length) issues.push('请一并核对正文、追问及教学计划中的历史引用。')
    } else {
      if (
        source.knowledgeNodeIds.some((id) => !names.value.has(id)) ||
        source.resourceIds.some((id) => !sources.value.has(id))
      ) {
        issues.push('原课次保留历史编号，请回到设计后移除失效的知识点或附件。')
      }
    }
    return issues
  })
  const conflict = computed(() => {
    const current = detail.value
    if (!current) return ''
    if (
      current.revision !== props.revision ||
      current.graphVersion !== props.version ||
      current.topics.some((t) => t.currentName && names.value.get(t.id) !== t.currentName) ||
      current.files.some((f) => f.available && !f.changed && !sources.value.has(f.id))
    )
      return '班级记录、图谱或资料已变化。请先备份尚未保存的修改，再重新载入本班。'
    return ''
  })
  const prior = computed(() => (hasDraft(props.book.draft) ? props.book.draft.title || '未命名草稿' : ''))
  let request: AbortController | undefined
  let compareRequest: AbortController | undefined
  let signature = ''
  const stamp = () => JSON.stringify([props.revision, props.version, props.book.draft, props.book.designs])
  function reset() {
    request?.abort()
    compareRequest?.abort()
    previousDetail.value = undefined
    comparisonError.value = ''
    comparing.value = false
    pending.value = undefined
    active.value = ''
    detail.value = undefined
    checking.value = false
    title.value = ''
    problem.value = ''
  }

  async function select(row: Entry) {
    reset()
    active.value = row.key
    if (tab.value === 'lessons') return
    pending.value = 'preview'
    request = new AbortController()
    const { signal } = request
    try {
      const { data } = await props.api.preview(row.id, signal)
      if (signal.aborted) return
      if (
        data?.summary?.id !== row.id ||
        !data.draft ||
        !Array.isArray(data.topics) ||
        !Array.isArray(data.files)
      )
        throw new Error('无法读取这个版本，请刷新教案库后重试。')
      detail.value = data
      title.value = proposedTitle(data.draft.title, props.book)
    } catch (error) {
      if (!signal.aborted) problem.value = lessonLibraryError(error)
    } finally {
      if (!signal.aborted) pending.value = undefined
    }
  }

  async function comparePrevious() {
    const previous = previousVersion.value
    if (!previous || previousDetail.value || comparing.value) return
    comparisonError.value = ''
    comparing.value = true
    compareRequest = new AbortController()
    const { signal } = compareRequest
    try {
      const { data } = await props.api.preview(previous.id, signal)
      if (signal.aborted) return
      if (data?.summary?.id !== previous.id || !data.draft) throw new Error('暂时无法读取上一版，请重试。')
      previousDetail.value = data
    } catch (error) {
      if (!signal.aborted) comparisonError.value = lessonLibraryError(error)
    } finally {
      if (!signal.aborted) comparing.value = false
    }
  }

  async function refresh() {
    reset()
    loadingError.value = ''
    shelf.value = undefined
    pending.value = 'list'
    request = new AbortController()
    const { signal } = request
    try {
      const { data } = await props.api.list(signal)
      if (signal.aborted) return
      if (!Array.isArray(data?.items)) throw new Error('教案目录暂不可用，请重试。')
      shelf.value = data
    } catch (error) {
      if (!signal.aborted) loadingError.value = lessonLibraryError(error)
    } finally {
      if (!signal.aborted) pending.value = undefined
    }
    if (signal.aborted) return
    if (tab.value === 'versions' && shelf.value?.items.length === 0 && props.book.designs.length)
      tab.value = 'lessons'
    else if (rows.value[0]) await select(rows.value[0])
  }

  watch(tab, () => {
    reset()
    keyword.value = ''
    type.value = ''
    if (tab.value === 'versions' && !shelf.value && !loadingError.value) void refresh()
    else if (rows.value[0]) void select(rows.value[0])
  })
  watch(rows, () => {
    if (active.value && !selected.value) reset()
  })
  onMounted(refresh)
  onBeforeUnmount(reset)

  function inspect() {
    if (pending.value || conflict.value) return
    signature = stamp()
    checking.value = true
    problem.value = ''
  }

  async function confirm() {
    const row = selected.value
    if (!row || !checking.value || pending.value || conflict.value) return
    problem.value = ''
    let replacement: Draft
    if (archived.value) {
      replacement = archived.value.title.trim()
        ? archived.value
        : { ...archived.value, title: title.value.trim() }
    } else if (detail.value) {
      pending.value = 'check'
      request = new AbortController()
      const { signal } = request
      try {
        const { data } = await props.api.preview(row.id, signal)
        if (signal.aborted) return
        if (JSON.stringify(data) !== JSON.stringify(detail.value)) {
          detail.value = undefined
          checking.value = false
          throw new Error('预览后资料、图谱或班级记录有变化，原稿未修改。请重新预览。')
        }
        replacement = reusableDraft(data, title.value)
      } catch (error) {
        if (!signal.aborted) problem.value = lessonLibraryError(error)
        return
      } finally {
        if (!signal.aborted) pending.value = undefined
      }
    } else return
    if (signature !== stamp()) {
      checking.value = false
      problem.value = '编辑区刚刚发生变化，请核对后再切换。'
      return
    }
    try {
      apply(prepareEditor(props.book, replacement, archived.value ? row.id : undefined))
    } catch (error) {
      problem.value = lessonLibraryError(error)
    }
  }

  return {
    tab,
    keyword,
    latest,
    type,
    shelf,
    detail,
    selected,
    archived,
    draft,
    names,
    sources,
    previousVersion,
    previousDetail,
    comparisonError,
    comparing,
    comparePrevious,
    pending,
    loadingError,
    problem,
    title,
    checking,
    prior,
    conflict,
    warnings,
    rows,
    select,
    refresh,
    inspect,
    confirm,
  }
}
