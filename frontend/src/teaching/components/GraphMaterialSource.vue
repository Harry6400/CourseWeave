<script setup lang="ts">
import { sample } from './graphMaterialExample'
import { computed, ref, watch } from 'vue'
import { Document, UploadFilled, Cpu, Connection } from '@element-plus/icons-vue'

const file = defineModel<File | undefined>()
const mode = defineModel<'local' | 'model'>('mode', { required: true })
const props = defineProps<{ busy: boolean; guidance?: string }>()
const tab = ref<'upload' | 'paste'>('upload')
const dragging = ref(false)
const problem = ref('')
const source = ref('')
const format = ref<'py' | 'md'>('py')
const supported = computed(() => '.pptx,.docx,.pdf,.txt,.md,.py' + (mode.value === 'local' ? ',.ipynb' : ''))
const chosen = ref<File | undefined>(file.value)

function upload(files?: FileList | null) {
  if (props.busy || !files) return
  dragging.value = false
  problem.value = ''
  chosen.value = undefined
  if (files.length !== 1) problem.value = '每次分析一份材料，请重新选择。'
  else if (!files[0].size) problem.value = '这份文件为空，请换一份。'
  else if (files[0].size > 20 * 1024 * 1024) problem.value = '材料超过 20 MB，请拆分后上传。'
  else if (!supported.value.split(',').some((s) => files[0].name.toLowerCase().endsWith(s)))
    problem.value = '文件类型不支持。Jupyter 笔记本请使用本地提取。'
  else chosen.value = files[0]
}
function select(event: Event) {
  const input = event.target as HTMLInputElement
  upload(input.files)
  input.value = ''
}
function example() {
  tab.value = 'paste'
  format.value = 'py'
  source.value = sample
}
watch([mode, tab], () => {
  problem.value = ''
  if (mode.value === 'model' && chosen.value?.name.toLowerCase().endsWith('.ipynb')) {
    chosen.value = undefined
    problem.value = 'Jupyter 笔记本仅支持本地提取。'
  }
})
watch([tab, chosen, source, format, mode], () => {
  file.value =
    tab.value === 'upload'
      ? chosen.value
      : source.value.trim()
        ? new File([source.value], '粘贴内容.' + format.value, { type: 'text/plain' })
        : undefined
})
</script>

<template>
  <fieldset :disabled="busy">
    <div class="strategies" role="group" aria-label="构图方式">
      <button type="button" :aria-pressed="mode === 'local'" @click="mode = 'local'">
        <el-icon><Cpu /></el-icon><strong>本地提取</strong>
        <small>识别 Python 术语和变量关联</small>
      </button>
      <button type="button" :aria-pressed="mode === 'model'" @click="mode = 'model'">
        <el-icon><Connection /></el-icon><strong>AI 构图</strong>
        <small>用已配置的模型提炼层级与关系</small>
      </button>
    </div>
    <div class="picker">
      <button type="button" :aria-pressed="tab === 'upload'" @click="tab = 'upload'">上传材料</button>
      <button type="button" :aria-pressed="tab === 'paste'" @click="tab = 'paste'">粘贴内容</button>
      <button type="button" class="sample" @click="example" v-if="!source.trim() && tab === 'paste'">
        试用双表案例
      </button>
    </div>
    <label
      class="drop"
      v-if="tab === 'upload'"
      :class="{ dragging }"
      @dragover.prevent="dragging = true"
      @dragleave="dragging = false"
      @drop.prevent="upload($event.dataTransfer?.files)"
    >
      <input type="file" :accept="supported" aria-label="选择课程材料" @change="select" />
      <el-icon><Document v-if="chosen" /><UploadFilled v-else /></el-icon>
      <strong>{{ chosen ? chosen.name : '点击选择或将单份材料拖到此处' }}</strong>
      <small>{{
        chosen
          ? Math.ceil(chosen.size / 1024) + ' KB · 点击重新选择'
          : 'PPTX、PDF、DOCX、TXT、MD、PY' + (mode === 'local' ? '、IPYNB' : '') + ' · 上限 20 MB'
      }}</small>
    </label>
    <template v-else>
      <div class="options">
        <label><input data-teaching-field type="radio" v-model="format" value="py" /> Python 代码</label>
        <label><input data-teaching-field type="radio" v-model="format" value="md" /> 大纲或讲义</label>
      </div>
      <textarea
        v-model="source"
        :spellcheck="false"
        rows="6"
        maxlength="240000"
        aria-label="粘贴教学内容"
        :placeholder="format === 'py' ? '粘贴 Python 源码，保留缩进和换行' : '粘贴课程大纲或讲义文字'"
      />
    </template>
    <p v-if="problem" role="alert">{{ problem }}</p>
    <p class="hint" v-if="mode === 'local'">
      在教学服务器分析，不执行代码，不调用模型。笔记本仅读取代码和 Markdown 单元格。请先移除个人信息与密钥。
    </p>
    <div class="confirm" v-else>
      <p v-if="guidance">已核准的教学侧重　{{ guidance }}</p>
      <p>先在教学服务器解析材料、检查疑似敏感内容并计算批次数。完成预检后，再决定是否发送给模型。</p>
    </div>
    <small>支持可提取文字的 PDF 和 UTF-8 文本，正文含定位标记最多 24 万字符。确认导入前不会修改图谱。</small>
  </fieldset>
