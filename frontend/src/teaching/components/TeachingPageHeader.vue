<script setup lang="ts">
import { Refresh } from '@element-plus/icons-vue'
import PageContext from './PageContext.vue'
import FindButton from '../navigation/FindButton.vue'

defineProps<{ title: string; description?: string; loading?: boolean; error?: string; courseId?: number; classId?: number; ordinary?: boolean }>()
defineEmits<{ retry: []; local: [id: string] }>()
</script>

<template>
  <header class="management-header">
    <PageContext :title="title" :note="description" :loading="loading" />
    <FindButton :ordinary="ordinary" :course-id="courseId" :class-id="classId" @local="$emit('local',$event)"/>
    <div v-if="$slots.trail" class="heading"><slot name="trail" /></div>
    <nav v-if="$slots.default" :aria-label="title + '快捷操作'"><slot /></nav>
  </header>
  <div v-if="error" class="management-error" role="alert">
    {{ error }}
    <el-button :loading="loading" :icon="Refresh" @click="$emit('retry')">重新加载</el-button>
  </div>
</template>

<style scoped>
.management-header,.management-error,nav { display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap }
.management-header { margin-bottom: 12px; }
nav { justify-content: flex-end; gap: 8px; min-width: 0; flex: 1 1 auto; }
nav :deep(a) { color: var(--blue); font-size: 13px; border-radius: 6px; padding: 6px 8px; text-decoration: none; }
nav :deep(a:hover) { background: var(--soft); }
nav :deep(.el-button) { min-height: 32px; padding-inline: 11px; font-size: 13px; border-radius: 7px; margin-left: 0; }
@container (max-width: 580px) { nav { justify-content: flex-start; } }
@media (pointer: coarse) { nav :deep(:is(a,button.el-button)) { min-height: 40px; } }
.management-error { color:#804600;background:#fff6e5;padding:12px 16px;font-size:14px;border-radius:10px;margin-bottom:14px }
.heading { min-width:0;overflow-wrap:anywhere }
.heading :deep(a) { color:var(--blue);display:inline-flex;align-items:center;gap:5px;font-size:13px;text-decoration:none;min-height:32px }
.heading :deep(a:hover) { text-decoration:underline }
</style>

<style src="./management.css"></style>
