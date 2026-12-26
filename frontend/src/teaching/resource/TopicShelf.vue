<script setup lang="ts">
import TeachingSelect from '../components/TeachingSelect.vue'
import { computed, ref, watch } from 'vue'
import { chapters } from '../brain/topics'
import type { Index } from '../graph/topology'
import type { MaterialCoverage } from './materialPath'
const props = defineProps<{ graph:Index; coverage:MaterialCoverage; selected?:number; partial:boolean; scope:string; scoped:boolean }>()
const emit = defineEmits<{ choose:[id:number]; upload:[id:number] }>()
const course = computed(() => chapters(props.graph))
const target = ref<number>()
watch([course, () => props.selected], () => {
  target.value = course.value.byPoint.get(props.selected ?? -1)?.id ?? course.value.groups[0]?.id
}, {immediate:true})
const unit = computed(() => course.value.groups.find(g => g.id === target.value))
const rows = computed(() => unit.value?.points.map(p => ({
  node:p, count:props.coverage.count(p.id),
})) ?? [])
const empty = computed(() => rows.value.filter(row => !row.count))
const gap = computed(() => empty.value.find(row => row.node.id === props.selected) ?? empty.value[0])
const showMissing = ref(false)
</script>
<template>
  <section v-if="unit" class="shelf" aria-label="逐单元检查选材">
    <header>
      <b>按单元找资料</b>
      <TeachingSelect v-model="target" label="选材单元" :options="course.groups.map(g => ({ value: g.id, label: g.number + ' ' + g.label }))" />
      <span>{{ scope }} · 已关联 {{ partial ? '≥' : '' }}{{ rows.length-empty.length }}/{{ rows.length }} 点</span>
      <label><input data-teaching-field type="checkbox" v-model="showMissing"/>只看未匹配</label>
    </header>
    <div class="row">
      <button v-for="r in showMissing ? empty : rows" :key="r.node.id" type="button"
        :aria-pressed="selected===r.node.id" :class="{ found:r.count }" @click="emit('choose',r.node.id)">
        <strong>{{ r.node.nodeName }}</strong>
        <small>{{ r.count ? (partial?'≥':'') + r.count + ' 份' : '未匹配' }}</small>
      </button>
      <span v-if="showMissing && !empty.length">本单元每个点都已匹配可见资料。</span>
    </div>
    <footer>
      <span>{{ partial ? '仅核对到部分已发布资料，未匹配的点仍需确认。' : '按已发布、班级可见的关联标记统计。选点后查看资料与先修搭配。' }}</span>
      <button v-if="gap && !partial && scoped" type="button" @click="emit('upload',gap.node.id)">
        为「{{ gap.node.nodeName }}」补资料
      </button>
      <span v-else-if="!scoped && empty.length">选定可见班级后可按缺口上传。</span>
    </footer>
  </section>
</template>
<style scoped>
.shelf{padding:15px 18px;background:linear-gradient(110deg,#eef8f2,var(--wash));border-radius:12px;color:var(--blue-dark);font-size:13px;min-width:0;line-height:1.6}
header,footer,label{display:flex;align-items:center;flex-wrap:wrap;gap:10px}
header>b{font-size:15px}
header>span,footer{font-size:12px;color:var(--blue)}
label,footer button{margin-left:auto}
input{accent-color:var(--blue)}
button{cursor:pointer;font:inherit;text-align:left;color:var(--blue-dark);background:white;border-radius:7px;border:1px solid #b8ccf5;padding:5px 8px;max-width:100%}
.row{margin:11px 0;display:grid;grid-template-columns:repeat(auto-fit,minmax(min(118px,100%),1fr));gap:6px}
.row button{padding:9px;border-color:#dce7fc;color:#394968;display:flex;flex-direction:column;gap:5px;justify-content:space-between;min-width:0;overflow-wrap:anywhere}
.row button:hover,footer button:hover{border-color:var(--blue)}
strong{font-size:13px;font-weight:600}
small{font-size:12px;color:var(--muted)}
.found small{color:var(--blue);font-weight:600}
.row button[aria-pressed=true],button[aria-pressed=true] small{background:var(--blue);color:white}
</style>
