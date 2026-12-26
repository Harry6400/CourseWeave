<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { createKnowledgeEdge, updateKnowledgeEdge } from '../api/knowledge'
import { relationLabels, type GraphNode, type GraphEdge } from '../graphModel'

const open = defineModel<boolean>({ required: true })
const props = defineProps<{ node: GraphNode; nodes: GraphNode[]; edge?: GraphEdge; version: number }>()
const emit = defineEmits<{ saved: [] }>()
const otherId = ref('')
const type = ref('PREREQUISITE')
const reversed = ref(false)
const saving = ref(false)
const error = ref('')
const otherNodes = computed(() => props.nodes.filter(n => n.id !== props.node.id))
const other = computed(() => otherNodes.value.find(n => n.id === otherId.value))
const reverseDirection = computed(() => reversed.value && type.value !== 'RELATED')
const from = computed(() => reverseDirection.value ? other.value : props.node)
const to = computed(() => reverseDirection.value ? props.node : other.value)
const types = ['PREREQUISITE', 'CONTAINS', 'RELATED', 'EXPLAINS', 'APPLIES_TO']
const verb = computed(() => type.value === 'PREREQUISITE' ? '是以下知识点的前置知识' : relationLabels[type.value] ?? type.value)

watch(open, value => {
  if (!value) return
  const edge = props.edge
  const incoming = edge?.target === props.node.id
  otherId.value = edge ? (incoming ? edge.source : edge.target) : ''
  reversed.value = incoming
  type.value = !edge || edge.relationType === 'PRECEDES' ? 'PREREQUISITE' : edge.relationType
  error.value = ''
})

async function save() {
  if (!from.value || !to.value || saving.value || !types.includes(type.value)) return
  const data = { sourceNodeId: from.value.rawId, targetNodeId: to.value.rawId, relationType: type.value }
  saving.value = true
  error.value = ''
  try {
    if (props.edge) await updateKnowledgeEdge(props.edge.id, data, props.version, true)
    else await createKnowledgeEdge(data, props.version, true)
    open.value = false
    emit('saved')
  } catch (e) {
    const cause = e as { response?: { data?: { message?: string } }; message?: string }
    error.value = cause.response?.data?.message || cause.message || '未能保存关系，请重试'
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-dialog v-model="open" :title="edge ? '编辑关系' : '新增关系'" width="min(500px,94vw)"
    append-to-body :close-on-click-modal="false" :show-close="!saving" :close-on-press-escape="!saving">
    <el-form class="relation-fields" label-position="top" :disabled="saving">
      <el-form-item label="另一知识点">
        <el-select popper-class="teaching-options" :show-arrow="false" v-model="otherId" filterable placeholder="按名称或编码查找">
          <el-option v-for="item in otherNodes" :key="item.id" :value="item.id" :label="item.name + ' · ' + (item.code || '#' + item.id)" />
        </el-select>
      </el-form-item>
      <el-form-item label="关系类型">
        <el-radio-group v-model="type" class="relation-types" aria-label="关系类型">
          <el-radio-button v-for="kind in types" :key="kind" :value="kind">{{ relationLabels[kind] || kind }}</el-radio-button>
        </el-radio-group>
      </el-form-item>
      <p v-if="!types.includes(type)">该关系使用旧版类型，请选择要改成的关系。</p>
      <div class="relation-preview">
        <div aria-live="polite">
          <strong>{{ from?.name || '待选择' }}</strong>
          <span>{{ verb }}</span>
          <strong>{{ to?.name || '待选择' }}</strong>
        </div>
        <el-button v-if="type !== 'RELATED'" plain type="primary" @click="reversed = !reversed">交换方向</el-button>
      </div>
      <p v-if="type === 'CONTAINS' || edge?.relationType === 'CONTAINS'">改变包含关系会同步更新上级知识点和下级层次。</p>
      <el-alert v-if="error" type="error" :title="error" :closable="false" />
    </el-form>
    <template #footer>
      <el-button :disabled="saving" @click="open = false">取消</el-button>
      <el-button type="primary" :disabled="!other || !types.includes(type)" :loading="saving" @click="save">保存关系</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.relation-fields :deep(.el-form-item__label) { color: var(--ink); font-weight: 600; }
.relation-fields :deep(.el-select__wrapper) { min-height: 40px; border-radius: 8px; }
.relation-types { display: grid; width: 100%; grid-template-columns: repeat(5, minmax(0, 1fr)); }
.relation-types :deep(.el-radio-button__inner) {
  width: 100%; padding: 12px 2px; font-size: 14px;
}
.relation-preview { background: var(--soft); color: var(--blue); display: flex; align-items: center; justify-content: space-between; border-radius: 8px; gap: 12px; padding: 14px 16px; margin-bottom: 6px; }
.relation-preview > div { display: grid; gap: 5px; min-width: 0; overflow-wrap: anywhere; }
.relation-preview span { font-size: 13px; color: var(--muted); }
.relation-preview .el-button { min-height: 38px; }
@media (max-width: 400px) {
  .relation-preview { align-items: stretch; flex-direction: column; }
}
p { color: var(--muted); line-height: 1.6; font-size: 13px; }
</style>
