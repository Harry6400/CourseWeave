<script setup lang="ts">
import { computed, inject, nextTick, onMounted, onUnmounted, ref, useId, watch } from 'vue'
import { routerKey } from 'vue-router'
import { Search, ArrowRight, Close, School, Reading, DataAnalysis, Monitor, Guide } from '@element-plus/icons-vue'
import { courseItems, directory, groups, nextTask, type Entry, type Scope } from './catalog'
import { makeIndex } from './search'
import { isShortcut } from './shortcut'

const props = defineProps<{ scope: Scope; compact?: boolean }>()
const emit = defineEmits<{ close: []; local: [id: string] }>()
const router = inject(routerKey, undefined)
const uid = useId()
const input = ref<HTMLInputElement>()
const query = ref('')
const expanded = ref(false)
const current = ref(0)
const icons = [School, Reading, Monitor, DataAnalysis]
const favourites = [
  ['course', 'rooms', 'students'], ['upload', 'planner', 'design'],
  ['ask', 'walk', 'observe'], ['radar', 'retests', 'research'],
]
const tools = computed(() => directory(props.scope))
const index = computed(() => makeIndex([...tools.value, ...courseItems(props.scope)]))
const searching = computed(() => !!query.value.trim())
const hits = computed(() => searching.value ? index.value(query.value) : [])
const sections = computed(() => groups.map((name, i) => {
  const links = tools.value.filter(t => t.group === name)
  const order = (id: string) => favourites[i].includes(id) ? favourites[i].indexOf(id) : 10
  return { name, icon: icons[i], links: links.sort((a, b) => order(a.id) - order(b.id)) }
}).filter(g => g.links.length))
const suggestion = computed(() => {
  const next = nextTask(props.scope)
  const task = next && tools.value.find(t => t.id === next.id)
  if (next && task) return { why: next.why, task }
})
watch(hits, () => { current.value = 0 }, { flush: 'sync' })
const active = computed(() => hits.value[current.value] && uid + '-hit-' + current.value)
function clear() {
  query.value = ''
  input.value?.focus()
}
function go(entry: Entry) {
  if (!router) return
  emit('close')
  if (props.compact && router.currentRoute.value.path === entry.to.path) {
    emit('local', entry.id)
    return
  }
  void router.push(entry.to)
}
function keyboard(e: KeyboardEvent) {
  if (e.isComposing || e.keyCode === 229 || e.altKey || e.ctrlKey || e.metaKey) return
  if (e.key === 'Escape' && query.value) {
    e.preventDefault()
    e.stopPropagation()
    clear()
    return
  }
  const size = hits.value.length
  if (!size) return
  if (e.key === 'Enter') {
    e.preventDefault()
    go(hits.value[current.value].entry)
  } else if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
    e.preventDefault()
    current.value = (current.value + (e.key === 'ArrowDown' ? 1 : -1) + size) % size
    void nextTick(() => active.value && document.getElementById(active.value)?.scrollIntoView?.({ block: 'nearest' }))
  }
}
function shortcut(e: KeyboardEvent) {
  if (!isShortcut(e)) return
  e.preventDefault()
  input.value?.focus()
  input.value?.select()
}
onMounted(() => {
  if (props.compact) input.value?.focus()
  else window.addEventListener('keydown', shortcut)
})
onUnmounted(() => window.removeEventListener('keydown', shortcut))
</script>

<template>
  <div class="finder" :class="{ compact }" role="search" aria-label="教学功能索引">
    <div class="find">
      <el-icon><Search /></el-icon>
      <input ref="input" v-model="query" type="text" aria-label="查找教学功能" role="combobox" :autofocus="compact"
        :placeholder="compact || !scope.overview ? '搜索功能，如导入名单、课堂预演' : '搜索功能、知识点或最近上传的资料'"
        spellcheck="false" maxlength="80" autocomplete="off" aria-autocomplete="list" aria-haspopup="listbox"
        :aria-expanded="searching" :aria-controls="uid" :aria-activedescendant="active" @keydown="keyboard"/>
      <button v-if="query" aria-label="清空搜索" @click="clear"><el-icon><Close /></el-icon></button>
      <kbd v-else-if="!compact">Ctrl K</kbd>
    </div>
    <div class="body">
      <div v-show="searching">
        <div class="line" role="status">{{ hits.length ? '最佳匹配 · ' + hits.length + ' 项' : '没有匹配项，试试「例题」「导入学生」或「课时」' }}
          <span v-if="hits.length">↑ ↓ 选择　Enter 打开</span>
        </div>
        <div :id="uid" role="listbox" aria-label="匹配的功能与课程内容" class="results">
          <div v-for="({ entry, score }, i) in hits" :key="entry.id" :id="uid + '-hit-' + i"
            role="option" :aria-selected="i === current" @pointermove="current = i" @click="go(entry)">
            <b>{{ entry.name }}</b>
            <small v-if="score < 70">近似</small>
            <span>{{ entry.place }}</span><el-icon><ArrowRight/></el-icon>
          </div>
        </div>
        <button v-if="!hits.length" class="more" @click="expanded = true; clear()">浏览全部功能</button>
      </div>
      <template v-if="!searching">
        <div class="line">
          <strong>按教学任务查找</strong>
          <button class="more" :aria-expanded="expanded" @click="expanded = !expanded">
            {{ expanded ? '收起' : '全部 ' + tools.length + ' 项' }} <el-icon><ArrowRight/></el-icon>
          </button>
        </div>
        <div class="groups">
          <div v-for="group in sections" :key="group.name">
            <h3><el-icon><component :is="group.icon"/></el-icon>{{ group.name }}</h3>
            <component v-for="item in expanded ? group.links : group.links.slice(0, 3)" :key="item.id"
              :is="compact ? 'button' : 'RouterLink'" class="tool"
              :to="compact ? undefined : item.to" :title="item.place + ' · ' + item.name" @click="compact && go(item)">
              {{ item.name }} <el-icon><ArrowRight/></el-icon>
            </component>
          </div>
        </div>
        <div v-if="suggestion" class="suggest">
          <el-icon><Guide/></el-icon><b>下一步</b><span>{{ suggestion.why }}</span>
          <button @click="go(suggestion.task)">{{ suggestion.task.name }} <el-icon><ArrowRight/></el-icon></button>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.finder{font-size:14px;color:var(--ink);min-width:0;container-type:inline-size}
