<script setup lang="ts">
import { computed, ref } from 'vue'
import { joinRows } from './coverage'
const counts = ref([1,0,2])
const show = ref(false)
const data = computed(() => joinRows(counts.value))
const emit = defineEmits<{ apply: [text: string] }>()
function select(values: number[]) {
  counts.value = values
  show.value = false
}
function send() {
  emit('apply', '名册有甲、乙、丙，提交次数依次是 ' + counts.value.join('、') +
    ' 次。先逐次列出完整左连接结果，再改为每人一行并核对总次数。说明为何仅看行数不够。')
}
</script>
<template>
  <details class="ws-details">
    <summary>用反例检查题目 · 同样答三行，漏了谁？</summary>
    <p>名册作为左表，提交记录作为右表。先让学生预测逐笔列出时的行数，再要求每人只留一行。下方仅运行这两个受控运算。</p>
    <div class="ws-actions">
      <el-button size="small" @click="select([1,1,1])">人人一次</el-button>
      <el-button size="small" @click="select([1,0,2])">有人未交，有人重交</el-button>
      <el-button size="small" @click="select([0,0,0])">无人提交</el-button>
    </div>
    <div class="counts">
      <label v-for="(name,i) in ['甲','乙','丙']" :key="name">{{ name }} 的提交次数
        <el-input-number v-model="counts[i]" :max="4" :min="0" :precision="0" :value-on-clear="0" @change="show=false" />
      </label>
    </div>
    <div class="ws-actions">
      <el-button type="primary" plain @click="show=!show">{{ show ? '收起结果' : '揭晓匹配记录' }}</el-button>
      <button class="ws-link" @click="send">把这组数据追加到题干</button>
    </div>
    <div v-if="show" class="example">
      <div v-for="entry in [{name:'只列匹配成功的行',samples:data.inner},{name:'每人只取第一笔',samples:data.firstOnly},{name:'完整左连接',samples:data.left}]" :key="entry.name">
        <b>{{ entry.name }}</b><span>{{ entry.samples.join('　') || '无记录' }}</span><strong>{{ entry.samples.length }} 行</strong>
      </div>
      <p v-if="data.inner.length===data.firstOnly.length && data.left.length>data.inner.length">
        两种做法都得到 {{ data.inner.length }} 行。第一种漏了未提交的人，第二种漏了重复提交。请学生指明每一行对应哪一笔。
      </p>
      <p v-else-if="counts.every(n=>n===1)">这组数据无法区分三种做法。让一人不交、另一人交两次后再试。</p>
      <p>换成每人一行，正确的次数是 {{ data.counts.join('、') }}。直接统计连接后行数会得到 {{ data.wrongCounts.join('、') }}。</p>
    </div>
  </details>
</template>
<style scoped>
.counts { display:flex; gap:16px; flex-wrap:wrap; margin-block:15px }
.counts :deep(.el-input-number){width:122px}
.example { display:grid; gap:9px; background:#f4f8ff; margin-top:14px; padding:14px; border-radius:9px }
.example div { display:grid; grid-template-columns:130px 1fr auto; gap:10px }
.example p { margin:2px 0 }
.example strong { color:var(--blue) }
@container (max-width:550px){.example div { grid-template-columns:1fr auto }.example span { grid-row:2;grid-column:1/-1 } }
</style>
