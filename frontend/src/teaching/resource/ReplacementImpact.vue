<script setup lang="ts">
import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { studio } from '../api/studio'
import { readScope, roomLabel, type Room } from './scope'
import { lessonUses, replacementSource, type ReplacementSource } from './replacementImpact'
import HistoryImpact from './HistoryImpact.vue'

const props = defineProps<{ resource: ReplacementSource; rooms: Room[]; classId?: number; disabled: boolean }>()
const source = shallowRef<Awaited<ReturnType<typeof replacementSource>>>()
const lessons = shallowRef<ReturnType<typeof lessonUses>>()
const problem = ref('')
const loading = ref(false)
const selected = ref<number>()
const available = computed(() => {
  const item = props.resource.edition
  if (!item) return []
  const scope = readScope(item, props.resource.courseId)
  return props.rooms.filter(room => room.status === 'OPEN' && (scope === '*' || scope.includes(room.id)))
})
const room = computed(() => available.value.find(r => r.id === (props.classId ?? selected.value)))

let sequence = 0
async function check(withLessons = false) {
  const { id, courseId, edition } = props.resource
  const target = withLessons ? room.value : undefined
  if (withLessons && !target) return
  const token = ++sequence
  problem.value = ''
  lessons.value = undefined
  source.value = undefined
  if (!edition) {
    loading.value = false
    problem.value = '旧版资料缺少版次记录，无法核对已确认引文和教案引用。'
    return
  }
  loading.value = true
  try {
    const verified = await replacementSource(props.resource)
    if (token !== sequence) return
    if (!verified) {
      problem.value = '资料版次或可见范围已变化，请刷新列表并重新核对。'
      return
    }
    source.value = verified
    if (target && target.id === room.value?.id) {
      const { data } = await studio(courseId, target.id).load()
      if (token === sequence && target.id === room.value?.id) lessons.value = lessonUses(data, id, verified.revision)
    }
  } catch {
    if (token === sequence) problem.value = source.value
      ? '未能核对本班备课记录，暂时无法判断哪些课次引用了此版资料。'
      : '未能核对当前资料，可能已换版、移除或失去访问权限。'
  } finally {
    if (token === sequence) loading.value = false
  }
}
watch(() => props.resource, () => {
  selected.value = undefined
  void check()
}, { immediate: true, deep: true })
watch(() => room.value?.id, () => {
  lessons.value = undefined
  if (source.value) {
    sequence++
    loading.value = false
    problem.value = ''
  }
})
onBeforeUnmount(() => { sequence++ })
</script>

<template>
  <aside aria-label="换版影响" aria-live="polite">
    <b>换版影响</b>
    <p v-if="loading" role="status">{{ source ? '正在核对本班课次…' : '正在核对当前资料…' }}</p>
    <p v-if="problem" role="alert">
      {{ problem }}
      <el-button v-if="resource.edition && !source" link type="primary" :disabled="disabled" @click="check()">重新核对</el-button>
    </p>
    <template v-if="source">
      <p>V{{ source.revision }} 已确认 {{ source.count }} 处引文，涉及 {{ source.topics.size }} 个知识点。</p>
      <details v-if="source.count" open>
        <summary>新版需重新核对的知识点</summary>
        <div v-for="[id, topic] in source.topics" :key="id">{{ topic.name }} #{{ id }} · {{ topic.count }} 处</div>
      </details>
      <p>保存新版草稿不影响在读班级。发布时只切换选中的班级，旧版引用不会自动改指新版。</p>
      <el-select popper-class="teaching-options" :show-arrow="false" v-if="classId == null && available.length" v-model="selected" aria-label="核对换版影响的教学班"
        placeholder="选择一个原版可见班级" :disabled="disabled || loading">
        <el-option v-for="r in available" :key="r.id" :label="roomLabel(r)" :value="r.id" />
      </el-select>
      <p v-else-if="!room">当前没有可核对的原版可见班级。</p>
      <template v-if="room">
        <span v-if="classId != null">{{ room.className }}　</span>
        <el-button link type="primary" :disabled="disabled || loading" @click="check(true)">
          核对当前稿和存档 · #{{ room.id }}
        </el-button>
        <template v-if="lessons">
          <p>本班已保存记录（修订 {{ lessons.revision }}）中有 {{ lessons.uses.length }} 份设计关联了此版附件。</p>
          <div v-for="(title, i) in lessons.uses" :key="i">{{ title }}</div>
          <p v-if="lessons.citations.length">另有 {{ lessons.citations.length }} 份设计只在追问出处中引用了此版资料。</p>
          <div v-for="(title, i) in lessons.citations" :key="'source-' + i">{{ title }}</div>
          <p v-if="lessons.mentions.length">另有 {{ lessons.mentions.length }} 份设计的教师追问含此版引文标记，请核对原稿。</p>
          <div v-for="(title, i) in lessons.mentions" :key="'note-' + i">{{ title }}</div>
          <small>核对已保存的附件、追问出处和标准引文标记。手写引用和其他窗口未保存的修改可能遗漏。</small>
          <HistoryImpact v-if="resource.edition" :course-id="resource.courseId" :class-id="room.id"
            :id="resource.id" :version="resource.edition.version" :disabled="disabled || loading" />
        </template>
      </template>
    </template>
  </aside>
</template>
