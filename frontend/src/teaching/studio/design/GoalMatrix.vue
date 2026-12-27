<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { matrix } from './rules'
import type { CoverageRow } from './types'

const props=defineProps<{goal:string; sources:string[]; statement:string; probes:string}>()
const entries=defineModel<CoverageRow[]>({required:true})
const report=computed(()=>matrix(props.goal,entries.value))
const edit=ref(''), col=ref(0)
const active=computed(()=>entries.value.find(r=>r.goal===edit.value))
const labels=['教学例子','练习','独立验证']
watch([entries,()=>props.goal],()=>edit.value='')
function open(row:CoverageRow,i:number) {
  if(!entries.value.includes(row)){
    if(entries.value.length>=40)return ElMessage.warning('已达 40 行，请先整理旧目标')
    entries.value.push(row)
  }
  edit.value=row.goal
  col.value=i
}
function fill(text:string){
  if(!active.value)return
  const next=[active.value.cells[col.value],text].filter(Boolean).join('\n')
  if(next.length>1000)return ElMessage.warning('合计超过 1000 字，请摘录关键内容')
  active.value.cells[col.value]=next
  active.value.checked=false
}
</script>

<template>
  <p>每行目标对应三个环节。点击格子补充设计，复核时可保留空缺。</p>
  <div v-if="report.rows.length">
    <div class="note">缺 {{ report.missing }} / {{ report.rows.length*3 }} 格 · 已复核 {{ report.checked }} 行 · 已复核行的遗漏率 {{ report.rate }}</div>
    <table>
      <thead><tr><th>目标</th><th v-for="label in labels" :key="label">{{ label }}</th></tr></thead>
      <tbody>
        <tr v-for="row in report.rows" :key="row.goal">
          <td>{{ row.goal }}<small v-if="row.checked">（已核）</small></td>
          <td v-for="(cell,i) in row.cells" :key="i">
            <button :class="{gap:!cell.trim()}" :title="cell" :aria-label="row.goal+' · '+labels[i]" @click="open(row,i)">{{ cell.trim() || '＋ 补充' }}</button>
          </td>
        </tr>
      </tbody>
    </table>
    <div v-if="active">
      <h3>{{ active.goal }} · {{ labels[col] }}</h3>
      <el-input v-model="active.cells[col]" type="textarea" :rows="3" maxlength="1000" @input="active.checked=false"/>
      <div class="tools">
        <el-select popper-class="teaching-options" :show-arrow="false" v-if="sources.length" placeholder="插入知识点或课件" :model-value="undefined" @change="fill">
          <el-option v-for="s in sources" :key="s" :value="s"/>
        </el-select>
        <el-button v-if="col && (col===1?statement:probes)" link type="primary" @click="fill(col===1?statement:probes)">追加{{ col===1?'任务要求':'教师追问' }}</el-button>
        <el-checkbox v-model="active.checked">已复核本行三个环节</el-checkbox>
      </div>
    </div>
  </div>
  <p v-else>请先填写学习目标，一行一个。</p>
  <details v-if="report.detached.length">
    <summary>已更改的目标（{{ report.detached.length }}）· 保留原记录，不计覆盖</summary>
    <div v-for="row in report.detached" :key="row.goal" class="line">
      {{ row.goal }} · {{ row.cells.join(' / ') }}
      <el-select popper-class="teaching-options" :show-arrow="false" :model-value="undefined" placeholder="移至未填写的新目标" @change="(g:string)=>{row.goal=g;row.checked=false}">
        <el-option v-for="r in report.rows.filter(r=>!entries.some(e=>e.goal===r.goal))" :key="r.goal" :value="r.goal"/>
      </el-select>
      <el-popconfirm title="删除这行旧记录？" @confirm="entries.splice(entries.indexOf(row),1)"><template #reference><el-button link>删除</el-button></template></el-popconfirm>
    </div>
  </details>
</template>

<style scoped>
table{table-layout:fixed;width:100%;font-size:13px;text-align:left;border-spacing:4px}
td button{width:100%;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;cursor:pointer;background:var(--soft);color:var(--blue);border:1px solid transparent;border-radius:6px;padding:8px 2px}
td .gap{border:1px dashed #d8a657;background:#fff6e5;color:#804600}
td button:hover{border-color:var(--blue)}
summary{cursor:pointer;margin-top:12px}
</style>
