<script setup lang="ts">
import { useTeachingContext } from '../navigation/context'
import { publishTeachingChange } from '../flow/changes'
import TeachingPageHeader from '../components/TeachingPageHeader.vue'
import { computed, inject, nextTick, reactive, ref, watch } from 'vue'
import { isDraft, readScope, scopeLabel } from '../flow/materialScope'
import { COURSE_NAME, isPython } from '../course'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox, type UploadFile, type UploadUserFile } from 'element-plus'
import {
  Delete,
  Document,
  Edit,
  FolderOpened,
  Plus,
  ArrowLeft,
  Search,
  CircleCheck,
  Upload,
} from '@element-plus/icons-vue'
import { generateCourseCatalogDraft, type AiCourseCatalogDraft } from '../api/courses'
import { getKnowledgeGraph, createKnowledgeNode, updateKnowledgeNode, type KnowledgeNodeRecord } from '../api/knowledge'
import { classCourseName, getClassDetail, getAllClasses, updateClass, type TeachingClass } from '../api/classes'
import { linkedIds, materialCoverage, reusableFiles } from '../materialCoverage'
import { editions, type EditionSummary } from '../api/editions'
import { getAllResources, reuseResource, type CourseResource } from '../api/resources'
import { confirmDanger } from '../../utils/confirm'

interface CatalogForm {
  title: string
  nodeType: '章' | '节'
  code: string
  parentId: number | null
  published: boolean
}

interface CatalogNode {
  id: number
  parentId: number | null
  courseId: number
  title: string
  nodeType: '章' | '节'
  code: string
  published: boolean
  resources: string[]
  knowledgePoints: string[]
  knowledgeNodeIds: number[]
  stats: {
    learners: number
    completionRate: number
    avgDuration: string
    videoHeat: string
  }
}

const route = useRoute()
const router = useRouter()
const showTeacherToast = inject<(message: string) => void>('showTeacherToast')

const catalogNodes = ref<CatalogNode[]>([])

const courseId = computed(() => Number(route.params.courseId || 0))
const courseName = ref(COURSE_NAME)
const currentNodes = computed(() => catalogNodes.value.filter((node) => node.courseId === courseId.value))
const courseResources = ref<CourseResource[]>([])
const graphVersion = ref<number>()
const courseKnowledgeNodes = ref<KnowledgeNodeRecord[]>([])
const rootNodes = computed(() => currentNodes.value.filter((node) => node.parentId === null))
const selectedNodeId = ref<number | null>(null)
const selectedNodeIds = ref<number[]>([])
const catalogDeleting = ref(false)
const catalogSaving = ref(false)
const outlineImporting = ref(false)
const outlineImportDialogVisible = ref(false)
const outlineFileList = ref<UploadUserFile[]>([])
const selectedOutlineFileName = ref('')
const selectedOutlineFile = ref<File | null>(null)
const nodeDialogVisible = ref(false)
const isEditingDetail = ref(false)
const editableTitle = ref('')
const newKnowledgePoint = ref<number | string>('')
const teachingClasses = ref<TeachingClass[]>([])
const editionsList = ref<EditionSummary[]>([])
const coverageReady = ref(false)
const reuseTarget = ref<{ id: number; className: string; point: { id: number; nodeName: string } } | null>(null)
const copyPending = ref(false)
const knowledgeCandidateOptions = computed(() => courseKnowledgeNodes.value.map((node) => ({
  id: node.id,
  name: node.nodeName,
  chapter: currentNodes.value.find((item) => item.id === node.catalogNodeId)?.title || '整门课程',
})))
const isAddingKnowledgePoint = ref(false)
const nodeForm = reactive<CatalogForm>({
  title: '',
  nodeType: '章',
  code: '',
  parentId: null,
  published: false,
})

const parseCourseInfo = (courseInfoJson: string | null, courseInfo?: Record<string, unknown>) => {
  if (courseInfo) return courseInfo
  if (!courseInfoJson) return {}
  try {
    return JSON.parse(courseInfoJson) as Record<string, unknown>
  } catch {
    return {}
  }
}

const normalizeCatalogNode = (node: Partial<CatalogNode>): CatalogNode => {
  const stats = typeof node.stats === 'object' && node.stats
    ? { ...buildDefaultStats(), ...node.stats }
    : buildDefaultStats()
  return {
    ...node,
    id: Number(node.id),
    knowledgeNodeIds: Array.isArray(node.knowledgeNodeIds) ? [...new Set(node.knowledgeNodeIds.map(Number))] : [],
    parentId: node.parentId == null ? null : Number(node.parentId),
    courseId: courseId.value,
    title: String(node.title || '未命名节点'),
    nodeType: node.nodeType === '节' ? '节' : '章',
    code: String(node.code || ''),
    published: Boolean(node.published),
    resources: Array.isArray(node.resources) ? node.resources.map(String) : [],
    knowledgePoints: Array.isArray(node.knowledgePoints) ? node.knowledgePoints.map(String) : [],
    stats,
  }
}

const loading = ref(true)
const search = ref('')
const resourcesReady = ref(false)
const knowledgeReady = ref(false)
const publishedCount = computed(() => currentNodes.value.filter((node) => node.published).length)
const locked = computed(() => copyPending.value || catalogSaving.value || catalogDeleting.value || outlineImporting.value)
const hasBlocks = computed(() => !resourcesReady.value || !knowledgeReady.value)
let sequence = 0
const loadError = ref('')
const catalogReady = ref(false)
const loadCatalogNodes = async () => {
  const turn = ++sequence
  selectedNodeIds.value = []
  isEditingDetail.value = false
  isAddingKnowledgePoint.value = false
  search.value = ''
  loading.value = true
  loadError.value = ''
  catalogReady.value = false
  try {
    const [classResult, resourceResult, knowledgeResult, classesResult, editionResult] = await Promise.allSettled([
      getClassDetail(courseId.value),
      getAllResources({ courseId: courseId.value }),
      getKnowledgeGraph(courseId.value), getAllClasses(), editions(courseId.value),
    ])

    if (turn !== sequence) return
    if (classResult.status === 'rejected') throw classResult.reason

    const info = parseCourseInfo(classResult.value.data.courseInfoJson, classResult.value.data.courseInfo)
    const detail = classResult.value.data
    if (detail.id !== courseId.value || (detail.courseId ?? detail.id) !== courseId.value) throw Error('课程已变更')
    courseName.value = classCourseName(detail)
    teachingClasses.value = classesResult.status === 'fulfilled'
      ? classesResult.value.filter(item => item.courseId === courseId.value) : []
    if (classesResult.status === 'fulfilled' && !teachingClasses.value.some(room => room.id === courseId.value))
      throw Error('课程已变更')
    editionsList.value = editionResult.status === 'fulfilled' ? editionResult.value.data : []
    coverageReady.value = classesResult.status === 'fulfilled' && editionResult.status === 'fulfilled' &&
      Array.isArray(editionsList.value) && resourceResult.status === 'fulfilled'
    const storedNodes = Array.isArray(info.catalogNodes)
      ? (info.catalogNodes as Partial<CatalogNode>[]).map(normalizeCatalogNode).filter((node) => Number.isFinite(node.id))
      : []

    courseResources.value = resourceResult.status === 'fulfilled' ? resourceResult.value : []
    graphVersion.value = knowledgeResult.status === 'fulfilled' ? knowledgeResult.value.data.graphVersion : undefined
    courseKnowledgeNodes.value = knowledgeResult.status === 'fulfilled' ? knowledgeResult.value.data.nodes
      .filter(point => point.status === 'CONFIRMED' && point.courseId === courseId.value) : []

    resourcesReady.value = resourceResult.status === 'fulfilled'
    knowledgeReady.value = knowledgeResult.status === 'fulfilled'
    catalogNodes.value = storedNodes
    selectedNodeId.value ??= currentNodes.value[0]?.id ?? null
    catalogReady.value = true
    if (hasBlocks.value) {
      loadError.value = '部分关联资料或知识点未能加载。'
    }
  } catch {
    if (turn === sequence) loadError.value = '课程目录加载失败。请返回课程管理核对课程后再试。'
  } finally {
    if (turn === sequence) loading.value = false
  }
}

