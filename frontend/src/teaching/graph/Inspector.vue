<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { ArrowRight, EditPen, Delete, Plus, Reading, Connection } from '@element-plus/icons-vue'
import {
  type Node,
  type Edge,
  type Index,
  type Issue,
  issues,
  opposite,
  code,
  kind,
  relations,
  tier,
} from './topology'
import { tones, nodeIcon, edgeInk } from './theme'
import TeachingCue from './atlas/TeachingCue.vue'
import NodeUsage from './NodeUsage.vue'
const props = defineProps<{
  courseId: number
  classId?: number
  version: number
  index: Index
  active?: Node
  preview: boolean
  unitLabel?: string
  allowRipple?: boolean
  allowJoin: boolean
  usageBlocked?: 'refresh' | 'choose'
  usageChange?: number
  returnLink?: string
}>()
const emit = defineEmits<{
  ask: [text:string]
  project: []
  edit: [n: Node]
  remove: [n: Node]
  child: [n: Node]
  add: [id: number]
  edge: [e: Edge]
  go: [id: number]
  inspect: [issue: Issue]
  design: [id: number]
  join: []
  material: [id:number]
  ripple: [id:number]
  near: [id: number]
  path: [id: number]
}>()
const tab = ref(props.returnLink ? '使用情况' : '详情')
const options = computed(() => (props.preview ? ['详情', '图谱检查'] : ['详情', '使用情况', '图谱检查']))
const related = computed(() => (props.active ? props.index.incident.get(props.active.id) || [] : []))
const tone = computed(() => tones[props.active ? tier(props.active) : 1])
const pane = ref<HTMLElement>()
const advice: Record<Issue, string> = {
  孤立知识点: '查找可连接的前置或应用知识',
  未关联章节: '编辑知识点并选择所属章节',
  缺少说明: '补充学习目标或最小示例',
  名称重复: '核对含义和编码，避免误选',
  缺少引文: '可在教学资源中核对材料来源',
}
watch([() => props.active?.id, () => props.preview], () => {
  if (tab.value === '图谱检查' || props.preview) tab.value = '详情'
  if (pane.value) pane.value.scrollTop = 0
})
</script>
<template>
  <aside class="inspector">
    <nav aria-label="知识点面板">
      <button v-for="t in options" :key="t" :class="{ chosen: tab === t }" :aria-pressed="tab === t" @click="tab = t">{{ t }}</button>
    </nav>
    <div ref="pane" class="pane">
      <template v-if="tab === '图谱检查'">
        <h3>全课检查</h3>
        <p>点击一项定位待核对的知识点。缺少引文不代表内容有误。</p>
        <button
          v-for="item in issues"
          :key="item"
          class="audit"
          :disabled="!index.checks.get(item)?.length"
          @click="emit('inspect', item)"
        >
          <span
            ><b>{{ item }}</b
            ><small>{{ advice[item] }}</small></span
          >
          <em>{{ index.checks.get(item)?.length }}</em
          ><el-icon><ArrowRight /></el-icon>
        </button>
      </template>
      <p v-else-if="!active">选中知识点后，在这里查看概念、出处及关联关系。</p>
      <template v-else>
        <div class="node-top">
          <span class="badge" :style="{ background: tone.soft, color: tone.ink }">
            <svg
              width="23"
              height="23"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              stroke-width="1.65"
              stroke-linecap="round"
              stroke-linejoin="round"
            >
              <path :d="nodeIcon(active)" />
            </svg>
          </span>
          <div class="name">
            <h2>{{ active.nodeName }}</h2>
            <small>{{ code(active) }}　·　{{ active.difficulty || '基础' }}</small>
          </div>
          <button v-if="!preview" class="action" title="编辑知识点" @click="emit('edit', active)">
            <el-icon><EditPen /></el-icon>
          </button>
        </div>
        <p v-if="usageBlocked" role="alert">{{ usageBlocked === 'choose'
          ? '原教学班已不可用，请在班级视角重新选择教学班。' : '班级或图谱已更新，请刷新图谱后核对。' }}</p>
        <NodeUsage
          v-if="tab === '使用情况' && !usageBlocked"
          :key="usageChange"
          :return-link="returnLink"
          :course-id="courseId"
          :class-id="classId"
          :graph-version="version"
          :node-id="active.id"
        />
        <template v-else-if="tab !== '使用情况'">
          <p class="chapter">
            <el-icon><Reading /></el-icon>{{ index.chapter.get(active.catalogNodeId ?? 0) || unitLabel || '未关联章节' }}
            <span v-if="active.sourceType === 'LOCAL'">· 本地提取</span>
            <span v-else-if="active.sourceType === 'AI'">· AI 提取</span>
          </p>
          <p>{{ active.description || '还没有说明，可以补充教学目标和验证方式。' }}</p>
          <blockquote v-if="active.sourceQuote">
            <b>原文 · {{ active.sourceLocation || '位置待核实' }}</b
            ><br />{{ active.sourceQuote }}
          </blockquote>
          <TeachingCue :key="active.id" :node="active" :index="index" @project="emit('project')" @ask="emit('ask',$event)" @go="emit('go',$event)"/>
          <div class="jump">
            <button @click="emit('near', active.id)">
              <el-icon><Connection /></el-icon>查看邻域
            </button>
            <button @click="emit('path', active.id)">
              先修路径 <el-icon><ArrowRight /></el-icon>
            </button>
            <button v-if="!preview && active.status==='CONFIRMED'" :disabled="usageBlocked === 'refresh'" @click="emit('material', active.id)">配套选材</button>
            <button v-if="allowRipple && index.after.get(active.id)?.length" @click="emit('ripple',active.id)">看后续影响</button>
          </div>
          <div class="links-head">
            <h3>
              关联知识点 <small>{{ related.length }}</small>
            </h3>
            <button v-if="!preview" @click="emit('add', active.id)">
              <el-icon><Plus /></el-icon> 添加关系
            </button>
          </div>
          <p v-if="!related.length">暂时没有关系。可以将本知识点连接到一个先修概念或应用实例。</p>
          <div v-for="e in related" :key="e.id" class="connection">
            <button @click="emit('go', opposite(e, active.id))">
              <span class="pin" :style="{ background: edgeInk[kind(e)] }"></span>
              <span class="title">{{ index.byId.get(opposite(e, active.id))?.nodeName }}</span>
              <small>{{
                kind(e) === 'RELATED'
                  ? '相关'
                  : (e.targetNodeId === active.id ? '← ' : '→ ') + (relations[kind(e)] || kind(e))
              }}</small>
            </button>
            <button v-if="!preview" title="编辑或删除关系" class="action" @click="emit('edge', e)">
              <el-icon><EditPen /></el-icon>
            </button>
          </div>
          <p class="legend" v-if="related.length">← 指向当前知识点　 → 从当前知识点出发</p>
        </template>
      </template>
    </div>
    <footer v-if="active && !preview && tab !== '图谱检查'">
      <el-button v-if="allowJoin" @click="emit('join')">反例试讲</el-button>
      <el-button type="primary" :disabled="usageBlocked === 'refresh' || active.status !== 'CONFIRMED'" @click="emit('design', active.id)"
        >带入备课</el-button
      >
      <el-button @click="emit('child', active)">添加下级</el-button>
      <button title="删除知识点" class="action danger" @click="emit('remove', active)">
        <el-icon><Delete /></el-icon>
      </button>
    </footer>
  </aside>
