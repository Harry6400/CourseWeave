<script setup lang="ts">
import { ref } from 'vue'
import { ElButton, ElCheckbox } from 'element-plus'
import { DocumentAdd } from '@element-plus/icons-vue'

defineProps<{ disabled: boolean }>()
const subtitle = defineModel<File | undefined>('subtitle', { required: true })
const transcribe = defineModel<boolean>('transcribe', { required: true })
const chooser = ref<HTMLInputElement>()
const error = ref('')

function selectSubtitle() {
  const input = chooser.value
  const file = input?.files?.[0]
  if (!input || !file) return
  // The selected file lives in the form model. Allow the same file to be picked after correction.
  input.value = ''
  if (!/\.(srt|vtt)$/i.test(file.name) || !file.size || file.size > 2_000_000) {
    error.value = '请选择非空的 SRT 或 VTT 字幕文件，大小不超过 2 MB。'
    return
  }
  error.value = ''
  subtitle.value = file
  transcribe.value = false
}
</script>

<template>
  <section class="video-captions" aria-label="视频知识点来源">
    <div class="choices">
      <input ref="chooser" type="file" hidden accept=".vtt,.srt" :disabled="disabled" @change="selectSubtitle" />
      <ElButton :icon="DocumentAdd" :disabled="disabled" @click="chooser?.click()">
        {{ subtitle ? '更换字幕' : '选择字幕' }}
      </ElButton>
      <template v-if="subtitle">
        <span class="name">{{ subtitle.name }}</span>
        <ElButton link type="primary" :disabled="disabled" @click="subtitle = undefined; error = ''">移除字幕</ElButton>
      </template>
      <ElCheckbox v-else v-model="transcribe" :disabled="disabled">本机转写讲解</ElCheckbox>
    </div>
    <p v-if="error" role="alert">{{ error }}</p>
    <p role="status" v-if="subtitle">将按配套字幕推荐知识点。请核对字幕时间与视频进度是否一致。</p>
    <p role="status" v-else-if="transcribe">需要服务器已配置本地 Whisper。转写可能有误，保存草稿后可按时间核对。也可以改用校正过的字幕。</p>
    <p role="status" v-else>选择 SRT 或 VTT 字幕，或勾选转写来查找知识点。两项都不选时只上传视频，可手动关联知识点。</p>
  </section>
</template>

<style scoped>
.video-captions {
  margin-block: 12px 4px;
  padding: 14px 16px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--wash);
}
.choices { display: flex; gap: 12px 18px; align-items: center; flex-wrap: wrap; }
.choices .el-button, .choices .el-checkbox { margin: 0; min-height: 36px; }
.name { overflow-wrap: anywhere; color: var(--ink); }
.video-captions p { font-size: 13px; color: var(--muted); margin: 10px 0 0; line-height: 1.65; }
.video-captions [role=alert] { color: #ad3037; }
</style>
