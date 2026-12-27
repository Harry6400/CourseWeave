<script setup lang="ts">
import TeachingSelect from '../../components/TeachingSelect.vue'
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import type { Observation } from '../lesson'
import { outcomes, type Retest } from './types'
import type { ClassroomChange } from './classroomSave'
import { day, scheduleRetests, summary } from './practice'
import RecordBar from './RecordBar.vue'

const props = defineProps<{ rows: Observation[] }>()
const list = defineModel<Retest[]>({ required: true })
const emit = defineEmits<{ save: [change: Extract<ClassroomChange, { kind: 'retests' }>] }>()
const pairs = computed(() => {
  const sources = new Map(props.rows.map(row => [row.id, row]))
  return list.value.flatMap(item => {
    const row = sources.get(item.source)
    return row ? [{ row, item }] : []
  }).sort((a,b) => a.item.due.localeCompare(b.item.due))
})
const stats = computed(() => summary(pairs.value.map(pair => pair.item)))
const filter = ref('')
const visible = computed(() => pairs.value.filter(p => !filter.value || p.item.outcome === filter.value))
const pending = computed(() => stats.value.covered - stats.value.independent)
watch(() => props.rows, () => { filter.value='' })
function generate() {
  const start = list.value.length
  scheduleRetests(list.value, props.rows)
  emit('save', { kind: 'retests', sources: list.value.slice(start).map(item => item.source), scheduled: true })
}
function remove(item: Retest) {
  const index = list.value.indexOf(item)
  if (index < 0) return
  list.value.splice(index, 1)
  emit('save', { kind: 'retests', sources: [item.source] })
}
function record(item: Retest, outcome: Retest['outcome']) {
  if (!item.variant.trim()) return ElMessage.warning('请先填写新变式')
  if (['独立通过','独立需练习','已作答待核实'].includes(outcome) && !item.evidence.trim())
    return ElMessage.warning('请先填写变式作答证据')
  if (item.outcome !== outcome) item.date = outcome === '待复测' ? '' : day(new Date())
  item.outcome = outcome
  emit('save', { kind: 'retests', sources: [item.source] })
}
</script>
<template>
  <div class="spread">
    <h2>一周复测</h2>
    <el-button type="primary" :disabled="rows.length===pairs.length" @click="generate">
      安排 7 天后复测 · 新增 {{ rows.length-pairs.length }} 条
    </el-button>
  </div>
  <p class="lead">从今天起算，每条原观察只安排一次。展开记录后改写变式，撤去提示，再核对实际作答。</p>
  <div v-if="!pairs.length" class="blank">{{ rows.length?'尚未安排复测。可先在上方筛选作业，再批量安排。':'请先到“学习证据”记录本班的具体表现。' }}</div>
  <template v-else>
  <div class="duo">
    <div>
      <h3>作答覆盖　{{ stats.covered }} / {{ stats.total }} 条</h3>
      <RecordBar label="复测作答情况" :parts="[['已作答',stats.covered],['缺席',stats.absent],['未作答',stats.blank],['待复测',stats.pending]]"/>
    </div>
    <div>
      <h3>独立通过　{{ stats.independent ? stats.pass+' / '+stats.independent : '暂无独立结论' }}</h3>
      <RecordBar label="已作答的核实情况" :parts="[['独立通过',stats.pass],['独立需练习',stats.independent-stats.pass],['待核实',pending]]"/>
    </div>
  </div>
  <div class="spread section-rule">
    <label>按结果查看
      <TeachingSelect label="按复测结果筛选" v-model="filter"
        :options="[{ value: '', label: '全部 ' + pairs.length + ' 条' },
          ...outcomes.map(value => ({ value, label: value + ' · ' + pairs.filter(p => p.item.outcome === value).length }))]" />
    </label>
    <small>这里按记录条数统计，按人数请看“证据汇总”。</small>
  </div>
  <p v-if="!visible.length" role="status">这个状态下暂无记录。<el-button link type="primary" @click="filter=''">查看全部</el-button></p>
  <el-collapse>
    <el-collapse-item v-for="{row,item} in visible" :key="item.source" :name="item.source"
      :title="[item.due,row.alias,row.task,row.topic,item.outcome].join(' · ')">
      <div class="split">
        <div>
          <b>原证据 · 独立迁移{{ row.levels[4] }}</b>
          <p>{{ row.date }} · {{ row.help }}</p>
          {{ row.facts }}
        </div>
        <div>
          <b>复测 · {{ item.outcome }} {{ item.date }}</b>
          <p>新变式</p>
          <el-input v-model="item.variant" type="textarea" autosize aria-label="新变式" />
          <p>变式作答证据</p>
          <el-input v-model="item.evidence" type="textarea" aria-label="变式作答证据" autosize placeholder="记录脱敏事实，再选择结果保存" />
          <div class="tools" style="margin-top:10px">
            <el-select popper-class="teaching-options" :show-arrow="false" :model-value="item.outcome" style="width:175px" aria-label="复测结果"
              @change="(v: Retest['outcome'])=>record(item,v)">
              <el-option v-for="v in outcomes" :key="v" :value="v"/>
            </el-select>
            <el-button @click="record(item,item.outcome)">保存复测</el-button>
            <el-popconfirm title="移除此条复测及结果？原观察仍保留。" @confirm="remove(item)">
              <template #reference><el-button link type="danger">移除</el-button></template>
            </el-popconfirm>
          </div>
        </div>
      </div>
    </el-collapse-item>
  </el-collapse>
  </template>
</template>
<style scoped>
.records{margin-top:10px}
.teaching-select { margin: 0 6px 8px; }
.el-collapse :deep(.el-collapse-item__title){line-height:1.5;text-align:left}
.el-collapse :deep(.el-collapse-item__header){height:auto;min-height:50px}
</style>
