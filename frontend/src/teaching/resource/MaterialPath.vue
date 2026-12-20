<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Connection, ArrowDown, ArrowRight, Link, Reading } from '@element-plus/icons-vue'
import { lessonPack, materialCoverage, materialPlan, type MaterialIndex, type TaggedMaterial } from './materialPath'
import { roomLabel, type Room } from './scope'
import LessonReturn from '../components/LessonReturn.vue'
import TopicShelf from './TopicShelf.vue'

const props = defineProps<{
  index: MaterialIndex
  resources: TaggedMaterial[]
  rooms: Room[]
  room?: Room
  selected?: number
  lesson?: unknown
  partial: boolean
}>()
const emit = defineEmits<{
  focus: [id?: number]
  room: [id: number, nodeId: number]
  upload: [id: number]
  detail: [id: number]
}>()
const expanded = ref(false)
const coverage = computed(() =>
  materialCoverage(
    props.index.graph,
    props.resources,
    props.room ? [props.room.id] : props.rooms.map((r) => r.id),
  ),
)
const focus = computed(() => props.index.graph.byId.get(props.selected ?? coverage.value.focus))
const pack = computed(() => props.room && props.selected != null
  ? lessonPack(props.index, coverage.value, props.selected, props.lesson) : undefined)
const plan = computed(() => {
  const base = focus.value && materialPlan(props.index, coverage.value, focus.value.id)
  if (!base || props.lesson === undefined) return base
  if (!pack.value || base.invalid) return { ...base, materials: [], invalid: true }
  return { ...base, topics: pack.value.topics, materials: pack.value.materials }
})
const branches = computed(() => {
  const p = plan.value
  if (!p || !focus.value) return []
  return [
    { role: '直接先修', nodes: p.before },
    { role: '备课目标', nodes: [focus.value] },
    { role: '直接后续', nodes: p.after },
  ]
})
const graphLink = computed(() => ({
  path: '/teacher/knowledge-graph',
  query: {
    courseId: props.index.courseId,
    nodeId: focus.value?.id,
    v: props.index.version,
    classId: props.room?.id,
  },
}))
const lessonLink = computed(() => {
  const p = plan.value
  if (
    !p?.materials.length ||
    !props.room ||
    p.materials.some((file) => file.classId !== props.index.courseId)
  )
    return
  return {
    path: '/teacher/studio',
    query: {
      map: props.index.courseId,
      v: props.index.version,
      topics: p.topics.join(','),
      classId: props.room.id,
      materials: p.materials.map((file) => file.id).join(','),
    },
  }
})
const notes = computed(() => {
  const p = plan.value
  const n = focus.value
  if (!p || !n) return ''
  if (props.lesson !== undefined && !pack.value) return '本课选点无效，请返回路径规划核对课次。'
  if (p.invalid) return '先修存在环或失效节点，请先检查图谱。'
  if (pack.value) {
    const { missing, topics } = pack.value
    return '本课已匹配 ' + (topics.length - missing.length) + ' / ' + topics.length + ' 个知识点。' +
      (missing.length ? '暂未匹配「' + missing.join('、') + '」，备课时保留这些选点。' : '')
  }
  if (!coverage.value.count(n.id)) return '当前范围暂无已发布资料关联这个目标。'
  if (!props.room) return '按全部开放班的已发布资料汇总，选班后重新搭配。'
  const summary = p.materials.length + ' 份资料覆盖 ' + p.topics.length + ' 个点'
  if (p.onlyTarget) return '直接先修较多，本次只搭配目标资料。'
  return summary + (p.missing.length ? '，另有 ' + p.missing.length + ' 个直接先修未匹配。' : '。')
})
watch(
  () => props.room?.id,
  () => {
    expanded.value = false
  },
)
</script>

