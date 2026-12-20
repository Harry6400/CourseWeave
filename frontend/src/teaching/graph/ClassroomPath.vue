<script setup lang="ts">
import { computed, ref } from 'vue'
import { ArrowLeft, ArrowRight, Close, Flag, RefreshLeft } from '@element-plus/icons-vue'
import type { Index } from './topology'
import PythonSnippet from './PythonSnippet.vue'
import cards from './pythonCards.json'

const props = defineProps<{ graph: Index; order: number[]; preview: boolean; stale?: boolean }>()
const emit = defineEmits<{ close: []; prepare: [ids: number[]] }>()
const stage = ref<HTMLElement>()
const position = ref(0)
const revealed = ref(false)
const review = ref(new Set<number>())
const steps = computed(() => props.order.map((id) => props.graph.byId.get(id)!))
const current = computed(() => steps.value[position.value])
const target = computed(() => steps.value.at(-1)!)
const prior = computed(() => new Set(props.graph.before.get(current.value?.id)))
const parents = computed(() => steps.value.filter((n) => prior.value.has(n.id)))
const marked = computed(() => steps.value.filter((n) => review.value.has(n.id)))
const example = computed(() => cards.find((c) => c.topic === current.value?.nodeName.trim()))
function go(index: number) {
  if (index < 0 || index > steps.value.length) return
  position.value = index
  revealed.value = false
  stage.value?.focus()
  stage.value?.scrollTo?.(0, 0)
}
function toggle(id: number) {
  if (review.value.has(id)) review.value.delete(id)
  else review.value.add(id)
}
function key(e: KeyboardEvent) {
  if (e.altKey || e.metaKey || e.ctrlKey) return
  if (e.key === 'ArrowRight') go(position.value + 1)
  else if (e.key === 'ArrowLeft') go(position.value - 1)
  else if (e.key === ' ' && e.target === stage.value && current.value) revealed.value = !revealed.value
  else return
  e.preventDefault()
}
</script>
<template>
  <el-dialog
    :model-value="true"
    append-to-body
    fullscreen
    :show-close="false"
    class="cw-classroom-path"
    title="课堂推演"
    @opened="stage?.focus()"
    @close="emit('close')"
  >
    <section class="stage" ref="stage" tabindex="-1" @keydown="key">
      <header>
        <div class="brand"><span class="dot"></span>{{ preview ? '模板试讲' : '课堂推演' }}</div>
        <b>{{ target.nodeName }}</b>
        <button aria-label="退出课堂推演" @click="emit('close')">
          <el-icon><Close /></el-icon>退出
        </button>
      </header>
      <main v-if="current">
        <div class="count">
          第 {{ position + 1 }} / {{ steps.length }} 点
          <span v-if="parents.length">回看先修</span>
          <button v-for="n in parents" :key="n.id" @click="go(order.indexOf(n.id))">{{ n.nodeName }}</button>
        </div>
        <h1>{{ current.nodeName }}</h1>
        <div class="pair">
          <article v-if="example" class="snippet">
            <div class="caption">
              Python <span>{{ example.code.includes('pd.') ? 'import pandas as pd' : example.code.includes('np.') ? 'NumPy' : '标准语法' }}</span>
            </div>
            <PythonSnippet :code="example.code" />
          </article>
          <article v-else class="snippet open-question">
            <div class="caption">课堂讨论</div>
            <h2>给出能说明「{{ current.nodeName }}」的最小例子。</h2>
            <p>先说输入与预期输出，再说明怎样验证。</p>
          </article>
          <article class="prompt" aria-live="polite">
            <div class="caption">{{ example ? '先预测，再验证' : '独立解释' }}</div>
            <h2>{{ example?.question || '换一组边界条件，原来的结论还成立吗？' }}</h2>
            <template v-if="revealed">
              <pre v-if="example" class="answer">{{ example.result }}</pre>
              <p>{{ example?.why || '核对输入约束、处理步骤和输出。尝试找出一个能推翻错误解法的反例。' }}</p>
              <p class="transfer">
                <b>换个条件</b>{{ example?.transfer || '收起原例，换一组数据独立实现，再用测试说明结果。' }}
              </p>
            </template>
            <button class="reveal" :aria-expanded="revealed" @click="revealed = !revealed">
              {{ revealed ? '收起解析' : example ? '揭晓输出与解析' : '展开核对思路' }}
            </button>
          </article>
        </div>
      </main>
      <main v-else>
        <div class="count">已走完 {{ steps.length }} 个知识点</div>
        <h1>需要回讲的知识点</h1>
        <p>选中要再讲一次的内容。标记只保留到退出本次推演。</p>
        <div class="topics">
          <button v-for="n in steps" :key="n.id" :aria-pressed="review.has(n.id)" @click="toggle(n.id)">
            <el-icon v-if="review.has(n.id)"><Flag /></el-icon>{{ n.nodeName }}
          </button>
        </div>
        <p v-if="preview">模板仅供试讲，创建图谱后可以把回讲内容带入备课。</p>
        <p v-else-if="stale" role="status">教学记录有更新，请退出推演后刷新核对，再带入备课。</p>
        <button
          v-else
          class="primary"
          :disabled="!marked.length || marked.length > 100"
          @click="
            emit(
              'prepare',
              marked.map((n) => n.id),
            )
          "
        >
          带入备课（{{ marked.length }}）
        </button>
        <p v-if="marked.length > 100">每次最多带入 100 个知识点。</p>
      </main>
      <footer>
        <button :disabled="position === 0" @click="go(position - 1)">
          <el-icon><ArrowLeft /></el-icon>上一点
        </button>
        <button v-if="current" :aria-pressed="review.has(current.id)" @click="toggle(current.id)">
          <el-icon><Flag /></el-icon>{{ review.has(current.id) ? '已标记回讲' : '需要回讲' }}
        </button>
        <small>← → 切换　空格揭晓　Esc 退出</small>
        <button v-if="current" class="primary" @click="go(position + 1)">
          {{ position + 1 === steps.length ? '课堂小结' : '下一点' }}<el-icon><ArrowRight /></el-icon>
        </button>
        <button v-else @click="go(0)">
          <el-icon><RefreshLeft /></el-icon>重新推演
        </button>
      </footer>
    </section>
  </el-dialog>
