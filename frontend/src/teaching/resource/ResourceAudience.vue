<script setup lang="ts">
import { computed } from 'vue'
import { roomLabel, type Room, type Scope } from './scope'

const props = defineProps<{ rooms: Room[]; disabled?: boolean; allowDraft?: boolean }>()
const scope = defineModel<Scope>({ required: true })
const open = computed(() => props.rooms.filter(r => r.status === 'OPEN'))

function toggle(id: number) {
  if (scope.value === '*') scope.value = [id]
  else if (scope.value.includes(id)) scope.value = scope.value.filter(value => value !== id)
  else scope.value = [...scope.value, id]
}
</script>

<template>
  <fieldset :disabled="disabled" class="audience">
    <legend>发布范围</legend>
    <div class="rooms">
      <label v-for="room in open" :key="room.id">
        <input type="checkbox" :value="room.id" :checked="scope !== '*' && scope.includes(room.id)" @change="toggle(room.id)" />
        {{ roomLabel(room) }}
      </label>
      <label>
        <input type="checkbox" :checked="scope === '*'" :disabled="!open.length" @change="scope = scope === '*' ? [] : '*'" />
        全部教学班
      </label>
    </div>
    <p aria-live="polite">
      <strong v-if="scope === '*'">本课所有开放班级及以后新开的班级都可见。</strong>
      <span v-else-if="scope.length">仅发布给选中的 {{ scope.length }} 个班级。</span>
      <span v-else>发布前请选择班级。</span>
      <span v-if="allowDraft">草稿仅教师可见，发布时需重新选班。</span>
    </p>
  </fieldset>
</template>

<style scoped>
.audience { margin: 0 0 16px; min-width: 0; border: 1px solid #cfe2df; border-radius: 10px; padding: 10px 14px 12px }
legend { padding-inline: 5px; color: #284752; font-weight: 600 }
.rooms { display: flex; flex-wrap: wrap; gap: 8px; max-height: 144px; overflow-y: auto }
label { display: inline-flex; align-items: center; gap: 6px; padding: 6px 10px; border: 1px solid #dce5eb; border-radius: 7px; color: #3c5364; cursor: pointer; overflow-wrap: anywhere }
label:has(:checked) { color: #0e665f; border-color: #7ab8b2; background: #eef9f7 }
label:has(:focus-visible) { outline: 2px solid #087568; outline-offset: -2px }
label:has(:disabled) { cursor: default; opacity: .75 }
input { margin: 0; accent-color: #11766c }
p { margin: 8px 0 0; font-size: 13px; line-height: 1.6; color: #526879 }
strong { color: #854906 }
</style>