</template>
<style scoped>
.inspector {
  background: white;
  display: flex;
  flex-direction: column;
  border-left: 1px solid var(--line);
  min-height: 0;
  min-width: 0;
  overflow-wrap: anywhere;
}
nav,
footer,
.node-top,
.connection,
.jump,
.links-head,
.chapter,
.audit,
button {
  display: flex;
  align-items: center;
}
nav {
  height: 55px;
  border-bottom: 1px solid var(--line);
  gap: 22px;
  padding: 0 19px;
  flex-shrink: 0;
}
button:not(.el-button) {
  background: transparent;
  border: 0;
  padding: 0;
  color: inherit;
  justify-content: center;
  gap: 5px;
  font-size: 13px;
}
nav button:not(.el-button) {
  color: var(--muted);
  height: 100%;
  border-bottom: 2px solid transparent;
  white-space: nowrap;
}
button:not(.el-button):hover:not(:disabled),
nav .chosen:not(.el-button) {
  color: var(--teal);
}
nav .chosen:not(.el-button) {
  font-weight: 650;
  border-color: var(--teal);
}
.pane {
  overflow: auto;
  padding: 20px;
  flex: 1;
  scrollbar-width: thin;
  scrollbar-color: #ced9ed transparent;
}
.node-top {
  gap: 11px;
  margin-bottom: 14px;
}
.badge {
  display: grid;
  place-items: center;
  width: 42px;
  height: 42px;
  flex-shrink: 0;
  border-radius: 12px;
}
.name,
.connection .title {
  flex: 1;
  min-width: 0;
  text-align: left;
}
h2,
h3,
p {
  margin: 0;
}
h2 {
  font-size: 18px;
  line-height: 1.45;
  letter-spacing: -0.3px;
}
h3 {
  font-size: 14px;
}
small,
.legend {
  font-size: 12px;
  color: var(--muted);
  font-weight: 400;
}
.action {
  color: var(--muted);
  font-size: 16px;
  border-radius: 6px;
  width: 31px;
  height: 31px;
}
.action:hover,
.connection:hover,
.audit:hover:not(:disabled) {
  background: var(--soft);
}
.danger:hover:not(:disabled) {
  color: #c45148;
  background: #fff1f0;
}
p {
  font-size: 13px;
  line-height: 1.8;
  color: var(--muted);
  margin: 9px 0;
}
.chapter {
  gap: 6px;
  color: var(--muted);
  font-size: 12px;
}
.chapter .el-icon {
  font-size: 15px;
}
blockquote {
  font-size: 12px;
  line-height: 1.7;
  background: var(--soft);
  color: var(--blue);
  border-left: 3px solid #486fd0;
  margin: 14px 0;
  padding: 10px;
}
.jump {
  flex-wrap: wrap;
  gap: 6px;
  margin: 15px 0 19px;
}
.jump button {
  flex: 1 0 30%;
  white-space: nowrap;
  background: var(--wash);
  color: var(--muted);
  border-radius: 7px;
  padding: 8px 2px;
  font-size: 12px;
}
.jump:has(> :nth-child(4)) button {
  flex-basis: 45%;
}
.jump button:hover {
  background: #dce7fc;
}
.links-head {
  justify-content: space-between;
  border-top: 1px solid var(--line);
  padding: 17px 0 8px;
}
.links-head button {
  color: var(--teal);
  font-size: 12px;
}
.connection {
  gap: 5px;
  border-radius: 6px;
  padding: 1px 0;
}
.connection button:first-child {
  gap: 9px;
  flex: 1;
  padding: 8px 2px;
  min-width: 0;
}
.connection small {
  flex-shrink: 0;
}
.pin {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex-shrink: 0;
}
.legend {
  font-size: 11px;
}
footer {
  border-top: 1px solid var(--line);
  padding: 14px 18px;
  gap: 8px;
}
footer .el-button--primary {
  background: var(--teal);
  border-color: var(--teal);
  color: white;
}
footer .el-button {
  margin: 0;
  flex: 1;
  padding: 0 7px;
  font-size: 13px;
}
.audit {
  width: 100%;
  text-align: left;
  gap: 8px;
  justify-content: space-between;
  border-bottom: 1px solid var(--line);
  padding: 14px 0;
}
.audit span {
  flex: 1;
}
.audit small {
  display: block;
  margin-top: 6px;
}
.audit em {
  font-style: normal;
  font-weight: 650;
  color: #995816;
  background: #fff4e4;
  border-radius: 6px;
  padding: 3px 7px;
}
.audit:disabled {
  opacity: 0.6;
  cursor: default;
}
.audit:disabled em {
  background: var(--soft);
  color: var(--blue);
}
button:focus-visible { outline:3px solid var(--blue); outline-offset:1px }
@media(max-width:1010px){.pane{padding:15px 18px}nav{height:46px}}
@media(max-width:490px){nav{gap:14px;padding:0 10px}footer{padding:10px}}
</style>
