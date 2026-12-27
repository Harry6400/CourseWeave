<script setup lang="ts">
import { ref, watch } from 'vue'
import { findMentions, type ResourceMention } from '../api/resources'
import { errorMessage } from './materialSource'

const props = defineProps<{ courseId: number; file: File; selected: number[]; disabled: boolean }>()
const emit = defineEmits<{ toggle: [number] }>()
const results = ref<ResourceMention[]>([])
const message = ref('')
const busy = ref(false)
let generation = 0

watch([() => props.courseId, () => props.file], () => {
  ++generation
  busy.value = false
  message.value = ''
  results.value = []
}, { flush: 'sync' })

async function check() {
  if (busy.value || props.disabled) return
  const current = ++generation
  busy.value = true
  results.value = []
  message.value = ''
  try {
    const { data } = await findMentions(props.courseId, props.file)
    if (current !== generation) return
    results.value = data
    message.value = data.length ? '勾选后关联，保存资料时生效。' : '正文没有命中已有知识点，可手动选择。'
  } catch (err) {
    if (current === generation) message.value = errorMessage(err, '正文读取失败，可手动关联。')
  } finally {
    if (current === generation) busy.value = false
  }
}
</script>

<template>
  <section class="mentions" aria-label="从原文核对知识点">
    <el-button :loading="busy" :disabled="disabled" @click="check">查找正文中的知识点</el-button>
    <span role="status">{{ message || '本机临时读取，仅用于查找，暂不保存原件。' }}</span>
    <div v-if="results.length">
      <label v-for="item in results" :key="item.nodeId">
        <input data-teaching-field type="checkbox" :checked="selected.includes(item.nodeId)" :disabled="disabled" @change="emit('toggle', item.nodeId)">
        <b>{{ item.name }}</b> · {{ item.location }} · 共 {{ item.fragmentCount }} 处
        <q>{{ item.quote }}</q>
      </label>
    </div>
  </section>
</template>

<style scoped>
.mentions { font-size: 13px; color: var(--muted); margin: 0 0 14px }
.mentions span { margin-inline-start: 8px }
.mentions div { max-height: 180px; overflow-y: auto; padding: 6px 0 }
label { display: block; cursor: pointer; border-bottom: 1px solid #dce7fc; padding: 6px 0 }
input { accent-color: var(--blue) }
b { color: var(--blue-dark) }
q { display: block; padding-left: 23px; overflow-wrap: anywhere }
</style>
