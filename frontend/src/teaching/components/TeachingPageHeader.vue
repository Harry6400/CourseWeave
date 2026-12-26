<script setup lang="ts">
import { Refresh } from '@element-plus/icons-vue'
import FindButton from '../navigation/FindButton.vue'

defineProps<{ title: string; description?: string; loading?: boolean; error?: string; courseId?: number; classId?: number; ordinary?: boolean }>()
defineEmits<{ retry: []; local: [id: string] }>()
</script>

<template>
  <header class="management-header">
    <div class="heading">
      <slot name="trail" />
      <div class="module-title">
        <h1>{{ title }}</h1>
        <FindButton :ordinary="ordinary" :course-id="courseId" :class-id="classId" @local="$emit('local',$event)"/>
      </div>
      <p v-if="description" aria-live="polite">{{ loading ? '正在加载…' : description }}</p>
    </div>
    <nav v-if="$slots.default" :aria-label="title + '快捷操作'"><slot /></nav>
  </header>
  <div v-if="error" class="management-error" role="alert">
    {{ error }}
    <el-button :loading="loading" :icon="Refresh" @click="$emit('retry')">重新加载</el-button>
  </div>
</template>

<style scoped>
.management-header,.management-error,nav { display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap }
.management-header { margin-bottom:20px }
.module-title{display:flex;align-items:center;gap:14px;flex-wrap:wrap}
h1 { font-size:clamp(22px,2vw,26px);color:var(--ink);line-height:1.3;margin:0 }
p { font-size:14px;color:var(--muted);margin:6px 0 0;line-height:1.5 }
nav { justify-content:flex-start;gap:8px }
nav :deep(a) { color:var(--blue);background:#fff;border:1px solid #b8ccf5;font-size:14px;border-radius:8px;padding:8px 14px;text-decoration:none }
nav :deep(a:hover) { background:var(--soft);border-color:#486fd0 }
.management-error { color:#804600;background:#fff6e5;padding:12px 16px;font-size:14px;border-radius:10px;margin-bottom:14px }
.heading { min-width:0;overflow-wrap:anywhere }
.heading :deep(a) { color:var(--blue);display:inline-flex;align-items:center;gap:5px;font-size:13px;text-decoration:none;margin-bottom:7px }
.heading :deep(a:hover) { text-decoration:underline }
</style>

<style src="./management.css"></style>
