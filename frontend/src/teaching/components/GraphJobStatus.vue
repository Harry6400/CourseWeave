<script setup lang="ts">
import type { GraphJob } from '../api/graphJobs'
defineProps<{ job: GraphJob; filename?: string; guidance?: string }>()
const consent = defineModel<boolean>({ required: true })
</script>

<template>
  <section class="job" aria-live="polite">
    <strong v-if="job.phase === 'READY'">材料预检完成 · 尚未请求模型</strong>
    <strong v-else-if="job.phase === 'FAILED'">本次构图未完成</strong>
    <strong v-else>正在提取知识点与关系</strong>
    <p>{{ filename || '本课构图任务' }} · 图谱 V{{ job.graphVersion }}</p>
    <div class="meter">
      <span
        >材料正文与定位标记 <b>{{ job.characters.toLocaleString() }}</b> 字符</span
      >
      <span
        >完成校验 <b>{{ job.completed }} / {{ job.total }}</b> 批</span
      >
    </div>
    <progress
      v-if="job.phase !== 'READY'"
      aria-label="完成校验的批次"
      :value="job.completed"
      :max="job.total"
    />
    <template v-if="job.phase === 'READY'">
      <p v-if="guidance">本次教学侧重　{{ guidance }}</p>
      <p>
        本次将分
        {{
          job.total
        }}
        批向已配置的服务发送课程名称、材料正文和教学侧重，可能产生费用。请人工核对授权和隐私。预检保留 15 分钟。
      </p>
      <label><input data-teaching-field type="checkbox" v-model="consent" /> 已核对本份材料，同意按以上范围发送</label>
    </template>
    <template v-else-if="job.phase === 'FAILED'">
      <p class="reason">{{ job.message }}</p>
      <p>没有写入图谱，也不会自动重试。请先核对原因，再决定是否重新预检。</p>
    </template>
    <template v-else>
      <p>可以先关闭窗口，稍后在「AI 构图」查看进度。完成后的预览保留 15 分钟。服务重启会清除未确认任务。</p>
      <p>停止后将丢弃本次结果。正在处理的批次可能已发送并计费。</p>
    </template>
  </section>
</template>

<style scoped>
.job {
  display: grid;
  gap: 14px;
  font-size: 14px;
  color: #394968;
  line-height: 1.7;
}
strong {
  font-size: 17px;
  color: var(--ink);
}
p {
  margin: 0;
}
.meter {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  padding: 14px;
  gap: 10px;
  background: var(--soft);
  border-radius: 10px;
}
b {
  color: var(--blue);
  margin-inline: 4px;
  font-size: 18px;
  font-variant-numeric: tabular-nums;
}
input,
progress {
  accent-color: var(--blue);
}
progress {
  width: 100%;
  height: 12px;
}
label {
  font-weight: 600;
  cursor: pointer;
}
.reason {
  background: #fff4e4;
  color: #864b15;
  border-radius: 9px;
  padding: 12px;
}
</style>
