<script setup lang="ts">
import { computed, ref, useId, watch } from 'vue'
import { ArrowRight, Upload } from '@element-plus/icons-vue'
import { inspect, type Match } from '../../api/teaching'
import SourceExcerpt from '../shared/SourceExcerpt.vue'

const props = defineProps<{ file: File }>()
const selected = defineModel<number[]>({ required: true })
const chosen = ref<Record<number, number>>({})
const currentId = ref<number>()
const hits = ref<Match[]>([])
const loading = ref(false)
const message = ref('')
const video = computed(() => /\.(mkv|mp4|webm|mov|m4v|avi)$/i.test(props.file.name))
const active = computed(() => hits.value.find(hit => hit.id === currentId.value))
const sources = (hit: Match) => [hit.evidence, ...(hit.alternatives || [])]
const groupId = useId()

function locationSummary(hit: Match) {
  const matches = sources(hit)
  const pages = [...new Set(matches.map(source => source.location))]
  if (pages.every(page => /^第\d+页$/.test(page))) {
    return '第' + pages.map(page => page.slice(1, -1)).join('、') + '页'
  }
  return matches[chosen.value[hit.id] ?? 0]?.location
}

defineExpose({
  matches: () => hits.value.map(hit => ({
    id: hit.id, name: hit.name, evidence: sources(hit)[chosen.value[hit.id] ?? 0],
  })),
})

let generation = 0
async function find(file?: File) {
  const ticket = ++generation
  chosen.value = {}
  currentId.value = undefined
  hits.value = []
  message.value = ''
  loading.value = false
  if (!file || !/\.(pdf|pptx|docx|txt|md|py|csv|srt|vtt)$/i.test(file.name)) return
  loading.value = true
  try {
    const result = await inspect(file)
    if (ticket !== generation) return
    hits.value = result.matches
    currentId.value = hits.value.find(hit => selected.value.includes(hit.id))?.id ?? hits.value[0]?.id
    if (!hits.value.length) message.value = '未匹配到已确认知识点，可手动关联'
  } catch {
    if (ticket === generation) message.value = '无法提取正文，可手动关联知识点'
  } finally {
    if (ticket === generation) loading.value = false
  }
}
watch(() => props.file, find, { immediate: true })
function toggle(id: number) {
  currentId.value = id
  selected.value = selected.value.includes(id) ? selected.value.filter(k => k !== id) : [...selected.value, id]
}
</script>

<template>
  <section class="tag-results" aria-label="推荐知识点">
    <header>
      <h3>推荐知识点 <span v-if="hits.length">{{hits.length}}</span></h3>
      <el-upload v-if="video" accept=".vtt,.srt" :auto-upload="false" :show-file-list="false"
        :on-change="(f:{raw?:File})=>find(f.raw)">
        <el-button :icon="Upload" size="small">{{hits.length?'更换字幕':'选择字幕'}}</el-button>
      </el-upload>
      <small v-else-if="hits.length">勾选知识点，点出处看原文</small>
    </header>
    <p v-if="loading" class="hint" role="status">正在分析正文…</p>
    <p v-else-if="message" class="hint" role="status">{{message}}</p>
    <p v-else-if="!hits.length" class="hint">
      {{video?'选择 SRT 或 VTT 字幕后，可按时间定位知识点。':'此文件暂不支持正文分析，可手动关联知识点。'}}
    </p>
    <template v-else>
      <div class="matches">
        <div v-for="hit in hits" :key="hit.id" class="match-row" :class="{current:active===hit}">
          <el-checkbox :model-value="selected.includes(hit.id)" @change="toggle(hit.id)">{{hit.name}}</el-checkbox>
          <button type="button" :aria-pressed="active===hit" :aria-label="'查看'+hit.name+'原文'"
            :aria-controls="groupId" @click="currentId=hit.id">
            <span>{{locationSummary(hit)}}</span>
            <small v-if="hit.alternatives?.length">{{sources(hit).length}} 处</small>
            <el-icon><ArrowRight/></el-icon>
          </button>
        </div>
      </div>
      <section v-if="active" :id="groupId" class="passages" :aria-label="active.name+'引用位置'">
        <header>
          <h4>原文定位 <span>{{active.name}}</span></h4>
          <el-button v-if="!selected.includes(active.id)" link type="primary" @click="toggle(active.id)">关联此项</el-button>
          <small v-else-if="active.alternatives?.length">选择一处引用</small>
        </header>
        <template v-if="active.alternatives?.length">
          <label v-for="(source,index) in sources(active)" :key="index" class="passage">
            <input type="radio" :name="groupId" :value="index" :checked="(chosen[active.id]??0)===index"
              @change="chosen[active.id]=index"/>
            <SourceExcerpt :label="source.location" :term="active.name" :text="source.text"/>
          </label>
        </template>
        <SourceExcerpt v-else :label="active.evidence.location" :term="active.name" :text="active.evidence.text"/>
      </section>
    </template>
  </section>
</template>

<style scoped>
.tag-results { min-width:0; display:flex; flex-direction:column; gap:12px; color:#20363e; font-size:14px; overflow-wrap:anywhere; container-type:inline-size }
header { display:flex; align-items:center; justify-content:space-between; gap:6px 12px; flex-wrap:wrap }
h3,h4 { margin:0; line-height:1.5 }
h3 { font-size:16px }
h3 span { margin-left:4px; color:var(--el-color-primary); font-size:14px }
h4 { font-size:14px }
h4 span { margin-left:6px; color:var(--el-color-primary) }
small,.hint { color:#607380; font-size:13px; line-height:1.6 }
.hint { padding:22px 14px; margin:0; background:#f6f8fa; border-radius:9px; text-align:center }
.matches { min-width:0; max-height:294px; overflow:auto; scrollbar-width:thin; scrollbar-color:#bdcfcc transparent }
.match-row { display:flex; align-items:center; gap:6px; border-bottom:1px solid #edf0f5; min-height:40px; padding:0 12px }
.match-row:hover { background:#f6faf9 }
.match-row.current { background:#eaf6f3; box-shadow:inset 3px 0 var(--el-color-primary) }
.match-row .el-checkbox { margin:0; flex:1; min-width:0; white-space:normal; height:auto; padding-block:9px; color:#20363e }
.match-row :deep(.el-checkbox__label) { line-height:1.5; font-weight:600; min-width:0 }
.match-row button { display:flex; flex-wrap:wrap; gap:4px 10px; align-items:center; justify-content:flex-end; max-width:52%; padding:8px 0; font:inherit; font-size:13px; color:#526570; cursor:pointer; background:none; border:0 }
.match-row button:focus-visible { outline:2px solid var(--el-color-primary); outline-offset:1px }
.match-row button:hover,.match-row button[aria-pressed=true] { color:var(--el-color-primary); font-weight:600 }
.passages { padding:14px; background:#f6f8fa; border-radius:10px }
.passages header { margin-bottom:8px }
.passage { display:flex; align-items:flex-start; gap:10px; padding-block:8px; cursor:pointer }
.passage + .passage { border-top:1px solid #e1e8ed }
.passage input { flex:none; accent-color:var(--el-color-primary); width:15px; height:15px; margin:4px 0 0; cursor:pointer }
.passages .source-excerpt { margin:0; line-height:1.6; gap:5px 10px; flex:1; min-width:0 }
@container (min-width:405px) {
  .passages .source-excerpt { grid-template-columns:fit-content(32%) minmax(0,1fr); align-items:start }
}
@container (max-width:360px) {
  .match-row { padding-inline:7px }
  .match-row button { gap:4px }
  .passages { padding:10px }
}
</style>
