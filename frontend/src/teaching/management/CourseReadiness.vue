<script setup lang="ts">
import { computed, ref } from 'vue'
import { ArrowRight, Check } from '@element-plus/icons-vue'
import type { TeachingClass } from '../api/classes'
import { courseInfo, roomLabel } from './data'
import { isPython } from '../course'

const props = defineProps<{
  id:number; initialRoom?:number; rooms:TeachingClass[]; metadata:unknown[][]; catalog:unknown
}>()
const emit = defineEmits<{ edit:[]; room:[id:number] }>()
const catalog = computed(() => Array.isArray(props.catalog) ? props.catalog.filter(item =>
  item && typeof item === 'object' && typeof item.title === 'string' && item.title.trim()) : [])
const open = computed(() => props.rooms.filter(r => r.status === 'OPEN'))
const lookup = ref(props.initialRoom)
const room = computed(() => open.value.find(r => r.id === lookup.value) ?? open.value[0])
const missing = computed(() => props.metadata.filter(([,value]) => !String(value ?? '').trim()).map(([label]) => label))
const tasks = computed(() => {
  const focus = room.value
  const count = focus?.studentCount
  const unlisted = catalog.value.filter(item => !item.published).length
  return [
    { name:'课程档案', ok:!missing.value.length, info: missing.value.length
      ? '可补充' + missing.value.slice(0,2).join('、') + (missing.value.length > 2 ? '等' : '') : '基本信息已填写',
      detail:'已填 ' + (props.metadata.length - missing.value.length) + ' / ' + props.metadata.length + ' 项',
      path:undefined, action:'编辑课程资料' },
    { name:'教学目录', ok:!!catalog.value.length && !unlisted,
      detail:catalog.value.length + ' 个目录项', info:!catalog.value.length ? '先规划章节和节次' : unlisted ? unlisted + ' 项未发布' : '目录项均已发布',
      path:{path:'/teacher/courses/' + props.id + '/catalog',query:{classId:lookup.value ? focus?.id : undefined}}, action:'课程目录' },
    { name:'开设教学班', ok:!!focus, info:focus ? focus.semester || '学期待补充' : '还没有开放班',
      detail:open.value.length + ' 个开放班', path:'/teacher/courses/' + props.id + '/classes', action:'管理分班' },
    { name:'班级名单', ok:count != null && count > 0, detail:count == null ? '人数待核对' : count + ' 人',
      info:!focus ? '先开放教学班' : count === 0 ? '为本班导入或添加学生' : '核对本班学生名单',
      path:focus ? { path:'/teacher/students', query:{classId:focus.id} } : '/teacher/classes', action:'查看名单' },
  ]
})
</script>
<template>
  <section class="readiness" aria-label="开课核对">
    <header>
      <h2>开课核对</h2>
      <select v-if="room" :value="room.id" @change="lookup = Number(($event.target as HTMLSelectElement).value); emit('room',lookup)" aria-label="开课核对教学班">
        <option v-for="r in open" :key="r.id" :value="r.id">{{ roomLabel(r) }}</option>
      </select>
      <RouterLink v-if="room" :to="{path:'/teacher/workbench',query:!courseInfo(room).courseName || isPython(courseInfo(room).courseName) ? {classId:room.id} : {view:'schedule', courseId:id, lessonClass:room.id}}">进入本班工作台<el-icon><ArrowRight/></el-icon></RouterLink>
    </header>
    <ol>
      <li v-for="(t,i) in tasks" :key="t.name" :class="{ok:t.ok}">
        <div><i><el-icon v-if="t.ok"><Check/></el-icon><template v-else>{{ i+1 }}</template></i>
          <strong>{{ t.name }}</strong></div>
        <b>{{ t.detail }}</b>
        <span>{{ t.info }}</span>
        <RouterLink v-if="t.path" :to="t.path">{{ t.action }}<el-icon><ArrowRight/></el-icon></RouterLink>
        <button v-else type="button" @click="emit('edit')">{{ t.action }} →</button>
      </li>
    </ol>
  </section>
</template>
<style scoped>
.readiness{margin-top:18px;color:var(--ink);padding:18px 21px;background:linear-gradient(110deg,#e3ecff,#f3f7ff);border:1px solid #dce7fc;border-radius:15px;container-type:inline-size}
header,li>div,a{display:flex;align-items:center;gap:10px;flex-wrap:wrap}
h2{font-size:17px;margin:0}
select{border:1px solid #b8ccf5;border-radius:7px;max-width:100%;color:var(--blue-dark);padding:6px 8px;background:white;font-size:13px}
header a{margin-left:auto}
ol{margin:17px 0 0;padding:0;list-style:none;display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:10px}
li{border-radius:10px;padding:13px 14px;background:white;display:grid;gap:6px;font-size:13px}
i{font-style:normal;font-weight:650;display:inline-grid;place-items:center;background:#fff0dc;color:#ad6416;border-radius:50%;width:23px;height:23px}
.ok i{background:#e7f7ef;color:#117654}
b{font-size:17px}
span{color:var(--muted);overflow-wrap:anywhere}
a,button{font:inherit;text-decoration:none;border:none;background:none;cursor:pointer;font-size:13px;font-weight:600;padding:0;color:var(--blue-dark);text-align:left}
a:hover,button:hover{text-decoration:underline}
@container(max-width:650px){ol{grid-template-columns:repeat(2,minmax(0,1fr))}}
@container(max-width:315px){ol{grid-template-columns:1fr}}
</style>
