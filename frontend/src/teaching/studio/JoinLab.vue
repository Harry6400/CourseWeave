<script setup lang="ts">
import { computed, defineAsyncComponent, ref } from 'vue'
import { compareJoinKeys, joinKeys } from './lesson'
import type { Input } from './lab/catalog'
import JoinWitness from './lab/JoinWitness.vue'
import { trips, alerts } from './lab/joinActivity'

const PythonLab = defineAsyncComponent(() => import('./lab/PythonLab.vue'))
const seed = ref<Input>()
const left=ref(trips)
const right=ref(alerts)
const first=ref('线路'), second=ref('日期'), drop=ref(true)
const result=computed(()=>{
  try {
    const source = { ...joinKeys(left.value,right.value,first.value,second.value), drop:drop.value }
    return { ...compareJoinKeys(source, source.drop), source }
  }
  catch(e) { return e instanceof Error?e.message:'请检查数据' }
})
</script>
<template>
  <p>先预测两种内连接的结果。可替换合成数据，按 CSV 原始文本精确匹配，空字段也视为文本。只在本页运算，不执行代码。</p>
  <div class="pair">
    <el-input aria-label="左表" type="textarea" :rows="7" v-model="left"/>
    <el-input aria-label="右表" type="textarea" :rows="7" v-model="right"/>
    <el-input aria-label="键一" v-model="first"/>
    <el-input aria-label="键二" v-model="second"/>
  </div>
  <el-checkbox v-model="drop">对照解法先按双键去重右表，再按第二列键连接</el-checkbox>
  <div v-if="typeof result==='string'" class="note warning">{{ result }}</div>
  <template v-else>
    <div class="note">双键匹配 {{ result.correct }} 行 · 仅按 {{ second }} 匹配 {{ result.wrong }} 行</div>
    <details class="smallest">
      <summary>找最小反例　优先保留行数相同的差异</summary>
      <JoinWitness :source="result.source" @project="seed=$event"/>
    </details>
    <p v-if="!result.extra.length&&!result.missing.length">当前样本没有区分出两种解法。试着让不同线路在同一天出现。</p>
    <template v-else>
      <p>以下按数据行计数，表头除外。每类展示前 8 条。</p>
      <div v-for="group in [{name:'错配',items:result.extra},{name:'漏掉',items:result.missing}]" :key="group.name" class="line">
        <strong>{{ group.name }} {{ group.items.length }} 对</strong>
        <p>{{ group.items.slice(0,8).join('，') || '无' }}</p>
      </div>
      <p>让学生指出来源行，解释每一对应该保留还是排除。</p>
    </template>
  </template>
  <PythonLab v-if="seed" start="join" :seed="seed" @close="seed=undefined"/>
</template>
<style scoped>
.smallest { border:1px solid #b8ccf5; border-radius:9px; padding:12px; margin-bottom:10px }
.smallest summary { cursor:pointer; color:var(--blue); font-weight:600; line-height:1.65 }
</style>
