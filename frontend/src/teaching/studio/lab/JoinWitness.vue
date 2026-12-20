<script setup lang="ts">
import { computed } from 'vue'
import { minimumJoin, projection, type JoinSource } from './joinWitness'
import type { Input } from './catalog'

const props = defineProps<{ source: JoinSource; preserveCodes?: boolean }>()
const emit = defineEmits<{ project: [input: Input] }>()
const found = computed(() => minimumJoin(props.source))
const input = computed(() => found.value && projection(props.source, found.value, props.preserveCodes))
const count = computed(() => (found.value ? found.value.left.length + found.value.right.length : 0))
const balanced = computed(() => !!(found.value?.extra && found.value?.missing))
const minimal = computed(() => count.value === props.source.left.length + props.source.right.length)

function mapRows(ids: number[], prefix: string, codes: string) {
  const labels = codes.split(', ')
  return ids.map((id, i) => '原第 ' + id + ' 行 → ' + prefix + (i + 1) + '（' + labels[i] + '）').join('，')
}
</script>
<template>
  <section class="witness" aria-label="最小反例">
    <small
      >仅在左 {{ source.left.length }} 行、右
      {{
        source.right.length
      }}
      行内查找，保留原顺序与去重设置。优先保留行数相同的错配，再尽量减少两张表的总行数。</small
    >
    <template v-if="found && input">
      <h4>
        {{ minimal ? '当前输入已最小' : '保留 ' + count + ' 行' }} ·
        {{ balanced ? '同为两行，配对不同' : '两种结果的行数也不同' }}
      </h4>
      <div class="mapping">
        <div>左表　{{ mapRows(found.left, 'L', input.first) }}</div>
        <div>右表　{{ mapRows(found.right, 'R', input.second) }}</div>
      </div>
      <p v-if="found.missing">
        漏配　原右 {{ found.missing.right }} 与右 {{ found.missing.kept }} 两键都相同。去重只留右
        {{ found.missing.kept }}，左 {{ found.missing.left }} 少了一对。
      </p>
      <p v-if="found.extra">
        错配　原左 {{ found.extra.left }} 与右 {{ found.extra.right }} 只有第二键相同。只看第二键会多出一对。
      </p>
      <p v-if="balanced">
        一多一少正好抵消。漏配至少需左 1 行、右 2 行。
        {{
          count === 4
            ? '同一第二键下，再加 1 行就能展示错配。'
            : '错配只能出现在另一组第二键下，还需左、右各 1 行。'
        }}
      </p>
      <p v-else-if="!source.drop">
        未去重时，按第二键连接会保留全部正确配对。同行数时无法同时发生漏配和错配。展示错配仅需左右各 1 行。
      </p>
      <p v-else-if="found.extra">当前没有可匹配的重复键，无法用漏配抵消错配。左右各 1 行就能说明问题。</p>
      <p v-else>当前没有第二键相同而第一键不同的配对。展示去重造成的漏配，至少需要左 1 行、右 2 行。</p>
      <small v-if="!preserveCodes"
        >只带入编码后的两个键。相同值映射为同一字母或数字，原文和其他列留在这里。</small
      >
      <button v-if="!preserveCodes || !minimal" type="button" @click="emit('project', input)">
        用最小反例推演
      </button>
    </template>
    <p v-else>
      本次输入及其子表中未找到差异。这不能证明两种写法对其他输入也等价。试着增加一条第二键相同而第一键不同的右表记录。
    </p>
  </section>
</template>
<style scoped>
.witness {
  font-size: 14px;
  color: #394968;
  line-height: 1.7;
  overflow-wrap: anywhere;
  padding: 12px 0 0;
}
.witness h4 {
  margin: 8px 0;
  font-size: 1.12em;
  color: var(--blue);
}
.witness .mapping {
  font-variant-numeric: tabular-nums;
  background: var(--soft);
  padding: 10px;
  border-radius: 8px;
}
.witness p,
.witness small {
  margin: 5px 0;
  line-height: 1.6;
  color: inherit;
  font-size: inherit;
}
.witness small {
  display: block;
  color: var(--muted);
  font-size: 0.92em;
}
.witness button {
  padding: 9px 14px;
  background: var(--blue);
  border: 0;
  cursor: pointer;
  color: white;
  border-radius: 8px;
  font: inherit;
  margin-top: 6px;
}
.witness button:hover {
  background: var(--blue);
}
.witness button:focus-visible {
  outline: 2px solid var(--blue-dark);
  outline-offset: 3px;
}
</style>
