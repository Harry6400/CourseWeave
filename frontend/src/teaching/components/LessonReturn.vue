<script setup lang="ts">
import { computed, inject } from 'vue'
import { routerKey } from 'vue-router'
import { lessonReturn } from '../flow/lessonReturn'

const props = defineProps<{ courseId: number; classId: number; version: number }>()
const router = inject(routerKey, null)
const link = computed(() => router?.currentRoute &&
  lessonReturn(router.currentRoute.value, props.courseId, props.classId, props.version))
</script>
<template>
  <RouterLink v-if="link" :to="link.path" replace>
    返回第 {{ link.period }} 课 · 每课 {{ link.duration }} 分钟
  </RouterLink>
</template>
