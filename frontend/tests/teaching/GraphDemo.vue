<script setup lang="ts">
import { computed, ref } from 'vue'
import { candidates } from './graphFixtures'
import { localSample } from './localSample'
import GraphPreviewReview from '../../src/teaching/components/GraphPreviewReview.vue'
import { initialSelection, importCounts } from '../../src/teaching/components/graphReview'

import courseSample from './courseSample.json'
const local = localSample(false, courseSample)
const mode = ref<'model' | 'local'>('model')
const reviewed = computed(() => (mode.value === 'local' ? local : candidates))
const choice = ref(initialSelection(candidates))
function switchMode(next: 'model' | 'local') {
  mode.value = next
  choice.value = initialSelection(reviewed.value)
}
</script>
<template>
  <main class="review-demo">
    <RouterLink to="/teacher/knowledge-graph">返回知识图谱</RouterLink>
    <h2>核对候选知识点</h2>
    <el-radio-group
      :model-value="mode"
      aria-label="选择演示材料"
      @change="(v) => switchMode(v === 'local' ? 'local' : 'model')"
    >
      <el-radio-button value="model">AI 层级样例</el-radio-button>
      <el-radio-button value="local">本地脚本样例</el-radio-button>
    </el-radio-group>
    <p v-if="mode === 'local'">
      回放教学服务对 7 行 Python 脚本的提取结果。查看变量来自哪一行，再检查原有图谱里的同名知识点和连线。
    </p>
    <p v-else>这是预先准备的示例。取消勾选「连接基数」，再切换至图谱预览，观察下级和连线的变化。</p>
    <GraphPreviewReview v-model="choice" :key="mode" :preview="reviewed" :busy="false" />
    <footer>
      将新增 {{ importCounts(reviewed, choice).newNodes }} 个知识点，{{
        importCounts(reviewed, choice).newEdges
      }}
      条关系
      <el-button @click="switchMode(mode)">恢复样例</el-button>
    </footer>
  </main>
</template>
<style scoped>
.review-demo { margin:20px auto; max-width:1100px; padding:clamp(12px,2vw,24px); border:1px solid #dce6ea; border-radius:14px; background:white }
.review-demo a { color:#117566; font-size:14px }
.review-demo p,footer { font-size:14px;color:#4c6276;line-height:1.7 }
footer { display:flex; align-items:center; gap:8px; flex-wrap:wrap; margin-top:14px; justify-content:space-between }
</style>
