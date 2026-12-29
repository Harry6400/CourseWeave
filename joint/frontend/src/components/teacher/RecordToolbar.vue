<script setup lang="ts">
import { ref, useId } from 'vue'
import { Filter } from '@element-plus/icons-vue'

defineProps<{ label: string; active: number }>()
const expanded = ref(false)
const filterId = useId()
</script>

<template>
  <div class="record-toolbar">
    <div class="table-toolbar">
      <slot />
      <el-button class="show-filters" :icon="Filter" :aria-expanded="expanded" :aria-controls="filterId"
        @click="expanded = !expanded">
        {{ expanded ? '收起筛选' : '筛选' }}{{ active ? ' (' + active + ')' : '' }}
      </el-button>
    </div>
    <div :id="filterId" class="record-filters" :class="{ expanded }" role="search" :aria-label="label">
      <slot name="filters" />
    </div>
  </div>
</template>

<style scoped>
.record-toolbar { display:flex; flex-direction:column-reverse; flex:none }
.table-toolbar .show-filters { display:none }
@media (max-height:600px), (max-width:760px) {
  .record-toolbar { flex-direction:column }
  .table-toolbar .show-filters { display:inline-flex; margin-left:auto }
  .record-toolbar .record-filters:not(.expanded) { display:none }
  .record-toolbar .record-filters.expanded {
    display:grid;
    grid-template-columns:repeat(2,minmax(0,1fr)) auto;
    padding-block:8px;
    border-bottom:1px solid #edf0f5;
  }
  .record-filters :deep(.el-select__wrapper) { min-height:36px }
}
@media (max-width: 620px) {
  .record-toolbar .record-filters.expanded { grid-template-columns:repeat(2,minmax(0,1fr)) }
  .record-filters :slotted(.filter-actions) { grid-column:1/-1; margin-left:0 }
  .record-filters :deep(.filter-actions .el-button) { flex:1 }
}
</style>
