<script setup lang="ts">
import { computed, ref, watch } from 'vue'

const props = defineProps<{ url: string; page: number }>()
const original = ref(false)
const unavailable = ref(false)
const image = computed(() =>
  /\/api\/resources\/v1\/editions\/[1-9]\d*\/content\/preview\/[0-9a-f]{32}$/.test(props.url)
    ? props.url + '/pages/' + props.page
    : '',
)
watch(() => [props.url, props.page], () => { original.value = false; unavailable.value = false })
</script>

<template>
  <div class="citation-page">
    <div class="page-controls">
      <span>原件第 {{ page }} 页</span>
      <button v-if="image && !unavailable" type="button" @click="original = !original">
        {{ original ? '只看引用页' : '翻阅完整 PDF' }}
      </button>
    </div>
    <p v-if="unavailable" role="status">单页预览不可用，已切换至 PDF 阅读器。</p>
    <img v-if="image && !original && !unavailable" :key="image" :src="image"
      :alt="'引用页 · 第 ' + page + ' 页'" @error="unavailable = true"
      @load="($event.target as HTMLImageElement).scrollIntoView?.({ block: 'nearest' })" />
    <object v-else :key="url + page" type="application/pdf" :data="url + '#page=' + page" aria-label="引用页">
      当前浏览器不支持内嵌 PDF，请对照原文摘录核对。
    </object>
  </div>
</template>

<style scoped>
.citation-page { margin: 12px 0; }
.page-controls { display: flex; justify-content: space-between; align-items: center; gap: 8px; flex-wrap: wrap; margin-bottom: 5px; color: var(--muted); }
.page-controls button { color: var(--blue); border: none; background: transparent; padding: 7px 2px; font: inherit; cursor: pointer; }
.page-controls button:focus-visible { outline: 2px solid var(--blue); outline-offset: 2px; }
img, object { display: block; width: 100%; max-height: min(54vh, 490px); background: var(--wash); object-fit: contain; border: 1px solid var(--line); }
object { height: min(50vh, 465px); }
</style>
