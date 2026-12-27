<script setup lang="ts">
import { computed } from 'vue'
import type { Observation } from '../lesson'
import { causes, explain } from './practice'

const props = defineProps<{ rows: Observation[] }>()
const emit = defineEmits<{ save: [] }>()
const groups = computed(() => {
  const map = new Map<string, {row: Observation; reason: string}[]>()
  for (const row of props.rows) {
    const { title, reason } = explain(row)
    if (!map.has(title)) map.set(title, [])
    map.get(title)!.push({ row, reason })
  }
  return Array.from(map, ([title, entries]) => ({
    title, entries, sample: causes.find(c => c.title === title)?.sample
  }))
})
const options = computed(() => new Set([...causes.map(c => c.title), '待核实', '排除误报', ...groups.value.map(g => g.title)]))
function adjust(row: Observation, title?: string) {
  row.correction = title?.trim() || undefined
  emit('save')
}
</script>
<template>
  <h2>错因分组</h2>
  <p class="lead">仅根据脱敏事实中的用词提出线索。展开核实原文，输入新组名按回车可拆组，清空后恢复自动归类。</p>
  <div class="blank" v-if="!groups.length">先在“学习证据”记录可观察的事实，如只按日期匹配了其他线路。这里会显示命中短语和可用于回讲的最小示例。</div>
  <small v-else>{{ rows.length }} 条观察 · {{ groups.length }} 个分组。同一人可能有多条观察。</small>
  <el-collapse>
    <el-collapse-item v-for="g in groups" :key="g.title" :name="g.title" :title="g.title+' · '+g.entries.length+' 条'">
      <div v-if="g.sample" class="note">匿名示例 · {{ g.sample }}</div>
      <div class="line tools" v-for="{row, reason} in g.entries" :key="row.id || row.date+row.alias">
        <div style="flex:1 1 280px">
          <b>{{ row.alias }} · {{ row.task }} · {{ row.topic }}</b>
          <p>{{ row.facts }}</p><small>归类依据 · {{ reason }}</small>
        </div>
        <el-select popper-class="teaching-options" :show-arrow="false" filterable clearable allow-create default-first-option style="width:210px"
          :aria-label="row.alias+' 的错因'" :model-value="row.correction" :placeholder="g.title+' · 调整分组'"
          @change="(v:string)=>adjust(row,v)">
          <el-option v-for="option in options" :key="option" :value="option"/>
        </el-select>
      </div>
    </el-collapse-item>
  </el-collapse>
</template>
