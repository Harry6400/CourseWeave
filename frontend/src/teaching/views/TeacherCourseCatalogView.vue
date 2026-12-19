<script setup lang="ts">
import { computed, inject, watch, reactive, ref } from 'vue'
import { COURSE_NAME } from '../course'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox, type UploadFile, type UploadUserFile } from 'element-plus'
import {
  Delete,
  Document,
  Edit,
  FolderOpened,
  Plus,
  Refresh,
  Upload,
} from '@element-plus/icons-vue'
import { generateCourseCatalogDraft, type AiCourseCatalogDraft } from '../api/courses'
import { getKnowledgeGraph, createKnowledgeNode, updateKnowledgeNode, type KnowledgeNodeRecord } from '../api/knowledge'
import { getClassDetail, updateClass, getAllClasses, type TeachingClass } from '../api/classes'
import { linkedIds, materialCoverage, reusableFiles } from '../materialCoverage'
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

}

const route = useRoute()
const router = useRouter()
const showTeacherToast = inject<(message: string) => void>('showTeacherToast')

const catalogNodes = ref<CatalogNode[]>([])

const courseId = computed(() => Number(route.params.courseId || 0))
const courseName = ref(COURSE_NAME)
const currentNodes = computed(() => catalogNodes.value.filter((node) => node.courseId === courseId.value))
const courseResources = ref<CourseResource[]>([])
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
const newKnowledgePoint = ref<string | number>('')
const teachingClasses = ref<TeachingClass[]>([])
const catalogLoaded = ref(false)
const loadingError = ref('')
let loadSequence = 0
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
  return {
    ...node,
    id: Number(node.id),
    parentId: node.parentId == null ? null : Number(node.parentId),
    courseId: courseId.value,
    title: String(node.title || '未命名节点'),
    nodeType: node.nodeType === '节' ? '节' : '章',
    code: String(node.code || ''),
    published: Boolean(node.published),
    resources: Array.isArray(node.resources) ? node.resources.map(String) : [],
    knowledgeNodeIds: Array.isArray(node.knowledgeNodeIds) ? [...new Set(node.knowledgeNodeIds.map(Number))] : [],
    knowledgePoints: Array.isArray(node.knowledgePoints) ? node.knowledgePoints.map(String) : [],
  }
}

const loadCatalogNodes = async () => {
  const sequence = ++loadSequence
  const id = courseId.value
  loadingError.value = ''
  catalogLoaded.value = false
  selectedNodeIds.value = []
  isEditingDetail.value = false
  isAddingKnowledgePoint.value = false
  try {
    const [detail, files, graph, classes] = await Promise.all([
      getClassDetail(id), getAllResources({ courseId: id }), getKnowledgeGraph(id), getAllClasses(),
    ])
    if (sequence !== loadSequence) return
    const info = parseCourseInfo(detail.data.courseInfoJson, detail.data.courseInfo)
    if ((detail.data.courseId ?? id) !== id) throw new Error('请从课程管理进入对应课程目录')
    courseName.value = String(info.courseName || COURSE_NAME)
    teachingClasses.value = classes.filter(item => (item.courseId ?? item.id) === id)
    courseResources.value = files
    courseKnowledgeNodes.value = graph.data.nodes.filter(node => node.status === 'CONFIRMED')
    const storedNodes = Array.isArray(info.catalogNodes)
      ? (info.catalogNodes as Partial<CatalogNode>[]).map(normalizeCatalogNode).filter((node) => Number.isFinite(node.id))
      : []

    catalogNodes.value = storedNodes
    catalogLoaded.value = true
    selectedNodeId.value = currentNodes.value.find((node) => node.id === selectedNodeId.value)?.id ?? currentNodes.value[0]?.id ?? null
  } catch (error) {
    if (sequence === loadSequence) loadingError.value = error instanceof Error ? error.message : '课程目录加载失败，请刷新重试'
  }
}

const persistCatalogNodes = () => updateClass(courseId.value, {
  catalogNodes: currentNodes.value.map((node) => ({ ...node })) as unknown as Record<string, unknown>[],
})



