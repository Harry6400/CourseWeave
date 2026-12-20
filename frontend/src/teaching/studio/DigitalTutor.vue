<script setup lang="ts">
import { computed, defineAsyncComponent, onMounted, onUnmounted, nextTick, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Connection, Refresh, CopyDocument, Histogram, ArrowRight } from '@element-plus/icons-vue'
import { downloadJson } from '../api/studio'
import type { Cue } from './lesson'
import TutorAvatar from './TutorAvatar.vue'
import { pickedExamples, lectureSteps } from './design/lessonExamples'
import type { KnowledgeNodeRecord } from '../api/knowledge'
import { topics, type TopicId } from './lab/catalog'

const props = defineProps<{ nodes?: KnowledgeNodeRecord[]; selected?: number[]; initialTopic?: string }>()
const picked = ref(props.initialTopic)
const matches = computed(() => pickedExamples(props.nodes ?? [], props.selected ?? []))
const example = computed(() => matches.value.find((c) => c.topic === picked.value) ?? matches.value[0])
const cues = computed(() => (example.value ? lectureSteps(example.value) : []))
const fits = computed(
  () => cues.value.length > 0 && cues.value.every((c) => c.code.length <= 240 && c.caption.length <= 360),
)
const script = defineModel<Cue[]>({ required: true })
const emit = defineEmits<{ save: [] }>()
const PythonLab = defineAsyncComponent(() => import('./lab/PythonLab.vue'))
const experiment = ref<TopicId>()
const icons = { join: Connection, loop: Refresh, alias: CopyDocument, group: Histogram }
function append(cues: Cue[]) {
  if (cues.length + script.value.length > 24) return
  script.value = [...script.value, ...cues]
  ElMessage.success('已追加 ' + cues.length + ' 步，请核稿后保存到本班。')
}
const show = ref(false),
  avatar = ref(true),
  speaking = ref(false)
const index = ref(0),
  voices = ref<SpeechSynthesisVoice[]>([])
