import { publishTeachingChange } from '../flow/changes'
import { computed, inject, ref, watch } from 'vue'
import { classCourseName, deletionReason, deleteClass, type TeachingClass } from '../api/classes'
import { confirmDanger } from '../../utils/confirm'
import { readRooms, roomLabel } from './data'

export function useRooms(courseId?: () => number) {
  const rooms = ref<TeachingClass[]>([])
  const course = computed(() => rooms.value.find(r => r.id === r.courseId) ?? rooms.value[0])
  const selected = ref<number[]>([])
  const search = ref('')
  const status = ref('all')
  const page = ref(1)
  const size = ref(10)
  const busy = ref(false)
  const loading = ref(true)
  const error = ref('')
  const notice = ref('')
  const editor = ref(false)
  const editing = ref<TeachingClass>()
  const target = ref<TeachingClass>()
  const toast = inject<(message: string) => void>('showTeacherToast')
  const options = computed(() => [
    { id: 'all', text: '全部', count: rooms.value.length },
    { id: 'open', text: '开放', count: rooms.value.filter((r) => r.status === 'OPEN').length },
    { id: 'empty', text: '待添加学生', count: rooms.value.filter((r) => r.status === 'OPEN' && r.studentCount === 0).length },
    { id: 'inactive', text: '未开放', count: rooms.value.filter((r) => r.status !== 'OPEN').length },
  ])
  const filtered = computed(() => {
    const text = search.value.trim().toLowerCase()
    return rooms.value.filter((r) => {
      if (status.value === 'open' && r.status !== 'OPEN') return false
      if (status.value === 'inactive' && r.status === 'OPEN') return false
      if (status.value === 'empty' && (r.status !== 'OPEN' || r.studentCount !== 0)) return false
      return [roomLabel(r), r.inviteCode, r.semester, classCourseName(r)].some((s) => s?.toLowerCase().includes(text))
    })
  })
  const shown = computed(() => filtered.value.slice((page.value - 1) * size.value, page.value * size.value))
  const reason = (room: TeachingClass) => deletionReason({ ...room, courseId: room.courseId ?? room.id })
  const canDelete = (room: TeachingClass) => !reason(room)
  watch([search, status], () => { page.value = 1 })
  watch(shown, () => { selected.value = [] })

  let version = 0
  async function load() {
    const request = ++version
    error.value = ''
    loading.value = true
    selected.value = []
    try {
      const result = await readRooms(true)
      if (version === request) rooms.value = courseId ? result.filter(r => r.courseId === courseId()) : result
    } catch {
      if (version !== request) return
      rooms.value = []
      error.value = '教学班加载失败，请重新加载。'
    } finally {
      if (version === request) loading.value = false
    }
  }
  function reset() {
    search.value = ''
    status.value = 'all'
    page.value = 1
  }
  function edit(room?: TeachingClass) {
    editing.value = room
    editor.value = true
  }
  async function refresh(id?: number) {
    publishTeachingChange('classes')
    if (id) reset()
    await load()
    if (id) page.value = Math.max(1, Math.ceil((rooms.value.findIndex((r) => r.id === id) + 1) / size.value))
  }
  async function remove(ids: number[]) {
    const records = shown.value.filter((r) => ids.includes(r.id) && canDelete(r))
    if (busy.value || !records.length) return
    const names = records.slice(0, 3).map(roomLabel).join('、')
    await confirmDanger('将删除' + names + (records.length > 3 ? '等 ' + records.length + ' 个教学班' : '') +
      '。原邀请码将失效，删除后无法恢复。', async () => {
      if (busy.value) return
      busy.value = true
      const failed: string[] = []
      try {
        for (const r of records) {
          try { await deleteClass(r.id) } catch { failed.push(roomLabel(r)) }
        }
        if (records.length>failed.length) publishTeachingChange('classes')
        notice.value = '已删除 ' + (records.length - failed.length) + ' 个教学班。' +
          (failed.length ? '以下教学班删除失败，请重试。' + failed.join('、') : '')
        await load()
      } finally {
        busy.value = false
      }
    }, '删除教学班')
  }
  async function copy(room: TeachingClass, includeClass = false) {
    if (!room.inviteCode || room.inviteCode === '-' || room.status !== 'OPEN') return
    const text = includeClass
      ? classCourseName(room) + ' · ' + room.className + '　课程邀请码 ' + room.inviteCode
      : room.inviteCode
    try {
      await navigator.clipboard.writeText(text)
      toast?.('已复制「' + roomLabel(room) + '」的' + (includeClass ? '入班邀请' : '邀请码'))
    } catch {
      notice.value = '浏览器未能复制，请手动复制 ' + text
    }
  }
  return { rooms, course, selected, search, status, options, filtered, shown, page, size, loading, busy, error,
    notice, editor, editing, target, canDelete, reason, load, reset, edit, refresh, remove, copy }
}
