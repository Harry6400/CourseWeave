<script setup lang="ts">
import { ref } from 'vue'
import type { KnowledgeNodeRecord } from '../../api/knowledge'
import type { studio } from '../../api/studio'
import type { Research } from './types'
import ClaimReview from './ClaimReview.vue'
import RecapReview from './RecapReview.vue'
import PromptTrial from './PromptTrial.vue'
import ReviewWorkspace from '../review/ReviewWorkspace.vue'
const lab=defineModel<Research>({required:true})
defineProps<{nodes:KnowledgeNodeRecord[];planned:number[];api:ReturnType<typeof studio>;courseId:number}>()
defineEmits<{save:[];refresh:[]}>()
const tab=ref('课堂复盘')
</script>
<template>
  <ReviewWorkspace label="教研复盘工具" :items="['课堂复盘','说法核实','图谱提取实验']" v-model="tab">
    <template #actions>
      <small>{{ tab==='课堂复盘'?'下一课 '+lab.memos.filter(m=>!m.done).length+' 项待办':tab==='说法核实'?'已核实 '+lab.rulings.length+' 条':lab.samples.length+' 份样例 · '+lab.history.length+' 次对照' }}</small>
    </template>
    <RecapReview v-show="tab==='课堂复盘'" v-model="lab.memos" :nodes="nodes" :planned="planned" @save="$emit('save')"/>
    <ClaimReview v-show="tab==='说法核实'" v-model="lab.rulings" :nodes="nodes" @save="$emit('save')"/>
    <PromptTrial v-show="tab==='图谱提取实验'" v-model="lab" :api="api" :course-id="courseId" @save="$emit('save')" @refresh="$emit('refresh')"/>
  </ReviewWorkspace>
</template>
