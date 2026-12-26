<script setup lang="ts">
import FindButton from '../navigation/FindButton.vue'
import { isPython } from '../course'
import { useTeachingContext } from '../navigation/context'
import { computed, inject, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { MagicStick, Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  createKnowledgeNode, deleteKnowledgeEdge, deleteKnowledgeNode,
  getKnowledgeGraph, getTeacherCourses, updateKnowledgeNode, type TeacherCourse,
} from '../api/knowledge'
import { getAllResources } from '../api/resources'
import { editions } from '../api/editions'
import { isDraft, readScope, scopeLabel } from '../flow/materialScope'
import GraphCanvas from '../components/GraphCanvas.vue'
import GraphImportDialog from '../components/GraphImportDialog.vue'
import GraphRelationDialog from '../components/GraphRelationDialog.vue'
import { graphModel, layoutKey, type GraphEdge } from '../graphModel'
import { confirmDanger, confirmPrimary } from '../../utils/confirm'
import { useUserStore } from '../../stores/user'
import { publishTeachingChange } from '../flow/changes'

const props = defineProps<{ preferred?: number }>()
const emit = defineEmits<{ back: [] }>()
const toast = inject<(message: string) => void>('showTeacherToast')
const route = useRoute()
const user = useUserStore()
const chart = ref<InstanceType<typeof GraphCanvas>>()
const courses = ref<TeacherCourse[]>([])
const courseId = ref<number>()
const course = computed(() => courses.value.find(c => c.id === courseId.value))
const layout = computed(() => layoutKey(user.state.user?.id, courseId.value ?? 0))
const version = ref(0)
const loading = ref(true)
const saving = ref(false)
const loadError = ref('')
const resourcesFailed = ref(false)
const emptyGraph = () => graphModel({ nodes: [], edges: [] }, [])
const graph = ref(emptyGraph())
const hasNodes = computed(() => !!graph.value.nodes.length)
const filtersExpanded = ref(false)
const selectedLevel = ref(0)
const keyword = ref('')
const applied = ref('')
const listView = ref(false)
const selectedId = ref('')
const detail = ref(false)
const detailTab = ref('relations')
const importOpen = ref(false)
const nodeOpen = ref(false)
const relationOpen = ref(false)
const editing = ref<GraphEdge>()
const formError = ref('')
const form = ref({ id: 0, name: '', code: '', parent: 0, difficulty: '基础', description: '' })

const levels = computed(() => [...new Set(graph.value.nodes.map(node => node.level))].sort((a, b) => a - b))
const visible = computed(() => {
  const query = applied.value.trim().toLowerCase()
  return graph.value.nodes.filter(node =>
    (!selectedLevel.value || node.level === selectedLevel.value)
    && (!query || [node.name, node.code, node.description].some(text => text.toLowerCase().includes(query))))
})
const visibleEdges = computed(() => {
  const ids = new Set(visible.value.map(n => n.id))
  return graph.value.edges.filter(edge => ids.has(edge.source) && ids.has(edge.target))
})
const resourceCount = computed(() => resourcesFailed.value ? '—'
  : new Set(visible.value.flatMap(node => node.resources.map(r => r.id))).size)
const nodeIndex = computed(() => new Map(graph.value.nodes.map(node => [node.id, node])))
const active = computed(() => nodeIndex.value.get(selectedId.value))
const relations = computed(() => graph.value.edges.filter(edge =>
  edge.source === selectedId.value || edge.target === selectedId.value))
const others = computed(() => graph.value.nodes.filter(n => n.rawId !== form.value.id))
const currentParent = computed(() => active.value?.parentId ?? 0)
const staleParent = computed(() => currentParent.value && !nodeIndex.value.has(String(currentParent.value)))

function resetFilters() {
  selectedLevel.value = 0
  keyword.value = ''
  applied.value = ''
}

function selectNode(id: string) {
  selectedId.value = id
  detailTab.value = 'relations'
  detail.value = true
}

function changeCourse() {
  detail.value = false
  selectedId.value = ''
  resetFilters()
  graph.value = emptyGraph()
  loadGraph()
}

let requestId = 0
async function loadGraph() {
  const id = courseId.value
  if (!id) return
  const ticket = ++requestId
  loading.value = true
  loadError.value = ''
  try {
    const [response, materials] = await Promise.all([
      getKnowledgeGraph(id),
      Promise.all([getAllResources({ courseId: id }), editions(id)]).catch(() => null),
    ])
    if (ticket !== requestId) return false
    if (response.data.courseId !== id || !Number.isSafeInteger(response.data.graphVersion) ||
        response.data.nodes.some(point => point.courseId !== id)) throw Error('图谱与课程不符')
    version.value = response.data.graphVersion
    resourcesFailed.value = !materials
    const history = new Map(materials?.[1].data.map(item => [item.id, item]))
    const replaced = new Set(materials?.[1].data.map(item => item.previousId))
    const resources = materials?.[0].flatMap(item => {
      const entry = history.get(item.id)
      if (replaced.has(item.id) || isDraft(entry)) return []
      if (!entry) return item.fileUrl?.startsWith('/api/resources/v1/editions/') ? [] : [item]
      return [{ ...item, className: scopeLabel(readScope(entry, item.classId), course.value?.classes ?? []) }]
    })
    graph.value = graphModel(response.data, resources ?? null)
    if (!active.value) detail.value = false
    if (selectedLevel.value && !levels.value.includes(selectedLevel.value)) resetFilters()
    return true
  } catch {
    if (ticket !== requestId) return
    detail.value = false
    loadError.value = '图谱读取失败，请重试后核对已保存的更改。'
  } finally {
    if (ticket === requestId) loading.value = false
  }
}

async function init() {
  const ticket = ++requestId
  loading.value = true
  loadError.value = ''
  try {
    const result = await getTeacherCourses()
    if (ticket !== requestId) return
    courses.value = result.data
  } catch {
    if (ticket !== requestId) return
    loadError.value = '课程列表读取失败，请重试。'
    loading.value = false
    return
  }
  const query = route.query
  const linked = query.courseId ? courses.value.find(item => item.id === Number(query.courseId))
    : courses.value.find(item => item.courseName === query.course)
  courseId.value = linked?.id ?? courses.value.find(item => item.id === props.preferred)?.id ?? courses.value[0]?.id
  if (!courseId.value) {
    loading.value = false
    return
  }
  if (!await loadGraph()) return
  if ((query.courseId || query.course) && !linked) {
    toast?.('未找到指定课程，已切换到可用课程')
    return
  }
  if (query.v != null && query.v !== String(version.value)) {
    toast?.('图谱版本已更新，请核对知识点')
    return
  }
  const node = query.nodeId ? nodeIndex.value.get(String(query.nodeId))
    : graph.value.nodes.find(item => item.name === query.node)
  if (node) selectNode(node.id)
  else if (query.nodeId) toast?.('指定知识点已不可用')
  else if (query.node) keyword.value = applied.value = String(query.node)
}

onMounted(init)
onBeforeUnmount(() => requestId++)

async function saved() {
  publishTeachingChange('graph')
  return loadGraph()
}

function editNode(create = false) {
  const node = create ? undefined : active.value
  form.value = {
    id: node?.rawId ?? 0, name: node?.name ?? '', code: node?.code ?? '', parent: node?.parentId ?? 0,
    difficulty: node?.difficulty ?? '基础', description: node?.description ?? '',
  }
  formError.value = ''
  nodeOpen.value = true
}

function message(e: unknown) {
  const cause = e as { response?: { data?: { message?: string } }; message?: string }
  return cause.response?.data?.message || cause.message || '未能保存，请重试'
}

async function saveNode() {
  const id = courseId.value
  if (!id || saving.value) return
  const input = form.value
  const data = {
    nodeName: input.name.trim(), nodeCode: input.code.trim(),
    difficulty: input.difficulty, description: input.description.trim(),
  }
  if (!data.nodeName) {
    formError.value = '请输入知识点名称'
    return
  }
  saving.value = true
  formError.value = ''
  try {
    if (input.id) {
      await updateKnowledgeNode(input.id, {
        ...data, parentId: input.parent === currentParent.value ? undefined : input.parent,
      }, version.value)
    } else {
      const created = await createKnowledgeNode({
        ...data, courseId: id, parentId: input.parent || undefined,
        level: (nodeIndex.value.get(String(input.parent))?.level ?? 0) + 1,
      }, version.value)
      selectedId.value = String(created.data.id)
    }
    nodeOpen.value = false
    resetFilters()
    await saved()
    if (!loadError.value) toast?.(input.id ? '知识点已更新' : '知识点已创建')
  } catch (e) {
    formError.value = message(e)
  } finally {
    saving.value = false
  }
}

function editRelation(edge?: GraphEdge) {
  editing.value = edge
  relationOpen.value = true
}

async function remove(edge?: GraphEdge) {
  const node = active.value
  if (!node || saving.value) return
  const label = edge ? '关系' : '知识点'
  const text = edge
    ? '确认移除「' + nodeIndex.value.get(edge.source)?.name + '」与「' + nodeIndex.value.get(edge.target)?.name + '」之间的' + edge.relation + '关系？'
    : '删除「' + node.name + '」及其 ' + relations.value.length + ' 条关系？如仍有关联资源或下级知识点，需先解除引用。'
  await confirmDanger(text, async () => {
    saving.value = true
    try {
      if (edge) await deleteKnowledgeEdge(edge.id, version.value, true)
      else {
        await deleteKnowledgeNode(node.rawId, version.value)
        detail.value = false
        selectedId.value = ''
      }
      await saved()
      if (!loadError.value) toast?.(label + '已删除')
    } catch (e) {
      toast?.(message(e))
    } finally {
      saving.value = false
    }
  }, '删除' + label)
}

function resetLayout() {
  confirmPrimary('清除此浏览器中当前课程保存的节点位置？知识点和关系将保留。', () => chart.value?.reset(), '重排', '重排知识图谱')
}
const lessonClass = computed(() => course.value?.classes?.find(c =>
  String(c.id) === (route.query.lessonClass ?? route.query.classId) && c.status === 'OPEN')?.id)
useTeachingContext(() => course.value && !loadError.value ? {
  courseId: course.value.id, python: isPython(course.value.courseName),
  classId: lessonClass.value,
} : undefined)
</script>

<template>
  <div class="knowledge-page">
    <header class="page-heading">
      <div>
        <h1>课程与资源关系图</h1>
        <FindButton v-if="course" :course-id="course.id" :class-id="lessonClass" ordinary />
        <p>按课程梳理知识点，核对前置关系与教学材料。</p>
      </div>
      <div class="graph-links">
        <button class="compact-filter" :aria-expanded="filtersExpanded" @click="filtersExpanded = !filtersExpanded">
          {{ filtersExpanded ? '收起筛选' : applied || selectedLevel ? '已筛选 · 调整' : '切换课程与筛选' }}
        </button>
        <el-button v-if="courses.some(c => isPython(c.courseName))" :disabled="saving" @click="emit('back')">Python 全课图谱</el-button>
      </div>
    </header>
    <section class="filter-panel" :class="{ expanded: filtersExpanded }">
      <el-form class="filter-form" label-position="top" @submit.prevent="applied = keyword; filtersExpanded = false">
        <el-form-item label="课程">
          <el-select popper-class="teaching-options" :show-arrow="false" v-model="courseId" placeholder="请选择课程" :disabled="!courses.length || saving" @change="changeCourse">
            <el-option v-for="item in courses" :key="item.id" :label="item.courseName" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="图谱层级">
          <el-select popper-class="teaching-options" :show-arrow="false" v-model="selectedLevel">
            <el-option label="全部层级" :value="0" />
            <el-option v-for="level in levels" :key="level" :label="'第 ' + level + ' 层'" :value="level" />
          </el-select>
        </el-form-item>
        <el-form-item label="知识点">
          <el-input v-model="keyword" :prefix-icon="Search" clearable placeholder="搜索名称、编码或简介" @clear="applied = ''" />
        </el-form-item>
        <div class="filter-actions">
          <el-button type="primary" :icon="Search" native-type="submit">搜索</el-button>
          <el-button :icon="Refresh" @click="resetFilters">重置</el-button>
        </div>
      </el-form>
    </section>
    <section v-if="loadError" class="graph-panel-empty">
      <div class="empty-state" role="alert">
        <strong>{{ loadError }}</strong>
        <el-button @click="courseId ? loadGraph() : init()">重试</el-button>
      </div>
    </section>
    <section v-else-if="course && courseId" class="graph-panel" v-loading="loading">
      <header class="graph-toolbar">
        <div class="graph-title">
          <div class="graph-mark" aria-hidden="true"><span></span><span></span><span></span></div>
          <div>
            <h2>{{ course.courseName }}</h2>
            <p v-if="hasNodes">{{ listView ? '选择知识点，查看关系与资料' : '拖动节点自动保存在本浏览器，点击查看详情' }}</p>
          </div>
        </div>
        <div class="graph-stats" aria-live="polite">
          <span><b>{{ visible.length }}</b> 知识点</span>
          <span><b>{{ visibleEdges.length }}</b> 关系</span>
          <span><b>{{ resourceCount }}</b> 资源</span>
        </div>
        <div class="graph-create-actions">
          <el-button :icon="MagicStick" :disabled="loading" @click="importOpen = true">{{ hasNodes ? 'AI 追加知识点' : 'AI 生成图谱' }}</el-button>
          <el-button type="primary" :icon="Plus" :disabled="loading" @click="editNode(true)">新增知识点</el-button>
        </div>
      </header>
      <div v-if="hasNodes" class="view-tools">
        <el-radio-group v-model="listView" aria-label="查看方式" size="small">
          <el-radio-button :value="false">图谱</el-radio-button>
          <el-radio-button :value="true">列表</el-radio-button>
        </el-radio-group>
        <div v-if="!listView && visible.length" class="canvas-actions">
          <button type="button" aria-label="缩小" @click="chart?.zoom(0.85)">−</button>
          <button type="button" class="fit-button" @click="chart?.fit()">适应画布</button>
          <button type="button" aria-label="放大" @click="chart?.zoom(1.18)">＋</button>
          <button type="button" class="fit-button" @click="resetLayout">重排布局</button>
        </div>
      </div>
      <el-alert v-if="resourcesFailed" type="warning" :closable="false">
        资源读取失败，关联数量暂不可用。<el-button link type="primary" @click="loadGraph">重新加载</el-button>
      </el-alert>
      <div class="graph-canvas-wrap" :class="{ 'list-view': listView }">
        <div v-if="!loading && !hasNodes" class="empty-state graph-create-empty">
          <div class="empty-graph-icon" aria-hidden="true"><span></span><span></span><span></span></div>
          <strong>知识图谱待创建</strong>
          <span>从一份可共享的课程材料生成候选知识点，也可先手动创建。</span>
          <div>
            <el-button :icon="MagicStick" @click="importOpen = true">AI 生成图谱</el-button>
            <el-button type="primary" :icon="Plus" @click="editNode(true)">手动创建</el-button>
          </div>
        </div>
        <div v-else-if="!visible.length" class="empty-state">
          <strong v-if="!loading">没有匹配的知识点</strong>
          <el-button v-if="!loading" type="primary" plain @click="resetFilters">清除筛选</el-button>
        </div>
        <div v-else-if="listView" class="node-list">
          <button v-for="node in visible" :key="node.id" class="node-row" type="button" @click="selectNode(node.id)">
            <strong>{{ node.name }}</strong><span>{{ node.code || '#' + node.id }}</span>
            <span>第 {{ node.level }} 层 · {{ node.difficulty }}</span><span>{{ node.resourceCount }} 项资源</span>
          </button>
        </div>
        <GraphCanvas v-else ref="chart" class="graph-canvas" :nodes="graph.nodes" :visible="visible"
          :edges="visibleEdges" :storage-key="layout" @select="selectNode" />
      </div>
    </section>
    <section v-else class="graph-panel-empty" v-loading="loading">
      <div v-if="!loading" class="empty-state">
        <strong>暂时没有课程</strong>
        <RouterLink to="/teacher/courses">前往课程管理</RouterLink>
      </div>
    </section>

    <GraphImportDialog v-model="importOpen" :course-id="courseId ?? 0" :append="hasNodes" @confirmed="resetFilters(); saved()" />
    <el-dialog v-model="detail" width="min(760px,94vw)" class="node-detail-dialog" destroy-on-close>
      <template #header>
        <div v-if="active" class="node-dialog-head">
          <div class="node-dialog-mark">{{ active.name.slice(0, 1) }}</div>
          <div>
            <h2>{{ active.name }}</h2>
            <p>{{ active.code || '#' + active.id }} · 第 {{ active.level }} 层</p>
          </div>
          <span>{{ active.difficulty }}</span>
        </div>
      </template>
      <template #footer>
        <div class="node-detail-actions">
          <el-button type="danger" text :disabled="saving || loading" @click="remove()">删除知识点</el-button>
          <el-button type="primary" :disabled="saving || loading" @click="editNode()">编辑知识点</el-button>
        </div>
      </template>
      <div v-if="active" v-loading="loading || saving">
        <p v-if="active.description" class="node-description">{{ active.description }}</p>
        <p v-if="active.sourceQuote" class="node-description">材料原文 · {{ active.sourceLocation }}　{{ active.sourceQuote }}</p>
        <el-tabs v-model="detailTab" class="node-detail-tabs">
          <el-tab-pane name="relations">
            <template #label>知识关系 <em>{{ relations.length }}</em></template>
            <el-button type="primary" plain :icon="Plus" :disabled="graph.nodes.length < 2" @click="editRelation()">新增关系</el-button>
            <div v-if="relations.length" class="relation-detail-list">
              <div v-for="edge in relations" :key="edge.id" class="relation-line">
                <button type="button" class="relation-link" @click="selectNode(edge.source === selectedId ? edge.target : edge.source)">
                  <strong>{{ nodeIndex.get(edge.source)?.name }}</strong>
                  <em>{{ edge.relation }} {{ edge.relationType === 'RELATED' ? '↔' : '→' }}</em>
                  <strong>{{ nodeIndex.get(edge.target)?.name }}</strong>
                </button>
                <div>
                  <el-button link type="primary" @click="editRelation(edge)">编辑关系</el-button>
                  <el-button link type="danger" @click="remove(edge)">移除</el-button>
                </div>
              </div>
            </div>
            <div v-else class="detail-empty">{{ graph.nodes.length < 2 ? '创建第二个知识点后即可关联' : '未设置关系' }}</div>
          </el-tab-pane>
          <el-tab-pane name="resources">
            <template #label>关联资源 <em>{{ active.resourceCount }}</em></template>
            <div class="detail-item-list">
              <RouterLink v-for="item in active.resources" :key="item.id"
                :to="{ path: '/teacher/resources', query: { courseId, resourceId: item.id } }">
                <span class="item-icon resource-icon">资</span>
                <div><strong>{{ item.resourceTitle }}</strong><p>{{ item.className || '未关联教学班' }} · {{ item.fileName }}</p></div>
              </RouterLink>
              <div v-if="!active.resources.length" class="detail-empty">{{ resourcesFailed ? '关联资源暂不可用' : '暂无关联资源' }}</div>
            </div>
          </el-tab-pane>
        </el-tabs>
      </div>
    </el-dialog>

    <GraphRelationDialog v-if="active" v-model="relationOpen" :node="active" :nodes="graph.nodes"
      :edge="editing" :version="version" @saved="saved" />
    <el-dialog v-model="nodeOpen" :title="form.id ? '编辑知识点' : '新增知识点'" width="min(620px,94vw)" append-to-body
      :close-on-click-modal="false" :show-close="!saving" :close-on-press-escape="!saving" class="node-form-dialog">
      <el-form label-position="top" class="node-form" :disabled="saving" @submit.prevent="saveNode">
        <div class="node-form-grid">
          <el-form-item label="知识点名称" required><el-input v-model="form.name" maxlength="128" placeholder="例如，多键内连接" /></el-form-item>
          <el-form-item label="知识点编码"><el-input v-model="form.code" maxlength="64" placeholder="选填，课程内唯一" /></el-form-item>
          <el-form-item label="上级知识点">
            <el-select popper-class="teaching-options" :show-arrow="false" v-model="form.parent" filterable>
              <el-option label="无上级" :value="0" />
              <el-option v-if="form.id && staleParent" label="原上级已不可用" :value="currentParent" disabled />
              <el-option v-for="node in others" :key="node.id" :label="node.name" :value="node.rawId" />
            </el-select>
          </el-form-item>
          <el-form-item label="难度">
            <el-select popper-class="teaching-options" :show-arrow="false" v-model="form.difficulty">
              <el-option v-for="item in ['入门', '基础', '进阶', '综合']" :key="item" :label="item" :value="item" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="知识点简介"><el-input v-model="form.description" type="textarea" :rows="3" placeholder="简述学习目标和核心内容" /></el-form-item>
        <el-alert v-if="formError" :title="formError" type="error" :closable="false" />
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="nodeOpen = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveNode">{{ form.id ? '保存修改' : '确认创建' }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.knowledge-page {

  container-type: inline-size;
  min-height: calc(100vh - 56px);
  padding: var(--page-pad);
  background: var(--wash);
  box-sizing: border-box;
}

.page-heading {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 24px;
  margin-bottom: 16px;
}

.page-heading h1 {
  margin: 0 0 7px;
  color: var(--ink);
  font-size: 26px;
  font-weight: 800;
}

.page-heading p {
  margin: 0;
  color: var(--muted);
  font-size: 14px;
}

.filter-actions {
  display: flex;
  gap: 12px;
}

.filter-actions :deep(.el-button) {
  height: 42px;
  border-radius: 5px;
  font-weight: 700;
}

.filter-actions :deep(.el-button--primary),
.graph-create-actions :deep(.el-button--primary),
.graph-create-empty :deep(.el-button--primary),
.node-form-dialog :deep(.el-button--primary) {
  --el-button-bg-color: var(--blue);
  --el-button-border-color: var(--blue);
  --el-button-hover-bg-color: var(--blue);
  --el-button-hover-border-color: var(--blue);
}

.filter-panel,
.graph-panel {
  border: 1px solid var(--line);
  border-radius: 8px;
  background: #ffffff;
  box-shadow: 0 10px 28px rgba(36, 58, 95, 0.06);
}

.graph-panel-empty {
  position: relative;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: #ffffff;
  box-shadow: 0 10px 28px rgba(36, 58, 95, 0.06);
  padding: 80px 20px;
  text-align: center;
}

.graph-panel-empty .empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.graph-panel-empty .empty-state strong {
  font-size: 18px;
  color: var(--ink);
}

.graph-panel-empty .empty-state span {
  font-size: 14px;
  color: #72809b;
}

.filter-panel {
  margin-bottom: 16px;
  padding: 14px 20px;
}

.filter-form {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, .75fr) minmax(0, 1.15fr) auto;
  align-items: end;
  gap: 18px 22px;
}

.filter-form :deep(.el-form-item) {
  margin: 0;
}

.filter-form :deep(.el-form-item__label) {
  color: var(--ink);
  font-size: 13px;
  font-weight: 700;
}

.filter-form :deep(.el-input__wrapper),
.filter-form :deep(.el-select__wrapper) {
  min-height: 42px;
  border-radius: 5px;
  box-shadow: 0 0 0 1px var(--line) inset;
}

.filter-actions :deep(.el-button) {
  min-width: 82px;
}

.graph-panel {
  overflow: hidden;
}

.graph-toolbar {
  min-height: 68px;
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto auto;
  align-items: center;
  gap: 14px;
  padding: 10px 20px;
  border-bottom: 1px solid var(--wash);
}

.graph-title {
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 12px;
}

.graph-mark {
  position: relative;
  width: 40px;
  height: 40px;
  flex: 0 0 40px;
  border-radius: 8px;
  background: var(--soft);
}

.graph-mark::before,
.graph-mark::after {
  content: "";
  position: absolute;
  height: 1px;
  background: #486fd0;
  transform-origin: left center;
}

.graph-mark::before {
  width: 19px;
  left: 11px;
  top: 17px;
  transform: rotate(-30deg);
}

.graph-mark::after {
  width: 17px;
  left: 12px;
  top: 20px;
  transform: rotate(35deg);
}

.graph-mark span {
  position: absolute;
  z-index: 1;
  width: 8px;
  height: 8px;
  border: 2px solid #ffffff;
  border-radius: 50%;
  background: #486fd0;
}

.graph-mark span:nth-child(1) { left: 6px; top: 17px; }
.graph-mark span:nth-child(2) { right: 6px; top: 7px; }
.graph-mark span:nth-child(3) { right: 5px; bottom: 6px; }

.graph-title > div:last-child { min-width: 0; }

.graph-title h2 {
  overflow: hidden;
  margin: 0 0 4px;
  color: var(--ink);
  font-size: 17px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.graph-title p {
  margin: 0;
  color: var(--muted);
  font-size: 12px;
}

.graph-stats {
  display: flex;
  align-items: center;
  gap: 18px;
}

.graph-stats span {
  color: var(--muted);
  font-size: 12px;
  white-space: nowrap;
}

.graph-stats b {
  margin-right: 3px;
  color: var(--ink);
  font-size: 16px;
}

.graph-create-actions {
  display: flex;
  align-items: center;
  gap: 9px;
}

.graph-create-actions :deep(.el-button) {
  height: 36px;
  margin: 0;
  border-radius: 5px;
  font-weight: 700;
}

.canvas-actions {
  display: flex;
  align-items: center;
  padding: 3px;
  border: 1px solid var(--line);
  border-radius: 6px;
  background: var(--wash);
}

.canvas-actions button {
  min-width: 32px;
  height: 30px;
  padding: 0 9px;
  border: 0;
  border-radius: 4px;
  background: transparent;
  color: var(--muted);
  cursor: pointer;
  font-size: 18px;
}

.canvas-actions button:hover {
  background: #ffffff;
  color: var(--blue);
  box-shadow: 0 2px 7px rgba(36, 58, 95, 0.08);
}

.canvas-actions .fit-button {
  min-width: 76px;
  border-right: 1px solid var(--line);
  border-left: 1px solid var(--line);
  border-radius: 0;
  font-size: 12px;
  font-weight: 700;
}

.graph-canvas-wrap {
  position: relative;
  height: max(390px, calc(100dvh - 414px));
  background:
    radial-gradient(circle at 1px 1px, rgba(148, 163, 184, .18) 1px, transparent 0) 0 0 / 24px 24px,
    linear-gradient(180deg, #fbfdff 0%, var(--wash) 100%);
}

.graph-canvas {
  width: 100%;
  height: 100%;
}

.empty-state {
  position: absolute;
  inset: 0;
  z-index: 2;
  display: grid;
  place-items: center;
  align-content: center;
  gap: 10px;
  background: #fbfdff;
  text-align: center;
  padding: 12px;
}

.empty-state strong {
  color: var(--ink);
  font-size: 17px;
}

.empty-state span {
  color: var(--muted);
  font-size: 13px;
}

.graph-create-empty {
  gap: 12px;
}

.graph-create-empty > span {
  max-width: 540px;
  line-height: 1.6;
}

.graph-create-empty > div:last-child {
  display: flex;
  gap: 10px;
  margin-top: 4px;
}

.graph-create-empty :deep(.el-button) {
  height: 38px;
  border-radius: 5px;
  font-weight: 700;
}

.empty-graph-icon {
  position: relative;
  width: 58px;
  height: 58px;
  margin-bottom: 3px;
  border-radius: 12px;
  background: var(--soft);
}

.empty-graph-icon::before,
.empty-graph-icon::after {
  content: "";
  position: absolute;
  width: 26px;
  height: 1px;
  left: 16px;
  top: 28px;
  background: #849fdf;
  transform-origin: left center;
}

.empty-graph-icon::before { transform: rotate(-32deg); }
.empty-graph-icon::after { transform: rotate(34deg); }

.empty-graph-icon span {
  position: absolute;
  z-index: 1;
  width: 10px;
  height: 10px;
  border: 3px solid #ffffff;
  border-radius: 50%;
  background: #486fd0;
}

.empty-graph-icon span:nth-child(1) { left: 8px; top: 24px; }
.empty-graph-icon span:nth-child(2) { right: 8px; top: 9px; }
.empty-graph-icon span:nth-child(3) { right: 7px; bottom: 8px; }

.node-form-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(190px, 100%), 1fr));
  gap: 0 16px;
}

