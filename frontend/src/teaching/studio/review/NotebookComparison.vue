<script setup lang="ts">
import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { DocumentChecked } from '@element-plus/icons-vue'
import { useTeachingChanges } from '../../flow/changes'
import type { studio } from '../../api/studio'
import { restoreData, type Notebook } from '../lesson'
import { otherEdits } from './classroomSave'

const props = defineProps<{
  api: ReturnType<typeof studio>
  version: number
  revision: number
  busy: boolean
  saved: string
  current: Notebook
}>()
defineEmits<{ backup: []; reload: [] }>()
const checking = ref(false)
const message = ref('')
const latest = shallowRef<{ book: Notebook; revision: number }>()
const diff = computed(() => {
  if (!latest.value) return
  const previous = JSON.parse(props.saved) as Notebook
  const local = otherEdits(previous, props.current)
  const remote = otherEdits(previous, latest.value.book)
  const distinct = otherEdits(props.current, latest.value.book)
  const conflicts = local.filter((k) => remote.includes(k) && distinct.includes(k))
  return { local, remote, conflicts, same: distinct.length === 0 }
})
let request = 0
function clear() {
  request++
  message.value = ''
  checking.value = false
  latest.value = undefined
}
watch([() => props.api, () => props.revision, () => props.version], clear, { flush: 'sync' })
onBeforeUnmount(clear)
useTeachingChanges((changes) => {
  if (changes.has('studio') && !props.busy) void compare(true)
})
async function compare(quiet = false) {
  if (props.busy) return
  clear()
  const turn = request
  checking.value = true
  try {
    const { data } = await props.api.load()
    if (turn !== request) return
    if (!Number.isSafeInteger(data.revision) || data.revision < props.revision || !data.content)
      throw Error('invalid revision')
    if (quiet && data.revision === props.revision) return
    latest.value = { book: restoreData(data.content, props.version), revision: data.revision }
  } catch {
    if (turn === request) message.value = '暂时无法核对本班版本，编辑内容已保留。'
  } finally {
    if (turn === request) checking.value = false
  }
}
</script>

<template>
  <section aria-label="本班保存版本">
    <el-button link :loading="checking" :disabled="busy" title="核对保存版本" aria-label="核对保存版本" @click="compare()">
      <el-icon v-if="!checking" class="check-icon"><DocumentChecked /></el-icon><span class="check-label">核对保存版本</span>
    </el-button>
    <span v-if="message" role="alert">{{ message }}</span>
    <div v-if="latest && diff" class="note" role="status">
      <strong>本页基于 V{{ revision }} · 已保存 V{{ latest.revision }}</strong>
      <p v-if="diff.same">本页内容与已保存记录一致。</p>
      <template v-else>
        <p>本页修改　{{ diff.local.join('、') || '无' }}</p>
        <p>服务端修改　{{ diff.remote.join('、') || '无' }}</p>
        <p v-if="diff.conflicts.length">两边都改过　{{ diff.conflicts.join('、') }}。请导出本地备份后再核对。</p>
        <details v-if="current.draft.goal !== latest.book.draft.goal">
          <summary>比较教学目标</summary>
          <p>本页　{{ current.draft.goal || '未填' }}</p>
          <p>已保存　{{ latest.book.draft.goal || '未填' }}</p>
        </details>
      </template>
      <el-button v-if="diff.local.length" link @click="$emit('backup')">备份本地编辑</el-button>
      <el-button v-if="latest.revision !== revision" link :disabled="busy" @click="$emit('reload')">重新载入已保存版本</el-button>
      <el-button link @click="clear">收起对比</el-button>
    </div>
  </section>
</template>