const line = computed(() => script.value[index.value])
const ready = computed(
  () => script.value.length > 0 && script.value.every((c) => c.code.trim() && c.caption.trim()),
)
const synth = typeof window === 'undefined' ? undefined : window.speechSynthesis
const refresh = () => {
  voices.value = synth?.getVoices().filter((v) => v.localService && /^zh/i.test(v.lang)) ?? []
}
onMounted(() => {
  refresh()
  synth?.addEventListener?.('voiceschanged', refresh)
})
onUnmounted(() => {
  stop()
  synth?.removeEventListener?.('voiceschanged', refresh)
})
function demo() {
  script.value = [
    {
      code: 'keys = ["线路", "日期"]',
      caption: '先看 keys。为什么同一天还要区分线路？请先预测删掉线路会发生什么。',
    },
    {
      code: 'unique = alarms.drop_duplicates(keys)',
      caption: '同一路线同一天有两条不同的告警。执行这一行会丢掉哪条信息？',
    },
    {
      code: 'sample = trips.merge(unique, on="日期")',
      caption: '现在只按日期匹配。即使得到六行，能证明每条告警都对应正确的线路吗？',
    },
    {
      code: 'actual = trips.merge(alarms, on=keys)',
      caption: '保留原始告警并按两个键连接。用左右表的行号核对刚才的判断，再换成门店数据试一次。',
    },
  ]
}
let token = 0
function stop() {
  token++
  if (speaking.value) synth?.cancel()
  speaking.value = false
}
const source = ref<HTMLElement>()
function startTrial() {
  move(0)
  show.value = true
}
function move(i: number) {
  stop()
  index.value = i
  void nextTick(() => {
    if (source.value) source.value.scrollTop = source.value.scrollHeight
  })
}
function speak() {
  if (!voices.value.length || !synth || !line.value || speaking.value) return
  const utterance = new SpeechSynthesisUtterance(line.value.caption)
  utterance.voice = voices.value[0]
  utterance.lang = utterance.voice.lang
  utterance.rate = 0.95
  const id = ++token
  utterance.onend = () => {
    if (id === token) speaking.value = false
  }
  utterance.onerror = () => {
    if (id === token) {
      speaking.value = false
      ElMessage.warning('朗读不可用，可继续使用字幕')
    }
  }
  speaking.value = true
  synth.speak(utterance)
}
</script>
<template>
  <section class="tutor-card" aria-label="图谱试讲">
    <TutorAvatar aria-hidden="true" />
    <div>
      <strong>数字助教试讲</strong>
      <select
        v-if="matches.length > 1"
        aria-label="试讲知识点"
        :value="example?.topic"
        @change="picked = ($event.target as HTMLSelectElement).value"
      >
        <option v-for="entry in matches" :key="entry.topic">{{ entry.topic }}</option>
      </select>
      <p v-if="example">{{ example.topic }} · {{ example.question }}</p>
      <p v-else>从下方实验开始，或在任务设计中选择有预测例题的知识点。</p>
      <small>教师控制节奏，学生先预测，再揭晓和换题。支持字幕和设备上的中文语音。</small>
    </div>
    <div v-if="example" class="use-example">
      <el-button type="primary" :disabled="!fits || script.length + cues.length > 24" @click="append(cues)">
        追加 {{ cues.length }} 步讲稿
      </el-button>
      <small v-if="script.length + cues.length > 24">需留出 {{ cues.length }} 个空位</small>
      <small v-else-if="!fits">示例过长，请分步撰写</small>
      <small v-else>保留已有 {{ script.length }} 步</small>
    </div>
  </section>
  <section class="launch" aria-label="Python 推演台">
    <div class="launch-head">
      <strong>Python 推演台</strong>
      <span>选一个实验，先预测，再逐步核对。可改输入、换题或生成讲稿。</span>
    </div>
    <div class="examples">
      <button
        v-for="(item, id) in topics"
        :key="id"
        type="button"
        :aria-label="item.title"
        @click="experiment = id"
      >
        <span
          ><el-icon><component :is="icons[id]" /></el-icon>{{ item.title }}<el-icon><ArrowRight /></el-icon
        ></span>
        <small>{{ item.question }}</small>
      </button>
    </div>
  </section>
  <PythonLab
    v-if="experiment"
    :start="experiment"
    :remaining="24 - script.length"
    @append="append"
    @close="experiment = undefined"
  />
  <strong>本班讲稿 · {{ script.length }} / 24 步</strong>
  <p>教师先写代码与讲稿，每行说完后停下来让学生预测。代码只用于展示。演示前请移除个人信息、答案和密钥。</p>
  <div class="tools">
    <el-button v-if="!script.length" @click="demo">试用告警示例</el-button>
    <el-button :disabled="script.length >= 24" @click="script.push({ code: '', caption: '' })"
      >新增一步</el-button
    >
    <el-button :disabled="!ready" @click="emit('save')">保存到本班</el-button>
  </div>
  <div class="line" v-for="(step, i) in script" :key="i">
    <div class="tools">
      <strong>第 {{ i + 1 }} 步</strong><el-button link @click="script.splice(i, 1)">移除</el-button>
    </div>
    <el-input
      v-model="step.code"
      type="textarea"
      :autosize="{ minRows: 1, maxRows: 8 }"
      :aria-label="'第 ' + (i + 1) + ' 步代码'"
      maxlength="240"
      placeholder="要聚焦的代码行"
    />
    <el-input
      :aria-label="'第 ' + (i + 1) + ' 步讲稿'"
      v-model="step.caption"
      maxlength="360"
      type="textarea"
      placeholder="解释变量变化，留下一个可以检验的预测问题。"
    />
  </div>
  <div class="tools" style="margin-top: 12px">
    <el-button type="primary" :disabled="!ready" @click="startTrial">已核稿，开始试讲</el-button>
    <el-button :disabled="!ready" @click="downloadJson('逐行讲稿', script)">导出讲稿</el-button>
  </div>
  <el-dialog v-model="show" title="逐行讲解" fullscreen modal-class="studio-private" @close="stop">
    <div v-if="line" class="stage">
      <div class="tools">
        <el-switch v-model="avatar" active-text="数字助教" inactive-text="纯文本" @change="stop" />
        <small>第 {{ index + 1 }} / {{ script.length }} 步 · 等待教师切换</small>
      </div>
      <div ref="source" class="source" aria-label="讲解代码">
        <div v-for="(c, i) in script.slice(0, index + 1)" :key="i" :class="{ active: i === index }">
          <b>{{ i + 1 }}</b
          ><code>{{ c.code }}</code>
        </div>
      </div>
      <div class="voice">
        <TutorAvatar v-if="avatar" :speaking="speaking" />
        <div role="status">{{ line.caption }}</div>
      </div>
      <div class="tools">
        <el-button :disabled="!index" @click="move(index - 1)">上一步</el-button>
        <el-button v-if="avatar && voices.length" @click="speaking ? stop() : speak()">{{
          speaking ? '停止' : '本机朗读'
        }}</el-button>
        <el-button type="primary" @click="index + 1 === script.length ? (show = false) : move(index + 1)">{{
          index + 1 === script.length ? '结束试讲' : '下一步'
        }}</el-button>
      </div>
      <p v-if="avatar && !voices.length">未检测到本机中文语音，可使用字幕讲解。</p>
    </div>
  </el-dialog>