const selectedNode = computed(() => {
  const fallback = currentNodes.value[0] ?? null
  if (!selectedNodeId.value) return fallback
  return currentNodes.value.find((node) => node.id === selectedNodeId.value) ?? fallback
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

const selectNode = (node: CatalogNode) => {
  selectedNodeId.value = node.id
  isEditingDetail.value = false
  newKnowledgePoint.value = ''
  isAddingKnowledgePoint.value = false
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
  selectedNodeIds.value = checked
    ? Array.from(new Set([...selectedNodeIds.value, ...ids]))
    : selectedNodeIds.value.filter((id) => !ids.includes(id))
}

const handleNodeSelectionChange = (nodeId: number, checked: string | number | boolean) => {
  toggleNodeSelection(nodeId, Boolean(checked))
}

const nextNodeId = () => Math.max(0, ...catalogNodes.value.map((node) => node.id)) + 1

const uniqueList = (items: string[]) => Array.from(new Set(items.map((item) => item.trim()).filter(Boolean)))

const resourceLabel = (resource: CourseResource) => resource.resourceTitle || resource.fileName || `资源 #${resource.id}`
const nodeIdSet = (nodes: CatalogNode[]) => new Set(nodes.map((node) => node.id))

const directPoints = (chapter: CatalogNode) => courseKnowledgeNodes.value.filter(node =>
  node.catalogNodeId === chapter.id || chapter.knowledgeNodeIds.includes(node.id))
const visibleCandidates = (chapter: CatalogNode) => chapter.knowledgePoints.filter(name =>
  !directPoints(chapter).some(point => point.nodeName === name))
const openClasses = computed(() => new Set(teachingClasses.value.filter(cls => cls.status === 'OPEN').map(cls => cls.id)))
const coverage = computed(() => selectedNode.value ? materialCoverage(
  teachingClasses.value, selectedDetail.value?.points ?? [], courseResources.value,
) : [])

const selectedDetail = computed(() => {
  if (!selectedNode.value) return null
  const nodes = selectedNode.value.nodeType === '章'
    ? [selectedNode.value, ...descendantNodes(selectedNode.value.id)]
    : [selectedNode.value]
  const ids = nodeIdSet(nodes)
  const linkedResources = courseResources.value
    .filter((resource) => resource.catalogNodeId != null && ids.has(Number(resource.catalogNodeId)))
    .map(resourceLabel)
  const points = Array.from(new Map(nodes.flatMap(directPoints).map(point => [point.id, point])).values())
  return {
    ...selectedNode.value,
    published: nodes.every((node) => node.published),
    resources: uniqueList([...nodes.flatMap((node) => node.resources), ...linkedResources]),
    points,
    direct: directPoints(selectedNode.value),
    candidates: visibleCandidates(selectedNode.value),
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

const openCreateNodeDialog = () => {
  resetNodeForm()
  nodeDialogVisible.value = true
}

const saveNode = async () => {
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
  }
  catalogNodes.value.push(newNode)
  selectedNodeId.value = newNode.id
  catalogSaving.value = true
  try {
    await persistCatalogNodes()
    nodeDialogVisible.value = false
    showTeacherToast?.('章节节点已新增')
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
  isAddingKnowledgePoint.value = false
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
  if (!target || catalogSaving.value) return
  const value = newKnowledgePoint.value
  if (!String(value).trim()) return
  const existing = typeof value === 'number'
    ? courseKnowledgeNodes.value.find(point => point.id === value)
    : courseKnowledgeNodes.value.find(point => point.nodeName === value.trim())
  if (typeof value === 'number' && !existing) return
  catalogSaving.value = true
  const before = [...target.knowledgeNodeIds]
  const candidates = [...target.knowledgePoints]
  try {
    if (existing) {
      if (existing.catalogNodeId !== target.id && !before.includes(existing.id)) target.knowledgeNodeIds.push(existing.id)
      target.knowledgePoints = candidates.filter(name => name !== existing.nodeName)
      await persistCatalogNodes()
    } else {
      const { data } = await createKnowledgeNode({
        courseId: courseId.value, catalogNodeId: target.id,
        nodeName: String(value).trim(), difficulty: '基础', level: 1,
      })
      courseKnowledgeNodes.value.push(data)
    }
    newKnowledgePoint.value = ''
    isAddingKnowledgePoint.value = false
    showTeacherToast?.(existing ? '已关联已有知识点' : '已新建知识点并关联本节')
  } catch (error) {
    target.knowledgeNodeIds = before
    target.knowledgePoints = candidates
    showTeacherToast?.(error instanceof Error ? error.message : '关联失败，请刷新后重试')
  } finally { catalogSaving.value = false }
}

async function removeKnowledgePoint(point: KnowledgeNodeRecord) {
  const target = selectedNode.value
  if (!target || catalogSaving.value) return
  const before = [...target.knowledgeNodeIds]
  const candidates = [...target.knowledgePoints]
  catalogSaving.value = true
  try {
    if (before.includes(point.id) || candidates.includes(point.nodeName)) {
      target.knowledgeNodeIds = before.filter(id => id !== point.id)
      target.knowledgePoints = candidates.filter(name => name !== point.nodeName)
      await persistCatalogNodes()
    }
    if (point.catalogNodeId === target.id) {
      await updateKnowledgeNode(point.id, { catalogNodeId: 0 })
      point.catalogNodeId = null
    }
    showTeacherToast?.('已解除本节关联，保留图谱和其他章节')
  } catch {
    await loadCatalogNodes()
    showTeacherToast?.('未能完成解除操作，请核对重新加载的关联')
  } finally { catalogSaving.value = false }
}

const reuseTarget = ref<{ id: number; className: string; point: { id: number; nodeName: string } } | null>(null)
const copyPending = ref(false)
const reuseOptions = computed(() => reuseTarget.value
  ? reusableFiles(courseResources.value, reuseTarget.value.id, reuseTarget.value.point.id) : [])
function pointNames(file: CourseResource) {
  return linkedIds(file.knowledgeNodeIdsJson)?.map(id =>
    courseKnowledgeNodes.value.find(point => point.id === id)?.nodeName ?? '待核对').join('、')
}
async function confirmReuse(file: CourseResource) {
  const target = reuseTarget.value
  if (!target || copyPending.value) return
  copyPending.value = true
  try {
    const result = await reuseResource(file, target.id, target.point.id)
    if (target.id === result.data.classId && teachingClasses.value.some(item => item.id === target.id)) {
      courseResources.value = [result.data, ...courseResources.value]
      showTeacherToast?.('资料已加入' + target.className)
    }
    reuseTarget.value = null
  } catch {
    reuseTarget.value = null
    await loadCatalogNodes()
    showTeacherToast?.('未复用，请核对最新资料和目标班级')
  } finally { copyPending.value = false }
}

function offerMaterial(classId: number, nodeId: number) {
  if (!selectedNode.value) return
  const chapter = [selectedNode.value, ...descendantNodes(selectedNode.value.id)]
    .find(item => directPoints(item).some(point => point.id === nodeId))
  void router.push({ name: 'teacher-resources', query: {
    action: 'upload', courseId: courseId.value, classId, catalogNodeId: chapter?.id, nodeId,
  } })
}

const toggleSelectedPublishStatus = async () => {
  if (!selectedNode.value) return
  const nextStatus = !selectedDetail.value?.published
  const ids = new Set(cascadeNodeIds(selectedNode.value.id))
  const previousStatuses = new Map(currentNodes.value.map((node) => [node.id, node.published]))
  catalogNodes.value.forEach((node) => {
    if (ids.has(node.id)) node.published = nextStatus
  })
  catalogSaving.value = true
  try {
    await persistCatalogNodes()
    showTeacherToast?.(nextStatus ? '节点已发布' : '已撤销发布')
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
  }))
}

const confirmOutlineImport = async () => {
  if (!selectedOutlineFile.value || !selectedOutlineFileName.value) {
    showTeacherToast?.('请先选择大纲文件')
    return
  }

  const previousNodes = [...catalogNodes.value]
  outlineImporting.value = true
  try {
    const response = await generateCourseCatalogDraft(courseId.value, selectedOutlineFile.value)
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
    if (!approved) return
    catalogNodes.value.push(...importedNodes)
    selectedNodeId.value = importedNodes[0]?.id ?? null
    await persistCatalogNodes()
    outlineImportDialogVisible.value = false
    outlineFileList.value = []
    selectedOutlineFile.value = null
    selectedOutlineFileName.value = ''
    showTeacherToast?.(`已识别并导入 ${importedNodes.length} 个目录节点`)
  } catch (error: unknown) {
    catalogNodes.value = previousNodes
    const status = (error as { response?: { status?: number } })?.response?.status
    if (status === 404) {
      showTeacherToast?.('AI 目录识别接口未生效，请重启后端服务后重试')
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
  if (!selectedNodeIds.value.length) return
  const ids = collectCascadeIds(selectedNodeIds.value)
  const previousStatuses = new Map(currentNodes.value.map((node) => [node.id, node.published]))
  catalogNodes.value.forEach((node) => {
    if (ids.has(node.id)) node.published = true
  })
  catalogSaving.value = true
  try {
    await persistCatalogNodes()
    showTeacherToast?.(`已发布 ${ids.size} 个节点`)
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
  if (!selectedNodeIds.value.length) return
  const previousNodes = [...catalogNodes.value]
  const previousFocus = selectedNodeId.value
  const previousSelectedIds = [...selectedNodeIds.value]
  const deleteIds = collectCascadeIds(selectedNodeIds.value)
  const deletedSelected = selectedNode.value ? deleteIds.has(selectedNode.value.id) : false
  catalogNodes.value = catalogNodes.value.filter((node) => !deleteIds.has(node.id))
  selectedNodeIds.value = []
  if (deletedSelected) selectedNodeId.value = currentNodes.value[0]?.id ?? null
  catalogDeleting.value = true
  try {
    await persistCatalogNodes()
    showTeacherToast?.(`已删除 ${deleteIds.size} 个节点`)
  } catch {
    catalogNodes.value = previousNodes
    selectedNodeId.value = previousFocus
    selectedNodeIds.value = previousSelectedIds
    showTeacherToast?.('请先检查章节是否仍有关联资源或知识点')
  } finally {
    catalogDeleting.value = false
  }
}

const goBackCourses = () => {
  router.push({ name: 'teacher-courses' })
}

const goCourseHome = () => {
  router.push({ name: 'teacher-courses' })
}
watch(courseId, loadCatalogNodes, { immediate: true })
</script>

<template>
  <div v-if="loadingError" class="course-catalog-page"><el-result icon="warning" title="未能完整加载课程目录" :sub-title="loadingError"><template #extra><el-button @click="loadCatalogNodes">重新加载</el-button></template></el-result></div>
  <div v-else-if="!catalogLoaded" v-loading="true" style="height:16rem"></div>
  <div v-else class="course-catalog-page" v-loading="catalogSaving || catalogDeleting">
    <div class="page-heading">
      <button type="button" class="breadcrumb-link" @click="goBackCourses">课程管理</button>
      <span>/</span>
      <button type="button" class="breadcrumb-title" @click="goCourseHome">{{ courseName }}</button>
      <span>/</span>
      <h1 class="page-title">课程目录</h1>
    </div>

    <el-card class="catalog-toolbar-card" shadow="never">
      <div class="catalog-toolbar">
        <el-button type="primary" :icon="Upload" @click="openOutlineImportDialog">从大纲导入</el-button>
        <el-button :icon="Plus" @click="openCreateNodeDialog">新增章节</el-button>
        <el-button :icon="Refresh" :disabled="!selectedNodeIds.length || catalogSaving" :loading="catalogSaving" @click="handleBatchPublish">
          批量发布{{ selectedNodeIds.length ? ` (${selectedNodeIds.length})` : '' }}
        </el-button>
        <el-button
          plain
          type="danger"
          :icon="Delete"
          :disabled="!selectedNodeIds.length || catalogDeleting"
          :loading="catalogDeleting"
          @click="confirmDanger(
            `确认删除选中的 ${selectedNodeIds.length} 个目录节点吗？其子节点也会一起删除。`,
            handleBatchDelete,
            '批量删除目录节点',
          )"
        >
          批量删除{{ selectedNodeIds.length ? ` (${selectedNodeIds.length})` : '' }}
        </el-button>
      </div>
    </el-card>

    <div class="catalog-workspace">
      <el-card class="catalog-tree-card" shadow="never">
        <div class="panel-title-row">
          <h2>目录树</h2>
          <span>共 {{ currentNodes.length }} 个节点</span>
        </div>

        <div class="catalog-tree">
          <section v-for="chapter in rootNodes" :key="chapter.id" class="chapter-group">
            <button
              type="button"
              class="tree-node chapter-node"
              :class="{ active: selectedNode?.id === chapter.id }"
              @click="selectNode(chapter)"
            >
              <span class="node-main">
                <el-checkbox class="node-checkbox" :model-value="isNodeSelected(chapter.id)" @change="handleNodeSelectionChange(chapter.id, $event)" @click.stop />
                <el-icon><FolderOpened /></el-icon>
                <strong>{{ chapter.title }}</strong>
              </span>
              <span class="node-status" :class="chapter.published ? 'published' : 'draft'">
                {{ chapter.published ? '已发布' : '未发布' }}
              </span>
            </button>

            <div class="lesson-list">
              <button
                v-for="lesson in childNodes(chapter.id)"
                :key="lesson.id"
                type="button"
                class="tree-node lesson-node"
                :class="{ active: selectedNode?.id === lesson.id }"
                @click="selectNode(lesson)"
              >
                <span class="node-main">
                  <el-checkbox class="node-checkbox" :model-value="isNodeSelected(lesson.id)" @change="handleNodeSelectionChange(lesson.id, $event)" @click.stop />
                  <el-icon><Document /></el-icon>
                  <span>{{ lesson.title }}</span>
                </span>
                <span class="node-status" :class="lesson.published ? 'published' : 'draft'">
                  {{ lesson.published ? '已发布' : '未发布' }}
                </span>
              </button>
            </div>
          </section>
        </div>
      </el-card>

      <el-card class="catalog-detail-card" shadow="never">
        <template v-if="selectedDetail">
          <div class="detail-header">
            <div class="detail-title-area">
              <span class="detail-eyebrow">当前节点</span>
              <el-input v-if="isEditingDetail" v-model="editableTitle" class="detail-title-input" />
              <h2 v-else>{{ selectedDetail.title }}</h2>
            </div>
            <div class="detail-actions">
              <template v-if="isEditingDetail">
                <el-button @click="cancelInlineEdit">取消</el-button>
                <el-button type="primary" :loading="catalogSaving" @click="saveInlineEdit">保存</el-button>
              </template>
              <template v-else>
                <el-button :icon="Edit" @click="startInlineEdit">编辑节点</el-button>
                <el-button :type="selectedDetail.published ? 'warning' : 'primary'" :loading="catalogSaving" @click="toggleSelectedPublishStatus">
                  {{ selectedDetail.published ? '撤销发布' : '发布' }}
                </el-button>
              </template>
            </div>
          </div>
          <section class="detail-section">
            <h3>关联资源</h3>
            <div class="tag-list">
              <span v-for="item in selectedDetail.resources" :key="item">{{ item }}</span>
              <span v-if="!selectedDetail.resources.length" class="empty-tag">暂无关联资源</span>
            </div>
          </section>
          <section class="detail-section">
            <div class="section-title-row">
              <h3>关联知识点</h3>
              <el-button
                v-if="!isAddingKnowledgePoint"
                plain
                type="primary"
                size="small"
                :icon="Plus"
                @click="isAddingKnowledgePoint = true; newKnowledgePoint = ''"
              >
                添加
              </el-button>
            </div>
            <div class="knowledge-list">
              <el-tag v-for="point in selectedDetail.points" :key="point.id"
                :closable="isEditingDetail && selectedDetail.direct.some(item => item.id === point.id)"
                @close="removeKnowledgePoint(point)">
                <router-link :to="{ name: 'teacher-knowledge-graph', query: { courseId, nodeId: point.id } }">
                  {{ point.nodeName }}{{ selectedDetail.direct.some(item => item.id === point.id) ? '' : ' · 子节' }}
                </router-link>
              </el-tag>
              <span v-if="!selectedDetail.points.length" class="empty-tag">暂未确认知识点</span>
            </div>
            <div v-if="selectedDetail.candidates.length" class="candidate-line">
              <span>待核对的名称</span>
              <el-button v-for="name in selectedDetail.candidates" :key="name" text type="primary"
                @click="isAddingKnowledgePoint = true; newKnowledgePoint = name">{{ name }}</el-button>
            </div>
            <div v-if="isAddingKnowledgePoint" class="knowledge-add-row">
              <el-select v-model="newKnowledgePoint" filterable allow-create default-first-option
                placeholder="选择已有知识点或输入新名称">
                <el-option v-for="node in knowledgeCandidateOptions" :key="node.id"
                  :label="node.name + ' · #' + node.id" :value="node.id" />
              </el-select>
              <el-button type="primary" :loading="catalogSaving" @click="addKnowledgePoint">
                {{ typeof newKnowledgePoint === 'string' && newKnowledgePoint.trim() &&
                  !knowledgeCandidateOptions.some(n => n.name === String(newKnowledgePoint).trim()) ? '新建并关联' : '关联' }}
              </el-button>
              <el-button @click="isAddingKnowledgePoint = false; newKnowledgePoint = ''">取消</el-button>
            </div>
          </section>

          <section class="detail-section" v-if="selectedDetail.points.length">
            <h3>各班有哪些课后资料？</h3>
            <p class="coverage-note">统计各班已关联的资料，含其他章节中的同一知识点。未关联时，学生仍可能通过其他途径学习。</p>
            <div v-for="group in coverage" :key="group.id" class="material-group">
              <div class="group-head"><strong>{{ group.className }}</strong>
                <span>{{ openClasses.has(group.id) ? '' : '已归档 · ' }}{{ group.rows.length - group.missing.length }} / {{ group.rows.length }} 个知识点有资料</span>
              </div>
              <p v-if="group.unknown" class="coverage-note">{{ group.unknown }} 份旧资料的关联无法读取，请先核对。</p>
              <div v-for="row in group.rows" :key="row.point.id" class="material-row">
                <span>{{ row.point.nodeName }}</span>
                <div>
                  <router-link v-for="file in row.files" :key="file.id"
                    :to="{ name: 'teacher-resources', query: { resourceId: file.id } }">{{ file.resourceTitle }}</router-link>
                  <el-button v-if="!row.files.length && openClasses.has(group.id) && reusableFiles(courseResources, group.id, row.point.id).length"
                    link type="primary" @click="reuseTarget = { id: group.id, className: group.className, point: row.point }">复用其他班资料</el-button>
                  <el-button v-if="!row.files.length && openClasses.has(group.id)" link type="primary"
                    @click="offerMaterial(group.id, row.point.id)">补充资料</el-button>
                </div>
              </div>
            </div>
          </section>
        </template>

        <div v-else class="empty-detail">
          <el-icon><Document /></el-icon>
          <p>当前课程还没有目录节点</p>
        </div>
      </el-card>
    </div>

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
            <router-link :to="{ name: 'teacher-resources', query: { resourceId: file.id } }">查看来源资料</router-link>
            <el-button type="primary" :loading="copyPending" @click="confirmReuse(file)">确认加入{{ reuseTarget.className }}</el-button>
          </div>
        </div>
      </template>
    </el-dialog>

    <el-dialog v-model="outlineImportDialogVisible" title="从大纲导入" :show-close="!outlineImporting" :close-on-click-modal="!outlineImporting" :close-on-press-escape="!outlineImporting" width="min(560px,94vw)" class="catalog-form-dialog">
      <div class="catalog-import-panel">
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
        <el-button type="primary" :loading="outlineImporting" @click="confirmOutlineImport">生成预览</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="nodeDialogVisible"
      title="新增章节"
      width="620px"
      class="catalog-form-dialog"
    >
      <el-form class="catalog-form" label-width="86px">
        <el-form-item label="节点名称" required>
          <el-input v-model="nodeForm.title" placeholder="请输入节点名称" />
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="节点类型" required>
            <el-select v-model="nodeForm.nodeType" placeholder="请选择节点类型">
              <el-option label="章" value="章" />
              <el-option label="节" value="节" />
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
        <el-button type="primary" :loading="catalogSaving" @click="saveNode">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.coverage-note, .candidate-line { margin: 8px 0; font-size: 13px; color: #55657a; line-height: 1.65; }
.material-group { border-top: 1px solid #e4e9ef; margin-top: 12px; padding-top: 14px; }
.group-head, .material-row { display: flex; flex-wrap: wrap; align-items: baseline; justify-content: space-between; gap: 8px; font-size: 14px; }
.group-head span { color: #526474; font-size: 13px; }
.material-row { margin-top: 10px; line-height: 1.6; overflow-wrap: anywhere; }
.material-row div { display: flex; flex-wrap: wrap; gap: 12px; }
.material-row a, .knowledge-list a { color: #08756c; text-decoration: none; }
.material-row a:hover, .knowledge-list a:hover { text-decoration: underline; }

.course-catalog-page {
  min-height: calc(100vh - 56px);
  padding: 24px 28px 28px;
  background: #f2f6fb;
  box-sizing: border-box;
  color: #14213d;
}

.page-heading {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 20px;
  color: #64748b;
}

.page-title,
.breadcrumb-title,
.breadcrumb-link {
  margin: 0;
  border: 0;
  padding: 0;
  background: transparent;
  font-size: 24px;
  font-weight: 700;
  line-height: 1.2;
  letter-spacing: 0;
}

.page-title,
.breadcrumb-title {
  color: #14213d;
}

.breadcrumb-link {
  color: #2fb8aa;
  cursor: pointer;
}

.breadcrumb-title {
  cursor: pointer;
}

.catalog-toolbar-card,
.catalog-tree-card,
.catalog-detail-card {
  border: 1px solid #e9eef6;
  border-radius: 8px;
  box-shadow: 0 8px 24px rgba(36, 58, 95, 0.06);
}

.catalog-toolbar-card {
  margin-bottom: 22px;
}

.catalog-toolbar-card :deep(.el-card__body) {
  padding: 22px 24px;
}

.catalog-toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
}

.catalog-toolbar :deep(.el-button),
.detail-header :deep(.el-button) {
  height: 40px;
  border-radius: 5px;
  font-weight: 700;
}

.catalog-toolbar :deep(.el-button--primary),
.detail-header :deep(.el-button--primary) {
  --el-button-bg-color: #2fb8aa;
  --el-button-border-color: #2fb8aa;
  --el-button-hover-bg-color: #26a79a;
  --el-button-hover-border-color: #26a79a;
}

.catalog-workspace {
  display: grid;
  grid-template-columns: 420px minmax(0, 1fr);
  gap: 22px;
  align-items: stretch;
}

.catalog-tree-card,
.catalog-detail-card {
  height: 100%;
  overflow: hidden;
}

.catalog-tree-card :deep(.el-card__body),
.catalog-detail-card :deep(.el-card__body) {
  padding: 0;
}

.panel-title-row {
  height: 64px;
  padding: 0 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid #edf1f7;
}

.panel-title-row h2 {
  margin: 0;
  color: #14213d;
  font-size: 18px;
}

.panel-title-row span {
  color: #64748b;
  font-size: 14px;
}

.catalog-tree {
  padding: 18px 18px 22px;
}

.chapter-group + .chapter-group {
  margin-top: 14px;
}

.tree-node {
  width: 100%;
  min-height: 44px;
  border: 1px solid transparent;
  border-radius: 6px;
  padding: 0 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  background: transparent;
  color: #334155;
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.tree-node:hover,
.tree-node.active {
  border-color: #c7ece8;
  background: #f0fdfa;
}

.chapter-node {
  font-weight: 700;
}

.lesson-list {
  margin: 8px 0 0 22px;
  padding-left: 14px;
  border-left: 1px solid #e2e8f0;
}

.node-main {
  min-width: 0;
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.node-checkbox {
  flex: 0 0 auto;
  height: 18px;
  margin-right: 2px;
}

.node-checkbox :deep(.el-checkbox__label) {
  display: none;
}

.node-main strong,
.node-main span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.node-main .el-icon {
  flex: 0 0 auto;
  color: #2fb8aa;
}

.node-status {
  flex: 0 0 auto;
  padding: 3px 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
}

.node-status.published {
  color: #0f8f7f;
  background: #e7fbf7;
}

.node-status.draft {
  color: #8a6d1d;
  background: #fff7d6;
}

.detail-header {
  min-height: 86px;
  padding: 20px 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  border-bottom: 1px solid #edf1f7;
}

.detail-title-area {
  min-width: 0;
  flex: 1;
}

.detail-actions {
  flex: 0 0 auto;
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.detail-title-input {
  max-width: 520px;
  margin-top: 6px;
}

.detail-title-input :deep(.el-input__wrapper) {
  min-height: 40px;
  border-radius: 5px;
  box-shadow: 0 0 0 1px #dbe3ee inset;
}

.detail-eyebrow {
  color: #64748b;
  font-size: 13px;
  font-weight: 700;
}

.detail-header h2 {
  margin: 6px 0 0;
  color: #14213d;
  font-size: 22px;
  line-height: 1.25;
}

.detail-section {
  margin: 18px 24px;
  padding: 18px;
  border: 1px solid #e6edf3;
  border-radius: 8px;
  background: #ffffff;
}

.detail-section h3 {
  margin: 0 0 14px;
  color: #14213d;
  font-size: 16px;
}
.section-title-row {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 10px;
  margin-bottom: 14px;
}

.section-title-row h3 {
  margin: 0;
}

.section-title-row :deep(.el-button) {
  height: 28px;
  padding: 0 10px;
  border-radius: 5px;
}

.tag-list,
.knowledge-list {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.tag-list span,
.knowledge-list span {
  min-height: 30px;
  padding: 5px 10px;
  border: 1px solid #dbeafe;
  border-radius: 5px;
  background: #f8fbff;
  color: #475569;
  font-size: 13px;
  box-sizing: border-box;
}

.knowledge-list span {
  border-color: #c7ece8;
  background: #f0fdfa;
  color: #0f766e;
  font-weight: 700;
}

.knowledge-list :deep(.el-tag) {
  min-height: 30px;
  padding: 5px 10px;
  border-color: #c7ece8;
  border-radius: 5px;
  background: #f0fdfa;
  color: #0f766e;
  font-size: 13px;
  font-weight: 700;
}

.knowledge-add-row {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.knowledge-add-row :deep(.el-input) {
  width: 160px;
}

.empty-tag {
  color: #94a3b8 !important;
  background: #f8fafc !important;
  border-color: #e2e8f0 !important;
  font-weight: 500 !important;
}

.empty-detail {
  min-height: 420px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-direction: column;
  gap: 12px;
  color: #94a3b8;
}

.empty-detail .el-icon {
  font-size: 42px;
}

.catalog-import-panel {
  padding: 4px 0 2px;
}

.catalog-import-panel strong {
  display: block;
  margin-bottom: 8px;
  color: #14213d;
  font-size: 16px;
}

.catalog-import-panel p {
  margin: 0 0 16px;
  color: #64748b;
  font-size: 14px;
  line-height: 1.7;
}

.catalog-import-panel :deep(.el-upload-dragger) {
  border-radius: 8px;
  background: #f8fbff;
}

.upload-icon {
  margin-bottom: 8px;
  color: #2fb8aa;
  font-size: 32px;
}

.catalog-form :deep(.el-input__wrapper),
.catalog-form :deep(.el-textarea__inner),
.catalog-form :deep(.el-select__wrapper) {
  border-radius: 5px;
  box-shadow: 0 0 0 1px #dbe3ee inset;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  column-gap: 18px;
}

:global(.catalog-form-dialog .el-dialog) {
  border-radius: 8px;
}

:global(.catalog-form-dialog .el-dialog__header) {
  padding: 20px 24px 14px;
  margin-right: 0;
  border-bottom: 1px solid #edf1f7;
}

:global(.catalog-form-dialog .el-dialog__body) {
  padding: 20px 24px;
}

:global(.catalog-form-dialog .el-dialog__footer) {
  padding: 0 24px 20px;
}

:global(.catalog-form-dialog .el-button--primary) {
  --el-button-bg-color: #2fb8aa;
  --el-button-border-color: #2fb8aa;
  --el-button-hover-bg-color: #26a79a;
  --el-button-hover-border-color: #26a79a;
}
@media (max-width: 1180px) {
  .catalog-workspace {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 760px) {
  .course-catalog-page {
    padding: 18px;
  }

  .page-heading,
  .detail-header,
  .catalog-toolbar {
    align-items: flex-start;
    flex-direction: column;
  }


  .catalog-toolbar :deep(.el-button),
  .detail-header :deep(.el-button) {
    width: 100%;
    justify-content: center;
  }
}
</style>
