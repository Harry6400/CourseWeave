<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { EditionSummary } from '../api/editions'
import TeachingSelect from '../components/TeachingSelect.vue'
import { isDraft, readScope, roomLabel, type Room, type Scope } from './scope'

const props = defineProps<{
  editions: EditionSummary[]
  selected: EditionSummary
  rooms: Room[]
  disabled: boolean
  scope?: Scope
  replacement?: string
  keepScope?: boolean
}>()
defineEmits<{
  adopt: [edition: EditionSummary, room: Room]
  inspect: [id: number]
}>()
const roomId = ref<number>()
const choice = ref<number>()
const editing = computed(() => props.scope !== undefined)
watch([() => props.selected, editing], () => { roomId.value = choice.value = undefined })

function label(item?: EditionSummary) {
  if (!item) return '未发布'
  return 'V' + item.revision + (item.fileName ? ' · ' + item.fileName : '')
}
const proposed = computed(() => props.replacement
  ? 'V' + (Math.max(...props.editions.map(item => item.revision)) + 1) + ' · ' + props.replacement
  : label(props.selected))
const live = computed(() => props.editions.filter(item => item.active && !isDraft(item)))
const future = computed(() => {
  const current = live.value.find(item => item.futureClasses)
  if (props.scope === '*' || props.keepScope) return proposed.value
  if (editing.value && !props.replacement && current?.id === props.selected.id) return
  if (current) return label(current)
})
const eligible = computed(() => props.editions.filter(item => item.restorable && !isDraft(item)))
const assignments = computed(() => props.rooms.map(room => {
  const current = live.value.find(item => {
    const scope = readScope(item, room.id)
    return scope === '*' || scope.includes(room.id)
  })
  const chosen = props.scope === '*' || props.scope?.includes(room.id)
  const withdrawn = editing.value && !props.replacement && current?.id === props.selected.id && !chosen
  const change = chosen && (props.replacement || current?.id !== props.selected.id)
  return {
    room, current, next: withdrawn ? '停止共享' : change ? proposed.value : undefined,
    canSwitch: eligible.value.some(item => item.id !== current?.id),
  }
}))
const selectedRow = computed(() => assignments.value.find(row => row.room.id === roomId.value))
const alternatives = computed(() => eligible.value.filter(item => item.id !== selectedRow.value?.current?.id))
const target = computed(() => alternatives.value.find(item => item.id === choice.value))
function choose(id: number) {
  roomId.value = roomId.value === id ? undefined : id
  choice.value = undefined
}
</script>

<template>
  <section class="assignments" aria-label="按班采用版本">
    <h3>{{ editing ? '发布后的班级变化' : '各班采用的版本' }}</h3>
    <ul aria-live="polite">
      <li v-for="row in assignments" :key="row.room.id">
        <b>{{ roomLabel(row.room) }}</b>
        <span>{{ label(row.current) }}
          <strong v-if="row.next"> → {{ row.next }}</strong>
          <small v-else-if="editing">（不变）</small>
        </span>
        <el-button v-if="editing && row.next && row.current" type="primary" link :disabled="disabled"
          :aria-label="'核对' + roomLabel(row.room) + '当前版引文'"
          @click="$emit('inspect', row.current.id)">查看原引文</el-button>
        <el-button v-else-if="!editing && row.canSwitch" type="primary" link :disabled="disabled"
          :aria-expanded="roomId === row.room.id" :aria-label="'为' + roomLabel(row.room) + '选择版本'"
          @click="choose(row.room.id)">{{ roomId === row.room.id ? '收起' : '改用其他版' }}</el-button>
      </li>
    </ul>
    <p v-if="future">以后新开班默认采用 {{ future }}。</p>
    <p v-if="editing && (replacement || isDraft(selected))">保存草稿不改变学生看到的版本。旧引文仍指向原版。</p>
    <p v-else-if="editing">修改本版的发布范围会影响未勾选的原有班级。旧引文仍指向原版。</p>
    <div v-else-if="selectedRow && selectedRow.canSwitch" class="switcher">
      <b>{{ roomLabel(selectedRow.room) }}</b>
      <TeachingSelect v-model="choice" :disabled="disabled" label="改用已发布版本" placeholder="选择已发布版本"
        :options="alternatives.map(item => ({ value: item.id, label: label(item) }))" />
      <template v-if="target">
        <p role="status">仅此班从「{{ label(selectedRow.current) }}」改为「{{ label(target) }}」。其他班不变，已有引文仍指向原版。</p>
        <div class="actions">
          <el-button :disabled="disabled" @click="$emit('inspect', target.id)">查看原件和引文</el-button>
          <el-button type="primary" :disabled="disabled" @click="$emit('adopt', target, selectedRow.room)">确认改用 V{{ target.revision }}</el-button>
        </div>
      </template>
    </div>
  </section>
</template>

<style scoped>
.assignments { margin: 12px 0; color: var(--ink); font-size: 13px; line-height: 1.55; overflow-wrap: anywhere }
h3 { margin: 0 0 4px; font-size: 14px }
ul { list-style: none; margin: 0; padding: 0; max-height: 190px; overflow-y: auto }
li { display: grid; grid-template-columns: minmax(90px, 1fr) minmax(0, 2fr) auto; gap: 6px 12px; align-items: center; padding: 7px 2px; border-top: 1px solid var(--line) }
strong { color: var(--blue-dark) }
small, p { color: var(--muted); font-size: inherit }
p { margin: 6px 0 0 }
.switcher { display: grid; gap: 8px; margin-top: 10px; padding: 10px 12px; border-radius: 8px; background: var(--soft) }
.switcher p { margin: 0; color: var(--ink) }
.actions { display: flex; justify-content: flex-end; flex-wrap: wrap; gap: 8px }
.actions :deep(.el-button) { margin: 0 }
@media (max-width: 540px) {
  li { grid-template-columns: minmax(0, 1fr) auto }
  li span { grid-row: 2; grid-column: 1 / -1 }
}
</style>