.node-form :deep(.el-form-item__label) {
  color: var(--ink);
  font-size: 13px;
  font-weight: 700;
}

.node-form :deep(.el-input__wrapper),
.node-form :deep(.el-select__wrapper) {
  min-height: 40px;
  border-radius: 8px;
}

.node-form :deep(.el-textarea__inner) { border-radius: 8px; }

.node-detail-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 12px;
  border-top: 1px solid var(--line);
  padding-top: 16px;
  margin-top: 6px;
}

.node-detail-actions .el-button { margin: 0; min-height: 40px; }
.node-detail-actions .el-button--danger { color: #af3333; }
.node-detail-actions .el-button--danger.is-disabled { color: var(--el-disabled-text-color); }

.node-dialog-head {
  display: grid;
  grid-template-columns: 46px minmax(0, 1fr) auto;
  align-items: center;
  gap: 12px;
  padding-right: 32px;
}

.node-dialog-mark {
  width: 46px;
  height: 46px;
  display: grid;
  place-items: center;
  border-radius: 8px;
  background: #dce7fc;
  color: var(--blue);
  font-size: 18px;
  font-weight: 800;
}

.node-dialog-head h2 {
  margin: 0 0 4px;
  color: var(--ink);
  font-size: 19px;
}

.node-dialog-head p {
  margin: 0;
  color: var(--muted);
  font-size: 12px;
}

.node-dialog-head > span {
  padding: 4px 9px;
  border-radius: 5px;
  background: var(--soft);
  color: var(--blue);
  font-size: 12px;
  font-weight: 700;
}

.node-description {
  margin: 0 0 16px;
  padding: 12px 14px;
  border-radius: 7px;
  background: var(--wash);
  color: var(--muted);
  font-size: 13px;
  line-height: 1.7;
}

.node-detail-tabs :deep(.el-tabs__header) {
  margin-bottom: 16px;
}

.node-detail-tabs :deep(.el-tabs__item) {
  height: 42px;
  color: var(--muted);
  font-size: 13px;
  font-weight: 700;
}

.node-detail-tabs :deep(.el-tabs__item.is-active),
.node-detail-tabs :deep(.el-tabs__item:hover) {
  color: var(--blue);
}

.node-detail-tabs :deep(.el-tabs__active-bar) {
  background: #486fd0;
}

.node-detail-tabs :deep(.el-tabs__item em) {
  min-width: 20px;
  height: 20px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  margin-left: 5px;
  padding: 0 5px;
  border-radius: 10px;
  background: var(--wash);
  color: var(--muted);
  font-size: 11px;
  font-style: normal;
}

.view-tools, .relation-line, .relation-link, .detail-item-list a {
  display: flex;
  align-items: center;
  gap: 12px;
}

.view-tools {
  justify-content: space-between;
  flex-wrap: wrap;
  padding: 8px 20px;
  border-bottom: 1px solid var(--wash);
}

.list-view {
  background: white;
  min-height: 240px;
  overflow-y: auto;
}

.node-row, .relation-link {
  border: 0;
  color: var(--muted);
  background: transparent;
  text-align: left;
  font: inherit;
  font-size: 13px;
  cursor: pointer;
}

.node-row {
  display: grid;
  grid-template-columns: minmax(0, 1.5fr) minmax(0, 1fr) minmax(0,.7fr) minmax(0,.6fr);
  align-items: center;
  width: 100%;
  gap: 10px;
  padding: 16px 24px;
  border-bottom: 1px solid var(--line);
}

.node-row:hover, .relation-link:hover, .detail-item-list a:hover { background: var(--soft); }
.node-row strong, .relation-link strong, .detail-item-list strong { color: var(--ink); }
.node-row, .node-description, .node-dialog-head, .relation-link, .detail-item-list { overflow-wrap: anywhere; }

.relation-detail-list, .detail-item-list {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 9px;
  margin-top: 12px;
}

.relation-line, .detail-item-list a {
  justify-content: space-between;
  border: 1px solid var(--line);
  border-radius: 7px;
  background: #fbfdff;
  min-height: 50px;
  padding: 8px 12px;
  box-sizing: border-box;
}

.relation-link { flex: 1; min-width: 0; padding: 8px 0; border-radius: 5px; }
.relation-line > div { display: flex; justify-content: flex-end; align-items: center; gap: 18px; }
.relation-line .el-button { min-height: 36px; margin: 0; }
.relation-line .el-button--danger { color: #af3333; }
.relation-link em {
  padding: 3px 7px;
  border-radius: 5px;
  background: var(--soft);
  color: var(--blue);
  font-size: 12px;
  font-style: normal;
  font-weight: 700;
  white-space: nowrap;
}

.detail-item-list a { text-decoration: none; justify-content: flex-start; }
.detail-item-list p { margin: 5px 0 0; color: var(--muted); font-size: 12px; }
.resource-icon {
  width: 36px;
  height: 36px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: 7px;
  background: var(--soft);
  color: var(--blue);
}

.detail-empty {
  min-height: 90px;
  display: grid;
  place-items: center;
  color: var(--muted);
  font-size: 13px;
}

@container (max-width: 920px) {
  .filter-form {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .filter-actions {
    justify-content: flex-end;
  }

  .graph-toolbar {
    grid-template-columns: minmax(0, 1fr) auto;
  }

  .graph-stats {
    grid-column: 1;
    grid-row: 2;
    padding-left: 52px;
  }

  .graph-create-actions {
    grid-column: 2;
    grid-row: 1;
  }

}

@media (max-width: 800px) {
  .knowledge-page { padding: 12px; }
}

@container (max-width: 610px) {
  .page-heading {
    align-items: stretch;
    flex-direction: column;
  }

  .graph-create-actions,
  .graph-create-actions :deep(.el-button),
  .filter-actions,
  .filter-actions :deep(.el-button) {
    width: 100%;
  }

  .filter-form,
  .graph-toolbar {
    grid-template-columns: minmax(0, 1fr);
  }

  .graph-stats {
    grid-column: auto;
    grid-row: auto;
    flex-wrap: wrap;
    padding-left: 0;
  }

  .node-row { grid-template-columns: repeat(2, minmax(0, 1fr)); padding: 14px; }
  .relation-line { align-items: stretch; flex-direction: column; gap: 4px; }
  .relation-line > div { border-top: 1px solid var(--wash); padding-top: 4px; }
  .relation-link { flex-wrap: wrap; }
  .graph-create-actions, .graph-create-empty > div:last-child { flex-wrap: wrap; }
  .graph-create-empty > div:last-child { justify-content: center; }
  .view-tools { padding: 10px; }

  .graph-create-actions {
    grid-column: auto;
    grid-row: auto;
  }

  .graph-canvas-wrap {
    height: 440px;
  }
}

@container (max-width: 350px) {
  .filter-panel, .graph-toolbar { padding: 12px; }
  .graph-mark { display: none; }
  .filter-actions, .canvas-actions { flex-wrap: wrap; }
  .filter-actions :deep(.el-button) { margin: 0; min-width: 0; flex: 1 1 80px; }
  .graph-create-actions :deep(.el-button) { padding-inline: 4px; }
  .graph-title h2 { white-space: normal; overflow-wrap: anywhere; }
  .graph-stats { gap: 8px; }
}
.compact-filter { display: none; }
.graph-links { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
@container (max-width: 720px) {
  .compact-filter { display: inline-flex; padding: 8px 10px; align-items: center; font-size: 14px; border: 1px solid var(--line); border-radius: 7px; background: white; color: var(--blue); }
  .filter-panel:not(.expanded) { display: none; }
  .page-heading { gap: 12px; }
  .filter-actions :deep(.el-button), .graph-create-actions :deep(.el-button) { width: auto; flex: 1; padding: 6px; margin: 0; }
  .graph-toolbar { gap: 12px; padding: 16px; }
  .view-tools { flex-wrap: wrap; gap: 10px; }
  .graph-create-actions { flex-wrap: wrap; }
  .graph-title h2 { white-space: normal; overflow-wrap: anywhere; }
}
</style>
