<script setup lang="ts">
import { onBeforeUnmount, shallowRef, ref, watch } from 'vue'
import { lessonSourceHistory, lessonLibraryError, type LessonSourceHistory } from '../api/lessonLibrary'

const props = defineProps<{ courseId: number; classId: number; id: number; version: number; disabled: boolean }>()
const labels = { ATTACHMENT: '附件', CITATION: '追问出处', MARKER: '旧引文标记，需核对' }
const history = shallowRef<LessonSourceHistory>()
const error = ref('')
const loading = ref(false)
let active: AbortController | undefined

function clear() {
  active?.abort()
  history.value = undefined
  error.value = ''
  loading.value = false
}
onBeforeUnmount(clear)
watch([() => props.courseId, () => props.classId, () => props.id, () => props.version], clear, { flush: 'sync' })

async function inspect() {
  if (loading.value || props.disabled) return
  clear()
  active = new AbortController()
  const { signal } = active
  loading.value = true
  try {
    const { data } = await lessonSourceHistory(props.courseId, props.classId, props.id, props.version, signal)
    if (!signal.aborted) history.value = data
  } catch (cause) {
    if (!signal.aborted) error.value = lessonLibraryError(cause)
  } finally {
    if (!signal.aborted) loading.value = false
  }
}
</script>

<template>
  <div>
    <el-button link type="primary" :loading="loading" :disabled="disabled" @click="inspect">
      核对本班教案库历史版本
    </el-button>
    <p v-if="error" role="alert">历史版本未核对。{{ error }}</p>
    <template v-if="history">
      <p v-if="history.partial" role="alert">部分历史版本无法核对，以下结果可能不完整。</p>
      <p>教案库中找到 {{ history.items.length }} 个相关版本。历史稿保留旧出处，复用时请重新核对。</p>
      <ul v-if="history.items.length">
        <li v-for="(item, i) in history.items" :key="i">
          {{ item.title }} · 教案第 {{ item.edition }} 版 · {{ labels[item.kind] }}
        </li>
      </ul>
    </template>
  </div>
</template>

<style scoped>
ul { max-height: 12rem; overflow-y: auto; padding-inline-start: 1.5em; overflow-wrap: anywhere }
[role="alert"] { color: #915014 }
</style>
