<script setup lang="ts">
import TeachingSelect from '../components/TeachingSelect.vue'
import { useTeachingContext } from '../navigation/context'
import TeachingPageHeader from '../components/TeachingPageHeader.vue'
import { computed, inject, nextTick, onMounted, onUnmounted, reactive, ref, shallowRef, watch } from 'vue'
import VideoTrackingPanel from '../resource/VideoTrackingPanel.vue'
import { isPython } from '../course'
import { linkedIds } from '../materialCoverage'
import ResourceMentions from '../resource/ResourceMentions.vue'
import { ElMessageBox } from 'element-plus'
import { useRoute, useRouter } from 'vue-router'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import KnowledgeTagInput from '../../components/teacher/KnowledgeTagInput.vue'
import type { UploadFile, UploadUserFile } from 'element-plus'
import {
  Delete,
  InfoFilled,
  View,
  Document,
  FolderOpened,
  MoreFilled,
  SortDown,
  SortUp,
  Download,
  Edit,
  Plus,
  Refresh,
  Search,
  Upload,
  VideoPlay,
} from '@element-plus/icons-vue'
import {
  getAllResources,
  getResourceDetail,
  createResource as apiCreateResource,
  type CourseResource,
  updateResource as apiUpdateResource,
  deleteResource as apiDeleteResource,
  getResourcePreview,
  type ResourcePreview,
} from '../api/resources'
import { classCourseName, getAllClasses } from '../api/classes'
import ResourceAudience from '../resource/ResourceAudience.vue'
import EditionAssignments from '../resource/EditionAssignments.vue'
import ResourceMark from '../resource/ResourceMark.vue'
import MaterialPath from '../resource/MaterialPath.vue'
import MaterialImpact from '../resource/MaterialImpact.vue'
import ReplacementImpact from '../resource/ReplacementImpact.vue'
import MaterialSuggestions from '../resource/MaterialSuggestions.vue'
import { materialIndex, materialTarget, reviewedIds, visibleIn, type MaterialIndex } from '../resource/materialPath'
import { publishTeachingChange } from '../flow/changes'
import { roomLabel, isDraft, readScope, scopeLabel, publication, type Room, type Scope } from '../resource/scope'
import { downloadMaterial, resolveResourceUrl, useMaterialSource, errorMessage } from '../resource/materialSource'
import { isManagedContent } from '../api/materialContent'
import { getKnowledgeGraph } from '../api/knowledge'
import { confirmDanger, confirmPrimary } from '../../utils/confirm'
import { useUserStore } from '../../stores/user'

import VideoCaptions from '../components/VideoCaptions.vue'
import MaterialReview from '../components/MaterialReview.vue'
import CitationReader from '../resource/CitationReader.vue'
import { citationRequest } from '../resource/citation'
import { canBuildFrom } from '../resource/editionGraph'
import { uploadEdition, editEdition, adoptEdition, editions, edition, type Edition, type EditionSummary } from '../api/editions'

const latest = ref<Record<number, EditionSummary>>({})
const review = ref<Edition>()
const analyze = ref(true)
const subtitle = ref<File>()
const transcribe = ref(false)
const reviewLoading = ref<number>()
async function openReview(id: number) {
  if (!currentCourse.value || reviewLoading.value) return
  reviewLoading.value = id
  try {
    review.value = (await edition(currentCourse.value.id, id)).data
  } catch (e) {
    showTeacherToast?.(errorMessage(e, '读取资料版本失败，请刷新重试'))
  } finally { reviewLoading.value = undefined }
}
type ResourceType = 'PDF' | 'PPT' | 'WORD' | 'VIDEO' | 'IMAGE' | 'LINK' | 'CODE'
type ResourceStatus = 'published' | 'draft'
type PreviewMode = 'document' | 'video' | 'link' | 'image' | 'code'

interface CatalogOption {
  id: number
  courseId: number
  label: string
  type: '章' | '节'
}

interface CourseOption {
  id: number
  name: string
  rooms: Room[]
  catalogNodes: CatalogOption[]
}

interface TeachingResource {
  id: number
  title: string
  fileName: string
  fileUrl?: string
  mimeType?: string
  type: ResourceType
  classId: number
  courseId: number
  courseName: string
  catalogId: number | null
  catalogName: string
  visibleScope: string
  scope: Scope
  edition?: EditionSummary
  uploader: string
  fileSize: string
  duration: string
  knowledgeIds: number[]
  knowledgePoints: string[]
  invalidTags: boolean
  status: ResourceStatus
  previewMode: PreviewMode
  previewStatus: 'READY' | 'PROCESSING' | 'FAILED'
  downloadEnabled: boolean
  uploadTime: string
}

interface KnowledgeTagOption {
  id: number
  name: string
  chapter?: string
}

interface ResourceForm {
  courseId: number | null
  catalogId: number | null
  title: string
  type: ResourceType
  visibleScope: Scope
  downloadEnabled: boolean
  knowledgeText: string
}

const showTeacherToast = inject<(message: string) => void>('showTeacherToast')
const userStore = useUserStore()
const router = useRouter()
const route = useRoute()

// ── 对接后端 API：状态 ──
const loading = ref(true)
const loadError = ref('')
const resources = ref<TeachingResource[]>([])
const courseOptions = ref<CourseOption[]>([])
const selectedCourse = ref<number>()
const currentCourse = computed(() => courseOptions.value.find(course => course.id === selectedCourse.value))
const rooms = computed(() => currentCourse.value?.rooms ?? [])
const openRooms = computed(() => rooms.value.filter(r => r.status === 'OPEN'))
const canUpload = computed(() => openRooms.value.length > 0)
const knowledgeNodeNameMap = ref<Record<number, string>>({})
const knowledgeOptionsByCourse = ref<Record<number, KnowledgeTagOption[]>>({})
const topicIndex = shallowRef<MaterialIndex>()
const partial = ref(false)
const target = computed(() => materialTarget(route.query, topicIndex.value, openRooms.value.map(room => room.id)))
const topic = computed(() => target.value.node)
const citation = computed(() => {
  const action = route.query.action
  if (loading.value || !(Array.isArray(action) ? action.includes('locate') : action === 'locate')) return
  try {
    return { request: citationRequest(route.query, topicIndex.value, openRooms.value.map(r => r.id), latest.value) }
  } catch (e) {
    return { error: errorMessage(e, '当前引文不可用，请重新选择。') }
  }
})

// 后端 CourseResource → 前端 TeachingResource 映射
function parseCourseInfo(courseInfoJson: string | null, courseInfo?: Record<string, unknown>) {
  if (courseInfo && Object.keys(courseInfo).length) return courseInfo
  if (!courseInfoJson) return {}
  try {
    return JSON.parse(courseInfoJson) as Record<string, unknown>
  } catch {
    return {}
  }
}

function readCatalogOptions(info: Record<string, unknown>, courseId: number): CatalogOption[] {
  const nodes = Array.isArray(info.catalogNodes) ? info.catalogNodes : []
  return nodes.map((node: any) => {
    const title = String(node.title || node.name || '未命名目录').trim()
    return {
      id: Number(node.id),
      courseId,
      label: title,
      type: (node.nodeType === '节' ? '节' : '章') as CatalogOption['type'],
    }
  }).filter((node) => Number.isFinite(node.id))
}

function mapCourseResource(item: CourseResource, course: CourseOption): TeachingResource {
  const type = normalizeResourceType(item.resourceType, item.fileName, item.mimeType)
  const dateStr = item.createdAt ? item.createdAt.substring(0, 16).replace('T', ' ') : ''
  const linked = linkedIds(item.knowledgeNodeIdsJson)
  const knowledgeIds = linked ?? []
  const knowledgePoints = knowledgeIds.map(id => knowledgeNodeNameMap.value[id] || `知识点 #${id}`)
  const record = latest.value[item.id]
  if (record?.active === false || (isManagedContent(item.fileUrl) && !record)) throw new Error('资料版本已变化，请刷新后重试')
  const scope = readScope(record, item.classId)
  const draft = isDraft(record)
  const catalog = course?.catalogNodes.find((node) => node.id === item.catalogNodeId)
  return {
    id: item.id,
    title: item.resourceTitle || '',
    fileName: item.fileName || '未上传文件',
    fileUrl: item.fileUrl || '',
    mimeType: item.mimeType || '',
    type,
    classId: item.classId ?? 0,
    courseId: course.id,
    courseName: course.name,
    catalogId: item.catalogNodeId ?? null,
    catalogName: catalog?.label || (item.catalogNodeId ? '原目录已移除' : '未关联目录'),
    edition: record,
    scope,
    visibleScope: draft ? '草稿 · 仅教师可见' : scopeLabel(scope, course.rooms, record?.futureClasses),
    uploader: item.uploaderName || `用户 #${item.uploaderId}`,
    fileSize: formatSizeFromBytes(item.fileSize),
    duration: item.durationSeconds ? formatDuration(item.durationSeconds) : '',
    knowledgeIds,
    invalidTags: linked === null,
    knowledgePoints,
    status: draft ? 'draft' : 'published',
    previewMode: previewModeByType(type),
    previewStatus: item.previewStatus === 'PROCESSING' || item.previewStatus === 'FAILED' ? item.previewStatus : 'READY',
    downloadEnabled: item.downloadEnabled !== false,
    uploadTime: dateStr,
  }
}

function normalizeResourceType(backendType: string, fileName = '', mimeType = ''): ResourceType {
  const lowerName = (fileName || '').toLowerCase()
  const lowerMime = (mimeType || '').toLowerCase()
  if (backendType === 'LINK') return 'LINK'
  if (lowerMime === 'application/pdf' || lowerName.endsWith('.pdf')) return 'PDF'
  if (lowerName.endsWith('.ppt') || lowerName.endsWith('.pptx')) return 'PPT'
  if (lowerName.endsWith('.doc') || lowerName.endsWith('.docx')) return 'WORD'
  if (lowerMime.startsWith('image/') || /\.(png|jpe?g|gif|webp|bmp)$/i.test(fileName)) return 'IMAGE'
  if (lowerMime.startsWith('video/') || /\.(mp4|m4v|mov|webm|ogv|ogg)$/i.test(fileName)) return 'VIDEO'
  if (/\.(ipynb|py|csv|txt|md|json|xlsx?|parquet|zip)$/i.test(fileName)) return 'CODE'
  const map: Record<string, ResourceType> = {
    VIDEO: 'VIDEO', PDF: 'PDF', PPT: 'PPT', DOC: 'WORD', WORD: 'WORD',
    LINK: 'LINK', IMAGE: 'IMAGE', CODE: 'CODE',
  }
  return map[backendType] || 'CODE'
}

function formatDuration(seconds: number): string {
  if (!seconds) return ''
  const m = Math.floor(seconds / 60)
  const s = seconds % 60
  return `${m}:${s.toString().padStart(2, '0')}`
}

// ── 加载课程列表 ──
async function loadClasses() {
  try {
    const records = await getAllClasses()
    const grouped = new Map<number, CourseOption>()
    for (const room of records) {
      const { id, status, className, courseId } = room
      if (courseId === id) {
        grouped.set(id, {
          id, name: classCourseName(room), rooms: [],
          catalogNodes: readCatalogOptions(parseCourseInfo(room.courseInfoJson, room.courseInfo), id),
        })
      }
      grouped.get(courseId)?.rooms.push({ id, status, className })
    }
    courseOptions.value = [...grouped.values()]
    const requested = route.query.courseId
    let preferred = courseOptions.value.find(course => String(course.id) === requested)
    const file = route.query.resourceId
    if (requested === undefined && typeof file === 'string' && /^[1-9]\d*$/.test(file) && courseOptions.value.length > 1) {
      try {
        const { data } = await getResourceDetail(Number(file))
        preferred = courseOptions.value.find(course => course.rooms.some(room => room.id === data.classId))
      } catch { /* The ordinary detail loader will display a stale or unavailable link. */ }
    }
    selectedCourse.value = requested !== undefined ? preferred?.id
      : preferred?.id ?? courseOptions.value.find(course => isPython(course.name))?.id ?? courseOptions.value[0]?.id
    catalogOptions.value = currentCourse.value?.catalogNodes ?? []
  } catch {
    loadError.value = '课程信息加载失败。'
    courseOptions.value = []
    catalogOptions.value = []
  }
}

async function loadKnowledgeOptions() {
  topicIndex.value = undefined
  knowledgeNodeNameMap.value = {}
  knowledgeOptionsByCourse.value = {}
  const course = currentCourse.value
  if (!course) return
  try {
    const graph = await getKnowledgeGraph(course.id)
    const confirmed = graph.data.nodes.filter(node => node.status === 'CONFIRMED' && (node.courseId == null || node.courseId === course.id))
    topicIndex.value = materialIndex(graph.data, course.id)
    knowledgeOptionsByCourse.value[course.id] = confirmed.map(node => {
      knowledgeNodeNameMap.value[node.id] = node.nodeName
      const chapter = course.catalogNodes.find(item => item.id === node.catalogNodeId)?.label
      return { id: node.id, name: node.nodeName, chapter }
    })
  } catch {
    loadError.value = '知识图谱加载失败，请刷新后再新增知识点关联。'
  }
}
// ── 加载资源列表 ──
let loadSequence = 0
async function loadResources() {
  const token = ++loadSequence
  loading.value = true
  try {
    const course = currentCourse.value
    if (!course) return
    const ids = new Set(course.rooms.map(room => room.id))
    const [records, meta] = await Promise.all([getAllResources({ courseId: course.id }), editions(course.id)])
    if (token !== loadSequence) return
    latest.value = Object.fromEntries((meta?.data ?? []).map(item => [item.id, item]))
    resources.value = records.filter(r => ids.has(r.classId))
      .map(item => mapCourseResource(item, course))
      .sort((a,b) => b.uploadTime.localeCompare(a.uploadTime) || b.id - a.id)
    partial.value = resources.value.some(file => file.invalidTags)
    currentPage.value = Math.min(currentPage.value, Math.max(1, Math.ceil(totalCount.value / pageSize.value)))
  } catch {
    if (token !== loadSequence) return
    resources.value = []
    loadError.value = '资源或版本列表加载失败。'
  } finally {
    if (token === loadSequence) loading.value = false
  }
}
function materialsChanged() {
  publishTeachingChange('materials')
  return loadResources()
}

// ── 初始化 ──
async function initialize() {
  loadError.value = ''
  loading.value = true
  await loadClasses()
  if (currentCourse.value) {
    await loadKnowledgeOptions()
    await loadResources()
  } else {
    resources.value = []
    loading.value = false
  }
  openInitialResourceAction()
}
onMounted(initialize)

