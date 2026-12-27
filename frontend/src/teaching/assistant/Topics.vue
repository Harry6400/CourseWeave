<script setup lang="ts">
import type { KnowledgeNodeRecord } from '../api/knowledge'
const model = defineModel<number[]>({ required: true })
defineProps<{ nodes: Pick<KnowledgeNodeRecord,'id'|'nodeName'>[]; disabled?: boolean; label?: string }>()
</script>
<template>
  <el-select v-model="model" :aria-label="label || '正式知识点'" multiple filterable clearable :disabled="disabled"
             placeholder="搜索本课已确认的知识点" popper-class="teaching-options" :max-collapse-tags="5">
    <el-option v-for="node in nodes" :key="node.id" :label="node.nodeName" :value="node.id" />
  </el-select>
  <small v-if="!nodes.length">本课还没有正式知识点，请先在图谱中确认。</small>
  <small v-else-if="model.some(id => !nodes.some(n=>n.id===id))" class="amber">有原知识点已失效，请核对并重新选择。</small>
</template>