.find,.line,.suggest,h3,button,[role=option]{display:flex;align-items:center;gap:8px}
.find{border:1px solid #849fdf;border-radius:12px;background:white;min-height:48px;box-shadow:0 3px 10px #177c5a0a;padding:0 14px;max-width:640px}
.find:has(> input:focus-visible){outline:2px solid var(--blue);outline-offset:-2px}
.find>.el-icon{font-size:21px;color:var(--blue)}
input{border:none;background:transparent;outline:none;flex:1;min-width:0;font:inherit;font-size:15px;padding:12px 3px;color:var(--ink)}
input::placeholder{color:var(--muted)}
kbd{font:12px system-ui;color:var(--blue);background:var(--soft);border:1px solid #dce7fc;border-radius:5px;padding:3px 7px}
.body{background:white;border-radius:13px;margin-top:16px;padding:15px 20px 0;border:1px solid #dce7fc}
.compact .body{border:0;padding:0}
.line{justify-content:space-between;min-height:30px;color:var(--muted);font-size:13px;flex-wrap:wrap}
.line strong{color:var(--blue-dark);font-size:16px}
button{cursor:pointer;color:inherit;background:none;border:0;padding:6px 0;min-height:32px;font:inherit;text-align:left;border-radius:6px}
button:focus-visible{outline:2px solid var(--blue);outline-offset:2px}
button:hover,.more,.suggest button{color:var(--blue-dark)}
.more,.suggest button{font-weight:600}
.more[aria-expanded=true] i{transform:rotate(-90deg)}
.more[aria-expanded=false] i{transform:rotate(90deg)}
.groups{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));margin:12px 0 16px}
.groups>div{padding-inline:clamp(10px,2cqw,26px);border-left:1px solid #dce7fc}
.groups>div:first-child{border:0;padding-left:0}
.groups>div:last-child{padding-right:0}
h3{margin:0 0 5px;font-size:14px;color:var(--blue);font-weight:650}
h3 i{font-size:18px}
.groups .tool{display:flex;align-items:center;min-height:32px;width:100%;box-sizing:border-box;text-decoration:none;color:#344664;justify-content:space-between;padding:6px;margin-inline:-6px;border-radius:6px}
.groups .tool i{opacity:0;font-size:12px}
.groups .tool:is(:hover,:focus-visible),[role=option][aria-selected=true]{background:var(--soft);color:var(--blue-dark)}
.groups .tool:is(:hover,:focus-visible) i{opacity:1}
.suggest{border-top:1px solid #dce7fc;padding:8px 0;color:var(--muted);font-size:13px;flex-wrap:wrap}
.suggest>i,.suggest b{color:var(--blue)}
.suggest button{margin-left:auto}
.results{max-height:min(390px,48vh);overflow-y:auto;padding-bottom:10px}
[role=option]{cursor:pointer;padding:11px 12px;border-radius:8px;overflow-wrap:anywhere}
[role=option] span,small{font-size:12px;color:var(--muted)}
[role=option] span{margin-left:auto;text-align:right}
[role=option] b{font-weight:600;max-width:63%}
@container(max-width:680px){
  .body{padding:12px 14px 0}
  .groups{grid-template-columns:repeat(2,minmax(0,1fr));gap:12px 0}
  .groups>div:nth-child(odd){border:0;padding-left:0}
  .groups>div:nth-child(even){padding-right:0;padding-left:16px}
  .groups .tool{font-size:13px}
}
@container(max-width:430px){
  .find{padding-inline:9px}
  input{font-size:13px}
  kbd,.line>span,.groups .tool i{display:none}
  .suggest{gap:4px}
  .suggest span{order:3;width:100%}
}
</style>
