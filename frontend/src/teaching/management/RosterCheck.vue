<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Finished } from '@element-plus/icons-vue'
import type { TeacherStudent } from '../api/teacherStudents'
import { compareRoll } from './reconcile'
const props = defineProps<{ roster: TeacherStudent[]; room:string; busy:boolean; open?:boolean }>()
const emit = defineEmits<{ lookup:[value:string]; toggle:[value:boolean] }>()
function toggle(event: Event) {
  const open = (event.target as HTMLDetailsElement).open
  if (!open) raw.value = ''
  emit('toggle', open)
}
const raw = ref('')
const result = computed(() => compareRoll(raw.value,props.roster))
const rows = computed(() => [
  { key:'missing', title:'本班未找到', list:result.value.missing, lookup:false },
  { key:'repeated', title:'输入有重复', list:result.value.repeated, lookup:false },
  { key:'ambiguous', title:'班内同学号', list:result.value.ambiguous, lookup:true },
  { key:'extra', title:'仅在本班', list:result.value.extra, lookup:true },
  { key:'matched', title:'唯一匹配', list:result.value.matched, lookup:true },
])
const tab = ref('missing')
const current = computed(() => rows.value.find(r => r.key === tab.value)!)
const page = ref(0)
const visible = computed(() => current.value.list.slice(page.value*24,page.value*24+24))
watch([tab,result],()=>{ page.value = 0 })
watch(raw,()=>{ tab.value = rows.value.find(r => r.list.length)?.key ?? 'missing' })
</script>
<template>
  <details class="roster-check" :open="open" @toggle="toggle">
    <summary><el-icon><Finished/></el-icon>核对外部名单 <span>按学号比对 · 仅本页处理</span></summary>
    <div class="compare">
      <label>粘贴学号列，与「{{ room }}」全班核对
        <textarea v-model="raw" rows="4" maxlength="60000" autocomplete="off" spellcheck="false"
          placeholder="只粘贴学号，用换行、空格或逗号隔开。保留前导零。" />
      </label>
      <div class="result" aria-live="polite">
        <div v-if="result.total">
          <div class="tabs">
            <button v-for="r in rows" :key="r.key" :aria-pressed="tab===r.key" @click="tab=r.key">{{ r.title }} {{ r.list.length }}</button>
          </div>
          <div class="items">
            <template v-for="id in visible" :key="id">
              <button v-if="current.lookup" :disabled="busy" title="在名单中搜索" @click="emit('lookup',id)">{{ id }}</button>
              <code v-else>{{ id }}</code>
            </template>
            <span v-if="!current.list.length">本项没有记录。</span>
          </div>
          <div v-if="current.list.length>24" class="tabs">
            <button :disabled="!page" @click="page--">上一页</button>
            {{ page+1 }} / {{ Math.ceil(current.list.length/24) }}
            <button :disabled="(page+1)*24>=current.list.length" @click="page++">下一页</button>
          </div>
          <span v-if="result.blank">另有 {{ result.blank }} 条本班记录缺少学号，无法比对。</span>
          <span>输入去重后 {{ result.total }} 个学号。重复项单独标出。</span>
          <button @click="raw = ''">清空</button>
        </div>
        <div v-else>输入后查看双方差异和重复项。按完整学号区分大小写，不会修改名单。收起或切换班级后清空输入。</div>
      </div>
    </div>
  </details>
</template>
<style scoped>
.roster-check{border:1px solid #d3e7dc;border-radius:11px;background:#f4faf6;padding:12px 16px;margin:14px 0;font-size:13px;line-height:1.6;color:var(--blue)}
summary{font-weight:650;color:var(--blue);cursor:pointer}
summary span{margin-left:8px;font-weight:400;color:var(--muted)}
.compare{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(310px,100%),1fr));gap:20px;margin-top:12px}
textarea{display:block;width:100%;box-sizing:border-box;padding:10px;margin:7px 0 0;border-radius:8px;border:1px solid #b8ccf5;resize:vertical;font:13px/1.6 monospace}
.tabs,.items{display:flex;gap:6px;flex-wrap:wrap;align-items:center}
.items{margin:10px 0}
button,code{padding:5px 8px;border:1px solid #dce9e1;color:var(--blue);border-radius:6px;background:white;cursor:pointer;font:inherit;overflow-wrap:anywhere}
code{cursor:default;background:#fff7e6;color:#884d18;border-color:#fae6c0}
button[aria-pressed=true]{background:var(--blue);color:#fff}
button:hover{border-color:var(--blue)}
button:disabled{opacity:.5;cursor:default}
.result{align-self:center;min-width:0}
</style>
