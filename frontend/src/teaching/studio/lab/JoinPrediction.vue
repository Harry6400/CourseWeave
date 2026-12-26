<script setup lang="ts">
import { computed, ref } from 'vue'
import { joinKeys } from '../lesson'
import { activityRows, original, revealPairs } from './joinActivity'
import { minimumJoin, projection } from './joinWitness'
import PythonLab from './PythonLab.vue'

defineEmits<{ close: [] }>()
const stage = ref<'all' | 'minimum' | 'mask' | 'transfer'>('all')
const independent = computed(() => stage.value === 'transfer')
const left = ref('门店,营业日\n')
const right = ref('门店,营业日\n')
const prediction = ref('')
const revealed = ref(false)
const project = ref(false)
const witness = minimumJoin(original)!
const rows = computed(() => {
  if (stage.value !== 'transfer') return activityRows(original, stage.value)
  try {
    const keys = joinKeys(left.value, right.value, '门店', '营业日')
    if (keys.left.length > 6 || keys.right.length > 6) return '每张表最多 6 行，便于逐对核对。'
    return activityRows({ ...keys, drop: true }, 'all')
  } catch {
    return '在两张表中按表头填写数据，每行两个值，用英文逗号分隔。'
  }
})
const answer = computed(() => revealed.value && typeof rows.value !== 'string' ? revealPairs(rows.value) : undefined)
const keys = computed(() => independent.value ? ['门店', '营业日'] : ['线路', '日期'])
function reset() {
  prediction.value = ''
  revealed.value = false
  project.value = false
}
function change(next: typeof stage.value) {
  reset()
  stage.value = next
}
</script>

<template>
  <el-dialog :model-value="true" title="多键连接 · 预测与验证" width="min(790px,96vw)"
    append-to-body @close="$emit('close')">
    <section aria-label="核对连接策略">
      <h3>{{ independent ? '独立迁移 · 门店与营业日' : '行程与告警怎样配对？' }}</h3>
      <p>比较按{{ keys.join('和') }}连接，与右表先按两键去重、再只按{{ keys[1] }}连接。每行代表一次独立事件。</p>
      <template v-if="independent">
        <p>请独立构造一个总行数相同、配对却不同的例子。用合成数据，解释是哪两条记录造成差别。</p>
        <div class="tables">
          <label>左表<textarea v-model="left" aria-label="门店左表" rows="5" @input="reset" /></label>
          <label>右表<textarea v-model="right" aria-label="门店右表" rows="5" @input="reset" /></label>
        </div>
      </template>
      <p v-if="typeof rows === 'string'" role="status">{{ rows }}</p>
      <template v-else>
        <p v-if="rows.hidden" role="status">已遮住 R{{ rows.hidden }}。其他原始行号不变。</p>
        <div class="tables">
          <table v-for="side in (['left', 'right'] as const)" :key="side">
            <caption>{{ side === 'left' ? '左表' : '右表' }} · {{ rows[side].length }} 行</caption>
            <thead><tr><th>原行</th><th>{{ keys[0] }}</th><th>{{ keys[1] }}</th></tr></thead>
            <tbody>
              <tr v-for="row in rows[side]" :key="row.id">
                <th>{{ side === 'left' ? 'L' : 'R' }}{{ row.id }}</th>
                <td>{{ row.key[0] }}</td><td>{{ row.key[1] }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <fieldset v-if="!answer">
          <legend>先预测两种方法的结果</legend>
          <label v-for="option in ['配对完全相同', '行数相同，配对不同', '行数不同']" :key="option">
            <input data-teaching-field v-model="prediction" type="radio" name="join-prediction" :value="option" />{{ option }}
          </label>
          <el-button type="primary" :disabled="!prediction" @click="revealed = true">揭示配对</el-button>
        </fieldset>
        <div v-else aria-live="polite" aria-label="核对结果">
          <p>本轮预测　{{ prediction }}</p>
          <p>{{ keys.join('和') }} · {{ answer.bothKeys.length }} 行　{{ answer.bothKeys.join('，') || '无匹配' }}</p>
          <p>先去重再按{{ keys[1] }} · {{ answer.secondOnly.length }} 行　{{ answer.secondOnly.join('，') || '无匹配' }}</p>
          <p>请指出哪一对漏掉了，哪一对不该出现。若没有差异，尝试换一组输入。</p>
          <el-button v-if="stage === 'all'" @click="change('minimum')">缩到最小反例</el-button>
          <template v-if="stage === 'minimum'">
            <el-button @click="change('mask')">遮住 R{{ witness.extra?.right }}</el-button>
            <el-button @click="project = true">逐对推演最小样本</el-button>
          </template>
          <el-button v-if="!independent" @click="change('transfer')">换成门店与营业日</el-button>
          <el-button @click="reset">重新预测</el-button>
        </div>
      </template>
      <p>
        <el-button v-if="stage === 'mask'" link @click="change('minimum')">恢复遮挡行</el-button>
        <el-button v-if="stage !== 'all'" link @click="change('all')">恢复原表</el-button>
        本页仅作投屏练习，预测不计入班级复测。
      </p>
    </section>
    <PythonLab v-if="project" start="join" :seed="projection(original, witness)" @close="project = false" />
  </el-dialog>
</template>

<style scoped>
.tables, fieldset { display: flex; align-items: flex-start; flex-wrap: wrap; gap: 12px; margin: 12px 0; }
table, .tables label { flex: 1 1 210px; border-collapse: collapse; table-layout: fixed; }
th, td, fieldset { border: 1px solid var(--el-border-color); padding: 6px; }
td { text-align: center; overflow-wrap: anywhere; }
textarea { width: 100%; box-sizing: border-box; display: block; }
caption, p { line-height: 1.7; }
</style>
