<script setup lang="ts">
import TeachingSelect from '../components/TeachingSelect.vue'
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import type { TeachingClass } from '../api/classes'
import { readMembership, roomLabel } from './data'
const props = defineProps<{ rooms: TeachingClass[] }>()
const available = computed(() => props.rooms.filter(r => r.status === 'OPEN'))
const options = computed(() => available.value.map(r => ({ value: r.id, label: roomLabel(r) })))
const a = ref(available.value[0]?.id)
const b = ref(available.value[1]?.id)
const left = computed(() => available.value.find(r => r.id === a.value))
const right = computed(() => available.value.find(r => r.id === b.value))
const loading = ref(false)
const error = ref('')
const counts = ref<{ onlyA:number; both:number; onlyB:number; total:number }>()
let token = 0
function clear() {
  token++
  loading.value = false
  error.value = ''
  counts.value = undefined
}
watch([available,a,b],clear,{flush:'sync'})
onBeforeUnmount(clear)
async function compare() {
  if (!left.value || !right.value || a.value === b.value) return
  clear()
  const id = token
  const one = left.value, two = right.value
  loading.value = true
  try {
    const [x,y] = await Promise.all([readMembership(one.id), readMembership(two.id)])
    if (token !== id) return
    if ((one.studentCount != null && one.studentCount !== x.size) ||
        (two.studentCount != null && two.studentCount !== y.size)) {
      error.value = '名单人数有变化，请刷新班级列表后重新核对。'
      return
    }
    const both = [...x].filter(member => y.has(member)).length
    counts.value = { onlyA:x.size-both, both, onlyB:y.size-both, total:x.size+y.size-both }
  } catch {
    if (token === id) error.value = '未能核实两份完整名单，请稍后重试。'
  } finally {
    if (token === id) loading.value = false
  }
}
</script>
<template>
  <section v-if="available.length > 1" class="compare" aria-label="跨班人数核对">
    <div class="switch">
      <TeachingSelect label="班级甲" v-model="a" :options="options" />
      <span>与</span>
      <TeachingSelect label="班级乙" v-model="b" :options="options" />
      <button :disabled="!left || !right || a===b || loading" @click="compare">{{ loading ? '正在核对…' : '核对人数' }}</button>
    </div>
    <p v-if="a===b" role="alert">请选择两个不同的教学班。</p>
    <p v-else-if="error" role="alert">{{ error }}</p>
    <div v-else-if="counts" role="status" class="result">
      <div class="legend">
        <span>仅甲班 {{ counts.onlyA }}</span><span>两班共有 {{ counts.both }}</span><span>仅乙班 {{ counts.onlyB }}</span>
        <strong>合计 {{ counts.total }} 人</strong>
      </div>
      <div v-if="counts.total" class="track" aria-hidden="true">
        <i :style="{flex:counts.onlyA}"/><i :style="{flex:counts.both}"/><i :style="{flex:counts.onlyB}"/>
      </div>
      <small>按本次两班有效名单统计。共同成员只计一次，原班级和成员关系保持不变。</small>
    </div>
  </section>
</template>
<style scoped>
.compare { padding: 2px 16px 16px; color: var(--ink); font-size: 14px; }
.switch { display: grid; grid-template-columns: minmax(0,1fr) auto minmax(0,1fr) auto; gap: 14px; align-items: center; }
.switch .teaching-select { width: 100%; }
.switch span { color: var(--muted); }
.compare [role=alert] { margin-top: 12px; color: #a73930; }
.legend { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
small { display: block; color: var(--muted); font-size: 13px; }
button { border: 0; background: var(--blue); color: white; padding: 9px 18px; border-radius: 8px; font-weight: 600; min-height: 38px; }
button:hover:enabled { background: var(--blue-dark); }
button:disabled { opacity: .55; cursor: default; }
@container management (max-width: 630px) {
  .switch { grid-template-columns: minmax(0,1fr); gap: 12px; }
  .switch span { display: none; }
}
.result{margin-top:15px;padding-top:12px;border-top:1px solid #b8ccf5}
.legend{font-size:13px}
strong{margin-left:auto}
.track{border-radius:6px;overflow:hidden;height:10px;display:flex;margin:10px 0}
i,.legend span:before{background:var(--blue)}
i:nth-child(2),.legend span:nth-child(2):before{background:#c28731}
i:nth-child(3),.legend span:nth-child(3):before{background:var(--muted)}
.legend span:before{content:'';display:inline-block;width:8px;height:8px;border-radius:2px;margin-right:5px}
</style>
