<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{ code: string }>()
// Only curated one-line literals need highlighting. Vue renders the text, including operators, verbatim.
const parts = computed(() =>
  props.code.split(
    /("(?:\\.|[^"\\])*"|\b(?:None|True|False|for|in|if|not|from|import)\b|\b\d+\b|\b\w+(?=\())/g,
  ),
)
function color(word: string, index: number) {
  if (index % 2 === 0) return
  if (word.startsWith('"')) return 'literal'
  if (/^\d/.test(word)) return 'number'
  return /^(None|True|False|for|in|if|not|from|import)$/.test(word) ? 'keyword' : 'fn'
}
</script>
<template>
  <pre><code><span v-for="(text,i) in parts" :key="i" :class="color(text,i)">{{ text }}</span></code></pre>
</template>
<style scoped>
pre,
code {
  font:
    clamp(15px, 1.33vw, 26px) / 1.85 Consolas,
    'Cascadia Mono',
    'Courier New',
    monospace;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  font-variant-ligatures: none;
  color: var(--wash);
  margin: 0;
}
.literal {
  color: #b8ccf5;
}
.keyword {
  color: #d7b9ff;
}
.number {
  color: #ffd398;
}
.fn {
  color: #9cd4ff;
}
</style>