</template>

<style scoped>
:global(.el-dialog.cw-classroom-path) {
  padding: 0;
  background: var(--ink);
}
:global(.cw-classroom-path > .el-dialog__header) {
  position: absolute;
  clip-path: inset(50%);
  overflow: hidden;
  width: 1px;
  height: 1px;
  padding: 0;
}
.stage {
  height: 100dvh;
  overflow: auto;
  outline: none;
  display: flex;
  flex-direction: column;
  gap: 24px;
  color: #effbff;
  background: radial-gradient(ellipse at right top, var(--blue), transparent 56%), var(--ink);
  padding: 0 clamp(20px, 5vw, 100px);
  font-size: clamp(16px, 1.36vw, 24px);
  line-height: 1.6;
  overflow-wrap: anywhere;
}
header,
footer,
.count,
.brand,
.topics,
button,
.caption {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
header,
footer {
  flex: none;
  padding: 18px 0;
}
header {
  border-bottom: 1px solid #ffffff25;
  flex-wrap: nowrap;
  font-size: 0.95em;
}
.brand,
.count,
.caption {
  color: #849fdf;
}
.brand {
  flex: none;
  gap: 8px;
}
.dot {
  width: 9px;
  height: 9px;
  background: #849fdf;
  border-radius: 50%;
  box-shadow: 0 0 0 5px #7ff4d023;
}
header b {
  white-space: nowrap;
  text-overflow: ellipsis;
  overflow: hidden;
  font-weight: 500;
}
button {
  border-radius: 10px;
  border: 1px solid #ffffff33;
  color: inherit;
  background: #ffffff08;
  font: inherit;
  font-size: 0.92em;
  padding: 8px 16px;
  gap: 6px;
}
button:hover:not(:disabled) {
  background: #ffffff22;
}
button:disabled {
  opacity: 0.4;
}
button[aria-pressed='true'],
button.primary {
  background: #b8ccf5;
  color: var(--ink);
  border-color: transparent;
  font-weight: 650;
}
button.primary:hover:not(:disabled),
button[aria-pressed='true']:hover {
  background: #dce7fc;
}
header button,
footer button:last-child {
  margin-left: auto;
  flex: none;
}
main {
  margin: auto;
  width: 100%;
  max-width: 1600px;
}
.count {
  font-size: 0.9em;
}
.count span {
  margin-left: 12px;
  color: #ced9ed;
}
.count button {
  padding: 2px 10px;
}
h1 {
  font-size: clamp(30px, 3.6vw, 68px);
  line-height: 1.25;
  margin: 12px 0 26px;
  letter-spacing: 0.01em;
}
.pair {
  display: grid;
  grid-template-columns: 1.2fr 1fr;
  gap: clamp(20px, 3.8vw, 88px);
  align-items: start;
}
.snippet {
  min-width: 0;
  background: var(--ink);
  border: 1px solid #81bfc442;
  border-radius: 18px;
  padding: clamp(16px, 2vw, 36px);
}
.caption {
  justify-content: space-between;
  font-weight: 600;
  font-size: 0.93em;
  margin-bottom: 18px;
}
.caption span {
  font-family: monospace;
  color: #94a2bd;
  font-weight: 400;
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  color: #fff6d9;
  margin: 0;
  font:
    clamp(15px, 1.35vw, 26px) / 1.8 Consolas,
    monospace;
}
h2 {
  font-size: clamp(21px, 1.95vw, 38px);
  margin: 0;
  line-height: 1.5;
  text-wrap: balance;
}
p {
  margin: 14px 0;
  color: #ced9ed;
}
.answer {
  margin-top: 14px;
  color: #b8ccf5;
  font-size: 1.2em;
  line-height: 1.3;
}
.transfer b {
  margin-right: 12px;
  color: #ffda97;
}
.reveal {
  margin-top: 22px;
  color: #b8ccf5;
  border-color: #94efda80;
}
.topics {
  margin: 24px 0;
}
footer {
  border-top: 1px solid #ffffff25;
}
footer small {
  color: #94a2bd;
  margin-left: 10px;
}
@media (max-width: 840px) {
  .pair {
    grid-template-columns: 1fr;
  }
  footer small {
    display: none;
  }
}
@media (max-width: 520px) {
  .stage {
    padding: 0 15px;
    gap: 12px;
  }
  button {
    padding: 7px 9px;
  }
  footer {
    gap: 5px;
    font-size: 14px;
  }
  .count {
    gap: 5px;
  }
}
</style>