const persistCatalogNodes = async () => {
  await updateClass(courseId.value, {
    catalogNodes: currentNodes.value.map((node) => ({ ...node })) as unknown as Record<string, unknown>[],
  })
  publishTeachingChange('graph')
}

watch(courseId, () => {
  nodeDialogVisible.value = false
  reuseTarget.value = null
  outlineImportDialogVisible.value = false
  selectedNodeId.value = route.query?.catalogNodeId === undefined ? null : Number(route.query.catalogNodeId)
  void loadCatalogNodes()
}, { immediate: true })

const selectedNode = computed(() => {
  if (selectedNodeId.value === null) return currentNodes.value[0] ?? null
  return currentNodes.value.find((node) => node.id === selectedNodeId.value) ?? null
})

const chapterOptions = computed(() => currentNodes.value.filter((node) => node.nodeType === '章'))
const childNodes = (parentId: number) => currentNodes.value.filter((node) => node.parentId === parentId)

const nextChapterNumber = computed(() => {
  const numbers = rootNodes.value
    .map((node) => Number(node.code.match(/^\d+/)?.[0]))
    .filter((value) => Number.isFinite(value))
  return Math.max(0, ...numbers) + 1
})

const selectedParentChapter = computed(() => chapterOptions.value.find((node) => node.id === nodeForm.parentId))

const nextSectionNumber = computed(() => {
  if (!selectedParentChapter.value) return 1
  const numbers = childNodes(selectedParentChapter.value.id)
    .map((node) => Number(node.code.split('.')[1]))
    .filter((value) => Number.isFinite(value))
  return Math.max(0, ...numbers) + 1
})

const generatedNodeCode = computed(() => {
  if (nodeForm.nodeType === '章') return String(nextChapterNumber.value)
  if (!selectedParentChapter.value) return ''
  const chapterCode = selectedParentChapter.value.code.match(/^\d+/)?.[0] ?? selectedParentChapter.value.code
  return `${chapterCode}.${nextSectionNumber.value}`
})

const chineseNumber = (value: number) => {
  const digits = ['零', '一', '二', '三', '四', '五', '六', '七', '八', '九']
  if (value < 10) return digits[value]
  if (value < 20) return `十${value % 10 ? digits[value % 10] : ''}`
  if (value < 100) return `${digits[Math.floor(value / 10)]}十${value % 10 ? digits[value % 10] : ''}`
  return String(value)
}

const chapterPanel = ref<HTMLElement>()
const chapterTree = ref<HTMLElement>()
function jumpTo(target?: HTMLElement) {
  if (!target) return
  target.focus({ preventScroll: true })
  target.scrollIntoView({ block: 'start' })
}
const selectNode = async (node: CatalogNode) => {
  if (locked.value) return
  isAddingKnowledgePoint.value = false
  selectedNodeId.value = node.id
  isEditingDetail.value = false
  newKnowledgePoint.value = ''
  if (route.query?.catalogNodeId !== String(node.id))
    void router.replace({ query: { ...route.query, catalogNodeId: node.id } })
  await nextTick()
  if (chapterPanel.value && chapterTree.value && chapterPanel.value.offsetTop > chapterTree.value.offsetTop)
    jumpTo(chapterPanel.value)
}

const isNodeSelected = (nodeId: number) => selectedNodeIds.value.includes(nodeId)

const descendantNodes = (nodeId: number) => {
  const result: CatalogNode[] = []
  const seen = new Set([nodeId])
  const queue = currentNodes.value.filter((node) => node.parentId === nodeId)
  while (queue.length) {
    const node = queue.shift()
    if (!node || seen.has(node.id)) continue
    seen.add(node.id)
    result.push(node)
    queue.push(...currentNodes.value.filter((item) => item.parentId === node.id))
  }
  return result
}

const cascadeNodeIds = (nodeId: number) => [nodeId, ...descendantNodes(nodeId).map((node) => node.id)]

const toggleNodeSelection = (nodeId: number, checked: boolean) => {
  const ids = cascadeNodeIds(nodeId)
  const parent = currentNodes.value.find((node) => node.id === nodeId)?.parentId
  selectedNodeIds.value = checked
    ? Array.from(new Set([...selectedNodeIds.value, ...ids]))
    : selectedNodeIds.value.filter((id) => !ids.includes(id) && id !== parent)
}

const handleNodeSelectionChange = (nodeId: number, checked: string | number | boolean) => {
  toggleNodeSelection(nodeId, Boolean(checked))
}

const visibleGroups = computed(() => {
  const query = search.value.trim().toLowerCase()
  const matches = (node: CatalogNode) => (node.title + ' ' + node.code).toLowerCase().includes(query)
  return rootNodes.value.flatMap((chapter) => {
    const children = childNodes(chapter.id)
    const all = !query || matches(chapter)
    const lessons = all ? children : children.filter(matches)
    return all || lessons.length ? [{ chapter, lessons }] : []
  })
})
const nextNodeId = () => Math.max(0, ...catalogNodes.value.map((node) => node.id)) + 1

const uniqueList = (items: string[]) => Array.from(new Set(items.map((item) => item.trim()).filter(Boolean)))

const resourceLabel = (resource: CourseResource) => resource.resourceTitle || resource.fileName || `资源 #${resource.id}`
const nodeIdSet = (nodes: CatalogNode[]) => new Set(nodes.map((node) => node.id))

