<script setup lang="ts">
import { defineAsyncComponent, nextTick, onMounted, onUnmounted, ref, useId } from 'vue'
import { Search, Close } from '@element-plus/icons-vue'
import { isShortcut } from './shortcut'

const FeatureIndex = defineAsyncComponent(() => import('./FeatureIndex.vue'))
defineProps<{ courseId?: number; classId?: number; ordinary?: boolean }>()
const emit = defineEmits<{ local: [id: string] }>()
const uid = useId()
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
  <button type="button" class="jump" ref="trigger" aria-haspopup="dialog" aria-keyshortcuts="Control+k Meta+k"
    title="查找功能（Ctrl K）" @click="open"><el-icon><Search/></el-icon>找功能</button>
  <Teleport to="body">
    <dialog v-if="visible" ref="modal" role="dialog" aria-modal="true" :aria-labelledby="uid" @cancel.prevent="close"
      @click.self="close">
      <div class="surface-index">
        <div class="modal-title"><h2 :id="uid">查找教学功能</h2>
          <button type="button" aria-label="关闭功能索引" @click="close"><el-icon><Close/></el-icon></button>
        </div>
        <FeatureIndex compact :scope="{ courseId, classId, ordinary }" @close="close" @local="emit('local', $event)" />
      </div>
    </dialog>
  </Teleport>
</template>
<style scoped>
button.jump,.modal-title button{display:inline-flex;align-items:center;gap:5px;cursor:pointer;border:1px solid #b8ccf5;background:#f6fbf8;color:var(--blue);font-family:inherit;border-radius:8px;padding:6px 10px;white-space:nowrap;min-height:32px}
button.jump{font-family:inherit;font-size:13px;font-weight:600;line-height:1.2}
button.jump:hover,.modal-title button:hover{background:#dce7fc}
button:focus-visible{outline:2px solid var(--blue);outline-offset:3px}
dialog{color:var(--ink);width:min(850px,94vw);max-height:88dvh;margin:auto;padding:0;border:none;border-radius:16px;box-shadow:0 16px 65px #12382f30;overscroll-behavior:contain}
dialog::backdrop{background:#0a272766}
.surface-index{padding:clamp(14px,3vw,28px)}
.modal-title{display:flex;align-items:center;justify-content:space-between;margin-bottom:14px}
.modal-title h2{margin:0;font-size:19px}
</style>