async function changeCourse(id: number) {
  if (loading.value || saving.value || id === selectedCourse.value || !courseOptions.value.some(course => course.id === id)) return
  loading.value = true
  actionNotice.value = ''
  loadError.value = ''
  resources.value = []
  latest.value = {}
  selectedRows.value = []
  selectedCourse.value = id
  catalogOptions.value = currentCourse.value?.catalogNodes ?? []
  await router.replace({ path: route.path, query: { courseId: String(id) } })
  resetFilters()
  matchOpen.value = false
  await loadKnowledgeOptions()
  await loadResources()
}

const catalogOptions = ref<CatalogOption[]>([])

const typeOptions: Array<{ label: string; value: ResourceType | '全部类型' }> = [
  { label: '全部类型', value: '全部类型' },
  { label: 'PDF 文档', value: 'PDF' },
  { label: 'PPT 课件', value: 'PPT' },
  { label: 'Word 文档', value: 'WORD' },
  { label: '课程视频', value: 'VIDEO' },
  { label: '图片素材', value: 'IMAGE' },
  { label: '链接资源', value: 'LINK' },
  { label: '代码与数据附件', value: 'CODE' },
]

// resources 数据由 API 加载，见 loadResources()

const keyword = ref('')
type Group = 'all' | ResourceStatus | 'unlinked'
const showFilters = ref(false)
const selectedGroup = ref<Group>('all')
const selectedRoom = ref<number | 'all'>('all')
const oldestFirst = ref(false)
const selectedCatalogId = ref<number | '全部目录'>('全部目录')
const selectedType = ref<ResourceType | '全部类型'>('全部类型')
const currentPage = ref(1)
const pageSize = ref(10)
const selectedRows = ref<TeachingResource[]>([])
const uploadDialogVisible = ref(false)
const editDialogVisible = ref(false)
const detailEditing = ref(false)
const previewDrawerVisible = ref(false)
const videoTrackingVisible = ref(false)
const videoPreviewError = ref('')
const videoElement = ref<HTMLVideoElement>()
const imageLoadError = ref(false)
function seek(seconds: number) {
  if (!videoElement.value || !Number.isFinite(seconds) || seconds < 0) return
  videoElement.value.currentTime = seconds
  videoElement.value.focus()
}
async function retryActivePreview() {
  const resource = activeResource.value
  if (!resource) return
  activeResource.value = null
  await nextTick()
  activeResource.value = resource
  imageLoadError.value = false
  videoPreviewError.value = ''
}
function openPreviewDetails() {
  previewDrawerVisible.value = false
  if (activeResource.value) openDetailDialog(activeResource.value)
}
const officePreviewLoading = ref(false)
const officePreview = ref<ResourcePreview | null>(null)
const officePreviewError = ref('')
const activeResource = ref<TeachingResource | null>(null)
const uploadFileList = ref<UploadUserFile[]>([])
const editUploadFileList = ref<UploadUserFile[]>([])
const batchFileList = ref<UploadUserFile[]>([])
const batchDialogVisible = ref(false)
const batchScope = ref<Scope>([])
const batchDownload = ref(true)
const warnFileLimit = () => { formError.value = '每次只能选择一份文件，请先移除已选文件或改用批量上传。' }
const batchFailures = ref(new Map<UploadUserFile['uid'], string>())
const pendingErrors = computed(() => batchFileList.value.flatMap(file => {
  const reason = batchFailures.value.get(file.uid)
  return reason ? [{ uid: file.uid, name: file.name, reason }] : []
}))
const actionNotice = ref('')
const formError = ref('')
const savingAction = ref<'draft' | 'publish' | 'withdraw' | ''>('')
const saving = computed(() => !!savingAction.value)
const progress = ref('')
const downloading = ref<number>()
const draftCount = computed(() => resources.value.filter(item => item.status === 'draft').length)
const groups = computed<{ value: Group; label: string; count: number }[]>(() => [
  { value: 'all', label: '全部资源', count: resources.value.length },
  { value: 'published', label: '已发布', count: resources.value.length - draftCount.value },
  { value: 'draft', label: '草稿', count: draftCount.value },
  { value: 'unlinked', label: '未关联知识点', count: resources.value.filter(item => !item.knowledgePoints.length).length },
])
const roomStats = computed(() => openRooms.value.map(room => ({
  ...room, count: resources.value.filter(row => visibleIn(row, room.id)).length,
})))
const filterRoom = computed(() => openRooms.value.find(room => room.id === selectedRoom.value))
const matchOpen = ref(route.query.tool === 'match' || (route.query.nodeId !== undefined && route.query.action !== 'upload'))
watch(() => route.query.nodeId, id => { if (id !== undefined) matchOpen.value = true })
function resourceTool(id: string) {
  if (loading.value || saving.value || loadError.value) return
  if (id === 'upload' && canUpload.value) openUploadDialog()
  if (id === 'batch' && canUpload.value) openBatchDialog()
  if (id === 'match' || id === 'resources') {
    if (selectedGroup.value === 'draft' || selectedGroup.value === 'unlinked') changeGroup('all')
    matchOpen.value = id === 'match'
  }
}
const filtered = computed(() => route.query.nodeId !== undefined || selectedGroup.value !== 'all' || selectedRoom.value !== 'all' ||
  !!keyword.value.trim() || selectedType.value !== '全部类型' || selectedCatalogId.value !== '全部目录')
function changeGroup(group: Group) {
  selectedGroup.value = group
  if (group === 'draft' || group === 'unlinked') matchOpen.value = false
  if (group === 'draft') changeRoom('all')
}
function changeRoom(value: number | 'all') {
  if (value !== 'all' && !openRooms.value.some(room => room.id === value)) return
  selectedRoom.value = value
  if (value !== 'all' && selectedGroup.value === 'draft') selectedGroup.value = 'all'
  if (topic.value) setTopic(topic.value.id, false)
  else if (route.query.classId !== undefined && route.query.nodeId === undefined &&
      route.query.resourceId === undefined && route.query.action === undefined) {
    const query = { ...route.query }
    if (value === 'all') delete query.classId
    else query.classId = String(value)
    void router.replace({ path: route.path, query })
  }
}
function planForRoom(id:number, nodeId:number) {
  if (!openRooms.value.some(room => room.id === id)) return
  selectedRoom.value = id
  setTopic(nodeId)
}
function setTopic(id?: number, reset = true) {
  const query = {...route.query}
  delete query.tool
  // Discard incompatible one-shot actions, even when clearing a malformed topic link.
  delete query.resourceId
  delete query.action
  delete query.fragment
  delete query.edition
  delete query.lesson
  if (id != null) {
    const index = topicIndex.value
    if (!index?.graph.byId.has(id)) return
    query.courseId = String(index.courseId)
    query.v = String(index.version)
    query.nodeId = String(id)
    if (selectedRoom.value === 'all') delete query.classId
    else query.classId = String(selectedRoom.value)
    if (reset) {
      keyword.value = ''
      selectedGroup.value = 'all'
      selectedCatalogId.value = '全部目录'
      selectedType.value = '全部类型'
    }
  } else if (query.nodeId !== undefined) {
    delete query.courseId
    delete query.v
    delete query.nodeId
    delete query.classId
  } else return
  void router.replace({path:route.path,query})
}
function detailById(id: number) {
  const row = resources.value.find(item => item.id === id)
  if (row) openDetailDialog(row)
}
function uploadForTopic(id: number) {
  const point = topicIndex.value?.graph.byId.get(id)
  if (!point || !filterRoom.value || partial.value) return
  openUploadDialog(filterRoom.value)
  resourceForm.knowledgeText = tagFor(point.id)
}
function tagFor(id: number) {
  const name = knowledgeNodeNameMap.value[id]
  if (name && !/[、,，;；\n]/.test(name) && !/^知识点\s*#\s*\d+$/.test(name)
    && Object.values(knowledgeNodeNameMap.value).filter(value => value === name).length === 1) return name
  return '知识点 #' + id
}
function toggleMention(id: number) {
  if (!knowledgeNodeNameMap.value[id]) {
    formError.value = '知识点已变更，请刷新后重试。'
    return
  }
  const tags = resourceKnowledgeTags.value
  const selected = newIds.value?.includes(id)
  resourceKnowledgeTags.value = selected ? tags.filter(tag => tag !== tagFor(id) && tag !== '知识点 #' + id)
    : [...tags, tagFor(id)]
}
const canReplace = computed(() => activeResource.value?.courseId === activeResource.value?.classId)
const separateFile = ref(false)
const keepFuture = ref(true)
const activeSeries = computed(() => {
  const current = activeResource.value?.edition
  if (!current?.seriesId || !current.seriesVersion) return []
  return Object.values(latest.value).filter(item => item.seriesId === current.seriesId &&
    item.seriesVersion === current.seriesVersion).sort((a, b) => b.revision - a.revision)
})
const separateUpload = computed(() => !!editUploadFileList.value.length && separateFile.value)
const seriesImpact = computed(() => activeSeries.value.length && !separateUpload.value
  ? { ids: activeSeries.value.map(item => item.id), replacing: !!editUploadFileList.value.length } : undefined)
const canEditScope = computed(() => !!activeResource.value?.edition || !!editUploadFileList.value.length)
const isEditingDraft = computed(() => activeResource.value?.status === 'draft')
const createEmptyForm = (): ResourceForm => ({
  courseId: null,
  catalogId: null,
  title: '',
  type: 'PDF',
  visibleScope: [],
  downloadEnabled: true,
  knowledgeText: '',
})

const resourceForm = reactive<ResourceForm>(createEmptyForm())
const editForm = reactive<ResourceForm>(createEmptyForm())

const canPublish = (scope: Scope) => canUpload.value && (scope === '*' || scope.length > 0)
const uploadTypes = typeOptions.slice(1).filter(item => item.value !== 'LINK')
const linkAddress = ref('')
const uploadingLink = computed(() => resourceForm.type === 'LINK')
function toggleLink() {
  if (uploadFileList.value.length || saving.value) return
  resourceForm.type = uploadingLink.value ? 'PDF' : 'LINK'
  if (resourceForm.visibleScope === '*' || resourceForm.visibleScope.length > 1) resourceForm.visibleScope = []
  formError.value = ''
}
const mentionFile = computed(() => {
  const file = getSelectedRawFile(uploadFileList.value)
  return file && /\.(pdf|pptx|docx|md|txt|csv|py)$/i.test(file.name) ? file : undefined
})

const filteredResources = computed(() => {
  if (target.value.error) return []
  const id = topic.value?.id
  const query = keyword.value.trim().toLowerCase()
  const group = selectedGroup.value
  const room = selectedRoom.value
  const matches = resources.value.filter(item =>
    (id == null || item.knowledgeIds.includes(id)) &&
    (room === 'all' || visibleIn(item, room)) &&
    (group === 'all' || group === item.status || (group === 'unlinked' && !item.knowledgePoints.length)) &&
    (selectedCatalogId.value === '全部目录' || item.catalogId === selectedCatalogId.value) &&
    (selectedType.value === '全部类型' || item.type === selectedType.value) &&
    (!query || [item.title, item.fileName, item.uploader, item.catalogName, ...item.knowledgePoints]
      .some(value => value.toLowerCase().includes(query))))
  return oldestFirst.value ? matches.reverse() : matches
})
const totalCount = computed(() => filteredResources.value.length)
// A single result can show its teaching context without reading the protected file.
const singleResult = computed(() => totalCount.value === 1 && !loading.value && !loadError.value
  ? filteredResources.value[0] : undefined)
const classVisibility = computed(() => {
  const file = singleResult.value
  if (!file || file.status !== 'published') return []
  return openRooms.value.map(room => ({ room, visible: visibleIn(file, room.id) }))
})
const pagedResources = computed(() => {
  const start = (currentPage.value - 1) * pageSize.value
  return filteredResources.value.slice(start, start + pageSize.value)
})

watch([keyword, selectedRoom, selectedGroup, selectedCatalogId, selectedType, oldestFirst, pageSize, topic], () => {
  currentPage.value = 1
})
watch(pagedResources, () => { selectedRows.value = [] })
const allChecked = computed(() => !!pagedResources.value.length && selectedRows.value.length === pagedResources.value.length)
const toggleAll = () => { selectedRows.value = allChecked.value ? [] : [...pagedResources.value] }
function toggleSelection(row: TeachingResource) {
  if (selectedRows.value.includes(row)) selectedRows.value = selectedRows.value.filter(item => item !== row)
  else selectedRows.value.push(row)
}

const emptyTitle = computed(() => {
  if (loadError.value) return '资料暂不可用'
  if (!currentCourse.value) return courseOptions.value.length ? '原课程已不可用' : '先开设 Python 课程'
  if (resources.value.length && filtered.value) return '没有符合当前筛选条件的资料'
  if (!canUpload.value) return '当前没有开放的教学班'
  return '添加第一份课程资料'
})
const emptyHint = computed(() => {
  if (loadError.value) return '重新加载后再查看资料。'
  if (!currentCourse.value) return courseOptions.value.length ? '请重新选择课程，再核对资料和发布范围。' : '开课后，可以为各教学班准备和发布不同资料。'
  if (resources.value.length && filtered.value) return '试试其他关键词、教学班或文件类型。'
  if (!canUpload.value) return '开放教学班后，可上传资料和保存草稿。'
  return '可以先保存讲义、Notebook 或课程视频，核对知识点后再按班发布。'
})
const typeMeta: Record<ResourceType, { label: string; className: string }> = {
  PDF: { label: 'PDF', className: 'type-doc' },
  PPT: { label: 'PPT', className: 'type-ppt' },
  WORD: { label: 'Word', className: 'type-doc' },
  VIDEO: { label: '视频', className: 'type-video' },
  IMAGE: { label: '图片', className: 'type-image' },
  LINK: { label: '链接', className: 'type-link' },
  CODE: { label: '代码', className: 'type-code' },
}