const buildDefaultStats = () => ({
  learners: 0,
  completionRate: 0,
  avgDuration: '0 分钟',
  videoHeat: '暂无视频学习数据',
})

const directPoints = (chapter: CatalogNode) => courseKnowledgeNodes.value.filter(node =>
  node.catalogNodeId === chapter.id || chapter.knowledgeNodeIds.includes(node.id))
const openClasses = computed(() => new Set(teachingClasses.value.filter(cls => cls.status === 'OPEN').map(cls => cls.id)))
const coverage = computed(() => coverageReady.value && selectedDetail.value ? materialCoverage(
  teachingClasses.value, selectedDetail.value.pointLinks, courseResources.value, editionsList.value,
) : [])

const selectedDetail = computed(() => {
  if (!selectedNode.value) return null
  const nodes = selectedNode.value.nodeType === '章'
    ? [selectedNode.value, ...descendantNodes(selectedNode.value.id)]
    : [selectedNode.value]
  const ids = nodeIdSet(nodes)
  const resourceLinks = courseResources.value
    .filter(resource => resource.catalogNodeId != null && ids.has(Number(resource.catalogNodeId)))
  const names = new Set(resourceLinks.map(resourceLabel))
  const legacyNames = uniqueList(nodes.flatMap(node => node.resources)).filter(name => !names.has(name))
  const pointLinks = [...new Map(nodes.flatMap(directPoints).map(point => [point.id, point])).values()]
  const direct = directPoints(selectedNode.value)
  const candidates = selectedNode.value.knowledgePoints.filter(name => !direct.some(node => node.nodeName === name))

  return {
    ...selectedNode.value,
    published: nodes.every((node) => node.published),
    resources: [...resourceLinks.map(resourceLabel), ...legacyNames],
    candidates, direct,
    resourceLinks, legacyNames,
    pointLinks,
    subtree: nodes,
    publishedCount: nodes.filter((item) => item.published).length,
  }
})
const resetNodeForm = () => {
  Object.assign(nodeForm, {
    title: '',
    nodeType: '章',
    code: '',
    parentId: null,
    published: false,
  })
}

const openCreateNodeDialog = (parent?: number) => {
  resetNodeForm()
  if (parent) {
    nodeForm.nodeType = '节'
    nodeForm.parentId = parent
  }
  nodeDialogVisible.value = true
}

const saveNode = async () => {
  if (locked.value) return
  const nodeName = nodeForm.title.trim()
  if (!nodeName) {
    showTeacherToast?.('请输入节点名称')
    return
  }
  if (nodeForm.nodeType === '节' && !selectedParentChapter.value) {
    showTeacherToast?.('请选择父级章节')
    return
  }

  const code = generatedNodeCode.value
  const title = nodeForm.nodeType === '章'
    ? `第${code}章 ${nodeName}`
    : `${code} 第${chineseNumber(nextSectionNumber.value)}节 ${nodeName}`

  const newNode: CatalogNode = {
    id: nextNodeId(),
    parentId: nodeForm.nodeType === '章' ? null : nodeForm.parentId,
    courseId: courseId.value,
    title,
    nodeType: nodeForm.nodeType,
    code,
    published: nodeForm.published,
    resources: [],
    knowledgeNodeIds: [],
    knowledgePoints: [],
    stats: buildDefaultStats(),
  }
  catalogNodes.value.push(newNode)
  selectedNodeId.value = newNode.id
  catalogSaving.value = true
  try {
    await persistCatalogNodes()
    nodeDialogVisible.value = false
    search.value = ''
    isEditingDetail.value = false
    isAddingKnowledgePoint.value = false
    showTeacherToast?.('已添加' + newNode.title)
  } catch {
    catalogNodes.value = catalogNodes.value.filter((node) => node.id !== newNode.id)
    selectedNodeId.value = currentNodes.value[0]?.id ?? null
    showTeacherToast?.('章节节点保存失败，请重试')
  } finally {
    catalogSaving.value = false
  }
}

const startInlineEdit = () => {
  if (!selectedNode.value) return
  editableTitle.value = selectedNode.value.title
  newKnowledgePoint.value = ''
  isEditingDetail.value = true
}

const cancelInlineEdit = () => {
  isEditingDetail.value = false
  editableTitle.value = ''
  newKnowledgePoint.value = ''
}

const saveInlineEdit = async () => {
  if (!selectedNode.value) return
  const title = editableTitle.value.trim()
  if (!title) {
    showTeacherToast?.('请输入节点名称')
    return
  }
  const targetNode = selectedNode.value
  const previousTitle = targetNode.title
  targetNode.title = title
  catalogSaving.value = true
  try {
    await persistCatalogNodes()
    isEditingDetail.value = false
    showTeacherToast?.('节点信息已更新')
  } catch {
    targetNode.title = previousTitle
    showTeacherToast?.('节点信息保存失败，请重试')
  } finally {
    catalogSaving.value = false
  }
}

async function addKnowledgePoint() {
  const target = selectedNode.value
  const value = newKnowledgePoint.value
  if (!target || locked.value || !String(value).trim() || graphVersion.value == null) return
  const matches = courseKnowledgeNodes.value.filter(point => typeof value === 'number'
    ? point.id === value : point.nodeName === value.trim())
  if (matches.length > 1 || (!matches.length && typeof value === 'number'))
    return showTeacherToast?.('请选择可确认的知识点编号')
  const turn = sequence
  catalogSaving.value = true
  try {
    const existing = matches[0]
    if (!existing) {
      await createKnowledgeNode({
        courseId: courseId.value, catalogNodeId: target.id, nodeName: String(value).trim(),
        description: target.title + '中的课程知识点。', difficulty: '基础', level: 1,
      }, graphVersion.value)
      publishTeachingChange('graph')
    } else {
      // A second chapter references the same point. Only an unassigned point needs a primary chapter.
      if (!existing.catalogNodeId) {
        await updateKnowledgeNode(existing.id, { catalogNodeId: target.id }, graphVersion.value)
        publishTeachingChange('graph')
      } else if (existing.catalogNodeId !== target.id && !target.knowledgeNodeIds.includes(existing.id)) {
        target.knowledgeNodeIds.push(existing.id)
      }
      if (turn !== sequence) return
      target.knowledgePoints = target.knowledgePoints.filter(name => name !== existing.nodeName)
      await persistCatalogNodes()
    }
    if (turn !== sequence) return
    newKnowledgePoint.value = ''
    isAddingKnowledgePoint.value = false
    showTeacherToast?.(existing ? '已关联已有知识点' : '已新建知识点并关联本节')
  } catch {
    showTeacherToast?.('未能完成关联，请核对重新加载的目录')
  } finally {
    if (turn === sequence) await loadCatalogNodes()
    catalogSaving.value = false
  }
}

