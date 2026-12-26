<script setup lang="ts">
import { contextKey } from './context'
import { computed, defineAsyncComponent, inject, nextTick, onMounted, onUnmounted, ref, useId } from 'vue'
import { Search, Close } from '@element-plus/icons-vue'
import { isShortcut } from './shortcut'

const FeatureIndex = defineAsyncComponent(() => import('./FeatureIndex.vue'))
const props = defineProps<{ courseId?: number; classId?: number; ordinary?: boolean }>()
const context = inject(contextKey, undefined)
const scope = computed(() => {
  const current = context?.value
  const { classId, courseId, ordinary } = props
  if (!current || current.courseId !== courseId || classId !== current.classId) return props
  return { courseId, ordinary, classId, catalogNodeId: current.catalogNodeId }
})
const emit = defineEmits<{ local: [id: string] }>()
const uid = useId()
const tools = inject('teacherTools', '')
const keys = /Mac|iPhone|iPad/.test(navigator.platform) ? '⌘ K' : 'Ctrl K'
const modal = ref<HTMLDialogElement>()
const trigger = ref<HTMLButtonElement>()
const visible = ref(false)
async function open() {
  if (visible.value) return
  visible.value = true
  await nextTick()
  modal.value?.showModal()
}
function close() {
  modal.value?.close()
  visible.value = false
  trigger.value?.focus({ preventScroll: true })
}
function shortcut(e: KeyboardEvent) {
  if (!isShortcut(e)) return
  e.preventDefault()
  void open()
}
onMounted(() => window.addEventListener('keydown', shortcut))
onUnmounted(() => window.removeEventListener('keydown', shortcut))
</script>
<template>
  <Teleport defer :to="tools || 'body'" :disabled="!tools">
  <button type="button" class="jump" aria-label="找功能" ref="trigger" aria-haspopup="dialog" aria-keyshortcuts="Control+k Meta+k"
    :title="'查找功能（' + keys + '）'" @click="open"><el-icon><Search/></el-icon><span>找功能</span><kbd v-if="tools">{{ keys }}</kbd></button>
  </Teleport>
  <Teleport to="body">
    <dialog v-if="visible" ref="modal" role="dialog" aria-modal="true" :aria-labelledby="uid" @cancel.prevent="close"
      @click.self="close">
      <div class="surface-index">
        <div class="modal-title"><h2 :id="uid">查找教学功能</h2>
          <button type="button" aria-label="关闭功能索引" @click="close"><el-icon><Close/></el-icon></button>
        </div>
        <FeatureIndex compact :scope="scope" @close="close" @local="emit('local', $event)" />
      </div>
    </dialog>
  </Teleport>
</template>
<style scoped>
button.jump,.modal-title button{display:inline-flex;align-items:center;gap:5px;cursor:pointer;border:1px solid #b8ccf5;background:white;color:var(--blue);font-family:inherit;border-radius:8px;padding:6px 10px;white-space:nowrap;min-height:32px}
button.jump{font-family:inherit;font-size:13px;font-weight:600;line-height:1.2}
button.jump:hover,.modal-title button:hover{background:#dce7fc}
button:focus-visible{outline:2px solid var(--blue);outline-offset:3px}
dialog{color:var(--ink);width:min(850px,94vw);max-height:88dvh;margin:auto;padding:0;border:none;border-radius:16px;box-shadow:0 16px 65px #1725442b;overscroll-behavior:contain}
dialog::backdrop{background:#14234557}
.surface-index{padding:clamp(14px,3vw,28px)}
.modal-title{display:flex;align-items:center;justify-content:space-between;margin-bottom:14px}
.modal-title h2{margin:0;font-size:19px}
button.jump { background:var(--wash); border-color:var(--line); color:#415171; min-height:32px; gap:6px; padding:4px 10px; font-weight:500; transition:background-color .12s, border-color .12s; }
.jump kbd { font:12px system-ui; border-radius:4px; padding:1px 5px; background:white; color:var(--muted); border:1px solid var(--line); }
.jump i { font-size:16px; }
@media(pointer:coarse){button.jump{min-height:40px;min-width:40px;justify-content:center}}
.modal-title button { padding:8px; color:var(--muted); border:0; font-size:18px; }
@media(max-width:1050px){.jump kbd{display:none}}
@media(max-width:700px){button.jump{padding:8px;background:transparent;border:0}.jump span{display:none}.jump i{font-size:20px}}
@media(prefers-reduced-motion:no-preference){
  dialog[open]{animation:find-in .15s cubic-bezier(.2,.75,.25,1)}
  dialog[open]::backdrop{animation:veil-in .15s ease-out}
  @keyframes find-in{from{opacity:0;transform:translateY(-5px) scale(.99)}}
  @keyframes veil-in{from{opacity:0}}
}
</style>
