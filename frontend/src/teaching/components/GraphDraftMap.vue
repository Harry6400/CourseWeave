<script setup lang="ts">
import { computed, ref } from 'vue'
import GraphCanvas from '../graph/GraphCanvas.vue'
import type { GraphPreview, GraphSelection } from '../api/knowledge'
import { indexGraph, type Edge, type Node, opposite, relations } from '../graph/topology'

const props = defineProps<{ preview: GraphPreview; selection: GraphSelection; busy: boolean }>()
defineEmits<{ omit: [code: string] }>()
const focus = ref<number>()
// Use negative, position-stable IDs only inside this dialog. Confirmation accepts original codes and indexes.
const graph = computed(() => {
  const keep = new Set(props.selection.nodeCodes)
  const { nodes, edges } = props.preview.draft
  const ids = new Map(nodes.map(({ code }, i) => [code, -i - 1]))
  const selected: Node[] = nodes
    .filter((n) => keep.has(n.code))
    .map((n) => ({
      id: ids.get(n.code)!,
      courseId: 0,
      nodeName: n.name,
      nodeCode: n.code,
      sourceLocation: n.location,
      sourceQuote: n.quote,
      level: n.level,
      difficulty: n.difficulty,
      description: n.description,
    }))
  const links: Edge[] = props.selection.edgeIndexes.map((i) => {
    const e = edges[i]
    return {
      id: -i - 1,
      sourceNodeId: ids.get(e.sourceCode)!,
      targetNodeId: ids.get(e.targetCode)!,
      relationType: e.relationType,
    }
  })
  return indexGraph(selected, links, [])
})
const active = computed(() => graph.value.byId.get(focus.value!) ?? graph.value.hub)
const linked = computed(() => graph.value.incident.get(active.value?.id) ?? [])
const children = computed(() =>
  props.preview.draft.nodes.some(
    (n) => n.parentCode === active.value?.nodeCode && props.selection.nodeCodes.includes(n.code),
  ),
)
const surface = ref<InstanceType<typeof GraphCanvas>>()
function choose(id: number) {
  focus.value = id
  surface.value?.locate(id)
}
</script>
<template>
  <p v-if="!active">还没有选中内容。请在“知识点”页勾选候选项。</p>
  <p v-else-if="graph.nodes.length > 160 || graph.edges.length > 700">
    选中内容较多，请先在知识点或关系页缩小范围。仍可按全部勾选项确认导入。
  </p>
  <template v-else>
    <p>仅显示本次勾选的内容。点选节点可查看原文，调整位置不会改变课程。</p>
    <div class="preview-map">
      <GraphCanvas
        ref="surface"
        :nodes="graph.nodes"
        :edges="graph.edges"
        :active="active.id"
        read-only
        embedded
        :wide="false"
        storage-key=""
        @choose="focus = $event"
      />
      <aside>
        <small>{{ preview.reused.includes(active.nodeCode!) ? '复用已有知识点' : '新增知识点' }}</small>
        <h3>{{ active.nodeName }}</h3>
        <blockquote>
          <b>{{ active.sourceLocation }}</b
          >{{ active.sourceQuote }}
        </blockquote>
        <div v-if="!linked.length">本次没有选中相邻关系</div>
        <button v-for="edge in linked" :key="edge.id" @click="choose(opposite(edge, active.id))">
          <b
            >{{ edge.relationType === 'RELATED' ? '↔' : edge.sourceNodeId === active.id ? '→' : '←' }}
            {{ relations[edge.relationType] }}</b
          >
          {{ graph.byId.get(opposite(edge, active.id))?.nodeName }}
        </button>
        <el-button link type="danger" :disabled="busy" @click="$emit('omit', active.nodeCode!)">
          {{ children ? '取消勾选本点及下级' : '取消勾选本点' }}
        </el-button>
        <small>相连的关系会一并取消</small>
      </aside>
    </div>
  </template>
</template>
<style scoped>
p {
  font-size: 13px;
  margin: 10px 0;
}
.preview-map {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 216px;
  border: 1px solid var(--line);
  border-radius: 10px;
  overflow: hidden;
  height: clamp(310px, calc(90dvh - 300px), 535px);
}
aside {
  padding: 12px;
  overflow: auto;
  font-size: 13px;
  border-left: 1px solid var(--line);
}
h3 {
  color: var(--ink);
  margin: 2px 0 10px;
}
small {
  display: block;
  color: var(--muted);
  font-size: 12px;
}
blockquote {
  background: var(--soft);
  margin: 0 0 10px;
  padding: 10px;
  border-radius: 6px;
}
blockquote b {
  display: block;
  color: var(--blue);
}
button:not(.el-button) {
  display: flex;
  align-items: baseline;
  gap: 9px;
  border: 0;
  border-bottom: 1px solid var(--line);
  text-align: left;
  padding: 7px 0;
  width: 100%;
  color: #394968;
  background: transparent;
  font-size: 13px;
}
button b {
  white-space: nowrap;
  color: var(--blue);
}
button:hover {
  color: var(--blue);
}
.el-button {
  margin-top: 12px;
}
@media (max-width: 720px) {
  .preview-map {
    grid-template-columns: 100%;
    height: auto;
  }
  aside {
    max-height: 215px;
    border: 0;
    border-top: 1px solid var(--line);
  }
}
</style>