const showKnowledgePointInput = () => {
  isAddingKnowledgePoint.value = true
}

async function removeKnowledgePoint(point: KnowledgeNodeRecord) {
  const target = selectedNode.value
  if (!target || locked.value || graphVersion.value == null || !directPoints(target).some(p => p.id === point.id)) return
  const turn = sequence
  catalogSaving.value = true
  try {
    if (target.knowledgeNodeIds.includes(point.id) || target.knowledgePoints.includes(point.nodeName)) {
      target.knowledgeNodeIds = target.knowledgeNodeIds.filter(id => id !== point.id)
      target.knowledgePoints = target.knowledgePoints.filter(name => name !== point.nodeName)
      await persistCatalogNodes()
    }
    if (turn !== sequence) return
    if (point.catalogNodeId === target.id) {
      await updateKnowledgeNode(point.id, { catalogNodeId: 0 }, graphVersion.value)
      publishTeachingChange('graph')
    }
    showTeacherToast?.('已解除本节关联，保留图谱和其他章节')
  } catch {
    showTeacherToast?.('未能完成解除操作，请核对重新加载的关联')
  } finally {
    if (turn === sequence) await loadCatalogNodes()
    catalogSaving.value = false
  }
}

const reuseOptions = computed(() => reuseTarget.value
  ? reusableFiles(courseResources.value, reuseTarget.value.id, reuseTarget.value.point.id, editionsList.value) : [])
function pointNames(file: CourseResource) {
  return linkedIds(file.knowledgeNodeIdsJson)?.map(id =>
    courseKnowledgeNodes.value.find(point => point.id === id)?.nodeName ?? '待核对').join('、')
}
async function confirmReuse(file: CourseResource) {
  const target = reuseTarget.value
  if (!target || copyPending.value) return
  const turn = sequence
  copyPending.value = true
  try {
    const result = await reuseResource(file, target.id, target.point.id)
    publishTeachingChange('materials')
    if (turn !== sequence) return
    if (target.id === result.data.classId && teachingClasses.value.some(item => item.id === target.id)) {
      courseResources.value = [result.data, ...courseResources.value]
      showTeacherToast?.('资料已加入' + target.className)
    }
    reuseTarget.value = null
  } catch {
    if (turn !== sequence) return
    reuseTarget.value = null
    await loadCatalogNodes()
    showTeacherToast?.('未复用，请核对最新资料和目标班级')
  } finally { copyPending.value = false }
}

function offerMaterial(classId: number, nodeId: number) {
  if (!selectedNode.value) return
  const chapter = [selectedNode.value, ...descendantNodes(selectedNode.value.id)]
    .find(item => directPoints(item).some(point => point.id === nodeId))
  void router.push({ path: '/teacher/resources', query: {
    action: 'upload', courseId: courseId.value, classId, catalogNodeId: chapter?.id, nodeId,
  } })
}

const toggleSelectedPublishStatus = async () => {
  if (!selectedNode.value || locked.value) return
  const turn = sequence
  const nextStatus = !selectedDetail.value?.published
  const ids = new Set(cascadeNodeIds(selectedNode.value.id))
  if (ids.size > 1) {
    const action = nextStatus ? '发布整章' : '撤销整章发布'
    const approved = await ElMessageBox.confirm('本次将同步修改该章及下属 ' + (ids.size - 1) + ' 节的发布状态。', action,
      { confirmButtonText: action, cancelButtonText: '取消', closeOnClickModal: false }).then(() => true, () => false)
    if (!approved || turn !== sequence) return
  }
  const previousStatuses = new Map(currentNodes.value.map((node) => [node.id, node.published]))
  catalogNodes.value.forEach((node) => {
    if (ids.has(node.id)) node.published = nextStatus
  })
  catalogSaving.value = true
  try {
    await persistCatalogNodes()
    showTeacherToast?.(nextStatus ? '已发布所选章节' : '已撤销发布')
  } catch {
    catalogNodes.value.forEach((node) => {
      if (previousStatuses.has(node.id)) node.published = previousStatuses.get(node.id) ?? false
    })
    showTeacherToast?.('发布状态保存失败，请重试')
  } finally {
    catalogSaving.value = false
  }
}

const openOutlineImportDialog = () => {
  outlineFileList.value = []
  selectedOutlineFileName.value = ''
  selectedOutlineFile.value = null
  outlineImportDialogVisible.value = true
}

const handleOutlineFileChange = (uploadFile: UploadFile) => {
  selectedOutlineFileName.value = uploadFile.name
  selectedOutlineFile.value = uploadFile.raw ?? null
  outlineFileList.value = [{ name: uploadFile.name, url: '' }]
}

const buildImportedCatalogNodes = (draft: AiCourseCatalogDraft): CatalogNode[] => {
  const codeToId = new Map<string, number>()
  let nextId = nextNodeId()
  draft.nodes.forEach((node) => {
    codeToId.set(node.code, nextId)
    nextId += 1
  })

  return draft.nodes.map((node): CatalogNode => ({
    id: codeToId.get(node.code) ?? nextNodeId(),
    parentId: node.parentCode ? (codeToId.get(node.parentCode) ?? null) : null,
    courseId: courseId.value,
    title: node.title,
    nodeType: node.nodeType,
    code: node.code,
    published: false,
    resources: [],
    knowledgeNodeIds: [],
    knowledgePoints: uniqueList(node.knowledgePoints ?? []),
    stats: buildDefaultStats(),
  }))
}

const confirmOutlineImport = async () => {
  if (!selectedOutlineFile.value || !selectedOutlineFileName.value) {
    showTeacherToast?.('请先选择大纲文件')
    return
  }

  if (outlineImporting.value) return
  const previousNodes = [...catalogNodes.value]
  const previousId = selectedNodeId.value
  const turn = sequence
  outlineImporting.value = true
  try {
    const response = await generateCourseCatalogDraft(courseId.value, selectedOutlineFile.value)
    if (turn !== sequence) return
    const importedNodes = buildImportedCatalogNodes(response.data)
    if (!importedNodes.length) {
      showTeacherToast?.('未识别到有效目录，请更换文件后重试')
      return
    }

    const approved = await ElMessageBox.confirm(
      importedNodes.map(node => node.code + ' ' + node.title).join('、'),
      '核对即将追加的 ' + importedNodes.length + ' 个章节',
      { confirmButtonText: '确认追加', cancelButtonText: '取消', closeOnClickModal: false },
    ).then(() => true, () => false)
    if (!approved || turn !== sequence) return
    catalogNodes.value.push(...importedNodes)
    search.value = ''
    selectedNodeId.value = importedNodes[0]?.id ?? null
    await persistCatalogNodes()
    if (turn !== sequence) return
    outlineImportDialogVisible.value = false
    outlineFileList.value = []
    selectedOutlineFile.value = null
    selectedOutlineFileName.value = ''
    showTeacherToast?.(`已识别并导入 ${importedNodes.length} 个目录节点`)
  } catch (error: unknown) {
    if (turn !== sequence) return
    catalogNodes.value = previousNodes
    selectedNodeId.value = previousId
    const status = (error as { response?: { status?: number } })?.response?.status
    if (status === 404) {
      showTeacherToast?.('暂时无法从大纲生成目录，可以手动添加章节')
      return
    }
    const backendMessage =
      (error as { response?: { data?: { message?: string } } })?.response?.data?.message ||
      (error as { message?: string })?.message ||
      '大纲导入失败，请重试'
    showTeacherToast?.(backendMessage)
  } finally {
    outlineImporting.value = false
  }
}