<template>
  <TopicShelf v-if="lesson === undefined" :graph="index.graph" :coverage="coverage" :selected="selected"
    :partial="partial" :scoped="!!room" :scope="room ? roomLabel(room) : '全部开放班合计'"
    @choose="emit('focus',$event)" @upload="emit('upload',$event)"/>
  <section v-if="focus && plan" class="selection" aria-label="配套选材">
    <header>
      <h3>
        <el-icon><Connection /></el-icon>配套选材
      </h3>
      <span class="hint"
        >{{ selected ? '已按知识点筛选' : '从关联资料最多的知识点开始'
        }}{{ partial ? ' · 仅统计已载入资料' : '' }}</span
      >
      <button v-if="selected" type="button" class="reset" @click="emit('focus')">取消选点</button>
      <LessonReturn v-if="room && pack" :course-id="index.courseId" :class-id="room.id" :version="index.version" />
      <RouterLink :to="graphLink"
        ><el-icon><Link /></el-icon>看图谱</RouterLink
      >
    </header>
    <div class="flow">
      <template v-for="(branch, i) in branches" :key="branch.role">
        <svg
          v-if="i"
          class="trace"
          :class="{ inactive: !branches[i - 1].nodes.length || !branch.nodes.length || plan.invalid }"
          viewBox="0 0 100 18"
          preserveAspectRatio="none"
          aria-hidden="true"
        >
          <path d="M0 9H94 M87 4L94 9L87 14" />
          <path class="signal" v-if="!plan.invalid" :key="focus.id + '-' + room?.id" d="M0 9H92" />
        </svg>
        <div class="branch" :class="{ central: i === 1 }">
          <template v-if="branch.nodes.length">
            <button
              type="button"
              class="topic"
              :title="'筛选 ' + branch.nodes[0].nodeName"
              :aria-label="branch.role + '，筛选' + branch.nodes[0].nodeName + '的资料'"
              @click="emit('focus', branch.nodes[0].id)"
            >
              <small>{{ branch.role }}</small>
              <strong>{{ branch.nodes[0].nodeName }}</strong>
              <span :class="{ gap: !coverage.count(branch.nodes[0].id) }">
                {{
                  coverage.count(branch.nodes[0].id)
                    ? coverage.count(branch.nodes[0].id) + ' 份资料'
                    : '暂无关联'
                }}
              </span>
            </button>
            <button
              v-if="branch.nodes.length > 1"
              type="button"
              class="more"
              :aria-label="'查看全部' + branch.role"
              :aria-expanded="expanded"
              @click="expanded = !expanded"
            >
              +{{ branch.nodes.length - 1 }}
            </button>
          </template>
          <span class="empty" v-else>无{{ branch.role }}</span>
        </div>
      </template>
      <div class="picker">
        <el-select
          filterable
          :model-value="focus.id"
          size="small"
          aria-label="更换选材目标"
          @change="emit('focus', $event)"
        >
          <el-option
            v-for="node in index.graph.nodes"
            :key="node.id"
            :label="node.nodeName + ' · ' + (node.nodeCode || '#' + node.id)"
            :value="node.id"
          />
        </el-select>
        <select
          v-if="!room"
          aria-label="选择备课班级"
          value=""
          @change="emit('room', Number(($event.target as HTMLSelectElement).value), focus.id)"
        >
          <option disabled value="">选班搭配资料</option>
          <option v-for="r in rooms" :value="r.id" :key="r.id">{{ roomLabel(r) }}</option>
        </select>
        <RouterLink v-else-if="lessonLink" :to="lessonLink" class="action">
          带 {{ plan.materials.length }} 份资料备课 <el-icon><ArrowRight /></el-icon>
        </RouterLink>
        <button
          type="button"
          class="action"
          v-else-if="!coverage.count(focus.id)"
          @click="emit('upload', focus.id)"
        >
          为目标补资料
        </button>
        <span v-else-if="!plan.invalid" class="legacy">含旧班资料，换版后可带入</span>
      </div>
    </div>
    <div class="summary">
      <span role="status">{{ notes }}</span>
      <button type="button" :aria-expanded="expanded" @click="expanded = !expanded">
        {{ expanded ? '收起' : '查看选材依据' }} <el-icon><ArrowDown /></el-icon>
      </button>
    </div>
    <div v-if="expanded" class="reason">
      <p>只统计已发布的知识点关联，同一份资料只计一次。点击节点查看对应资料。资料数量不能说明学生已掌握。</p>
      <template v-if="room && plan.materials.length">
        <p v-if="pack">
          仅使用本课所选的知识点。{{ pack.exact ? '以最少资料覆盖已匹配的知识点。' : '每个点取首份可用资料后去重。' }}
        </p>
        <p v-else>
          按目标{{
            plan.onlyTarget ? '' : '与直接先修'
          }}选取能覆盖已匹配知识点的最少资料。带入前可在教学设计中核对。
        </p>
        <div class="files">
          <button
            type="button"
            v-for="file in plan.materials"
            :key="file.id"
            @click="emit('detail', file.id)"
          >
            <el-icon><Reading /></el-icon>{{ file.title }}
          </button>
        </div>
      </template>
      <template v-for="branch in [branches[0], branches[2]]" :key="branch.role">
        <div class="list" v-if="branch.nodes.length">
          <b>{{ branch.role }}</b>
          <button
            v-for="node in branch.nodes"
            type="button"
            :key="node.id"
            :class="{ gap: !coverage.count(node.id) }"
            @click="emit('focus', node.id)"
          >
            {{ node.nodeName }} · {{ coverage.count(node.id) }} 份
          </button>
        </div>
      </template>
    </div>
  </section>
</template>