const getTypeMeta = (type: ResourceType) => typeMeta[type]
const hasResourceFile = (resource: TeachingResource | null) => !!resource && resource.fileName !== '未上传文件'
const rawResourceUrl = (resource: TeachingResource) =>
  resource.fileUrl || (resource.type === 'LINK' && /^https?:\/\//i.test(resource.fileName) ? resource.fileName : '')
const canAccessActiveResource = computed(() => {
  const raw = activeResource.value && rawResourceUrl(activeResource.value)
  return !!raw && (isManagedContent(raw) || !!resolveResourceUrl(raw))
})
const isPdfResource = (resource: TeachingResource) => /\.pdf$/i.test(resource.fileName)
const isOfficeResource = (resource: TeachingResource) => ['PPT', 'WORD'].includes(resource.type)
const isTextResource = (resource: TeachingResource) => /\.(py|txt|md|csv|ipynb|srt|vtt)$/i.test(resource.fileName)
const { url: activeResourceUrl, error: sourceError, loading: sourceLoading } = useMaterialSource(() => {
  const resource = activeResource.value
  if (!previewDrawerVisible.value || !resource || resource.previewStatus !== 'READY') return
  if (resource.type === 'LINK' || isOfficeResource(resource)) return
  if (['IMAGE', 'VIDEO'].includes(resource.type) || isPdfResource(resource) || isTextResource(resource)) {
    return resource.fileUrl
  }
})
const canRenderActiveVideo = computed(() => activeResource.value?.type === 'VIDEO' && !!activeResourceUrl.value && !videoPreviewError.value)
const canRenderOfficePreview = computed(() => {
  const preview = officePreview.value
  return !!preview && (preview.previewType === 'DOCX' || preview.previewType === 'PPTX')
})
const previewFallbackMessage = computed(() => {
  const resource = activeResource.value
  if (sourceLoading.value) return '正在获取原件…'
  if (sourceError.value) return sourceError.value
  if (imageLoadError.value) return '图片加载失败，请核对文件后重试'
  if (videoPreviewError.value) return videoPreviewError.value
  if (!resource || !hasResourceFile(resource)) return '该资源暂未上传文件'
  if (resource.previewStatus === 'PROCESSING') return '正在生成预览'
  if (!canAccessActiveResource.value) return '只有资料信息，暂时没有可访问的原件。请在详情中核对或替换文件。'
  if (resource.type === 'LINK') return '请在新窗口中打开外部链接'
  if (officePreviewLoading.value) return '正在生成 Office 在线预览'
  if (officePreviewError.value) return officePreviewError.value
  if (isOfficeResource(resource)) return officePreview.value?.message || '当前 Office 文件暂无可渲染内容，可下载查看'
  return resource.downloadEnabled ? '当前文件类型暂不支持在线预览，可下载查看' : '当前文件类型暂不支持预览，且已禁用下载'
})

watch(() => previewDrawerVisible.value && activeResource.value, async (resource, _, onCleanup) => {
  let stale = false
  onCleanup(() => { stale = true })
  officePreview.value = null
  officePreviewError.value = ''
  officePreviewLoading.value = false
  if (!resource || !isOfficeResource(resource) || !resource.fileUrl) return
  officePreviewLoading.value = true
  try {
    const res = await getResourcePreview(resource.id)
    if (!stale) officePreview.value = res.data
  } catch {
    if (!stale) officePreviewError.value = 'Office 在线预览生成失败，请稍后重试'
  } finally {
    if (!stale) officePreviewLoading.value = false
  }
})
const handleVideoPreviewLoaded = () => {
  videoPreviewError.value = ''
}

const handleVideoPreviewError = () => {
  videoPreviewError.value = '视频无法播放。请确认后端文件可访问，或将视频转码为浏览器支持的 H.264/AAC MP4 后重新上传'
}

onUnmounted(() => {
  loadSequence++
})

const formatSizeFromBytes = (size: number) => {
  if (!size) return '大小未知'
  if (size < 1024) return size + ' B'
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / (1024 * 1024)).toFixed(1)} MB`
}

const inferTypeByFile = (fileName: string): ResourceType => {
  const lower = fileName.toLowerCase()
  if (/\.(mp4|m4v|mov|webm|ogv|ogg)$/.test(lower)) return 'VIDEO'
  if (lower.endsWith('.ppt') || lower.endsWith('.pptx')) return 'PPT'
  if (lower.endsWith('.doc') || lower.endsWith('.docx')) return 'WORD'
  if (/\.(png|jpe?g|gif|webp|bmp)$/.test(lower)) return 'IMAGE'
  return lower.endsWith('.pdf') ? 'PDF' : 'CODE'
}

const previewModeByType = (type: ResourceType): PreviewMode => {
  if (type === 'VIDEO') return 'video'
  if (type === 'IMAGE') return 'image'
  if (type === 'LINK') return 'link'
  if (type === 'CODE') return 'code'
  return 'document'
}
const resetUpload = () => {
  linkAddress.value = ''
  subtitle.value = undefined
  transcribe.value = false
  analyze.value = true
  formError.value = ''
  actionNotice.value = ''
}
const openUploadDialog = (room: Room | undefined = filterRoom.value) => {
  resetUpload()
  Object.assign(resourceForm, createEmptyForm(), {
    courseId: currentCourse.value?.id ?? null,
    visibleScope: room ? [room.id] : [],
    catalogId: selectedCatalogId.value === '全部目录' ? null : selectedCatalogId.value,
  })
  uploadFileList.value = []
  uploadDialogVisible.value = true
}
const clearActionQuery = () => {
  const nextQuery = { ...route.query }
  // An audience hint belongs to the one-shot request. Never replay it as a list filter.
  if (nextQuery.action === 'upload' || (nextQuery.resourceId != null && nextQuery.nodeId === undefined)) {
    delete nextQuery.classId
  }
  if (nextQuery.action === 'upload') {
    delete nextQuery.nodeId
    delete nextQuery.catalogNodeId
    delete nextQuery.v
  }
  delete nextQuery.action
  delete nextQuery.resourceId
  delete nextQuery.preview
  delete nextQuery.fragment
  delete nextQuery.edition
  void router.replace({ path: route.path, query: nextQuery })
}

const openInitialResourceAction = () => {
  if (loading.value || (!currentCourse.value && (loadError.value || courseOptions.value.length)) || saving.value) return
  if (citation.value) {
    if (citation.value.request) selectedRoom.value = citation.value.request.classId
    return
  }
  // An upload coming from the chapter editor names a chapter/point but carries no graph version.
  // Versioned graph links always follow the stricter graph navigation branch below.
  if (route.query.action === 'upload' && route.query.v === undefined && route.query.resourceId === undefined) {
    const { courseId, classId, catalogNodeId, nodeId } = route.query
    const room = openRooms.value.find(item => String(item.id) === classId)
    const catalog = catalogOptions.value.find(option => String(option.id) === catalogNodeId)
    const point = currentCourse.value && knowledgeOptionsByCourse.value[currentCourse.value.id]?.find(item => String(item.id) === nodeId)
    if (classId !== undefined && !room) actionNotice.value = '原教学班已不可用，请重新选择上传范围。'
    else if (!canUpload.value) actionNotice.value = '请先开放一个教学班。'
    else if ((courseId !== undefined && courseId !== String(currentCourse.value?.id))
      || (catalogNodeId !== undefined && !catalog)
      || (nodeId !== undefined && (!point || !courseId))) {
      actionNotice.value = '课程、章节或知识点已变化，请返回目录刷新核对。'
    } else {
      openUploadDialog(room)
      if (catalog) resourceForm.catalogId = catalog.id
      if (point) resourceForm.knowledgeText = tagFor(point.id)
    }
    clearActionQuery()
    return
  }
  if (route.query.nodeId !== undefined) {
    if (topic.value) {
      selectedRoom.value = openRooms.value.find(room => String(room.id) === route.query.classId)?.id ?? 'all'
    }
    return
  }
  if (route.query.resourceId != null) {
    const id = route.query.resourceId
    const item = resources.value.find(r => String(r.id) === id)
    const hint = route.query.classId
    const room = openRooms.value.find(r => String(r.id) === hint)
    if (!item && loadError.value) return
    if (!item || (route.query.courseId !== undefined && route.query.courseId !== String(item.courseId))) {
      actionNotice.value = '资料已移除或不属于当前课程，请重新选择。'
    } else if (hint !== undefined && (!room || !visibleIn(item, room.id))) {
      actionNotice.value = '原教学班已不可用或该班无法查看此资料，请重新选班。'
    } else {
      if (room) changeRoom(room.id)
      if (route.query.preview === '1') openPreview(item)
      else openDetailDialog(item)
    }
  } else if (route.query.action === 'upload') {
    actionNotice.value = '请重新选择需要上传的章节和班级。'
  } else if (route.query.classId !== undefined || route.query.tool === 'batch') {
    const requested = openRooms.value.find(r => String(r.id) === route.query.classId)
    if (route.query.classId !== undefined && !requested) {
      actionNotice.value = '指定的教学班已不可用，请重新选择可见班级。'
      return
    }
    if (requested) selectedRoom.value = requested.id
    if (route.query.tool !== 'batch') return
    resourceTool('batch')
    const { tool, ...rest } = route.query
    void router.replace({ path: route.path, query: rest })
    return
  } else return
  clearActionQuery()
}
watch(() => route.query, openInitialResourceAction)

const openBatchDialog = () => {
  resetUpload()
  batchScope.value = filterRoom.value ? [filterRoom.value.id] : []
  batchDownload.value = true
  batchFailures.value.clear()
  batchFileList.value = []
  batchDialogVisible.value = true
}
const handleUploadFileChange = (file: UploadFile) => {
  formError.value = ''
  uploadFileList.value = file ? [file] : []
  if (!resourceForm.title && file.name) resourceForm.title = file.name.replace(/\.[^.]+$/, '')
  resourceForm.type = inferTypeByFile(file.name || '')
}

const handleUploadFileRemove = (file: UploadFile) => {
  if (resourceForm.title === file.name.replace(/\.[^.]+$/, '')) resourceForm.title = ''
  uploadFileList.value = []
  formError.value = ''
  subtitle.value = undefined
  transcribe.value = false
}

const handleEditFileChange = (file: UploadFile) => {
  formError.value = ''
  editUploadFileList.value = file ? [file] : []
  if (!editForm.title && file.name) editForm.title = file.name.replace(/\.[^.]+$/, '')
  editForm.type = inferTypeByFile(file.name || '')
}

const handleEditFileRemove = () => {
  formError.value = ''
  editUploadFileList.value = []
  if (activeResource.value) editForm.type = activeResource.value.type
  subtitle.value = undefined
  transcribe.value = false
}
const getSelectedRawFile = (files: UploadUserFile[]) => {
  const raw = files[0]?.raw
  return raw instanceof File ? raw : null
}

function getVideoDurationSeconds(file: File, type: ResourceType) {
  if (type !== 'VIDEO' || !URL.createObjectURL) return
  return new Promise<number | undefined>((resolve) => {
    const video = document.createElement('video')
    const objectUrl = URL.createObjectURL(file)
    const timeout = window.setTimeout(() => finish(), 5000)
    function finish(duration?: number) {
      window.clearTimeout(timeout)
      video.onloadedmetadata = null
      video.onerror = null
      video.removeAttribute('src')
      URL.revokeObjectURL(objectUrl)
      resolve(duration && Number.isFinite(duration) && duration > 0 ? Math.ceil(duration) : undefined)
    }
    video.preload = 'metadata'
    video.onloadedmetadata = () => finish(video.duration)
    video.onerror = () => finish()
    video.src = objectUrl
  })
}
const splitKnowledgeText = (text: string) => text
  .split(/[、,，;；\n]/)
  .map((item) => item.trim())
  .filter(Boolean)

const resourceKnowledgeTags = computed({
  get: () => splitKnowledgeText(resourceForm.knowledgeText),
  set: (tags: string[]) => { resourceForm.knowledgeText = tags.join('，') },
})

const editKnowledgeTags = computed({
  get: () => splitKnowledgeText(editForm.knowledgeText),
  set: (tags: string[]) => { editForm.knowledgeText = tags.join('，') },
})

const resourceKnowledgeSuggestions = computed(() => resourceForm.courseId ? knowledgeOptionsByCourse.value[resourceForm.courseId] ?? [] : [])
const editKnowledgeSuggestions = computed(() => editForm.courseId ? knowledgeOptionsByCourse.value[editForm.courseId] ?? [] : [])
function resolveKnowledgeNodeIds(form: ResourceForm) {
  const options = knowledgeOptionsByCourse.value[form.courseId!] ?? []
  const ids = splitKnowledgeText(form.knowledgeText).map(tag => {
    const saved = tag.match(/^知识点\s*#\s*(\d+)$/)
    if (saved && options.some(node => node.id === Number(saved[1]))) return Number(saved[1])
    const matches = options.filter(node => node.name === tag)
    if (matches.length !== 1) throw new Error(`请在知识图谱核对“${tag}”，只可关联本课已确认的知识点。`)
    return matches[0]!.id
  })
  return [...new Set(ids)]
}
function previewTags(form: ResourceForm) {
  try {
    return resolveKnowledgeNodeIds(form)
  } catch {
    return undefined
  }
}
const newIds = computed(() => previewTags(resourceForm))
const editedIds = computed(() => previewTags(editForm))
const reviewedFile = computed(() => resources.value.find(row => row.id === review.value?.id))
type Action = Exclude<typeof savingAction.value, ''>
async function submit(action: Action, save: () => Promise<void>) {
  if (saving.value) return
  savingAction.value = action
  formError.value = ''
  progress.value = action === 'draft' ? '正在保存草稿…' : '正在保存资料…'
  try {
    if (!userStore.state.user?.id) throw new Error('请先登录教师账号')
    if (!canUpload.value) throw new Error('请先开放一个教学班')
    await save()
  } catch (e) {
    formError.value = errorMessage(e, '保存失败，已保留填写内容，请重试')
  } finally {
    savingAction.value = ''
    progress.value = ''
  }
}

function metadataFor(form: ResourceForm) {
  const title = form.title.trim()
  if (!title || title.length > 160) throw new Error('请填写 1 至 160 字的资源标题')
  return {
    resourceTitle: title,
    resourceType: form.type === 'WORD' ? 'DOC' : form.type,
    catalogNodeId: form.catalogId,
    knowledgeNodeIds: resolveKnowledgeNodeIds(form),
    downloadEnabled: form.downloadEnabled,
  }
}

async function uploadFile(file: File, form: ResourceForm, draft: boolean, previous?: TeachingResource) {
  if (!form.courseId || !file.size) throw new Error('请确认课程并选择非空文件')
  if (previous?.edition && previous.edition.version == null) throw new Error('未能核对版本，请刷新资源列表')
  const useCaption = analyze.value && form.type === 'VIDEO'
  const preserve = !!previous && !draft && keepScope.value
  const input = {
    ...publication(preserve ? '*' : form.visibleScope, rooms.value, draft),
    ...metadataFor(form),
    file,
    classId: form.courseId,
    uploaderId: userStore.state.user!.id,
    previousId: previous?.id,
    previousVersion: previous?.edition?.version,
    seriesVersion: previous?.edition?.seriesVersion,
    keepScope: preserve || undefined,
    analyze: analyze.value,
    subtitle: useCaption ? subtitle.value : undefined,
    transcribe: useCaption && !subtitle.value && transcribe.value,
  }
  const durationSeconds = await getVideoDurationSeconds(file, form.type)
  return (await uploadEdition({ ...input, durationSeconds })).data
}

const saveResource = (publishNow: boolean) => submit(publishNow ? 'publish' : 'draft', async () => {
  if (uploadingLink.value) {
    const selected = resourceForm.visibleScope
    if (!publishNow || selected === '*' || selected.length !== 1) throw new Error('请选择一个班级发布外部链接。')
    const room = openRooms.value.find(item => item.id === selected[0])
    if (!room) throw new Error('请选择开放的教学班。')
    const linkUrl = linkAddress.value.trim()
    if (!/^https?:\/\//i.test(linkUrl)) throw new Error('请填写有效的 HTTP 或 HTTPS 链接。')
    await apiCreateResource({
      ...metadataFor(resourceForm), classId: room.id, uploaderId: userStore.state.user!.id, linkUrl,
    })
    uploadDialogVisible.value = false
    showTeacherToast?.('链接已保存至' + roomLabel(room))
    await materialsChanged()
    return
  }
  const file = getSelectedRawFile(uploadFileList.value)
  if (!file) throw new Error('请先选择要上传的文件')
  const created = await uploadFile(file, resourceForm, !publishNow)
  uploadDialogVisible.value = false
  const message = publishNow ? '已发布至' + scopeLabel(resourceForm.visibleScope, rooms.value) : '已保存草稿，仅教师可见'
  if (created.hits?.length || (analyze.value && !topicIndex.value && canBuildFrom(created))) review.value = created
  showTeacherToast?.(message + (created.hits?.length ? '，请核对推荐片段' : ''))
  await materialsChanged()
})

const saveBatchResources = (publishNow: boolean) => submit(publishNow ? 'publish' : 'draft', async () => {
  const course = currentCourse.value
  if (!course) throw new Error('请先开设 Python 课程')
  const batch = [...batchFileList.value]
  if (!batch.length) throw new Error('请先选择要批量上传的文件')
  publication(batchScope.value, course.rooms, !publishNow)
  batchFailures.value.clear()
  for (const [index, file] of batch.entries()) {
    progress.value = `正在上传 ${index + 1} / ${batch.length} · ${file.name}`
    try {
      if (!(file.raw instanceof File) || !file.raw.size) throw new Error('文件为空，请移除后重新选择')
      await uploadFile(file.raw, {
        ...createEmptyForm(),
        title: file.name.replace(/\.[^.]+$/, '') || file.name,
        type: inferTypeByFile(file.name),
        courseId: course.id,
        visibleScope: batchScope.value,
        downloadEnabled: batchDownload.value,
      }, !publishNow)
      batchFileList.value = batchFileList.value.filter(item => item.uid !== file.uid)
    } catch (e) {
      batchFailures.value.set(file.uid, errorMessage(e, '上传失败，请重试'))
    }
  }
  const done = batch.length - batchFileList.value.length
  if (done) {
    const impact = publishNow ? '发布至' + scopeLabel(batchScope.value, rooms.value) : '保存为草稿'
    showTeacherToast?.(`${done} 份资料已${impact}`)
    await materialsChanged()
  }
  if (!batchFileList.value.length) batchDialogVisible.value = false
  else formError.value = `已完成 ${done} 份，剩余 ${batchFileList.value.length} 份。重试只会处理下列待上传文件。`
})
const openPreview = (resource: TeachingResource) => {
  activeResource.value = resource
  videoTrackingVisible.value = false
  imageLoadError.value = false
  videoPreviewError.value = ''
  previewDrawerVisible.value = true
}

const fillEditForm = (resource: TeachingResource) => {
  const scope = resource.scope
  separateFile.value = !resource.edition
  keepFuture.value = true
  Object.assign(editForm, {
    courseId: resource.courseId,
    catalogId: resource.catalogId,
    title: resource.title,
    type: resource.type,
    visibleScope: scope === '*' ? '*' : scope.filter(id => openRooms.value.some(room => room.id === id)),
    downloadEnabled: resource.downloadEnabled,
    knowledgeText: resource.knowledgeIds.map(tagFor).join('，'),
  })
}

const openDetailDialog = (resource: TeachingResource, editing = false) => {
  activeResource.value = resource
  resetUpload()
  fillEditForm(resource)
  editUploadFileList.value = []
  detailEditing.value = editing && canUpload.value
  editDialogVisible.value = true
}

const scopeChanged = computed(() => {
  const old = activeResource.value?.scope
  const next = editForm.visibleScope
  if (!old || isEditingDraft.value) return false
  if (old === '*' || next === '*') return old !== next
  const open = old.filter(id => openRooms.value.some(room => room.id === id))
  return open.length !== next.length || open.some(id => !next.includes(id))
})
const canKeepScope = computed(() => activeResource.value?.edition?.futureClasses === true &&
  editForm.visibleScope !== '*' && !scopeChanged.value && !separateUpload.value)
const keepScope = computed(() => canKeepScope.value && keepFuture.value)
const keepArchived = computed(() => {
  const row = activeResource.value
  return !isEditingDraft.value && !editUploadFileList.value.length && !scopeChanged.value &&
    !!row?.edition?.seriesVersion && !row.edition.futureClasses && row.scope !== '*' &&
    row.scope.some(id => rooms.value.some(room => room.id === id && room.status !== 'OPEN'))
})
const saveEditLabel = computed(() => {
  if (editUploadFileList.value.length && separateFile.value) return '另存并发布'
  if (isEditingDraft.value) return editUploadFileList.value.length ? '发布新版' : '发布草稿'
  if ((scopeChanged.value && canEditScope.value) || (canKeepScope.value && !keepScope.value))
    return editUploadFileList.value.length ? '为选中班级发布新版' : '保存并更新范围'
  return editUploadFileList.value.length ? '按原范围发布新版' : '保存'
})
const legacyPublicFile = computed(() => !!activeResource.value?.fileUrl?.startsWith('/uploads/'))
const notebookWarning = '自动打标只读取源码和 Markdown。发布会共享整个原件，请先清空输出并检查隐私。'
const hasNotebook = (files: UploadUserFile[]) => files.some(file => /\.ipynb$/i.test(file.name))
const editingNotebook = computed(() => editUploadFileList.value.length
  ? hasNotebook(editUploadFileList.value)
  : /\.ipynb$/i.test(activeResource.value?.fileName || ''))

const saveEditResource = (action: Action) => submit(action, async () => {
  const row = activeResource.value
  if (!row || !editForm.courseId) throw new Error('请重新打开资源详情')
  const file = getSelectedRawFile(editUploadFileList.value)
  const current = row.edition
  const draft = action !== 'publish'
  if (editUploadFileList.value.length && !file) throw new Error('请重新选择要替换的文件')
  if (row.invalidTags) {
    const confirmed = await ElMessageBox.confirm('原有知识点记录无法读取，继续将使用当前选择的知识点。', '核对旧资料',
      { confirmButtonText: '确认使用当前选择' }).catch(() => false)
    if (!confirmed) return
  }
  if (file) {
    if (!separateFile.value && !canReplace.value) throw new Error('该旧文件仅能另存为新资料')
    const created = await uploadFile(file, editForm, draft, separateFile.value ? undefined : row)
    if (created.hits?.length || created.changes?.length) review.value = created
  } else if (current) {
    if (current.version == null) throw new Error('未能核对版本，请刷新资源列表')
    const preserve = !draft && (keepScope.value || keepArchived.value)
    const { audience } = publication(preserve ? '*' : editForm.visibleScope, rooms.value, draft)
    await editEdition(editForm.courseId, row.id, current.version, audience, metadataFor(editForm), draft,
      current.seriesVersion, preserve || undefined)
  } else {
    await apiUpdateResource(row.id, { ...metadataFor(editForm), resourceType: undefined, catalogNodeId: editForm.catalogId ?? 0 })
  }
  editDialogVisible.value = false
  showTeacherToast?.(draft ? '已保存草稿，仅教师可见' : '资源已更新，可见范围为' +
    (canEditScope.value && !keepArchived.value ? scopeLabel(editForm.visibleScope, rooms.value, keepScope.value) : row.visibleScope))
  await materialsChanged()
})

function changeClassEdition(target: EditionSummary, room: Room) {
  return submit('publish', async () => {
    const courseId = currentCourse.value?.id
    if (!courseId || courseId !== activeResource.value?.courseId || !target.seriesVersion ||
        !target.restorable || isDraft(target) || !activeSeries.value.some(item => item.id === target.id) ||
        !openRooms.value.some(item => item.id === room.id)) throw new Error('请刷新后重新核对资料和班级')
    const result = await adoptEdition(courseId, target.id, target.seriesVersion, [room.id])
    const verified = result.data.find(item => item.id === target.id && item.active && item.seriesId === target.seriesId)
    const scope = verified && readScope(verified, room.id)
    if (!scope || (scope !== '*' && !scope.includes(room.id))) throw new Error('无法核对采用结果，请刷新资料列表')
    editDialogVisible.value = false
    showTeacherToast?.(roomLabel(room) + ' 已改用 V' + target.revision + '，其他班级不变')
    await materialsChanged()
  })
}

function withdrawPublication() {
  const row = activeResource.value
  if (!row?.edition || saving.value || isEditingDraft.value) return
  const warning = legacyPublicFile.value ? '旧版已知公开链接仍可能访问，无法通过撤回作废。' : ''
  void confirmPrimary(`“${row.title}”将从${row.visibleScope}撤回，学生不能再从课程查看，后续交接也无法选用。${warning}`,
    () => saveEditResource('withdraw'), '确认撤回', '撤回为教师草稿')
}

const cancelDetailEditing = () => {
  resetUpload()
  if (activeResource.value) fillEditForm(activeResource.value)
  editUploadFileList.value = []
  detailEditing.value = false
}

const downloadResource = async (resource: TeachingResource) => {
  if (downloading.value) return
  if (!resource.downloadEnabled && resource.type !== 'LINK') return showTeacherToast?.('该资源仅允许在线查看')
  downloading.value = resource.id
  try {
    await downloadMaterial(rawResourceUrl(resource), resource.type === 'LINK' ? undefined : resource.fileName)
  } catch (e) {
    showTeacherToast?.(errorMessage(e, '获取文件失败，请稍后重试'))
  } finally { downloading.value = undefined }
}
const deleteResource = async (resource: TeachingResource) => {
  try {
    await apiDeleteResource(resource.id)
    selectedRows.value = selectedRows.value.filter((item) => item.id !== resource.id)
    showTeacherToast?.('资源已删除')
    await materialsChanged()
  } catch (e) {
    showTeacherToast?.(errorMessage(e, '删除资源失败'))
  }
}

const batchDelete = async () => {
  if (!selectedRows.value.length) {
    showTeacherToast?.('请先选择资源')
    return
  }
  const chosen = [...selectedRows.value]
  const failed: string[] = []
  for (const item of chosen) {
    try {
      await apiDeleteResource(item.id)
    } catch (e) {
      failed.push(item.title + ' · ' + errorMessage(e, '删除失败'))
    }
  }
  selectedRows.value = []
  actionNotice.value = failed.length ? `${failed.length} 份未删除。 ${failed.join('、')}` : ''
  showTeacherToast?.(`已删除 ${chosen.length - failed.length} 份资源`)
  if (chosen.length > failed.length) publishTeachingChange('materials')
  await loadResources()
}
const exportResources = () => {
  const headers = ['资源名称', '文件名', '类型', '所属课程', '关联目录', '可见范围', '知识点', '允许下载', '上传者', '上传时间']
  const exporting = selectedRows.value.length ? selectedRows.value : filteredResources.value
  const rows = exporting.map((item) => [
    item.title,
    item.fileName,
    typeMeta[item.type].label,
    item.courseName,
    item.catalogName,
    item.visibleScope,
    item.knowledgePoints.join('、'),
    item.downloadEnabled ? '是' : '否',
    item.uploader,
    item.uploadTime,
  ])
  const csvCell = (cell: string) => {
    const text = /^[\s]*[=+@-]/.test(cell) ? "'" + cell : cell
    return '"' + text.replace(/"/g, '""') + '"'
  }
  const csv = [headers, ...rows].map(row => row.map(csvCell).join(',')).join('\n')
  const blob = new Blob([`\ufeff${csv}`], { type: 'text/csv;charset=utf-8;' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = '教学资源清单.csv'
  link.click()
  URL.revokeObjectURL(url)
  showTeacherToast?.('资源清单已导出')
}

const resetFilters = () => {
  if (route.query.nodeId !== undefined) setTopic()
  else changeRoom('all')
  keyword.value = ''
  selectedGroup.value = 'all'
  selectedRoom.value = 'all'
  selectedCatalogId.value = '全部目录'
  selectedType.value = '全部类型'
}
useTeachingContext(() => currentCourse.value && !loadError.value
  ? { courseId: currentCourse.value.id, classId: filterRoom.value?.id, python: isPython(currentCourse.value.name) } : undefined)
const courseChoices = computed(() => courseOptions.value.map(c => ({ value: c.id, label: c.name + ' #' + c.id })))
</script>
<template>
  <div class="resource-page teaching-page">
    <TeachingPageHeader title="教学资源" :ordinary="!!currentCourse && !isPython(currentCourse.name)" :course-id="currentCourse?.id" :class-id="filterRoom?.id" @local="resourceTool"
      description="按教学班核对资料的可见范围"
      :loading="loading" :error="loadError" @retry="initialize">
      <template v-if="currentCourse">
        <TeachingSelect v-if="courseOptions.length > 1" class="course-picker" label="切换资源课程" :model-value="selectedCourse"
          :disabled="loading || saving || !!reviewLoading" :options="courseChoices" @change="changeCourse" />
        <b v-else class="single-course">{{ currentCourse.name }}</b>
        <RouterLink :to="{ path: '/teacher/compare', query: { courseId: currentCourse.id, classId: filterRoom?.id } }">班级对照</RouterLink>
        <RouterLink v-if="!canUpload" :to="'/teacher/courses/'+currentCourse.id+'/classes'">管理教学班</RouterLink>
        <button v-if="canUpload && topicIndex" type="button" class="match-toggle" :aria-expanded="matchOpen"
          @click="resourceTool(matchOpen ? 'resources' : 'match')">{{ matchOpen ? '收起选材' : '按知识点选材' }}</button>
      </template>
      <TeachingSelect v-else-if="!loading && !loadError && courseOptions.length" class="course-picker" label="重新选择资源课程"
        placeholder="选择课程" :options="courseChoices" @change="changeCourse" />
      <RouterLink v-else-if="!loading && !loadError" to="/teacher/courses?action=create">开设课程</RouterLink>
      <div class="add-actions">
        <el-button :icon="Upload" @click="openBatchDialog" :disabled="loading || !canUpload">批量上传</el-button>
        <el-button type="primary" :icon="Plus" @click="openUploadDialog()" :disabled="loading || !canUpload">上传资源</el-button>
      </div>
    </TeachingPageHeader>

    <div v-if="actionNotice" class="action-notice" role="alert">
      <span>{{ actionNotice }}</span>
      <el-button v-if="canUpload && actionNotice.includes('上传范围')" @click="openUploadDialog()">重新选择上传范围</el-button>
      <el-button link @click="actionNotice = ''">关闭提示</el-button>
    </div>
    <div v-if="citation?.error" class="action-notice" role="alert">
      {{ citation.error }} <el-button link @click="clearActionQuery">关闭定位提示</el-button>
    </div>
    <CitationReader v-if="citation?.request" :request="citation.request" @close="clearActionQuery" />
    <MaterialReview v-if="review && currentCourse" :course-id="currentCourse.id" :record="review" :readonly="!canUpload || editDialogVisible || latest[review.id]?.active === false"
      @close="review = undefined" @updated="materialsChanged" @graph="loadKnowledgeOptions">
      <template #impact="{ item, positions }">
        <MaterialImpact v-if="topicIndex && reviewedFile && reviewedFile.edition?.version === item.version && !loading"
          :index="topicIndex" :rooms="openRooms" :files="resources" :partial="partial"
          :ids="reviewedIds(reviewedFile, item, positions)" :scope="reviewedFile.scope"
          :previous-id="item.id" :mode="isDraft(item) ? 'draft' : 'review'" />
      </template>
    </MaterialReview>
    <section class="library" aria-label="课程资源列表" :aria-busy="loading">
      <div class="library-top">
        <div class="resource-groups" role="group" aria-label="按资料状态查看">
          <button v-for="group in groups" :key="group.value" type="button" :aria-pressed="group.value === selectedGroup"
            @click="changeGroup(group.value)">
            {{ group.label }} <span>{{ group.count }}</span>
          </button>
        </div>
        <span v-if="filtered && !loading" class="match-count" role="status">共找到 {{ totalCount }} 份资料</span>
      </div>
      <form class="resource-filters" :class="{expanded:showFilters}" aria-label="筛选课程资源" @submit.prevent>
        <el-input v-model="keyword" type="search" aria-label="搜索资源" placeholder="搜索标题、文件名或知识点" clearable>
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <button class="toggle-filters" type="button" :aria-expanded="showFilters" @click="showFilters = !showFilters">
          {{ showFilters ? '收起筛选' : filtered ? '调整筛选' : '筛选与导出' }}
        </button>
        <el-select popper-class="teaching-options" :show-arrow="false" :model-value="selectedRoom" class="room-filter" aria-label="按可见班级筛选" @change="changeRoom">
          <el-option label="全部班级" value="all"/>
          <el-option v-for="room in roomStats" :key="room.id" :label="roomLabel(room)" :value="room.id">
            <div class="room-option">
              <span>{{ roomLabel(room) }}</span>
              <span class="room-meter" aria-hidden="true">
                <i :style="{ width: (room.count / Math.max(1, resources.length - draftCount) * 100) + '%' }" />
              </span>
              <span>{{ room.count }} 份可见</span>
            </div>
          </el-option>
        </el-select>
        <el-select popper-class="teaching-options" :show-arrow="false" v-model="selectedCatalogId" aria-label="按课程目录筛选">
          <el-option label="全部目录" value="全部目录" />
          <el-option v-for="node in catalogOptions" :key="node.id" :label="node.label" :value="node.id" />
        </el-select>
        <el-select popper-class="teaching-options" :show-arrow="false" v-model="selectedType" aria-label="按资源类型筛选">
          <el-option v-for="item in typeOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <div class="filter-tools">
          <el-button v-if="filtered" class="clear-filters" link type="primary" @click="resetFilters">清除筛选</el-button>
          <el-button :icon="Refresh" :loading="loading" aria-label="刷新资源" title="刷新资源" @click="initialize" />
          <el-button :icon="Download" :disabled="!totalCount || loading" @click="exportResources"
            :aria-label="selectedRows.length ? '导出所选' : '导出清单'"
            :title="selectedRows.length ? '导出所选' : '导出清单'" />
        </div>
      </form>

      <div v-if="target.error && !loading" class="library-notice" role="alert">
        {{target.error}} <button type="button" class="text-action" @click="resetFilters">清除失效选点</button>
      </div>
      <MaterialPath v-else-if="matchOpen && topicIndex && !loading && !loadError && openRooms.length && selectedGroup !== 'draft' && selectedGroup !== 'unlinked'"
        :index="topicIndex" :resources="resources" :rooms="openRooms" :room="filterRoom" :partial="partial"
        :selected="topic?.id" :lesson="route.query.lesson"
        @focus="setTopic" @room="planForRoom" @upload="uploadForTopic" @detail="detailById" />
      <div v-if="selectedRows.length" class="library-notice selected-info" role="status">
        <b>本页已选 {{ selectedRows.length }} 份</b>
        <button class="text-action" @click="selectedRows = []">取消选择</button>
        <el-button v-if="canUpload" plain type="danger" :icon="Delete" :disabled="loading"
          @click="confirmDanger(`确认删除选中的 ${selectedRows.length} 份资料吗？删除后无法恢复。`, batchDelete, '批量删除资源')">
          批量删除
        </el-button>
      </div>
      <div v-else-if="filtered && !loading" class="library-notice filter-caption" :class="{ topic: !!topic }" role="status">
        <span v-if="filterRoom">{{ roomLabel(filterRoom) }} 可见 · </span>
        <span v-if="selectedCatalogId !== '全部目录'">{{ catalogOptions.find(c => c.id === selectedCatalogId)?.label }} · </span>
        <span v-if="selectedType !== '全部类型'">{{ typeOptions.find(item => item.value === selectedType)?.label }} · </span>
        <span v-if="topic">{{ topic.nodeName }} · </span>
        <span v-if="selectedGroup === 'draft'">草稿仅教师可见 · </span>
        <span>{{ totalCount }} 份资料</span>
      </div>
      <div v-else-if="!loading && !canUpload && resources.length" class="library-notice" role="status">
        教学班已归档，资料仅供查看。开放教学班后可编辑和发布。
      </div>
      <div v-if="loading" class="loading-library" role="status">
        <el-skeleton :rows="5" animated/>
        <span>正在加载资源…</span>
      </div>
      <table v-else-if="pagedResources.length" class="library-table">
        <caption class="sr-only">课程资料及发布范围</caption>
        <thead>
          <tr>
            <th scope="col" class="selection-cell">
              <input data-teaching-field type="checkbox" aria-label="选择本页全部资源" :checked="allChecked"
                :indeterminate="selectedRows.length > 0 && !allChecked" @change="toggleAll" />
            </th>
            <th scope="col" class="file-cell">资源名称</th>
            <th scope="col" class="association-cell">目录与知识点</th>
            <th scope="col" class="audience-cell">发布范围</th>
            <th scope="col" class="date-cell" :aria-sort="oldestFirst ? 'ascending' : 'descending'">
              <button type="button" class="date-sort" @click="oldestFirst = !oldestFirst">
                上传时间 <el-icon><SortUp v-if="oldestFirst"/><SortDown v-else/></el-icon>
              </button>
            </th>
            <th scope="col" class="operation-cell">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in pagedResources" :key="row.id" :class="{ checked: selectedRows.includes(row) }">
            <td class="selection-cell">
              <input data-teaching-field type="checkbox" :aria-label="'选择资源 ' + row.title" :checked="selectedRows.includes(row)" @change="toggleSelection(row)" />
            </td>
            <td class="file-cell">
              <div class="file-summary">
                <ResourceMark :type="row.type" :name="row.fileName"/>
                <div>
                  <button type="button" class="resource-title" :title="row.title + ' · ' + row.fileName" @click="openDetailDialog(row)">
                    {{ row.title }}
                  </button>
                  <div class="file-facts">
                    <span>{{ /\.ipynb$/i.test(row.fileName) ? 'Notebook' : getTypeMeta(row.type).label }}</span>
                    <span v-if="row.type !== 'LINK'">{{ row.fileSize }}</span>
                    <span v-if="row.duration">{{ row.duration }}</span>
                    <span v-if="row.edition">V{{ row.edition.revision }}</span>
                  </div>
                </div>
              </div>
            </td>
            <td class="association-cell">
              <span class="clamp" :title="row.catalogName">{{ row.catalogName }}</span>
              <button v-if="topicIndex?.graph.byId.has(row.knowledgeIds[0])" class="knowledge jump" type="button"
                :title="row.knowledgePoints.join('、')" :aria-label="'查看'+row.knowledgePoints[0]+'的配套资料'"
                @click="setTopic(row.knowledgeIds[0])">
                <span>{{row.knowledgePoints[0]}}</span>
                <span v-if="row.knowledgePoints.length > 1">+{{row.knowledgePoints.length-1}}</span>
              </button>
              <span v-else-if="row.knowledgePoints.length" class="knowledge" :title="row.knowledgePoints.join('、')">
                <span>{{ row.knowledgePoints[0] }}</span>
                <span v-if="row.knowledgePoints.length > 1">+{{ row.knowledgePoints.length - 1 }}</span>
              </span>
              <span v-else class="secondary">未关联知识点</span>
            </td>
            <td class="audience-cell">
              <span class="publish-state" :class="{ draft: row.status === 'draft' }">
                {{ row.status === 'draft' ? '草稿' : '已发布' }}
              </span>
              <span class="secondary clamp" :title="row.visibleScope">{{ row.status === 'draft' ? '仅教师可见' : row.visibleScope }}</span>
            </td>
            <td class="date-cell">
              <time v-if="row.uploadTime" :datetime="row.uploadTime.replace(' ', 'T')">{{ row.uploadTime.slice(0, 10) }}</time>
              <span class="secondary">{{ row.uploadTime.slice(11) || '时间未知' }}</span>
            </td>
            <td class="operation-cell">
              <div class="row-actions">
                <button type="button" class="text-action action-icon" aria-label="预览" :title="'预览 · ' + row.title" @click="openPreview(row)">
                  <el-icon><View /></el-icon><span class="sr-only">预览</span>
                </button>
                <button v-if="row.edition" type="button" class="text-action" :disabled="!!reviewLoading" @click="openReview(row.id)">
                  {{ reviewLoading === row.id ? '读取中' : '引用' }}
                </button>
                <button v-if="row.status === 'draft' && canUpload" type="button" class="text-action" @click="openDetailDialog(row, true)">发布</button>
                <button v-else type="button" class="text-action action-icon" aria-label="详情" :title="'详情 · ' + row.title" @click="openDetailDialog(row)">
                  <el-icon><InfoFilled /></el-icon><span class="sr-only">详情</span>
                </button>
                <el-dropdown trigger="click" placement="bottom-end" :aria-label="row.title + '的更多操作'">
                  <button type="button" class="more-actions" :aria-label="row.title + '的更多操作'"><el-icon><MoreFilled /></el-icon></button>
                  <template #dropdown>
                    <el-dropdown-menu>
                      <el-dropdown-item v-if="canUpload" :icon="Edit" @click="openDetailDialog(row, true)">编辑与换版</el-dropdown-item>
                      <el-dropdown-item :icon="Download" :disabled="!!downloading || (!row.downloadEnabled && row.type !== 'LINK')" @click="downloadResource(row)">
                        {{ row.type === 'LINK' ? '打开资源' : row.downloadEnabled ? '下载文件' : '仅可预览' }}
                      </el-dropdown-item>
                      <el-dropdown-item v-if="canUpload" divided :icon="Delete" class="resource-delete"
                        @click="confirmDanger(`确认删除资源“${row.title}”吗？删除后无法恢复。`, () => deleteResource(row), '删除资源')">
                        删除资源
                      </el-dropdown-item>
                    </el-dropdown-menu>
                  </template>
                </el-dropdown>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-else class="resource-empty">
        <el-icon><FolderOpened /></el-icon>
        <h2>{{ emptyTitle }}</h2>
        <p>{{ emptyHint }}</p>
        <el-button v-if="loadError" @click="initialize">重试</el-button>
        <el-button v-else-if="filtered && resources.length" @click="resetFilters">显示全部资源</el-button>
        <el-button v-else-if="canUpload" type="primary" :icon="Plus" @click="openUploadDialog()">上传第一份资源</el-button>
      </div>
      <dl v-if="singleResult && !matchOpen" class="single-summary" aria-label="当前资料的文件与发布信息">
        <template v-if="singleResult.type !== 'LINK'">
          <dt>原始文件</dt>
          <dd>{{ singleResult.fileName }}
            <span class="permission">{{ singleResult.downloadEnabled ? '允许下载' : '未开放下载' }}</span>
          </dd>
        </template>
        <template v-if="classVisibility.length">
          <dt>开放教学班</dt>
          <dd class="audience-list">
            <span v-for="{ room, visible } in classVisibility" :key="room.id">
              {{ roomLabel(room) }}<b :class="{ visible }">{{ visible ? '可见' : '不可见' }}</b>
            </span>
          </dd>
        </template>
        <template v-if="singleResult.status === 'draft'">
          <dt>草稿</dt><dd>当前仅教师可见。发布时可以选择教学班。</dd>
        </template>
      </dl>
      <div v-if="totalCount && !loading" class="resource-pagination footer">
        <span>{{ filtered ? '当前显示 ' + totalCount + ' 份 · ' : '' }}本课程共 {{ resources.length }} 份资料</span>
        <el-config-provider :locale="zhCn">
          <el-pagination v-if="totalCount > 5" v-model:current-page="currentPage" v-model:page-size="pageSize" background
            layout="sizes, prev, pager, next" :total="totalCount" :pager-count="5" :page-sizes="[5, 10, 20, 50]" />
        </el-config-provider>
      </div>
    </section>
    <el-dialog v-model="uploadDialogVisible" title="上传资源" width="min(720px, 94vw)" class="resource-dialog"
      :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving" destroy-on-close>
      <el-button v-if="!uploadFileList.length" type="primary" link :disabled="saving" class="source-switch" @click="toggleLink">
        {{ uploadingLink ? '改为上传文件' : '添加外部链接' }}
      </el-button>
      <div v-if="!uploadingLink" class="resource-import-panel">
        <el-upload v-model:file-list="uploadFileList" class="resource-uploader compact" drag :auto-upload="false"
          :limit="1" :disabled="saving" :on-change="handleUploadFileChange" :on-remove="handleUploadFileRemove"
          :on-exceed="warnFileLimit">
          <el-icon class="upload-icon"><Upload /></el-icon>
          <div>拖拽文件到此处，或点击选择文件</div>
          <template #tip><p class="upload-tip">支持 PDF、课件、视频、图片、Python 源码、Notebook 和数据附件。</p></template>
        </el-upload>
      </div>
      <el-form class="resource-form" label-width="86px" :disabled="saving" @submit.prevent>
        <el-form-item label="所属课程">
          <span>{{ currentCourse?.name }}</span>
        </el-form-item>
        <el-form-item label="课程目录">
          <el-select popper-class="teaching-options" :show-arrow="false" v-model="resourceForm.catalogId" placeholder="不关联目录" clearable>
            <el-option v-for="node in catalogOptions" :key="node.id" :label="node.label" :value="node.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="资源标题" required>
          <el-input v-model="resourceForm.title" placeholder="请输入资源标题" :maxlength="160" />
        </el-form-item>
        <el-form-item v-if="uploadingLink" label="资源链接" required>
          <el-input v-model="linkAddress" maxlength="500" placeholder="请输入 HTTP 或 HTTPS 链接" />
        </el-form-item>
        <el-form-item v-else label="资源类型">
          <el-select popper-class="teaching-options" :show-arrow="false" v-model="resourceForm.type">
            <el-option v-for="item in uploadTypes" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <fieldset v-if="uploadingLink" class="form-full-row link-classes" :disabled="saving">
          <legend>选择一个教学班发布链接</legend>
          <label v-for="room in openRooms" :key="room.id">
            <input data-teaching-field type="radio" name="linkClass" :value="room.id" :checked="resourceForm.visibleScope[0] === room.id"
              @change="resourceForm.visibleScope = [room.id]">
            {{ roomLabel(room) }}
          </label>
        </fieldset>
        <ResourceAudience v-else v-model="resourceForm.visibleScope" :rooms="rooms" :disabled="saving" class="form-full-row" allow-draft />
        <el-form-item label="知识点" class="form-full-row">
          <KnowledgeTagInput v-model="resourceKnowledgeTags" :suggestions="resourceKnowledgeSuggestions" :disabled="saving"
            placeholder="输入本课已确认的知识点后回车" hint="可留空，上传后再核对正文或字幕中的知识点。" />
        </el-form-item>
      </el-form>
      <ResourceMentions v-if="mentionFile && resourceForm.courseId" :course-id="resourceForm.courseId"
        :file="mentionFile" :selected="newIds ?? []" :disabled="saving" @toggle="toggleMention" />
      <MaterialSuggestions v-if="topicIndex" v-model="resourceKnowledgeTags" :index="topicIndex"
        :title="resourceForm.title" :file="uploadFileList[0]?.name || ''" :disabled="saving"/>
      <MaterialImpact v-if="topicIndex && newIds?.length" :index="topicIndex" :files="resources" :partial="partial"
        :ids="newIds" :scope="resourceForm.visibleScope" :rooms="openRooms" mode="publish" />
      <div v-if="!uploadingLink" class="file-settings">
        <el-checkbox v-model="resourceForm.downloadEnabled" :disabled="saving">允许学生下载</el-checkbox>
        <el-checkbox v-model="analyze" :disabled="saving">{{ resourceForm.type === 'VIDEO' ? '分析视频讲解' : '自动分析正文' }}</el-checkbox>
      </div>
      <VideoCaptions v-if="resourceForm.type === 'VIDEO' && analyze" v-model:subtitle="subtitle"
        v-model:transcribe="transcribe" :disabled="saving" />
      <p v-if="hasNotebook(uploadFileList)" class="impact-note">{{ notebookWarning }}</p>
      <template #footer>
        <p v-if="formError" class="save-error" role="alert">{{ formError }}</p>
        <p v-if="saving" class="save-progress" role="status">{{ progress }}</p>
        <el-button :disabled="saving" @click="uploadDialogVisible = false">取消</el-button>
        <el-button v-if="!uploadingLink" :disabled="saving" :loading="savingAction === 'draft'" @click="saveResource(false)">保存草稿</el-button>
        <el-button type="primary" :disabled="saving || !canPublish(resourceForm.visibleScope)"
          :loading="savingAction === 'publish'" @click="saveResource(true)">{{ uploadingLink ? '发布链接' : '上传并发布' }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="batchDialogVisible" title="批量上传资源" width="min(660px, 94vw)" class="resource-dialog"
      :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving" destroy-on-close>
      <div class="resource-import-panel">
        <strong>{{ currentCourse?.name }}</strong>
        <p>所有文件使用同一发布范围。每份资料以文件名命名，上传后可在列表中逐份核对引用。</p>
        <el-upload v-model:file-list="batchFileList" class="resource-uploader compact" drag multiple
          :auto-upload="false" :disabled="saving">
          <el-icon class="upload-icon"><Upload /></el-icon>
          <div>拖拽多个文件到此处，或点击选择文件</div>
        </el-upload>
      </div>
      <div class="file-settings">
        <el-checkbox v-model="batchDownload" :disabled="saving">允许学生下载</el-checkbox>
        <el-checkbox v-model="analyze" :disabled="saving">自动分析正文</el-checkbox>
      </div>
      <p v-if="hasNotebook(batchFileList)" class="impact-note">{{ notebookWarning }}</p>
      <ResourceAudience v-model="batchScope" :rooms="rooms" :disabled="saving" allow-draft />
      <template #footer>
        <div v-if="formError" class="save-error" role="alert">
          {{ formError }}
          <ul v-if="pendingErrors.length">
            <li v-for="file in pendingErrors" :key="file.uid">{{ file.name }} · {{ file.reason }}</li>
          </ul>
        </div>
        <p v-if="saving" class="save-progress" role="status">{{ progress }}</p>
        <el-button :disabled="saving" @click="batchDialogVisible = false">取消</el-button>
        <el-button :disabled="saving" :loading="savingAction === 'draft'" @click="saveBatchResources(false)">
          {{ pendingErrors.length ? '重试保存草稿' : '批量保存草稿' }}
        </el-button>
        <el-button type="primary" :disabled="saving || !canPublish(batchScope)" :loading="savingAction === 'publish'" @click="saveBatchResources(true)">
          {{ pendingErrors.length ? '重试发布' : '批量上传并发布' }}
        </el-button>
      </template>
    </el-dialog>
    <el-dialog v-model="editDialogVisible" :title="detailEditing ? '编辑资源' : '资源详情'"
      width="min(720px, 94vw)" class="resource-dialog" :close-on-click-modal="false"
      :close-on-press-escape="!saving" :show-close="!saving" destroy-on-close>
      <template v-if="activeResource">
        <div class="current-scope">
          <b>{{ activeResource.edition ? 'V' + activeResource.edition.revision : '旧版资料' }}</b>
          <span>{{ activeResource.visibleScope }}</span>
        </div>
        <el-form class="resource-form" label-width="86px" :disabled="saving || !detailEditing" @submit.prevent>
          <el-form-item label="所属课程"><span>{{ currentCourse?.name }}</span></el-form-item>
          <el-form-item label="课程目录">
            <el-select popper-class="teaching-options" :show-arrow="false" v-model="editForm.catalogId" placeholder="未关联目录" clearable>
              <el-option v-for="node in catalogOptions" :key="node.id" :label="node.label" :value="node.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="资源标题" required><el-input v-model="editForm.title" :maxlength="160" /></el-form-item>
          <el-form-item label="资源类型">
            <el-select popper-class="teaching-options" :show-arrow="false" v-model="editForm.type" :disabled="editForm.type === 'LINK' || (!activeResource.edition && !editUploadFileList.length)">
              <el-option v-for="item in typeOptions.slice(1)" :key="item.value" :label="item.label" :value="item.value" :disabled="item.value === 'LINK'" />
            </el-select>
          </el-form-item>
          <el-form-item label="知识点" class="form-full-row">
            <KnowledgeTagInput v-model="editKnowledgeTags" :suggestions="editKnowledgeSuggestions"
              :disabled="!detailEditing || saving" placeholder="输入本课已确认的知识点后回车" />
          </el-form-item>
          <el-form-item label="允许下载" class="form-full-row">
            <el-switch v-model="editForm.downloadEnabled" active-text="允许" inactive-text="仅预览" />
          </el-form-item>
        </el-form>

        <MaterialSuggestions v-if="detailEditing && topicIndex" v-model="editKnowledgeTags" :index="topicIndex"
          :title="editForm.title" :file="editUploadFileList[0]?.name || activeResource.fileName" :disabled="saving"/>
        <div class="resource-file-summary">
          <div class="current-file-line">
            <span>{{ activeResource.fileName }} · {{ getTypeMeta(activeResource.type).label }} · {{ activeResource.fileSize }}</span>
            <el-button v-if="!detailEditing" :icon="Download" :loading="downloading === activeResource.id"
              :disabled="!canAccessActiveResource || (!activeResource.downloadEnabled && activeResource.type !== 'LINK')"
              @click="downloadResource(activeResource)">{{ activeResource.type === 'LINK' ? '打开资源' : '下载文件' }}</el-button>
          </div>
          <p v-if="detailEditing && activeResource.invalidTags" class="impact-note">原有知识点记录无法读取，请核对关联后保存。</p>
          <el-upload v-if="detailEditing && activeResource.type !== 'LINK'" v-model:file-list="editUploadFileList"
            class="resource-uploader compact" drag :auto-upload="false" :limit="1" :disabled="saving"
            :on-change="handleEditFileChange" :on-remove="handleEditFileRemove" :on-exceed="warnFileLimit">
            <div>{{ canReplace ? '拖拽或点击替换文件' : '选择新文件另存' }}</div>
            <template #tip><p class="upload-tip">{{ canReplace ? '换版会保留历史文件，新版引用需重新核对。' : '新文件将另存为独立资源，原资源及引用保留。' }}不选文件只保存资料信息。</p></template>
          </el-upload>
          <el-checkbox v-if="detailEditing && canReplace && editUploadFileList.length" v-model="separateFile" :disabled="saving">
            另存为独立资源，保留原资源及引用
          </el-checkbox>
          <p v-if="detailEditing && !canEditScope" class="upload-tip">
            旧版资料保留原班级范围。{{ canReplace ? '替换文件后可选择发布班级。' : '可单独上传新的课程资料。' }}
          </p>
        </div>
        <ReplacementImpact v-if="detailEditing && editUploadFileList.length && !separateFile" class="impact-note"
          :resource="activeResource" :rooms="openRooms" :class-id="filterRoom?.id" :disabled="saving" />
        <div v-if="detailEditing && editUploadFileList.length" class="file-settings">
          <el-checkbox v-model="analyze" :disabled="saving">{{ editForm.type === 'VIDEO' ? '分析新版视频讲解' : '分析新版正文' }}</el-checkbox>
        </div>
        <VideoCaptions v-if="detailEditing && editUploadFileList.length && editForm.type === 'VIDEO' && analyze"
          v-model:subtitle="subtitle" v-model:transcribe="transcribe" :disabled="saving" />
        <p v-if="legacyPublicFile" class="impact-note">旧版已知公开链接不受班级授权保护。撤回、替换或修改范围都无法使已分享的链接作废。</p>
        <p v-if="detailEditing && editingNotebook" class="impact-note">{{ notebookWarning }}</p>
        <template v-if="detailEditing && canEditScope">
          <ResourceAudience v-model="editForm.visibleScope" :rooms="rooms" :disabled="saving"
            :allow-draft="isEditingDraft || !!editUploadFileList.length" :future-classes="keepScope" />
          <el-checkbox v-if="canKeepScope" v-model="keepFuture" :disabled="saving">继续作为以后新开班的默认版本</el-checkbox>
          <MaterialImpact v-if="topicIndex && editedIds" :index="topicIndex" :files="resources" :partial="partial"
            :scope="editForm.visibleScope" :ids="editedIds" :previous-id="separateUpload ? undefined : activeResource.id"
            :series="seriesImpact" :rooms="openRooms" mode="publish"/>
          <p v-if="scopeChanged && !editUploadFileList.length" class="impact-note" role="status">
            当前范围为{{ activeResource.visibleScope }}。
            {{ canPublish(editForm.visibleScope) ? '保存后仅对' + scopeLabel(editForm.visibleScope, rooms) + '可见。' : '请重新选择有效班级。' }}
          </p>
        </template>
        <EditionAssignments v-if="activeResource.edition && !separateUpload && openRooms.length &&
            (activeSeries.length > 1 || (activeSeries.length && editUploadFileList.length))"
          :editions="activeSeries" :selected="activeResource.edition" :rooms="openRooms" :disabled="saving || !!reviewLoading"
          :scope="detailEditing ? editForm.visibleScope : undefined" :replacement="editUploadFileList[0]?.name" :keep-scope="detailEditing && keepScope"
          @adopt="changeClassEdition" @inspect="openReview" />
      </template>
      <template #footer>
        <p v-if="formError" class="save-error" role="alert">{{ formError }}</p>
        <p v-if="saving" class="save-progress" role="status">{{ progress }}</p>
        <template v-if="detailEditing">
          <el-button :disabled="saving" @click="cancelDetailEditing">取消</el-button>
          <el-button v-if="isEditingDraft || editUploadFileList.length" :disabled="saving" :loading="savingAction === 'draft'"
            @click="saveEditResource('draft')">{{ isEditingDraft || separateUpload ? '保存草稿' : '保存新版草稿' }}</el-button>
          <el-button type="primary" :loading="savingAction === 'publish'"
            :disabled="saving || (canEditScope && !canPublish(editForm.visibleScope))"
            @click="saveEditResource('publish')">{{ saveEditLabel }}</el-button>
        </template>
        <template v-else>
          <el-button v-if="activeResource?.edition && !isEditingDraft && canUpload" class="withdraw-button" type="danger" plain
            :loading="savingAction === 'withdraw'" @click="withdrawPublication">撤回为草稿</el-button>
          <el-button :disabled="saving" @click="editDialogVisible = false">关闭</el-button>
          <el-button v-if="canUpload" type="primary" :disabled="saving" :icon="Edit" @click="detailEditing = true">
            {{ isEditingDraft ? '编辑与发布' : '编辑' }}
          </el-button>
        </template>
      </template>
    </el-dialog>
    <el-dialog v-model="previewDrawerVisible" :title="activeResource?.title || '查看资源'" destroy-on-close
      :width="activeResource?.type === 'VIDEO' && videoTrackingVisible ? 'min(1310px, 96vw)' : 'min(960px, 96vw)'" class="resource-preview-dialog">
      <div v-if="activeResource" class="preview-info">
        <span>{{ activeResource.fileName }}</span>
        <span v-if="activeResource.edition">V{{ activeResource.edition.revision }}</span>
        <span v-if="activeResource.type !== 'LINK'">{{ activeResource.fileSize }}</span>
        <strong>{{ activeResource.visibleScope }}</strong>
      </div>
      <div v-if="activeResource" class="preview-layout" :class="{ 'with-tracking': activeResource.type === 'VIDEO' && videoTrackingVisible }">
        <section class="preview-stage" :class="activeResource.previewMode">
          <video
            v-if="canRenderActiveVideo"
            ref="videoElement"
            class="resource-video-preview"
            :key="activeResourceUrl"
            :src="activeResourceUrl"
            controls
            playsinline
            preload="metadata"
            @loadedmetadata="handleVideoPreviewLoaded"
            @error="handleVideoPreviewError"
          />
          <img
            v-else-if="activeResource.previewMode === 'image' && activeResourceUrl && !imageLoadError"
            @error="imageLoadError = true"
            class="resource-image-preview"
            :src="activeResourceUrl"
            :alt="activeResource.title"
          />
          <div v-else-if="officePreviewLoading" class="doc-placeholder">
            <el-icon><Document /></el-icon>
            <strong>{{ activeResource.fileName }}</strong>
            <span>正在生成 Office 在线预览</span>
          </div>
          <div v-else-if="canRenderOfficePreview" class="office-preview">
            <article v-if="officePreview?.previewType === 'DOCX'" class="word-preview-page">
              <h2>{{ officePreview.title || activeResource.title }}</h2>
              <p v-for="(paragraph, index) in officePreview.paragraphs" :key="`${paragraph}-${index}`">{{ paragraph }}</p>
            </article>
            <div v-else class="ppt-preview-deck">
              <article v-for="slide in officePreview?.slides" :key="slide.number" class="ppt-preview-slide">
                <div class="ppt-slide-number">{{ slide.number }}</div>
                <h2>{{ slide.title }}</h2>
                <ul>
                  <li v-for="(line, index) in slide.lines.slice(1)" :key="`${slide.number}-${index}`">{{ line }}</li>
                </ul>
              </article>
            </div>
          </div>
          <object v-else-if="activeResourceUrl && isPdfResource(activeResource)"
            :key="activeResourceUrl" class="resource-frame resource-pdf-preview" :data="activeResourceUrl"
            type="application/pdf" :aria-label="activeResource.title">
            <span>当前浏览器不支持内嵌 PDF 预览。</span>
          </object>
          <iframe v-else-if="activeResourceUrl && isTextResource(activeResource)" sandbox=""
            :key="activeResourceUrl" class="resource-frame" :src="activeResourceUrl" :title="activeResource.title" />
          <div v-else class="doc-placeholder">
            <el-icon><component :is="activeResource.previewMode === 'video' ? VideoPlay : Document" /></el-icon>
            <strong>{{ activeResource.fileName }}</strong>
            <span role="status">{{ previewFallbackMessage }}</span>
            <el-button v-if="imageLoadError || sourceError || officePreviewError || videoPreviewError"
              :icon="Refresh" @click="retryActivePreview">重新预览</el-button>
            <el-button v-else-if="!canAccessActiveResource" @click="openPreviewDetails">查看资料详情</el-button>
          </div>
        </section>
        <VideoTrackingPanel v-if="activeResource.type === 'VIDEO' && videoTrackingVisible" :id="activeResource.id"
          :can-seek="canRenderActiveVideo" @seek="seek" />
      </div>
      <template #footer>
        <el-button v-if="activeResource?.type === 'VIDEO'" :aria-expanded="videoTrackingVisible"
          @click="videoTrackingVisible = !videoTrackingVisible">
          {{ videoTrackingVisible ? '隐藏学习追踪' : '学习追踪' }}
        </el-button>
        <el-button @click="previewDrawerVisible = false">关闭</el-button>
        <el-button v-if="activeResource" type="primary" :icon="Download" :loading="downloading === activeResource.id"
          :disabled="!canAccessActiveResource || (!activeResource.downloadEnabled && activeResource.type !== 'LINK')" @click="downloadResource(activeResource)">
          {{ activeResource?.type === 'LINK' ? '打开资源' : '下载资源' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>
<style scoped>
.resource-page .course-picker { width: min(292px, 100%); flex: 0 1 auto; }
.resource-page .course-picker :deep(.el-select__wrapper) { min-height:32px; padding: 4px 10px; font-size: 13px; }
.resource-page :deep(.management-header nav) { width: 100%; gap: 8px; justify-content: flex-start; }
.resource-page :deep(.management-header nav > :is(a,button)) { min-height: 32px; display: inline-flex; align-items: center; justify-content: center; }
.single-course { overflow-wrap: anywhere; }
.add-actions { margin-left: auto; gap: 8px; }
.add-actions .el-button { margin-left: 0; font-size: 13px; padding-inline: 11px; }
@container (max-width: 790px) {
  .resource-page .course-picker { width: 100%; }
}
@container (max-width: 525px) {
  .resource-page :deep(.management-header nav) { gap: 4px 8px; }
  .resource-page :deep(.management-header nav > :is(a,button)) { padding-inline: 5px; }
  .add-actions { width: 100%; }
  .add-actions .el-button { flex: 1; }
}
.source-switch { margin-bottom: 10px }
.link-classes { display: flex; gap: 10px; flex-wrap: wrap; border: 1px solid #b8ccf5; border-radius: 9px; padding: 10px; margin: 0 0 16px; color: var(--blue) }
.link-classes input { accent-color: var(--blue) }
.match-toggle { background: transparent; border: none; border-radius: 6px; padding: 5px 8px; font: inherit; font-size: 13px; color: var(--blue); cursor: pointer; }
.match-toggle:hover { background: var(--soft); }
.match-toggle[aria-expanded=true]{background:var(--soft)}
.resource-page {
  min-height: 100%;
  box-sizing: border-box;
  font-size: 14px;
  color: var(--ink);
}
.library {

  --rule: var(--line);
  --space: clamp(14px, 1.3vw, 22px);
  display: flex;
  flex-direction: column;
  min-height: clamp(350px, calc(100dvh - var(--topbar-height, 48px) - 86px), 820px);
  background: white;
  border: 1px solid var(--line);
  border-radius: 16px;
  box-shadow: 0 2px 6px rgb(18 45 53 / 3%);
  container: library / inline-size;
}
.library button:not(.el-button) {
  color: inherit;
  font: inherit;
  background: transparent;
  border: 0;
  padding: 0;
  cursor: pointer;
}
.resource-page :is(button, a):focus-visible,
.resource-uploader :deep(.el-upload:focus-visible) {
  outline: 3px solid var(--blue);
  outline-offset: 2px;
  border-radius: 6px;
}
.library-top, .add-actions, .resource-groups, .resource-groups button, .library-notice,
.filter-tools, .row-actions, .file-summary, .file-facts, .room-option, .resource-pagination {
  display: flex;
  align-items: center;
}
.library-top {
  padding: 0 var(--space);
  justify-content: space-between;
  gap: 12px;
  border-bottom: 1px solid var(--rule);
}
.resource-groups { gap: clamp(12px, 1.6vw, 24px) }
.match-count { font-size: 13px; color: var(--muted); white-space: nowrap; }
.library .resource-groups button {
  gap: 7px;
  min-height: 48px;
  color: var(--muted);
  border-bottom: 3px solid transparent;
  margin-bottom: -1px;
  white-space: nowrap;
}
.resource-groups span {
  background: var(--wash);
  color: var(--muted);
  font-size: 12px;
  font-weight: 600;
  padding: 3px 7px;
  border-radius: 12px;
  font-variant-numeric: tabular-nums;
}
.library .resource-groups button[aria-pressed=true] { border-color: var(--blue); font-weight: 650; color: var(--blue) }
.library .resource-groups button:is(:hover, [aria-pressed=true]) span { color: var(--blue); background: var(--soft) }
.library .resource-groups button:hover { color: var(--blue) }
.library :deep(.el-button) { min-height: 32px; padding: 0 11px; border-radius: 7px; font-size: 13px; }
.resource-filters {
  display: grid;
  grid-template-columns: minmax(187px, 1.8fr) minmax(160px, 1.3fr) minmax(110px, 1fr) minmax(110px, .85fr) auto;
  align-items: center;
  padding: 12px var(--space);
  gap: 8px;
}
.resource-filters > * { min-width: 0 }
.resource-filters :deep(.el-input__wrapper),
.resource-filters :deep(.el-select__wrapper) {
  min-height: 32px;
  font-size: 13px;
  padding: 4px 10px;
  border-radius: 7px;
  --el-border-color: #ced9ed;
  --el-text-color-placeholder: #72809b;
}
.resource-filters :deep(.el-input__inner) { height: 24px; }
.library .filter-tools { gap: 8px; justify-content: flex-end }
.library .filter-tools :deep(.el-button) { margin: 0; padding: 0; }
.library .filter-tools :deep(.el-button:not(.is-link)) { width: 32px; font-size: 16px; }
@container library (min-width: 611px) {
  .filter-caption:not(.topic) { position: absolute; clip-path: inset(50%); width: 1px; height: 1px; overflow: hidden; padding: 0; }
}
.library .filter-tools :deep(.clear-filters) { padding-inline: 3px }
.room-option { gap: 10px; justify-content: space-between }
.room-option > span:last-child { font-size: 12px; color: var(--muted) }
.room-meter { width: 52px; height: 5px; background: #dce7fc; border-radius: 5px; margin-left: auto }
.room-meter i { display: block; height: 100%; background: var(--blue); border-radius: inherit }
.library-notice {
  color: var(--muted);
  font-size: 13px;
  padding: 0 var(--space) 14px;
  flex-wrap: wrap;
}
.library-notice.selected-info {
  gap: 14px;
  font-size: 14px;
  font-weight: 500;
  color: var(--blue-dark);
  background: var(--soft);
  padding: 10px var(--space);
}
.selected-info .el-button { margin-left: auto; min-height: 32px }
.loading-library { padding: 24px var(--space); color: var(--muted) }
.library-table {
  width: 100%;
  border-collapse: collapse;
  table-layout: fixed;
  font-size: 14px;
  text-align: left;
  line-height: 1.5;
}
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%) }
.library-table :is(td, th) { padding: 10px 8px; border-block: 1px solid var(--rule); box-sizing: border-box }
.library-table th { background: var(--wash); font-weight: 550; color: var(--muted); padding-block: 9px; font-size: 13px; text-align: left }
.library-table tr:hover { background: var(--wash) }
.library-table tr.checked { background: var(--soft) }
.library-table .selection-cell { text-align: center; width: 40px; padding-right: 0 }
.selection-cell input { width: 16px; height: 16px; accent-color: var(--blue); cursor: pointer; vertical-align: middle }
.library-table .association-cell { width: 21% }
.library-table .audience-cell { width: 16% }
.library-table .date-cell { width: 110px; font-size: 13px; font-variant-numeric: tabular-nums }
.library-table .operation-cell { width: 168px; padding-right: var(--space); text-align: right }
.library .date-sort { display: inline-flex; gap: 4px; align-items: center }
.library .date-sort:hover { color: var(--blue) }
.file-summary { gap: 10px }
.file-summary > div { min-width: 0 }
.library .file-summary .resource-title {
  color: var(--ink);
  font-size: 15px;
  line-height: 1.5;
  font-weight: 600;
  text-align: left;
  overflow-wrap: anywhere;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.library .file-summary .resource-title:hover { color: var(--blue); text-decoration: underline; text-underline-offset: 3px }
.file-facts { flex-wrap: wrap; color: var(--muted); font-size: 12px; margin-top: 3px }
.file-facts span + span::before { content: '·'; margin: 0 6px; color: var(--muted) }
.secondary, .knowledge { display: block; color: var(--muted); font-size: 13px; margin-top: 4px }
.clamp, .knowledge > span:first-child { display: block; text-overflow: ellipsis; white-space: nowrap; overflow: hidden }
.knowledge { display: flex; gap: 5px; color: var(--blue) }
.knowledge > span + span { flex: none }
.library button.knowledge.jump {max-width:100%;color:var(--blue);font-size:13px}
.library button.knowledge.jump:hover {text-decoration:underline}
.publish-state, .current-scope b {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border-radius: 6px;
  font-size: 12px;
  line-height: 22px;
  font-weight: 550;
  padding: 0 8px;
  color: var(--blue);
  background: var(--soft);
}
.publish-state::before { content: ''; width: 6px; height: 6px; background: currentColor; border-radius: 50% }
.publish-state:not(.draft) { color: #126a50; background: #e7f7ef; }
.publish-state.draft { color: #90530c; background: #fff4de }
.row-actions { justify-content: flex-end; gap: 5px; font-size: 13px; white-space: nowrap }
.library .row-actions button, .library .selected-info .text-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding-inline: 3px;
  min-height: 32px;
  color: var(--blue);
  border-radius: 5px;
  font-weight: 500;
}
.library .row-actions .action-icon, .library .row-actions .more-actions { font-size: 16px; width: 30px; color: #3d5988; }
.library .row-actions .action-icon:first-child { color: var(--blue); font-size: 18px; }
.library .row-actions button:hover { background: var(--soft) }
.library .row-actions button:disabled { cursor: wait; opacity: .65 }
:global(.el-dropdown-menu__item.resource-delete) { color: #b04435 }
.resource-empty { text-align: center; border-top: 1px solid var(--rule); padding: 50px 20px 60px }
.resource-empty .el-icon { color: var(--blue); font-size: 34px; background: var(--soft); border-radius: 18px; padding: 15px }
.resource-empty h2 { margin: 14px 0 6px; font-size: 18px }
.resource-empty p { color: var(--muted); margin: 0 0 18px; line-height: 1.7 }
.single-summary {
  display: grid;
  grid-template-columns: max-content minmax(0, 1fr);
  align-items: baseline;
  gap: 11px 22px;
  padding: 16px;
  border-radius: 9px;
  margin: 16px var(--space);
  background: #f7f9fd;
  font-size: 13px;
  line-height: 1.6;
}
.single-summary dt, .permission { color: var(--muted); }
.single-summary dd { margin: 0; overflow-wrap: anywhere; }
.permission { display: inline-block; margin-left: 10px; }
.audience-list { display: flex; flex-wrap: wrap; gap: 8px 20px; }
.audience-list b { margin-left: 8px; font-weight: 500; color: #90530c; }
.audience-list b.visible { color: #087558; }
.resource-pagination {
  border-top: 1px solid var(--rule);
  margin-top: auto;
  font-size: 13px;
  padding: 11px var(--space);
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  color: var(--muted);
}
.resource-pagination :deep(.el-pagination) { flex-wrap: wrap; row-gap: 8px }
@container library (max-width: 790px) {
  .resource-filters { grid-template-columns: repeat(3, minmax(0, 1fr)) }
  .resource-filters > .el-input { grid-column: span 2 }
  .resource-filters > .filter-tools { grid-area: 1 / 3 }
  .resource-filters:has(.clear-filters) { grid-template-columns: 1fr 1fr minmax(230px,1fr) }
  .library-table .date-cell { width: 105px; padding-inline: 4px }
  .library-table .operation-cell { width: 154px }
  .row-actions { gap: 5px }
}
@container library (max-width: 700px) {
  .library-top { align-items: stretch; gap: 8px; }
  .match-count { display: none; }
  .resource-groups { width: 100%; }
}
@container library (max-width: 752px) {
  .resource-groups { justify-content: space-between; flex-wrap: wrap; gap: 4px 10px }
  .library .resource-groups button { min-height: 46px; gap: 4px }
  .library-table, .library-table thead, .library-table tbody { display: block }
  .library-table tr {
    display: grid;
    grid-template-columns: 34px minmax(0, 1.4fr) minmax(125px, 1fr) auto;
    row-gap: 10px;
    align-items: center;
    padding: 14px var(--space);
    border-block-start: 1px solid var(--rule);
  }
  .library-table thead tr { background: var(--wash); padding-block: 8px }
  .library-table tr :is(td, th)[class] { border: 0; padding: 0; width: auto; text-align: left; min-width: 0 }
  .library-table th:is(.association-cell, .audience-cell, .operation-cell) { display: none }
  .library-table .date-cell { grid-column: 4; grid-row: 1; text-align: right }
  .library-table .file-cell { grid-column: 2 / 4; grid-row: 1 }
  .library-table td.association-cell { grid-column: 2 }
  .library-table .publish-state { white-space: nowrap; }
  .library-table .selection-cell { justify-self: start; }
  .library-table td.association-cell > * { max-width: calc(100% - 12px) }
  .library-table td.operation-cell { grid-column: 4 }
  .library-table td.audience-cell { padding-right: 8px }
  .row-actions { gap: 9px }
  .resource-pagination { border-top: 1px solid var(--rule) }
}
@container library (max-width: 510px) {
  .library .resource-filters { grid-template-columns: repeat(2,minmax(0,1fr)); gap: 9px }
  .library .resource-filters > .filter-tools { grid-area: auto; grid-column: span 2 }
  .library .resource-filters > .room-filter { grid-column: span 2 }
  .resource-groups { display: grid; grid-template-columns: minmax(0,.9fr) minmax(0,1.1fr); gap: 4px 12px }
  .library .resource-groups button { min-height: 40px }
  .single-summary { grid-template-columns: 1fr; padding: 12px; gap: 5px; }
  .single-summary dt:not(:first-child) { margin-top: 6px; }
}
@container library (max-width: 610px) {
  .library-table tr { grid-template-columns: 28px minmax(0, 1fr) minmax(100px, .8fr); row-gap: 12px }
  .library-table td.file-cell { grid-column: 2 / -1 }
  .library-table th.file-cell { grid-column: 2 }
  .library-table th.date-cell { grid-column: 3 }
  .library-table td.date-cell { grid-row: 3; grid-column: 2; text-align: left; font-size: 12px; color: var(--muted) }
  .library-table td.date-cell .secondary { display: none }
  .library-table td.operation-cell { grid-row: 3; grid-column: 2 / -1; justify-self: end }
  .library-table td.audience-cell { grid-area: 2 / 3; text-align: right; padding-right: 0 }
  .library-table tr .selection-cell { grid-area: 1 / 1; width: auto; }
  .library-table tr .association-cell { grid-area: 2 / 2; width: auto; }
  .library-table tr .association-cell > * { max-width: 100%; white-space: normal; }
  .library-table tr .audience-cell { width: auto; }
  .library-table tr .file-cell, .library-table tr .date-cell, .library-table tr .operation-cell { width: auto; }
  .library-table .date-sort { white-space: nowrap; }
  .row-actions { gap: 5px }
  .file-summary { gap: 10px }
  .resource-pagination :deep(.el-pagination__sizes) { display: none }
  .resource-pagination :deep(.el-pager li) { min-width: 25px; margin-inline: 1px }
}
@container library (max-width: 385px) {
  .library-top, .resource-filters, .library-table tr, .resource-pagination { padding-inline: 11px }
  .library .resource-groups button { font-size: 13px }
  .library .resource-groups span { padding-inline: 5px }
  .library .filter-tools { flex-wrap: wrap; gap: 5px }
  .library-table td.date-cell { grid-row: 3; grid-column: 2 / -1 }
  .library-table td.operation-cell { grid-row: 4; grid-column: 2 / -1; justify-self: stretch }
  .row-actions { justify-content: space-between }
  .resource-pagination :deep(.el-pagination) { min-width: 0 }
  .resource-pagination :deep(.el-pagination .el-pager li) { min-width: 20px; margin-inline: 0 }
}
.action-notice, .impact-note, .save-error, .save-progress {
  border-radius: 10px;
  line-height: 1.6;
  font-size: 14px;
  background: #fff6e5;
  color: #7e490a;
  padding: 10px 14px;
  overflow-wrap: anywhere;
  text-align: left;
}
.action-notice, .current-scope, .file-settings, .current-file-line, .preview-info {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 14px;
  margin: 0 0 16px;
}
.current-scope { color: var(--blue); padding-bottom: 14px; border-bottom: 1px solid #dce7fc; overflow-wrap: anywhere }
.current-scope b { font-size: 13px; line-height: 25px }
:global(.el-dialog.resource-dialog), :global(.el-dialog.resource-preview-dialog) {

  --el-text-color-primary: var(--ink);
  --el-text-color-regular: #394968;
  --el-dialog-title-font-size: 19px;
  --el-dialog-margin-top: 5vh;
  --el-dialog-padding-primary: 0;
  --el-dialog-border-radius: 16px;
  --el-border-radius-base: 8px;
  display: flex;
  flex-direction: column;
  max-width: 96vw;
  max-height: 90vh;
  max-height: 90dvh;
  margin-bottom: 5vh;
  overflow: hidden;
}
:global(.resource-dialog .el-dialog__header), :global(.resource-preview-dialog .el-dialog__header) {
  flex: none;
  padding: 19px 48px 16px 22px;
  line-height: 1.4;
  border-bottom: 1px solid var(--line);
  color: var(--ink);
  font-weight: 650;
  overflow-wrap: anywhere;
}
:global(.resource-dialog .el-dialog__headerbtn), :global(.resource-preview-dialog .el-dialog__headerbtn) {
  top: 10px;
  right: 10px;
  width: 38px;
  height: 38px;
}
:global(.resource-dialog .el-dialog__body), :global(.resource-preview-dialog .el-dialog__body) {
  min-height: 0;
  padding: 18px 22px;
  overflow-y: auto;
  overscroll-behavior-y: contain;
  scrollbar-gutter: stable;
}
:global(.resource-dialog .el-dialog__footer), :global(.resource-preview-dialog .el-dialog__footer) {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 9px;
  flex: none;
  padding: 14px 22px 18px;
  border-top: 1px solid var(--line);
}
:global(.resource-dialog .el-dialog__footer .el-button), :global(.resource-preview-dialog .el-dialog__footer .el-button) {
  min-height: 38px;
  margin: 0;
}
:global(.resource-dialog .el-dialog__footer .withdraw-button) { margin-right: auto }
.save-error, .save-progress {
  flex: 1 1 100%;
  max-height: 18vh;
  overflow-y: auto;
  margin: 0;
  color: #a0372b;
  background: #fff1ed;
}
.save-error ul { margin-block: 6px 0; padding-left: 22px }
.save-progress { color: var(--blue); background: var(--soft) }
.resource-import-panel { padding-bottom: 12px }
.resource-import-panel strong { font-size: 16px; color: var(--ink); font-weight: 650 }
.resource-import-panel p, .upload-tip, .file-settings, .current-file-line {
  color: var(--muted);
  font-size: 13px;
  line-height: 1.6;
}
.upload-tip, .resource-import-panel p { margin: 6px 0 10px }
.resource-file-summary { margin: 0 0 16px }
.current-file-line { overflow-wrap: anywhere; justify-content: space-between }
.resource-uploader :deep(.el-upload-dragger) {
  padding: 16px;
  border-radius: 12px;
  background: var(--wash);
  color: var(--blue);
  border-color: #849fdf;
}
.resource-uploader :deep(.el-upload-dragger:hover), .resource-uploader :deep(.el-upload-dragger.is-dragover) {
  background: var(--soft);
  border-color: var(--blue);
}
.resource-uploader :deep(.el-upload-list) { max-height: 190px; overflow-y: auto; margin: 8px 0 0 }
.resource-uploader :deep(.el-upload-list__item) { line-height: 1.5; padding-block: 5px; margin: 0 }
.resource-uploader :deep(.el-upload-list__item-name) { color: var(--blue-dark) }
.upload-icon { display: block; margin: 0 auto 6px; color: var(--blue); font-size: 28px }
.resource-form { display: grid; grid-template-columns: repeat(2,minmax(0,1fr)); gap: 0 12px }
.resource-form :deep(.el-form-item) { margin-bottom: 14px }
.resource-form :deep(.el-form-item__label) { align-items: center; font-weight: 500 }
.resource-form :deep(.form-full-row) { grid-column: 1 / -1 }
.resource-form :deep(.el-input__wrapper),
.resource-form :deep(.el-select__wrapper) { min-height: 37px }
.resource-form :deep(.is-disabled .el-input__inner) { -webkit-text-fill-color: #394968 }
.resource-form :deep(.el-select__wrapper.is-disabled .el-select__selected-item) { color: #394968 }
.resource-form :deep(.knowledge-tag-box) { min-height: 38px; border-radius: 8px }
.file-settings :deep(.el-checkbox) { margin-right: 6px }
.file-settings label, .file-settings input { min-width: 0; max-width: 100% }
.preview-info { color: var(--muted); font-size: 13px; overflow-wrap: anywhere; line-height: 1.5 }
.preview-info strong { margin-left: auto; color: var(--blue); font-weight: 500 }
.preview-layout.with-tracking { display: grid; grid-template-columns: minmax(0, 1.25fr) minmax(370px, 1fr); gap: 24px }
.preview-stage {
  min-width: 0;
  border-radius: 12px;
  border: 1px solid #dce7fc;
  background: var(--wash);
  overflow: hidden;
  --height: clamp(280px, 60vh, 650px);
}
.preview-layout.with-tracking .preview-stage { --height: clamp(280px, 50vh, 520px); align-self: start }
.resource-frame, .resource-video-preview, .resource-image-preview, .doc-placeholder, .office-preview {
  display: block;
  width: 100%;
  height: var(--height);
  border: 0;
  background: white;
  box-sizing: border-box;
}
.resource-video-preview { background: var(--ink); object-fit: contain }
.resource-image-preview { padding: 12px; object-fit: contain }
.doc-placeholder {
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  padding: 28px;
  gap: 12px;
  text-align: center;
  background: var(--wash);
  color: var(--muted);
  line-height: 1.7;
  overflow-wrap: anywhere;
}
.doc-placeholder .el-icon { font-size: 44px; color: #486fd0 }
.doc-placeholder strong { font-size: 17px; color: var(--ink); font-weight: 600 }
.office-preview { overflow: auto; padding: clamp(14px, 3vw, 30px); background: var(--wash) }
.word-preview-page, .ppt-preview-slide {
  padding: clamp(18px, 4vw, 42px);
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 8px;
  font-size: 15px;
  color: var(--ink);
  line-height: 1.9;
  overflow-wrap: anywhere;
}
.office-preview h2 { font-weight: 650; font-size: 21px; margin-top: 0; color: var(--ink) }
.ppt-preview-slide + .ppt-preview-slide { margin-top: 14px }
.ppt-slide-number { float: right; color: var(--blue); font-weight: 650 }
@media (max-width: 940px) {
  .preview-layout.with-tracking { grid-template-columns: minmax(0,1fr) }
}
@media (max-width: 650px) {
  .resource-form { grid-template-columns: minmax(0, 1fr) }
  .resource-form :deep(.el-form-item) { margin-bottom: 12px }
  .preview-info strong { width: 100%; margin: 0 }
  :global(.resource-dialog .el-dialog__body), :global(.resource-preview-dialog .el-dialog__body) { padding: 14px }
  :global(.resource-dialog .el-dialog__footer), :global(.resource-preview-dialog .el-dialog__footer) { padding: 12px; gap: 6px }
  :global(.resource-dialog .el-dialog__footer .el-button), :global(.resource-preview-dialog .el-dialog__footer .el-button) {
    padding-inline: 9px;
  }
}
@media (pointer: coarse) {
  .resource-page .course-picker :deep(.el-select__wrapper),
  .resource-filters :deep(:is(.el-input__wrapper,.el-select__wrapper,.el-button)),
  .resource-page :deep(.management-header nav > :is(a,button)),
  .library .row-actions button { min-height: 40px; }
  .library .filter-tools :deep(.el-button:not(.is-link)) { width: 40px; }
}
.toggle-filters { display: none; }
@container library (max-width: 610px) {
  .library .resource-filters { grid-template-columns: minmax(0,1fr) auto; }
  .library .resource-filters > .el-input { grid-column: 1; }
  .toggle-filters { display: block; border: 1px solid var(--line); border-radius: 7px; padding: 6px 10px; background: var(--wash); color: var(--blue); font-size: 13px; }
  .library .resource-filters:not(.expanded) > :is(.el-select, .filter-tools) { display: none; }
  .library .resource-filters.expanded > :is(.el-select, .filter-tools) { grid-column: 1 / -1; grid-row: auto; }
  .library .resource-filters.expanded { grid-template-columns: minmax(0,1fr) auto; }
  .library .resource-filters:not(.expanded) { grid-template-columns: minmax(0,1fr) auto; }
}
</style>