const handleBatchPublish = async () => {
  if (!selectedNodeIds.value.length || locked.value) return
  const ids = collectCascadeIds(selectedNodeIds.value)
  const previousStatuses = new Map(currentNodes.value.map((node) => [node.id, node.published]))
  catalogNodes.value.forEach((node) => {
    if (ids.has(node.id)) node.published = true
  })
  catalogSaving.value = true
  try {
    await persistCatalogNodes()
    selectedNodeIds.value = []
    showTeacherToast?.('已发布 ' + ids.size + ' 个章节')
  } catch {
    catalogNodes.value.forEach((node) => {
      if (previousStatuses.has(node.id)) node.published = previousStatuses.get(node.id) ?? false
    })
    showTeacherToast?.('批量发布失败，请重试')
  } finally {
    catalogSaving.value = false
  }
}

const collectCascadeIds = (nodeIds: number[]) => {
  const ids = new Set(nodeIds)
  let changed = true
  while (changed) {
    changed = false
    catalogNodes.value.forEach((node) => {
      if (node.parentId && ids.has(node.parentId) && !ids.has(node.id)) {
        ids.add(node.id)
        changed = true
      }
    })
  }
  return ids
}

const handleBatchDelete = async () => {
  if (!selectedNodeIds.value.length || locked.value || hasBlocks.value) return
  const previousId = selectedNodeId.value
  const previousNodes = [...catalogNodes.value]
  const previousSelectedIds = [...selectedNodeIds.value]
  const deleteIds = collectCascadeIds(selectedNodeIds.value)
  if (currentNodes.value.some(row => deleteIds.has(row.id) && row.knowledgeNodeIds.length) ||
      [...courseResources.value, ...courseKnowledgeNodes.value].some(row => row.catalogNodeId && deleteIds.has(row.catalogNodeId))) {
    return showTeacherToast?.('请先移动或解除选中章节的资料、知识点关联')
  }
  const deletedSelected = selectedNode.value ? deleteIds.has(selectedNode.value.id) : false
  catalogNodes.value = catalogNodes.value.filter((node) => !deleteIds.has(node.id))
  selectedNodeIds.value = []
  if (deletedSelected) selectedNodeId.value = currentNodes.value[0]?.id ?? null
  catalogDeleting.value = true
  try {
    await persistCatalogNodes()
    showTeacherToast?.('已删除 ' + deleteIds.size + ' 个章节')
  } catch {
    catalogNodes.value = previousNodes
    selectedNodeIds.value = previousSelectedIds
    selectedNodeId.value = previousId
    showTeacherToast?.('目录节点删除失败，请重试')
  } finally {
    catalogDeleting.value = false
  }
}

const byVersion = computed(() => new Map(editionsList.value.map(record => [record.id, record])))
function audience(file: CourseResource) {
  if (!coverageReady.value) return '发布范围待核对'
  const edition = byVersion.value.get(file.id)
  if (isDraft(edition)) return '草稿'
  return scopeLabel(readScope(edition, file.classId), teachingClasses.value)
}
const activeRoom = computed(() => teachingClasses.value.find(c => c.status === 'OPEN' && String(c.id) === route.query?.classId))
const graphTarget = computed(() => isPython(courseName.value)
  ? { courseId: courseId.value, classId: activeRoom.value?.id }
  : { courseId: courseId.value, lessonClass: activeRoom.value?.id })
useTeachingContext(() => catalogReady.value ? {
  courseId: courseId.value, classId: activeRoom.value?.id, catalogNodeId: selectedNode.value?.id, python: isPython(courseName.value),
} : undefined)
</script>

