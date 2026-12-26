<script setup lang="ts">
import TeachingSelect from '../../components/TeachingSelect.vue'
import { computed, reactive } from 'vue'
import { topics, type TopicId, type Input } from './catalog'
import { trace } from './traces'

const props = defineProps<{ topic: TopicId; input: Input }>()
const emit = defineEmits<{ apply: [value: Input]; cancel: [] }>()
const task = computed(() => topics[props.topic])
const draft = reactive({ ...props.input })

const error = computed(() => {
  try {
    trace(props.topic, draft)
    return ''
  } catch (e) {
    return e instanceof Error ? e.message : '请核对输入。'
  }
})

function apply() {
  const { first, second, mode } = draft
  if (!error.value) emit('apply', { first, second, mode })
}
</script>
<template>
  <form class="lab-editor" @submit.prevent="apply">
    <h3>用什么数据推演？</h3>
    <p>只填写合成数据。应用后会清除当前预测并返回第一步。</p>
    <div class="lab-actions">
      <button
        v-for="example in task.presets"
        :key="example.title"
        type="button"
        @click="Object.assign(draft, example)"
      >
        {{ example.title }}
      </button>
    </div>
    <label v-if="task.options.length"
      >对照方式
      <TeachingSelect label="对照方式" v-model="draft.mode"
        :options="task.options.map(([value, label]) => ({ value, label }))" />
    </label>
    <label
      >{{ task.first }}<input v-model="draft.first" maxlength="80" autocomplete="off" spellcheck="false"
    /></label>
    <label v-if="task.second"
      >{{ task.second }}
      <input v-model="draft.second" maxlength="80" autocomplete="off" spellcheck="false" />
    </label>
    <p>{{ task.hint }}</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <div class="lab-actions">
      <button type="button" @click="emit('cancel')">保留原输入</button>
      <button class="lab-primary" :disabled="!!error">应用并重新预测</button>
    </div>
  </form>
</template>
<style scoped>
.lab-editor {
  max-width: 680px;
  margin: 24px auto;
  color: var(--ink);
  line-height: 1.65;
}
.lab-editor h3 {
  margin: 0 0 6px;
  font-size: 1.2em;
}
.lab-editor label {
  display: grid;
  gap: 7px;
  margin: 16px 0;
  font-weight: 600;
}
.lab-editor .teaching-select { width: 100%; }
.lab-editor input {
  width: 100%;
  border: 1px solid #ced9ed;
  border-radius: 8px;
  padding: 0.6em 0.8em;
  background: white;
  color: inherit;
  font: inherit;
  font-weight: 400;
  box-sizing: border-box;
}
.lab-editor input {
  font-family: Consolas, monospace;
}
.lab-editor p {
  margin: 10px 0 16px;
  color: var(--muted);
}
.lab-editor p[role='alert'] {
  color: #9a4b12;
}
</style>
