<script setup lang="ts">
import { ArrowRight } from '@element-plus/icons-vue'

defineProps<{ room: number }>()
</script>

<template>
  <article aria-label="第一课备课指引">
    <h2>准备第一课</h2>
    <p>全课还没有已确认的知识点。图谱由各班共用，教案按班保存。</p>
    <ol>
      <li>
        <h3>先核对知识点</h3>
        <p>空图谱可先预览 Python 示例，再选「使用此模板」。也可以从讲义构图或增补，核对知识点和先修关系后再确认导入。</p>
        <RouterLink :to="{ path: '/teacher/knowledge-graph', query: { classId: room } }">
          打开知识图谱 <el-icon><ArrowRight /></el-icon>
        </RouterLink>
      </li>
      <li>
        <h3>为本班设计一节课</h3>
        <p>在「任务设计」关联已确认的知识点，写下学生能独立完成的事，准备一道追问，再点「保存本班记录」。</p>
        <RouterLink :to="{ path: '/teacher/studio', query: { classId: room } }">
          进入教学设计 <el-icon><ArrowRight /></el-icon>
        </RouterLink>
      </li>
    </ol>
    <details>
      <summary>没有讲义？用双表案例试一遍</summary>
      <p>
        在图谱点「从材料构图」或「从材料增补」，选「本地提取」和「粘贴内容」，再点「试用双表案例」和「生成预览」。
        只看预览就可以关闭，确认导入前不会修改图谱。
      </p>
      <p>可以追问学生，行程与告警需要同时匹配线路、日期，如果只按线路连接，哪些行会配错？</p>
    </details>
  </article>
</template>

<style scoped>
article {
  background: #fff;
  border: 1px solid #dce7fc;
  border-radius: 14px;
  padding: clamp(16px, 2vw, 24px);
  line-height: 1.65;
}
h2, h3, p {
  margin: 0;
}
h2 {
  font-size: 19px;
}
h3 {
  font-size: 16px;
}
p {
  color: var(--muted);
  margin-top: 5px;
}
ol {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
  padding: 0;
  list-style: none;
}
li {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  background: var(--soft);
  border-radius: 10px;
  padding: 15px 18px;
}
li p {
  flex: 1;
}
a,
summary {
  color: var(--blue);
  font-weight: 600;
  cursor: pointer;
}
a {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-top: 12px;
  padding: 7px 13px;
  border-radius: 7px;
  text-decoration: none;
  background: white;
  border: 1px solid #b8ccf5;
}
li:first-child a {
  color: white;
  background: var(--blue);
  border-color: var(--blue);
}
a:hover,
summary:hover {
  text-decoration: underline;
}
a:focus-visible,
summary:focus-visible {
  outline: 3px solid #486fd0;
  outline-offset: 3px;
}
@media (max-width: 760px) {
  ol {
    grid-template-columns: 1fr;
    gap: 10px;
  }
  li {
    padding: 12px;
  }
}
</style>
