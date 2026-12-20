<script setup lang="ts">
import { computed } from 'vue'
import { Plus } from '@element-plus/icons-vue'
import { buildTitleHints } from './titleHints'
import type { MaterialIndex } from './materialPath'

const props = defineProps<{ index: MaterialIndex; title: string; file: string; disabled: boolean }>()
const tags = defineModel<string[]>({ required: true })
const suggest = computed(() => buildTitleHints(props.index.graph))
const hints = computed(() =>
  suggest
    .value(props.title, props.file)
    .filter((h) => !tags.value.includes(h.name) && !tags.value.includes('知识点 #' + h.id))
    .slice(0, 4),
)
</script>
<template>
  <div v-if="hints.length" class="suggestions" role="group" aria-label="根据标题和文件名推荐知识点">
    <small>可选关联</small>
    <button
      v-for="hit in hints"
      type="button"
      :key="hit.id"
      :disabled="disabled"
      :aria-label="'添加知识点 ' + hit.name + '，依据' + hit.reason"
      @click="tags = [...tags, hit.name]"
    >
      <el-icon><Plus /></el-icon>{{ hit.name }} <small>{{ hit.reason }}</small>
    </button>
  </div>
</template>
<style scoped>
.suggestions {
  display: flex;
  gap: 6px;
  align-items: center;
  flex-wrap: wrap;
  margin: 0 0 10px;
  color: #536573;
}
button {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  flex-wrap: wrap;
  border: 1px solid #bfdcd5;
  background: #f7fcfb;
  cursor: pointer;
  color: #0b695a;
  padding: 5px 9px;
  border-radius: 7px;
  line-height: 1.4;
  font-size: 13px;
  overflow-wrap: anywhere;
  max-width: 100%;
}
button:hover {
  background: #e5f5ef;
}
button:focus-visible {
  outline: 3px solid #12685b;
  outline-offset: 2px;
}
small {
  font-size: 12px;
  color: #536573;
}
</style>
