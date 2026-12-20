import { computed, ref, shallowRef, watch, type Ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { lessonLibrary, lessonLibraryError, type CaptureMode } from '../../api/lessonLibrary'
import { emptyDraft, type Draft, type Notebook } from '../lesson'
import { copy } from './lessonCopies'
import { publishTeachingChange } from '../../flow/changes'

interface Editor {
  courseId: Readonly<Ref<number>>
  classId: Ref<number | undefined>
  version: Ref<number>
  revision: Ref<number>
  book: Ref<Notebook>
  ready: Ref<boolean>
  busy: Ref<boolean>
  saved: Ref<string>
  safe: (work: () => Promise<void>) => Promise<void>
}

export interface Selection {
  draft: Draft
  designs: Draft[]
}

export function useLessonHistory(editor: Editor) {
  const { courseId, classId, revision, book, ready, busy, saved, version } = editor
  const libraryOpen = ref(false)
  const libraryTab = ref<'versions' | 'lessons'>('versions')
  function openLibrary(tab: 'versions' | 'lessons' = 'versions') {
    libraryTab.value = tab
    libraryOpen.value = true
  }
  const previous = shallowRef<{ prior: Selection; applied: string }>()
  const history = computed(() => lessonLibrary(courseId.value, classId.value ?? 0))
  watch(
    [book, classId, saved, ready],
    () => {
      previous.value = undefined
      libraryOpen.value = false
    },
    { flush: 'sync' },
  )

  function signature() {
    return JSON.stringify({ draft: book.value.draft, designs: book.value.designs })
  }

  function useSelection(next: Selection) {
    if (!ready.value || busy.value || !libraryOpen.value) return
    const prior = copy({ draft: book.value.draft, designs: book.value.designs })
    Object.assign(book.value, next)
    previous.value = { prior, applied: signature() }
    libraryOpen.value = false
    ElMessage.success('已放入编辑区。请核对后再保存本班记录。')
  }

  async function undoSelection() {
    const change = previous.value
    if (!change || !ready.value || busy.value) return
    if (signature() !== change.applied) {
      const ok = await ElMessageBox.confirm(
        '切换后对任务设计所做的修改将被放弃。其他课堂记录不受影响。',
        '恢复切换前的草稿',
        { type: 'warning', confirmButtonText: '放弃后续修改并恢复', cancelButtonText: '保留现稿' },
      ).then(
        () => true,
        () => false,
      )
      if (!ok) return
    }
    if (previous.value !== change || !ready.value || busy.value) return
    Object.assign(book.value, change.prior)
    previous.value = undefined
    ElMessage.success('已回到切换前的草稿。')
  }

  async function capture(mode: CaptureMode) {
    if (!ready.value || busy.value || !classId.value) return
    const draft = book.value.draft
    if (!draft.title.trim()) return ElMessage.warning('请先填写课次标题')
    if (!draft.knowledgeNodeIds.length) return ElMessage.warning('留存教案前，请先关联知识点')
    if (draft.graphVersion !== version.value) return ElMessage.warning('请先核对最新图谱并采用当前版本')
    if (book.value.designs.some((item) => item.title.trim() === draft.title.trim()))
      return ElMessage.warning('本班已有同名课次，请修改标题后再保存教案。')
    const next = mode === 'NEXT'
    const record = JSON.stringify(book.value)
    const expected = revision.value
    const api = history.value
    const ok = await ElMessageBox.confirm(
      '保存本班记录，并在本班教案库留存「' +
        draft.title +
        '」的教学内容。' +
        (next ? '当前设计将移入本班课次，成功后打开空白草稿。' : '继续编辑当前草稿。') +
        '学生观察、口试结果和别名留在原课次。不会发布给学生。',
      next ? '归档并新建' : '留存教案版本',
      { confirmButtonText: next ? '确认归档并新建' : '保存并留存', cancelButtonText: '返回编辑' },
    ).then(
      () => true,
      () => false,
    )
    if (!ok) return
    const changed = () =>
      history.value !== api ||
      revision.value !== expected ||
      !ready.value ||
      record !== JSON.stringify(book.value)
    if (changed()) return ElMessage.warning('当前教学设计已变化，请重新核对。')
    await editor.safe(async () => {
      const snapshot: Notebook = JSON.parse(record)
      const { data } = await api.capture(expected, mode, snapshot).catch((error) => {
        throw new Error(lessonLibraryError(error))
      })
      if (!data?.summary?.id || !Number.isInteger(data.revision))
        throw new Error('未能核实教案是否已保存，请先备份本地编辑并重新载入。')
      publishTeachingChange('studio')
      if (changed()) throw new Error('服务端已保存教案，期间本地有编辑，请先备份本地编辑再重新载入。')
      if (next) {
        snapshot.designs.unshift(snapshot.draft)
        snapshot.draft = { ...emptyDraft(), graphVersion: version.value }
        book.value = snapshot
      }
      revision.value = data.revision
      saved.value = JSON.stringify(book.value)
      previous.value = undefined
      libraryOpen.value = false
      ElMessage.success(
        (data.reused ? '内容相同，沿用' : '已留存') +
          '第 ' +
          data.summary.edition +
          ' 版' +
          (next ? '，可以开始新课次。' : '。'),
      )
    })
  }

  return { libraryOpen, libraryTab, openLibrary, previous, history, useSelection, undoSelection, capture }
}