</template>
<style scoped>
.tutor-card {
  display: flex;
  align-items: center;
  gap: 14px 22px;
  flex-wrap: wrap;
  margin-bottom: 16px;
  padding: 16px 20px;
  border-radius: 12px;
  background: linear-gradient(112deg, var(--soft), #f1f7ff);
  border: 1px solid #dce7fc;
}
.tutor-card > div:first-of-type {
  flex: 1 1 250px;
  min-width: 0;
}
.tutor-card strong {
  font-size: 18px;
  color: var(--blue-dark);
}
.tutor-card select {
  border: 1px solid #b8ccf5;
  background: #fff;
  color: var(--blue);
  padding: 6px 10px;
  border-radius: 7px;
  margin-left: 10px;
  max-width: 95%;
}
.tutor-card p {
  font-size: 15px;
  font-weight: 550;
  color: var(--blue-dark);
}
.tutor-card .use-example {
  display: grid;
  gap: 5px;
}
.use-example small {
  text-align: center;
}
.launch {
  margin-bottom: 18px;
  padding: 16px;
  border: 1px solid #b8ccf5;
  background: var(--wash);
  border-radius: 12px;
  color: var(--ink);
}
.launch-head {
  display: flex;
  align-items: center;
  gap: 6px 16px;
  flex-wrap: wrap;
  line-height: 1.55;
}
.launch-head span {
  font-size: 14px;
  color: var(--muted);
}
.examples {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(205px, 100%), 1fr));
  gap: 10px;
  margin-top: 14px;
}
.examples button {
  cursor: pointer;
  display: grid;
  align-content: start;
  gap: 7px;
  text-align: left;
  background: white;
  padding: 14px;
  border: 1px solid #dce7fc;
  border-radius: 10px;
  color: var(--blue-dark);
  font: inherit;
}
.examples button:hover,
.examples button:focus-visible {
  border-color: var(--blue);
  box-shadow: 0 3px 12px #12484210;
}
.examples button:focus-visible {
  outline: 2px solid var(--blue);
  outline-offset: 2px;
}
.examples span {
  font-weight: 600;
  display: flex;
  align-items: center;
  gap: 9px;
  font-size: 15px;
}
.examples .el-icon:first-child {
  background: var(--soft);
  color: var(--blue);
  padding: 6px;
  box-sizing: content-box;
  border-radius: 7px;
  font-size: 18px;
}
.examples button:nth-child(2) .el-icon:first-child {
  color: #3a69b9;
  background: #e9f1ff;
}
.examples button:nth-child(3) .el-icon:first-child {
  color: #8154ad;
  background: #f2edfc;
}
.examples button:nth-child(4) .el-icon:first-child {
  color: #995b19;
  background: #fff2de;
}
.examples .el-icon:last-child {
  margin-left: auto;
  color: var(--blue);
}
.examples small {
  color: var(--muted);
  font-size: 13px;
  margin: 0;
}
.stage {
  padding: clamp(6px, 3vw, 42px);
  max-width: 1020px;
  margin: auto;
}
.line .el-input {
  margin: 6px 0;
}
.stage .voice {
  font-size: clamp(17px, 2vw, 26px);
}
.stage .source div {
  font-size: clamp(15px, 1.8vw, 22px);
}
.source {
  background: var(--ink);
  color: #ced9ed;
  border-radius: 12px;
  overflow: auto;
  padding: 14px 0;
  margin: 18px 0;
  max-height: 36vh;
}
.source div {
  padding: 8px 18px;
  display: flex;
  gap: 18px;
  line-height: 1.65;
  font-size: 16px;
}
.source code {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.source b {
  opacity: 0.7;
}
.source .active {
  background: var(--blue);
  color: white;
  border-left: 4px solid #849fdf;
  padding-left: 14px;
}
.voice {
  display: flex;
  align-items: center;
  gap: 16px;
  line-height: 1.8;
  font-size: 18px;
  color: var(--ink);
  overflow-wrap: anywhere;
  margin: 20px 0;
}
.voice svg {
  flex-shrink: 0;
}
</style>
