<script setup lang="ts">
import { computed } from 'vue'
import type { Room, Scope } from './scope'
import { projectCoverage, type MaterialIndex, type TaggedMaterial } from './materialPath'

const props = defineProps<{
  index: MaterialIndex
  files: TaggedMaterial[]
  rooms: Room[]
  scope: Scope
  ids: number[]
  previousId?: number
  series?: { ids: number[]; replacing: boolean }
  partial: boolean
  mode: 'publish' | 'review' | 'draft'
}>()
const impact = computed(() =>
  projectCoverage(
    props.index,
    props.files,
    props.rooms.map((room) => room.id),
    props.ids,
    props.scope,
    props.previousId,
    props.series,
  ),
)
const forecast = computed(() => {
  const labels = new Map(props.rooms.map((room) => [room.id, room.className + ' #' + room.id]))
  return impact.value
    .filter((change) => change.gained.length || change.lost.length)
    .map((change) => ({ ...change, label: labels.get(change.room) }))
})
const relevant = computed(
  () => props.ids.some((id) => props.index.graph.byId.has(id)) || forecast.value.length,
)
</script>
<template>
  <aside v-if="relevant" aria-live="polite" aria-label="资料覆盖变化">
    <strong>{{
      mode === 'review' ? '按当前勾选保存' : mode === 'draft' ? '草稿引用' : '按当前范围发布'
    }}</strong>
    <span v-if="mode === 'draft'">仅教师可见，确认后仍需单独发布。</span>
    <span v-else-if="!impact.length">选班后可预览哪些知识点将首次关联资料。</span>
    <span v-else-if="partial">资料列表不完整，暂时无法判断覆盖变化。</span>
    <span v-else-if="!forecast.length">已选关联不会改变各班有资料的知识点范围。</span>
    <template v-else>
      <span>预计 {{ forecast.length }} 个班的知识点覆盖有变化</span>
      <div class="rows">
        <div class="room" v-for="change in forecast" :key="change.room">
          <b>{{ change.label }}</b>
          <span
            class="gain"
            v-if="change.gained.length"
            :key="'gain' + change.gained.map((n) => n.id).join('-')"
          >
            首次覆盖 {{ change.gained.map((n) => n.nodeName).join('、') }}
          </span>
          <span class="loss" v-if="change.lost.length" :key="'loss' + change.lost.map((n) => n.id).join('-')">
            将失去唯一关联资料 {{ change.lost.map((n) => n.nodeName).join('、') }}
          </span>
        </div>
      </div>
    </template>
  </aside>
</template>
<style scoped>
aside {
  margin: 8px 0 12px;
  padding: 10px 12px;
  border-radius: 10px;
  color: #394968;
  background: var(--soft);
  font-size: 13px;
  line-height: 1.65;
  overflow-wrap: anywhere;
}
strong {
  color: var(--blue);
  margin-right: 8px;
}
.rows {
  max-height: 122px;
  overflow: auto;
}
.room {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 4px 10px;
  margin-top: 4px;
}
.room b {
  font-weight: 500;
}
.gain {
  color: var(--blue-dark);
}
.loss {
  color: #954004;
}
@media (prefers-reduced-motion: no-preference) {
  .gain,
  .loss {
    animation: arrive 0.25s ease-out;
  }
  @keyframes arrive {
    from {
      opacity: 0;
      transform: translateY(4px);
    }
  }
}
</style>
