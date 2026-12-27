<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createKnowledgeNode,
  updateKnowledgeNode,
  createKnowledgeEdge,
  updateKnowledgeEdge,
  deleteKnowledgeEdge,
} from '../api/knowledge'
import {
  type Index,
  type Edge,
  type Node,
  type Section,
  kind,
  relations,
  difficulties,
  edgeProblem,
  code,
} from './topology'

const props = defineProps<{
  courseId: number
  version: number
  sections: Section[]
  index: Index
  catalogError: boolean
  preview: boolean
}>()
const emit = defineEmits<{ saved: [prefer?: number] }>()
const visible = ref(false),
  busy = ref(false),
  problem = ref(''),
  stale = ref(false)
const mode = ref<'node' | 'link'>('node')
const initial = ref<Node>()
const edited = ref<Edge>()
const base = ref(0)
const draft = ref({ name: '', description: '', code: '', difficulty: '基础', section: 0, parent: 0 })
const link = ref<{ source?: number; target?: number; kind: string; weight: number }>({
  kind: 'PREREQUISITE',
  weight: 1,
})
function start(next: 'node' | 'link') {
  mode.value = next
  base.value = props.version
  problem.value = ''
  stale.value = false
  visible.value = true
}
function node(n?: Node, parent?: Node) {
  initial.value = n
  draft.value = {
    name: n?.nodeName ?? '',
    description: n?.description ?? '',
    code: n?.nodeCode ?? '',
    difficulty: n?.difficulty || '基础',
    section: n?.catalogNodeId ?? parent?.catalogNodeId ?? 0,
    parent: n?.parentId ?? parent?.id ?? 0,
  }
  start('node')
}
function edge(e?: Edge, source?: number, target?: number) {
  edited.value = e
  link.value = {
    source: e?.sourceNodeId ?? source,
    target: e?.targetNodeId ?? target,
    kind: e ? kind(e) : 'PREREQUISITE',
    weight: Number(e?.weight ?? 1),
  }
  start('link')
}
defineExpose({ node, edge, visible })
const fixed = computed(
  () =>
    edited.value &&
    kind(edited.value) === 'CONTAINS' &&
    props.index.byId.get(edited.value.targetNodeId)?.parentId === edited.value.sourceNodeId,
)
const title = computed(() =>
  mode.value === 'node'
    ? initial.value
      ? '编辑知识点'
      : '新增知识点'
    : edited.value
      ? '编辑关系'
      : '添加关系',
)
const edgeHint = computed(() => {
  const { source, target, kind: type } = link.value
  if (!source || !target) return '请选择两个不同的知识点'
  return edgeProblem(props.index, source, target, type, edited.value?.id)
})
const label = (id?: number) => props.index.byId.get(id ?? 0)?.nodeName ?? '…'
const movingBranch = computed(
  () =>
    initial.value &&
    (initial.value.parentId ?? 0) !== draft.value.parent &&
    props.index.nodes.some((n) => n.parentId === initial.value?.id),
)
const hint = computed(() => {
  if (mode.value === 'link') return edgeHint.value
  if (!draft.value.name.trim()) return '请填写知识点名称'
  const id = initial.value?.id
  if (
    !props.preview &&
    draft.value.code.trim() &&
    props.index.nodes.some((n) => n.id !== id && n.nodeCode === draft.value.code.trim())
  )
    return '编码已被本课程的其他知识点使用'
  if (id && draft.value.parent && draft.value.parent !== initial.value?.parentId)
    return edgeProblem(props.index, draft.value.parent, id, 'CONTAINS')
  return ''
})
function reloadGraph() {
  visible.value = false
  emit('saved')
}
async function submit(remove = false) {
  if (busy.value || stale.value || (!remove && hint.value)) return
  if (
    remove &&
    !(await ElMessageBox.confirm('只删除这条关系，保留两端知识点。', '删除关系', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
    }).then(
      () => true,
      () => false,
    ))
  )
    return
  busy.value = true
  problem.value = ''
  try {
    let prefer: number | undefined
    if (mode.value === 'node') {
      const { parent, code: identifier, name, description, difficulty, section } = draft.value
      const data = {
        nodeName: name.trim(),
        description: description.trim(),
        nodeCode: identifier.trim(),
        difficulty,
      }
      const level = parent ? (props.index.byId.get(parent)?.level ?? 0) + 1 : 0
      if (initial.value) {
        const old = initial.value
        const changeParent = (old.parentId ?? 0) !== parent
        await updateKnowledgeNode(
          old.id,
          {
            ...data,
            catalogNodeId: props.catalogError ? undefined : section,
            ...(changeParent ? { parentId: parent, level } : {}),
          },
          base.value,
        )
        prefer = old.id
      } else {
        const res = await createKnowledgeNode(
          {
            ...data,
            courseId: props.courseId,
            catalogNodeId: section || undefined,
            parentId: parent || undefined,
            level,
          },
          base.value,
        )
        prefer = res.data.id
      }
    } else {
      const { source, target, kind: relationType, weight } = link.value
      if (edited.value) {
        if (remove) await deleteKnowledgeEdge(edited.value.id, base.value)
        else await updateKnowledgeEdge(
          edited.value.id, { sourceNodeId: source, targetNodeId: target, relationType, weight }, base.value,
        )
      } else
        await createKnowledgeEdge(
          { sourceNodeId: source!, targetNodeId: target!, relationType, weight },
          base.value,
        )
    }
    visible.value = false
    ElMessage.success(remove ? '关系已删除' : '图谱已更新')
    emit('saved', prefer)
  } catch (e) {
    problem.value = e instanceof Error ? e.message : '提交失败，请重试'
    stale.value = problem.value.includes('图谱已更新')
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <el-dialog
    v-model="visible"
    :title="title"
    :close-on-click-modal="false"
    :show-close="!busy"
    :close-on-press-escape="!busy"
    width="min(510px,94vw)"
    destroy-on-close
    class="map-editor"
  >
    <el-form label-position="top" :disabled="busy" @submit.prevent>
      <template v-if="mode === 'node'">
        <el-form-item label="知识点名称" required
          ><el-input v-model="draft.name" placeholder="例如，多键连接" maxlength="128" show-word-limit
        /></el-form-item>
        <div class="twins">
          <el-form-item label="编码"
            ><el-input v-model="draft.code" placeholder="选填，课内唯一" maxlength="64"
          /></el-form-item>
          <el-form-item label="难度"
            ><el-select popper-class="teaching-options" :show-arrow="false" v-model="draft.difficulty"
              ><el-option v-for="s in difficulties" :key="s" :value="s" /></el-select
          ></el-form-item>
        </div>
        <el-form-item label="所属章节">
          <el-select popper-class="teaching-options" :show-arrow="false" v-model="draft.section" filterable :disabled="catalogError">
            <el-option label="暂不关联" :value="0" /><el-option
              v-for="s in sections"
              :key="s.id"
              :value="s.id"
              :label="s.title"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="!preview" label="上级知识点">
          <el-select popper-class="teaching-options" :show-arrow="false" v-model="draft.parent" filterable>
            <el-option label="无上级" :value="0" />
            <el-option
              v-for="n in index.nodes"
              :key="n.id"
              :value="n.id"
              :label="n.nodeName + ' · ' + code(n)"
              :disabled="n.id === initial?.id"
            />
          </el-select>
        </el-form-item>
        <p v-if="movingBranch">下级知识点会随当前分支一起移动，原有的先修关系保持不变。</p>
        <el-form-item label="知识点说明"
          ><el-input
            v-model="draft.description"
            type="textarea"
            :rows="4"
            maxlength="2000"
            placeholder="学生需要理解什么？可以怎样验证？"
        /></el-form-item>
      </template>
      <template v-else>
        <div class="sentence">
          <b>{{ label(link.source) }}</b
          >　{{ relations[link.kind] }} →　<b>{{ label(link.target) }}</b>
        </div>
        <el-form-item
          v-for="side in ['source', 'target'] as const"
          :key="side"
          :label="side === 'source' ? '起点' : '终点'"
        >
          <el-select popper-class="teaching-options" :show-arrow="false" v-model="link[side]" :disabled="!!fixed" filterable placeholder="输入知识点名称或编码">
            <el-option
              v-for="n in index.nodes"
              :key="n.id"
              :value="n.id"
              :label="n.nodeName + ' · ' + code(n)"
              :disabled="n.id === link[side === 'source' ? 'target' : 'source']"
            />
          </el-select>
        </el-form-item>
        <div class="twins">
          <el-form-item label="关系类型"
            ><el-select popper-class="teaching-options" :show-arrow="false" v-model="link.kind" :disabled="!!fixed">
              <el-option v-for="(name, k) in relations" :key="k" :value="k" :label="name" /> </el-select
          ></el-form-item>
          <el-form-item label="权重"
            ><el-input-number
              v-model="link.weight"
              :value-on-clear="1"
              :min="0.01"
              :max="999.99"
              :precision="2"
              :step="0.1"
          /></el-form-item>
        </div>
        <el-button v-if="!fixed && link.kind !== 'RELATED'" text type="primary"
          @click="[link.source, link.target] = [link.target, link.source]">交换方向</el-button>
        <p v-if="fixed">此包含关系由上级设置维护。要解除，请编辑下级知识点。</p>
        <p v-else-if="link.kind === 'PREREQUISITE'">先掌握起点知识，再学习终点。保存前会检查是否成环。</p>
        <p v-else-if="link.kind === 'CONTAINS'">仅建立概念包含关系。要调整目录层级，请编辑知识点的上级。</p>
      </template>
      <p v-if="hint || problem" class="error" role="alert">{{ problem || hint }}</p>
    </el-form>
    <template #footer>
      <el-button
        v-if="mode === 'link' && edited && !fixed"
        style="float: left"
        type="danger"
        text
        :disabled="busy || stale"
        @click="submit(true)"
        >删除关系</el-button
      >
      <el-button :disabled="busy" @click="visible = false">取消</el-button>
      <el-button v-if="stale" type="primary" @click="reloadGraph">放弃并刷新</el-button>
      <el-button v-else type="primary" :loading="busy" :disabled="!!hint" @click="submit()">保存</el-button>
    </template>
  </el-dialog>
</template>
<style scoped>
.twins {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.twins > * {
  min-width: 0;
}
.sentence {
  padding: 14px;
  background: var(--soft);
  color: var(--blue);
  margin-bottom: 16px;
  border-radius: 8px;
  overflow-wrap: anywhere;
}
p {
  font-size: 13px;
  color: var(--muted);
  line-height: 1.7;
  margin: 4px 0;
  overflow-wrap: anywhere;
}
.error {
  color: #ab4b23;
}
</style>
