<script setup lang="ts">
import { computed, ref } from 'vue'

const props = defineProps<{
  rooms: { id: number; className: string }[]
  initialRoom: number
  topics: { id: number; name: string; existing: boolean }[]
}>()
const emit = defineEmits<{ room: [id: number]; selection: [ids: number[]] }>()
const room = ref(props.initialRoom)
const available = props.topics.map(t => t.id)
const chosen = ref(available)
const all = computed(() => chosen.value.length === available.length)
function selectRoom(event: Event) {
  room.value = Number((event.target as HTMLSelectElement).value)
  emit('room', room.value)
}
function update(ids: number[]) {
  // Preserve teaching order even if the teacher deselects, then reselects a point.
  const selected = new Set(ids)
  chosen.value = available.filter(id => selected.has(id))
  emit('selection', chosen.value)
}
</script>

<template>
  <div class="topic-choice">
    <label>选择备课班级
      <select aria-label="选择备课班级" :value="room" @change="selectRoom">
        <option v-for="c in rooms" :key="c.id" :value="c.id">{{ c.className }} · #{{ c.id }}</option>
      </select>
    </label>
    <div class="quantity">
      <strong aria-live="polite">已选 {{ chosen.length }} / {{ topics.length }} 个知识点</strong>
      <button v-if="topics.length > 1" type="button" @click="update(all ? [] : available)">{{ all ? '清空选择' : '全选' }}</button>
    </div>
    <div class="checklist" role="group" aria-label="带入本班的知识点">
      <label v-for="item in topics" :key="item.id">
        <input type="checkbox" :checked="chosen.includes(item.id)"
          @change="update(($event.target as HTMLInputElement).checked ? [...chosen, item.id] : chosen.filter(id => id !== item.id))">
        <span>{{ item.name }}</span>
        <small v-if="item.existing && room === initialRoom">原稿已有</small>
      </label>
    </div>
    <p role="alert" v-if="!chosen.length">请至少选择一个知识点，或点“保持原稿”。</p>
    <p v-else>保留原稿已有的知识点，重复项会自动跳过。追加后请核对，再保存本班记录。</p>
  </div>
</template>

<style scoped>
:global(.cw-topic-confirm.el-message-box) { width: min(460px, 94vw); max-width: 94vw; max-height: 94dvh; overflow-y: auto; padding: 22px; border-radius: 14px; }
:global(.cw-topic-confirm .el-message-box__message) { width: 100%; min-width: 0; }
:global(.cw-topic-confirm .el-message-box__title) { font-weight: 600; color: var(--ink); }
:global(.cw-topic-confirm .el-message-box__btns .el-button) { min-height: 38px; }
.topic-choice { color: var(--ink); font-size: 14px; line-height: 1.6; }
select { display: block; width: 100%; padding: 9px; margin-top: 6px; font: inherit; border: 1px solid #c6d5f3; border-radius: 8px; background: white; color: var(--ink); }
.quantity, .checklist label { display: flex; align-items: center; gap: 10px; }
.quantity { margin: 14px 0 7px; justify-content: space-between; }
.quantity strong { font-weight: 600; }
.quantity button { border: 0; background: transparent; color: var(--blue); padding: 7px 0 7px 10px; }
.quantity button:hover { text-decoration: underline; }
.checklist { overflow: auto; max-height: min(31dvh, 290px); border: 1px solid var(--line); border-radius: 9px; overscroll-behavior: contain; }
.checklist label { padding: 9px 12px; cursor: pointer; min-height: 42px; }
.checklist label + label { border-top: 1px solid #eff2f8; }
.checklist label:hover, .checklist label:focus-within { background: var(--soft); }
input { flex: none; accent-color: var(--blue); width: 16px; height: 16px; margin: 0; }
span { flex: 1; min-width: 0; overflow-wrap: anywhere; }
small { font-size: 13px; color: var(--muted); }
.topic-choice p { font-size: 13px; line-height: 1.65; margin: 12px 0 0; color: var(--muted); }
.topic-choice p[role=alert] { color: #a34817; }
@media (max-width: 470px) {
  :global(.cw-topic-confirm.el-message-box) { padding: 16px; }
  select { font-size: 16px; }
  .checklist label { min-height: 44px; }
}
</style>