<template>
  <div class="course-catalog-page teaching-page manage-view">
    <TeachingPageHeader title="课程目录" :ordinary="!isPython(courseName)" :class-id="activeRoom?.id" :course-id="courseId" :description="courseName + ' · 按章、节组织资料和知识点'" :error="loadError" :loading="loading" @retry="loadCatalogNodes">
      <template #trail><RouterLink :to="{ path: '/teacher/courses', query: { courseId, classId: activeRoom?.id } }"><el-icon><ArrowLeft /></el-icon>课程管理</RouterLink></template>
      <template v-if="catalogReady">
        <RouterLink class="route-link" :to="'/teacher/courses/' + courseId + '/classes'">教学班管理</RouterLink>
        <el-button :icon="Upload" :disabled="locked" @click="openOutlineImportDialog">从大纲导入</el-button>
        <el-button type="primary" :icon="Plus" :disabled="locked" @click="openCreateNodeDialog()">新增章节</el-button>
      </template>
    </TeachingPageHeader>
    <el-skeleton v-if="loading" :rows="7" animated />
    <section v-else-if="catalogReady && !currentNodes.length" class="surface empty-state">
      <el-icon><FolderOpened /></el-icon>
      <h2>从第一章开始</h2>
      <p>先建一章，再逐节关联知识点和教学资源。也可从已有课程大纲生成目录，核对后再追加。</p>
      <el-button type="primary" :icon="Plus" @click="openCreateNodeDialog()">添加第一章</el-button>
    </section>
    <template v-else-if="catalogReady">
      <div class="surface progress-row">
        <h2>{{ rootNodes.length }} 章 · {{ currentNodes.length - rootNodes.length }} 节</h2>
        <progress :max="currentNodes.length" :value="publishedCount" aria-label="已发布的章和节"></progress>
        <span aria-live="polite">已发布 {{ publishedCount }} / {{ currentNodes.length }}</span>
        <RouterLink class="quiet-link" :to="{ path: '/teacher/compare', query: { courseId, catalogNodeId: selectedNode?.id, classId: route.query?.classId } }">班级对照</RouterLink>
        <RouterLink class="quiet-link" :to="{path:'/teacher/knowledge-graph', query:graphTarget}">知识图谱</RouterLink>
      </div>
      <div v-if="selectedNodeIds.length" class="selection-bar">
        <span aria-live="polite">已选 {{ selectedNodeIds.length }} 项（含勾选的下级）</span>
        <div class="button-row">
          <el-button type="primary" link :disabled="locked" @click="selectedNodeIds = []">清空选择</el-button>
          <el-button type="primary" :icon="CircleCheck" :disabled="locked" @click="handleBatchPublish">批量发布</el-button>
          <el-button type="danger" plain :icon="Delete" :disabled="locked || hasBlocks"
            :title="hasBlocks ? '请先重新加载关联数据' : ''"
            @click="confirmDanger('将删除勾选的 ' + selectedNodeIds.length + ' 个章节。删除后无法恢复。', handleBatchDelete, '删除章节')">
            批量删除
          </el-button>
        </div>
      </div>
      <div v-if="!selectedNode" class="inline-notice" role="status">原章节已变更，请从章节列表中重新选择。</div>
      <div class="catalog-grid">
        <section ref="chapterTree" tabindex="-1" class="surface toc">
          <div class="panel-heading"><h2>章节</h2><span class="subtext">勾选后可批量操作</span></div>
          <div class="lookup">
            <el-input v-model="search" clearable :prefix-icon="Search" aria-label="搜索章节" placeholder="输入章节名或编号" />
          </div>
          <div class="tree">
            <div v-if="!visibleGroups.length" class="empty-state">
              <p>没有匹配的章节</p>
              <el-button link type="primary" @click="search = ''">清除搜索</el-button>
            </div>
            <section v-for="group in visibleGroups" :key="group.chapter.id">
              <div v-for="item in [group.chapter, ...group.lessons]" :key="item.id" class="item"
                :class="{ active: selectedNode?.id === item.id, lesson: item.parentId != null }">
                <el-checkbox :model-value="isNodeSelected(item.id)" :aria-label="'勾选 ' + item.title"
                  :disabled="locked" :indeterminate="!isNodeSelected(item.id) && childNodes(item.id).some(c => isNodeSelected(c.id))"
                  @change="handleNodeSelectionChange(item.id, $event)" />
                <button type="button" :aria-current="selectedNode?.id === item.id" @click="selectNode(item)">
                  <el-icon><Document v-if="item.parentId != null" /><FolderOpened v-else /></el-icon>
                  <span>{{ item.title }}</span>
                  <small :class="{ published: item.published }">{{ item.published ? '已发布' : '草稿' }}</small>
                </button>
              </div>
            </section>
          </div>
        </section>
        <section v-if="selectedDetail" ref="chapterPanel" tabindex="-1" class="surface chapter-detail" aria-label="所选章节详情">
          <button class="back-tree" @click="jumpTo(chapterTree)"><el-icon><ArrowLeft /></el-icon>返回章节列表</button>
          <div class="subtext">
            {{ selectedDetail.nodeType === '章' ? '章及下属小节' : '小节' }} · 编号 {{ selectedDetail.code || '未设置' }}
          </div>
          <div v-if="isEditingDetail" class="title-editor">
            <el-input v-model="editableTitle" aria-label="修改章节标题" @keyup.enter="saveInlineEdit" @keyup.esc="cancelInlineEdit" />
            <el-button type="primary" :loading="catalogSaving" :disabled="!editableTitle.trim()" @click="saveInlineEdit">保存</el-button>
            <el-button :disabled="locked" @click="cancelInlineEdit">取消</el-button>
          </div>
          <h2 v-else>{{ selectedDetail.title }}</h2>
          <div class="button-row" v-if="!isEditingDetail">
            <el-button :type="selectedDetail.published ? 'default' : 'primary'" :disabled="locked" @click="toggleSelectedPublishStatus">
              {{ selectedDetail.published ? '撤销发布' : selectedDetail.nodeType === '章' ? '发布整章' : '发布本节' }}
            </el-button>
            <el-button :icon="Edit" :disabled="locked" @click="startInlineEdit">修改标题</el-button>
            <el-button v-if="selectedDetail.nodeType === '章'" :icon="Plus" :disabled="locked"
              @click="openCreateNodeDialog(selectedDetail.id)">添加小节</el-button>
          </div>
          <div v-if="selectedDetail.subtree.length > 1" class="coverage">
            <span>整章发布进度 · {{ selectedDetail.publishedCount }} / {{ selectedDetail.subtree.length }}</span>
            <div class="marks" aria-hidden="true">
              <span v-for="item in selectedDetail.subtree" :key="item.id" :class="{ done: item.published }" :title="item.title"></span>
            </div>
          </div>
          <section class="detail-block">
            <div class="panel-heading">
              <h3>知识点 <span v-if="knowledgeReady">{{ selectedDetail.pointLinks.length }}</span></h3>
              <el-button v-if="!isAddingKnowledgePoint" :icon="Plus" type="primary" link
                :disabled="locked || graphVersion == null" @click="showKnowledgePointInput">关联知识点</el-button>
            </div>
            <div v-if="isAddingKnowledgePoint" class="title-editor">
              <el-select v-model="newKnowledgePoint" filterable allow-create default-first-option aria-label="选择知识点"
                placeholder="选择已有知识点或输入新名称">
                <el-option v-for="node in knowledgeCandidateOptions" :key="node.id" :label="node.name + ' · #' + node.id + ' · ' + node.chapter" :value="node.id" />
              </el-select>
              <el-button type="primary" :loading="catalogSaving" :disabled="!String(newKnowledgePoint).trim()" @click="addKnowledgePoint">
                {{ typeof newKnowledgePoint === 'string' && newKnowledgePoint && !courseKnowledgeNodes.some(n => n.nodeName === String(newKnowledgePoint).trim()) ? '新建并关联' : '关联' }}
              </el-button>
              <el-button :disabled="locked" @click="isAddingKnowledgePoint = false; newKnowledgePoint = ''">取消</el-button>
            </div>
            <p v-if="!knowledgeReady" class="subtext">知识点暂时不可用，请重新加载。</p>
            <p v-else-if="!selectedDetail.pointLinks.length" class="subtext">可选择已有知识点，或输入名称在全课图谱中新建并关联。</p>
            <div v-else class="chips">
              <span v-for="point in selectedDetail.pointLinks" :key="point.id">
                <RouterLink :to="{ path: '/teacher/knowledge-graph', query: { ...graphTarget, nodeId: point.id, v: graphVersion } }">
                  {{ point.nodeName }}{{ selectedDetail.direct.some(p => p.id === point.id) ? '' : ' · 子节' }}
                </RouterLink>
                <button v-if="graphVersion != null && selectedDetail.direct.some(p => p.id === point.id)"
                  :disabled="locked" type="button" :aria-label="'解除本章节与' + point.nodeName + '的关联'" title="仅解除本章节关联"
                  @click="confirmDanger('仅解除当前章节与「' + point.nodeName + '」的关联，知识图谱保留该点。', () => removeKnowledgePoint(point), '解除章节关联')">×</button>
              </span>
            </div>
            <div v-if="selectedDetail.candidates.length" class="candidate-line">
              <span>待核对的名称</span>
              <el-button v-for="name in selectedDetail.candidates" :key="name" text type="primary" :disabled="locked || graphVersion == null"
                @click="isAddingKnowledgePoint = true; newKnowledgePoint = name">{{ name }}</el-button>
            </div>
            <p v-if="selectedDetail.subtree.length > 1" class="subtext">包含下属小节的知识点。解除关联时请选中对应章节。</p>
          </section>
          <section class="detail-block">
            <div class="panel-heading">
              <h3>教学资源 <span v-if="resourcesReady">{{ selectedDetail.resources.length }}</span></h3>
              <RouterLink :to="{ path: '/teacher/resources', query: { courseId, classId: activeRoom?.id } }">管理资源</RouterLink>
            </div>
            <p v-if="!resourcesReady" class="subtext">资源读取不完整，请重新加载后核对。</p>
            <p v-else-if="!selectedDetail.resources.length" class="subtext">在教学资源中上传或编辑资料，选择本章节即可关联。</p>
            <RouterLink v-for="file in selectedDetail.resourceLinks" :key="file.id" class="material"
              :to="{ path: '/teacher/resources', query: { resourceId: file.id } }">
              <el-icon><Document /></el-icon><span>{{ resourceLabel(file) }}</span> <small>{{ audience(file) }}</small>
            </RouterLink>
            <div v-for="name in selectedDetail.legacyNames"
              :key="name" class="subtext">{{ name }} · 旧目录记录</div>
          </section>
          <section class="detail-block" v-if="selectedDetail.pointLinks.length">
            <h3>各班有哪些课后资料？</h3>
            <p v-if="!coverageReady" class="coverage-note">未能完整加载班级与资料可见范围，请刷新后再核对。</p>
            <p v-else class="coverage-note">统计各班已关联的资料，含其他章节中的同一知识点。未关联时，学生仍可能通过其他途径学习。</p>
            <div v-for="group in coverage" :key="group.id" class="material-group">
              <div class="group-head"><strong>{{ group.className }} · #{{ group.id }}</strong>
                <span>{{ openClasses.has(group.id) ? '' : '已归档 · ' }}{{ group.rows.length - group.missing.length }} / {{ group.rows.length }} 个知识点有资料</span>
              </div>
              <p v-if="group.unknown" class="coverage-note">{{ group.unknown }} 份旧资料的关联无法读取，请先核对。</p>
              <div v-for="row in group.rows" :key="row.point.id" class="material-row">
                <span>{{ row.point.nodeName }}</span>
                <div>
                  <router-link v-for="file in row.files" :key="file.id"
                    :to="{ path: '/teacher/resources', query: { resourceId: file.id } }">{{ file.resourceTitle }}</router-link>
                  <el-button v-if="!row.files.length && !group.unknown && openClasses.has(group.id) && reusableFiles(courseResources, group.id, row.point.id, editionsList).length"
                    link type="primary" @click="reuseTarget = { id: group.id, className: group.className, point: row.point }">复用其他班资料</el-button>
                  <el-button v-if="!row.files.length && !group.unknown && openClasses.has(group.id)" link type="primary"
                    @click="offerMaterial(group.id, row.point.id)">补充资料</el-button>
                </div>
              </div>
            </div>
          </section>
          <section class="detail-block" v-if="selectedDetail.stats.learners">
            <h3>本节点学习记录</h3>
            <p>学习人数 {{ selectedDetail.stats.learners }} · 完成率 {{ selectedDetail.stats.completionRate }}% · 平均 {{ selectedDetail.stats.avgDuration }}</p>
            <p class="subtext">{{ selectedDetail.stats.videoHeat }}</p>
          </section>
        </section>
      </div>
    </template>
    <el-dialog :model-value="!!reuseTarget" title="复用其他班资料" width="min(540px,94vw)"
      :show-close="!copyPending" :close-on-click-modal="!copyPending" :close-on-press-escape="!copyPending"
      @close="reuseTarget = null">
      <template v-if="reuseTarget">
        <strong>{{ reuseTarget.className }} · {{ reuseTarget.point.nodeName }}</strong>
        <p class="coverage-note">沿用同一份文件及其目录、知识点和下载设置。两班各自管理资料，观看记录分开统计。请先确认内容适合本班。</p>
        <div v-for="file in reuseOptions" :key="file.id" class="material-group">
          <div class="group-head"><strong>{{ file.resourceTitle }}</strong><span>{{ file.className }}</span></div>
          <p class="coverage-note">{{ pointNames(file) }}</p>
          <div class="group-head">
            <router-link :to="{ path: '/teacher/resources', query: { resourceId: file.id } }">查看来源资料</router-link>
            <el-button type="primary" :loading="copyPending" @click="confirmReuse(file)">确认加入{{ reuseTarget.className }}</el-button>
          </div>
        </div>
      </template>
    </el-dialog>

    <el-dialog v-model="outlineImportDialogVisible" title="从大纲导入" :show-close="!outlineImporting" :close-on-click-modal="!outlineImporting" :close-on-press-escape="!outlineImporting" width="min(560px,94vw)" class="catalog-form-dialog">
      <div class="catalog-import-panel upload-panel">
        <strong>上传课程大纲文件</strong>
        <p>生成时将正文发送给已配置的模型，请先移除个人信息。核对后再追加到目录。</p>
        <el-upload
          v-model:file-list="outlineFileList"
          drag
          :auto-upload="false"
          :limit="1"
          accept=".pptx,.docx,.pdf,.txt,.md"
          :disabled="outlineImporting"
          :on-remove="() => { selectedOutlineFile = null; selectedOutlineFileName = '' }"
          :on-change="handleOutlineFileChange"
        >
          <el-icon class="upload-icon"><Upload /></el-icon>
          <div class="el-upload__text">拖拽文件到此处，或点击选择文件</div>
          <template #tip>
            <div class="el-upload__tip">支持 PPTX、DOCX、文字版 PDF、UTF-8 TXT 和 MD。限 20 MB，正文含标记最多 24,000 字符。</div>
          </template>
        </el-upload>
      </div>
      <template #footer>
        <el-button :disabled="outlineImporting" @click="outlineImportDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="outlineImporting" :disabled="!selectedOutlineFile" @click="confirmOutlineImport">生成预览</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="nodeDialogVisible"
      title="新增章节" :close-on-click-modal="false" :show-close="!catalogSaving" :close-on-press-escape="!catalogSaving"
      width="620px"
      class="catalog-form-dialog"
    >
      <el-form class="catalog-form" label-position="top" @submit.prevent="saveNode">
        <el-form-item label="章节名称" required>
          <el-input v-model="nodeForm.title" placeholder="请输入标题，系统会自动添加编号" />
        </el-form-item>
        <div class="field-grid">
          <el-form-item label="章节类型" required>
            <el-select v-model="nodeForm.nodeType" placeholder="请选择节点类型">
              <el-option label="章" value="章" />
              <el-option label="节" value="节" :disabled="!chapterOptions.length" />
            </el-select>
          </el-form-item>
          <el-form-item label="父级章节">
            <el-select v-model="nodeForm.parentId" clearable :disabled="nodeForm.nodeType === '章'" placeholder="请选择父级章节">
              <el-option v-for="chapter in chapterOptions" :key="chapter.id" :label="chapter.title" :value="chapter.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="目录编号">
            <el-input :model-value="generatedNodeCode" disabled placeholder="选择父级章节后自动生成" />
          </el-form-item>
          <el-form-item label="发布状态">
            <el-switch v-model="nodeForm.published" active-text="已发布" inactive-text="未发布" />
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="nodeDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="catalogSaving" :disabled="!nodeForm.title.trim() || (nodeForm.nodeType === '节' && !nodeForm.parentId)" @click="saveNode">添加章节</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.coverage-note, .candidate-line { margin: 8px 0; font-size: 13px; color: var(--muted); line-height: 1.65; }
.material-group { border-top: 1px solid var(--line); margin-top: 12px; padding-top: 14px; }
.group-head, .material-row { display: flex; flex-wrap: wrap; align-items: baseline; justify-content: space-between; gap: 8px; font-size: 14px; }
.group-head span { color: var(--muted); font-size: 13px; }
.material-row { margin-top: 10px; line-height: 1.6; overflow-wrap: anywhere; }
.material-row div { display: flex; flex-wrap: wrap; gap: 12px; }
.material-row a, .knowledge-list a { color: var(--blue); text-decoration: none; }
.material-row a:hover, .knowledge-list a:hover { text-decoration: underline; }
.progress-row,.title-editor,.item,.item button,.marks,.material,.chips,.chips > span { display:flex;align-items:center;gap:10px }
.progress-row { padding:16px 20px;margin-bottom:16px;flex-wrap:wrap;gap:12px 18px }
.progress-row progress { height:10px;flex:1;min-width:65px;max-width:390px;accent-color:var(--blue) }
.progress-row a { margin-left:auto }
.selection-bar { margin-bottom:12px;border-radius:12px }
.catalog-grid { display:grid;grid-template-columns:minmax(302px,.85fr) minmax(0,1.25fr);gap:16px;align-items:start }
.lookup { padding:0 18px 12px }
.tree { max-height:min(68vh,880px);overflow:auto;padding:0 12px 16px }
.tree section + section { border-top:1px solid #dce7fc;padding-top:6px;margin-top:6px }
.item { border-radius:8px;padding-left:10px;gap:6px }
.item .el-checkbox { margin:0 }
.item button { width:100%;background:none;border:none;text-align:left;min-height:44px;color:var(--ink);font:inherit;font-weight:600;line-height:1.55;padding:8px;overflow-wrap:anywhere }
.item button span { flex:1;min-width:0 }
.item button .el-icon { color:var(--blue);font-size:16px }
.item small { font-size:12px;font-weight:500;color:#79511d }
.item small.published { color:var(--blue) }
.item.lesson { margin-left:18px }
.item.lesson button { color:#394968;font-weight:400 }
.item:hover { background:var(--wash) }
.item.active { background:var(--soft);box-shadow:inset 3px 0 var(--blue) }
.item.active button { color:var(--blue-dark);font-weight:600 }
.chapter-detail { padding:clamp(16px,2vw,25px);overflow-wrap:anywhere }
.chapter-detail h2 { font-size:21px;margin:6px 0 16px }
.title-editor { margin:10px 0;flex-wrap:wrap }
.title-editor :is(.el-input,.el-select) { flex:1 1 160px }
.coverage { margin-top:18px;color:var(--muted);font-size:13px }
.marks { gap:4px;margin-top:7px }
.marks span { height:6px;border-radius:5px;flex:1;background:#dce7fc }
.marks span.done { background:var(--blue) }
.detail-block { margin-top:18px;padding-top:16px;border-top:1px solid #dce7fc }
.detail-block .panel-heading { padding:0 0 8px }
.detail-block h3 span { color:var(--blue);margin-left:3px }
.material { margin-top:4px;padding:7px 0;overflow-wrap:anywhere }
.chips { flex-wrap:wrap;gap:8px }
.chips > span { border-radius:7px;background:var(--soft);color:var(--blue-dark);gap:5px;min-height:32px;padding:2px 10px;max-width:100%;box-sizing:border-box }
.chips button { border:none;background:none;font-size:18px;color:var(--blue);min-width:24px;line-height:26px }
.chips button:hover { background:#fcebeb;color:#a13933;border-radius:6px }
.chips + p { margin-top:10px }
.catalog-import-panel p { margin:8px 0 14px }
@container management (max-width:840px) {
  .catalog-grid { grid-template-columns:minmax(0,1fr) }
  .tree { max-height:270px }
}
@container management (max-width:380px) {
  .item.lesson { margin-left:4px }
  .item button { gap:6px;padding-inline:4px }
  .item button .el-icon { display:none }
  .tree { padding-inline:6px }
  .progress-row { padding:12px }
  .progress-row progress { order:3;flex-basis:100% }
}
.back-tree { display: none; }
.chapter-detail, .toc { scroll-margin-top: 12px; }
.material { justify-content: flex-start; border-radius: 6px; padding-inline: 6px; }
.material:hover { background: var(--wash); }
.material small { color: var(--muted); font-size: 12px; margin-left: auto; text-align: right; max-width: 46%; }
.material span { flex: 1; }
.progress-row progress { appearance: none; height: 6px; border: 0; background: var(--soft); border-radius: 10px; overflow: hidden; }
.progress-row progress::-webkit-progress-bar { background: var(--soft); }
.progress-row progress::-webkit-progress-value { background: var(--blue); border-radius: 10px; }
.item, .material, .item button { transition: color .13s, background-color .13s; }
@container management (max-width: 840px) {
  .back-tree { display: inline-flex; align-items: center; gap: 6px; margin-bottom: 12px; background: none; color: var(--blue); border: 0; padding: 5px 0; }
  .progress-row { flex-wrap: wrap; gap: 12px; justify-content: flex-start; }
  .progress-row h2 { margin-right: auto; }
}
</style>
