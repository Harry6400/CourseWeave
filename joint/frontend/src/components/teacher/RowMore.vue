<script setup lang="ts">
import { ArrowDown } from '@element-plus/icons-vue'
defineProps<{ record: string }>()
</script>

<template>
  <el-dropdown trigger="click" placement="bottom-end" :persistent="false">
    <el-button class="row-more" link :aria-label="'更多操作 · ' + record">
      更多<el-icon><ArrowDown /></el-icon>
    </el-button>
    <template #dropdown>
      <el-dropdown-menu class="row-menu"><slot /></el-dropdown-menu>
    </template>
  </el-dropdown>
</template>

<style scoped>
.row-more { color:#526470; font-size:13px; min-height:28px }
.row-more .el-icon { margin-left:3px; font-size:12px }
.row-menu :deep(.danger:not(.is-disabled)) { color:var(--ws-red) }
</style>
