<script setup lang="ts">
import TeachingSelect from '../components/TeachingSelect.vue'
import { code, type Index, type PathFork } from './topology'

const props = defineProps<{ index: Index; forks: PathFork[]; omitted: number[] }>()
const emit = defineEmits<{ branch: [at: number, next: number]; all: [] }>()
const name = (id: number) => props.index.byId.get(id)?.nodeName
</script>

<template>
  <div v-if="omitted.length" class="branches" aria-label="比较先修链">
    <div v-if="forks.length" class="choices">
      <label v-for="fork in forks" :key="fork.at">
        {{ name(fork.at) }} 后可经
        <TeachingSelect :label="name(fork.at) + '之后的先修分支'" :model-value="fork.next"
          :options="fork.choices.map(value => ({ value, label: name(value) + ' · ' + code(index.byId.get(value)!) }))"
          @change="emit('branch', fork.at, $event)" />
      </label>
    </div>
    <span role="status">另有 {{ omitted.length }} 个先修点未纳入本链，包括{{ omitted.slice(0, 3).map(name).join('、') }}{{ omitted.length > 3 ? '等' : '' }}。</span>
    <el-button link type="primary" @click="emit('all')">查看全部先修</el-button>
  </div>
</template>

<style scoped>
.branches, .choices { display: flex; align-items: center; gap: 6px 12px; font-size: 12px; }
.branches { flex-wrap: wrap; margin-top: 6px; overflow-wrap: anywhere; }
.choices { max-width: 100%; white-space: nowrap; overflow-x: auto; padding: 3px; }
.teaching-select { --picker-width: 14em; }
</style>