<style scoped>
.selection {
  margin: 0 var(--space) 16px;
  border-radius: 12px;
  padding: 13px 18px;
  background:
    radial-gradient(ellipse at 48% 0%, #ddf4ed88, transparent 65%), linear-gradient(105deg, var(--soft), var(--wash));
  border: 1px solid #dce7fc;
  font-size: 13px;
  line-height: 1.5;
  color: var(--muted);
  container-type: inline-size;
}
header,
h3,
button,
a,
.summary,
.files,
.list {
  display: flex;
  align-items: center;
  gap: 6px;
}
header,
.files,
.summary,
.list {
  flex-wrap: wrap;
  gap: 6px 12px;
}
h3 {
  font-size: 15px;
  color: var(--blue-dark);
  margin: 0;
}
h3 .el-icon {
  font-size: 18px;
  color: var(--blue);
}
button,
a {
  border: 0;
  background: none;
  color: var(--blue);
  padding: 0;
  font: inherit;
  cursor: pointer;
  text-decoration: none;
}
button:focus-visible,
a:focus-visible,
select:focus-visible {
  outline: 3px solid var(--blue);
  outline-offset: 2px;
}
button:hover,
a:hover {
  text-decoration: underline;
}
header a {
  margin-left: auto;
}
.hint,
.summary,
.legacy {
  font-size: 12px;
}
.flow {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 8% minmax(0, 1fr) 8% minmax(0, 1fr) minmax(160px, 24%);
  align-items: center;
  margin: 10px 0 7px;
}
.branch {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  min-width: 0;
  position: relative;
}
.topic {
  flex-direction: column;
  gap: 1px;
  min-width: 0;
  color: #394968;
  padding: 4px;
  border-radius: 9px;
}
.topic:hover {
  background: #fff;
  text-decoration: none;
}
.topic strong {
  font-size: 15px;
  overflow-wrap: anywhere;
  max-width: 100%;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
small,
.topic span {
  font-size: 12px;
  color: var(--muted);
}
.central .topic {
  width: 100%;
  background: var(--blue);
  color: #fff;
  padding: 6px;
  box-shadow: 0 3px 12px #086c6120;
}
.central small,
.central .topic span {
  color: var(--soft);
}
.central .topic:hover {
  background: var(--blue-dark);
}
.more {
  border: 1px solid #b8ccf5;
  border-radius: 12px;
  height: 26px;
  padding: 0 6px;
  font-size: 12px;
}
.trace {
  width: 100%;
  height: 18px;
  stroke: #849fdf;
  stroke-width: 1.4;
  fill: none;
  stroke-linecap: round;
}
.trace path {
  vector-effect: non-scaling-stroke;
}
.trace.inactive {
  visibility: hidden;
}
.signal {
  stroke: var(--blue);
  stroke-dasharray: 13 105;
  stroke-width: 2.8;
}
@media (prefers-reduced-motion: no-preference) {
  .signal {
    animation: trace 1.5s ease-out 2 both;
  }
  .trace:nth-of-type(2) .signal {
    animation-delay: 0.45s;
  }
  @keyframes trace {
    from {
      stroke-dashoffset: 14;
    }
    to {
      stroke-dashoffset: -96;
    }
  }
}
@media (prefers-reduced-motion: reduce) {
  .signal {
    display: none;
  }
}
.picker {
  display: grid;
  gap: 6px;
  padding-left: 12px;
  border-left: 1px solid #dce7fc;
  min-width: 0;
}
select,
.action {
  width: 100%;
  box-sizing: border-box;
  min-height: 32px;
  background: #fff;
  border: 1px solid #b8ccf5;
  color: var(--blue);
  border-radius: 7px;
  cursor: pointer;
  font: inherit;
  justify-content: center;
  padding: 2px 7px;
}
.action:hover {
  text-decoration: none;
  background: var(--soft);
}
.summary {
  justify-content: space-between;
}
.summary button[aria-expanded='true'] .el-icon {
  transform: rotate(180deg);
}
.gap,
.topic .gap {
  color: #93560c;
}
.reason {
  margin-top: 10px;
  border-top: 1px dashed #b8ccf5;
  padding-top: 8px;
  max-height: 230px;
  overflow: auto;
}
.reason p {
  margin: 3px 0;
}
.list,
.files {
  gap: 5px;
  margin: 6px 0;
}
.list b {
  margin-right: 6px;
}
.list button,
.files button {
  padding: 4px 7px;
  border-radius: 6px;
  background: white;
  overflow-wrap: anywhere;
  max-width: 100%;
}
@container (max-width:650px) {
  .flow {
    grid-template-columns: minmax(0, 1fr) 5% minmax(0, 1fr) 5% minmax(0, 1fr);
  }
  .picker {
    grid-column: 1/-1;
    padding: 0;
    border: 0;
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
    margin-top: 10px;
  }
  .hint {
    display: none;
  }
}
@container (max-width:390px) {
  .branch {
    flex-direction: column;
  }
  .topic strong {
    font-size: 13px;
  }
  .topic {
    max-width: 100%;
  }
  .more {
    height: 22px;
  }
  .picker {
    grid-template-columns: minmax(0, 1fr);
  }
  .summary {
    gap: 3px;
  }
  .trace {
    height: 10px;
  }
}
</style>