</template>

<style scoped>
fieldset {
  min-width: 0;
  border: 0;
  padding: 0;
  margin: 0;
  display: grid;
  gap: 12px;
  font-size: 14px;
}
button {
  font: inherit;
  color: var(--muted);
  background: none;
  border: 0;
  cursor: pointer;
  padding: 0;
}
button:disabled {
  cursor: wait;
}
.strategies {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.strategies button {
  border: 1px solid #dce7fc;
  border-radius: 10px;
  text-align: left;
  padding: 12px 14px;
  line-height: 1.5;
}
.strategies .el-icon {
  vertical-align: middle;
  margin-right: 6px;
  font-size: 18px;
}
.strategies [aria-pressed='true'] {
  border-color: var(--blue);
  background: var(--soft);
  color: var(--blue);
  box-shadow: 0 0 0 1px var(--blue) inset;
}
small {
  display: block;
  color: var(--muted);
  font-size: 12px;
  margin-top: 3px;
}
.picker,
.options {
  display: flex;
  gap: 16px;
  align-items: center;
  flex-wrap: wrap;
}
.picker button {
  padding: 4px 0;
  border-bottom: 2px solid transparent;
}
.picker button[aria-pressed='true'] {
  color: var(--blue);
  font-weight: 600;
  border-color: currentColor;
}
.sample {
  color: var(--blue);
  margin-left: auto;
  font-size: 13px;
}
.drop {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  background: var(--wash);
  border: 1px dashed #849fdf;
  border-radius: 10px;
  min-height: 135px;
  padding: 15px;
  position: relative;
  cursor: pointer;
  text-align: center;
}
.drop .el-icon {
  font-size: 30px;
  color: var(--blue);
  margin: 0 0 6px;
}
.drop strong {
  max-width: 100%;
  overflow-wrap: anywhere;
}
.drop input {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  opacity: 0;
  cursor: pointer;
}
.drop:focus-within,
.drop:hover,
.dragging {
  background: var(--soft);
  border-color: var(--blue);
  outline: 2px solid #dce7fc;
}
input {
  accent-color: var(--blue);
  vertical-align: middle;
}
textarea {
  border: 1px solid #b8ccf5;
  border-radius: 8px;
  padding: 12px;
  font:
    13px/1.65 Consolas,
    monospace;
  resize: vertical;
  min-width: 0;
  color: var(--ink);
}
p {
  margin: 0;
}
.hint {
  color: var(--blue);
  font-size: 13px;
}
.confirm,
p[role='alert'] {
  background: #fff6e5;
  color: #804600;
  padding: 10px 13px;
  border-radius: 8px;
  font-size: 13px;
}
@media (max-width: 540px) {
  .strategies button {
    padding: 8px;
  }
  .strategies {
    gap: 6px;
  }
  .picker {
    gap: 10px;
  }
  .drop {
    min-height: 95px;
  }
  .drop input {
    min-width: 0;
  }
}
</style>
