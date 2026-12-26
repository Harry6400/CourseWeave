<script setup lang="ts">
import { computed, onMounted, onUnmounted, provide, ref, shallowRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useUserStore } from '../../stores/user'

import { Fold, Expand, ArrowDown, Grid, Aim, Guide, ChatLineRound, Reading, Close } from '@element-plus/icons-vue'
import { contextKey, teachingDestination, type TeachingContext } from '../../teaching/navigation/context'
import { COURSE_NAME } from '../../teaching/course'
import { menu as teaching } from '../../teaching/routes'
import { menu as assessment } from '@assessment-routes'

const planning = ['/teacher/radar', '/teacher/ask', '/teacher/planner', '/teacher/studio']
const groups = computed(() => [
  { title: '教学工作', items: teaching.filter(item => !planning.includes(item.path) && !['building','users'].includes(item.icon)) },
  { title: '备课与课堂', dedicated: true, items: teaching.filter(item => planning.includes(item.path)) },
  { title: '班级与学生', items: teaching.filter(item => ['building','users'].includes(item.icon)) },
  { title: '教学评估', items: assessment },
].filter(group => group.items.length))

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()

const displayName = computed(() => userStore.state.user?.realName || userStore.state.user?.username || '老师')
const resolveAssetUrl = (url: string) => {
  if (!url) return ''
  if (/^(https?:|data:|blob:)/.test(url)) return url
  const apiBase = import.meta.env.VITE_API_BASE_URL || ''
  return apiBase ? `${apiBase.replace(/\/$/, '')}${url.startsWith('/') ? url : `/${url}`}` : url
}
const avatarUrl = computed(() => resolveAssetUrl(userStore.state.user?.avatarUrl || ''))
onMounted(() => {
  void userStore.fetchUser()
})

function handleCommand(cmd: string) {
  if (cmd === 'profile') void router.push('/teacher/profile')
  else if (cmd === 'logout') userStore.logout()
}

const teachingContext = shallowRef<TeachingContext>()
const lastLesson = shallowRef<TeachingContext>()
const switchingCourse = computed(() => teachingContext.value?.python === false)
provide(contextKey, teachingContext)
provide('teacherTools', '#teacher-tools')
watch(teachingContext, state => {
  if (state?.date) lastLesson.value = state
})
function destination(path: string) {
  if (path === route.path && path !== '/teacher/workbench') return route.fullPath
  const current = teachingContext.value
  return teachingDestination(path, current ?? (path === '/teacher/workbench' ? lastLesson.value : undefined), lastLesson.value)
}
const collapsed = ref(false)
const mobileNav = ref(false)
const navigation = ref<HTMLElement>()
const toggle = ref<HTMLButtonElement>()
const viewport = window.matchMedia('(max-width: 900px)')
function onResize() {
  if (!viewport.matches) mobileNav.value = false
}
onMounted(() => viewport.addEventListener('change', onResize))
onUnmounted(() => viewport.removeEventListener('change', onResize))
const main = ref<HTMLElement>()
const active = (path: string) => route.path === path || route.path.startsWith(path + '/')
const detailTitle = computed(() => route.name === 'teacher-course-catalog' ? '课程目录'
  : route.name === 'teacher-course-classes' ? '教学班管理' : '')
const section = computed(() => groups.value.find(g => g.items.some(i => active(i.path)))?.title || '个人中心')
const title = computed(() => [...teaching, ...assessment].find(item => active(item.path))?.label || '个人中心')
const pageTitle = computed(() => {
  if (route.name !== 'teacher-workbench') return detailTitle.value || title.value
  const overview = route.query.view === 'overview' ||
    (route.query.classId !== undefined && route.query.view !== 'schedule')
  return overview ? '课程概览' : '教学日程'
})
const closeNav = () => { mobileNav.value = false }
watch(mobileNav, open => {
  if (open) {
    const activeLink = navigation.value?.querySelector<HTMLElement>('nav a.active')
    ;(activeLink ?? navigation.value?.querySelector<HTMLElement>('nav a'))?.focus()
  } else if (viewport.matches) toggle.value?.focus({ preventScroll: true })
}, { flush: 'post' })
watch([() => route.path, pageTitle], () => {
  closeNav()
  main.value?.scrollTo(0, 0)
  navigation.value?.querySelector('a.active')?.scrollIntoView({ block: 'nearest' })
  document.title = pageTitle.value + ' · 文枢'
}, { immediate: true, flush: 'post' })
provide('teacherTopbar', '#teacher-context')
const toastMessage = ref('')
let toastTimer: number | undefined

const showToast = (message: string) => {
  toastMessage.value = message
  window.clearTimeout(toastTimer)
  toastTimer = window.setTimeout(() => {
    toastMessage.value = ''
  }, 1600)
}

provide('showTeacherToast', showToast)

onUnmounted(() => window.clearTimeout(toastTimer))
</script>

<template>
  <div class="teacher-admin-layout" :class="{ collapsed }" @keydown.esc="closeNav">
    <a class="skip" :inert="mobileNav" href="#main-content" @click.prevent="main?.focus()">跳到主要内容</a>
    <aside ref="navigation" :role="mobileNav ? 'dialog' : undefined" :aria-modal="mobileNav || undefined" aria-label="教师菜单" id="teacher-menu" :class="{ visible: mobileNav }" class="teacher-sidebar">
      <RouterLink class="brand" :to="destination('/teacher/workbench')" aria-label="文枢工作台" @click="closeNav">
        <img src="/favicon.svg" alt="" width="27" height="27"><span>文枢</span>
      </RouterLink>
      <button v-if="mobileNav" class="nav-close" aria-label="收起菜单" @click="closeNav"><el-icon><Close /></el-icon></button>
      <nav aria-label="教师端导航">
        <div v-for="group in groups" :key="group.title" class="group">
          <div class="group-title">{{ group.title }}<span v-if="group.dedicated && switchingCourse" :title="COURSE_NAME"> · Python 课</span></div>
          <RouterLink v-for="item in group.items" :key="item.path" :to="destination(item.path)" @click="closeNav"
            :class="{ active: active(item.path) }" :aria-label="item.label" :title="group.dedicated && switchingCourse ? item.label + ' · ' + COURSE_NAME : item.label"
            :aria-description="group.dedicated && switchingCourse ? '前往' + COURSE_NAME : undefined"
            :aria-current="active(item.path) ? 'page' : undefined">
            <span class="menu-icon" aria-hidden="true">
              <Grid v-if="item.icon === 'compare'" />
              <Aim v-else-if="item.path === '/teacher/radar'" />
              <ChatLineRound v-else-if="item.path === '/teacher/ask'" />
              <Guide v-else-if="item.path === '/teacher/planner'" />
              <Reading v-else-if="item.path === '/teacher/studio'" />
              <svg v-else-if="item.icon === 'desktop'" viewBox="0 0 24 24">
                <rect x="4" y="5" width="16" height="11" rx="2" />
                <path d="M9 20h6M12 16v4" />
              </svg>
              <svg v-else-if="item.icon === 'book'" viewBox="0 0 24 24">
                <path d="M5 5.5A2.5 2.5 0 0 1 7.5 3H19v16H7.5A2.5 2.5 0 0 0 5 21.5Z" />
                <path d="M5 5.5A2.5 2.5 0 0 1 7.5 8H19" />
              </svg>
              <svg v-else-if="item.icon === 'building'" viewBox="0 0 24 24">
                <path d="M5 21V5a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v16" />
                <path d="M9 7h4M9 11h4M9 15h4M3 21h18" />
              </svg>
              <svg v-else-if="item.icon === 'users'" viewBox="0 0 24 24">
                <path d="M16 21v-2a4 4 0 0 0-4-4H7a4 4 0 0 0-4 4v2" />
                <circle cx="9.5" cy="7" r="4" />
                <path d="M22 21v-2a4 4 0 0 0-3-3.87" />
                <path d="M16 3.13a4 4 0 0 1 0 7.75" />
              </svg>
              <svg v-else-if="item.icon === 'folder'" viewBox="0 0 24 24">
                <path d="M4 6.5A2.5 2.5 0 0 1 6.5 4H10l2 2h5.5A2.5 2.5 0 0 1 20 8.5v9A2.5 2.5 0 0 1 17.5 20h-11A2.5 2.5 0 0 1 4 17.5Z" />
              </svg>
              <svg v-else-if="item.icon === 'nodes'" viewBox="0 0 24 24">
                <circle cx="6" cy="7" r="3" />
                <circle cx="18" cy="7" r="3" />
                <circle cx="12" cy="18" r="3" />
                <path d="m8.5 9.2 2 5.5M15.5 9.2l-2 5.5M9 7h6" />
              </svg>
              <svg v-else-if="item.icon === 'clipboard'" viewBox="0 0 24 24">
                <rect x="5" y="4" width="14" height="16" rx="2" />
                <path d="M9 4a3 3 0 0 1 6 0" />
                <path d="M9 12h6" />
                <path d="M9 16h4" />
              </svg>
              <svg v-else-if="item.icon === 'exam'" viewBox="0 0 24 24">
                <path d="M6 4h12v16H6z" />
                <path d="M9 8h6M9 12h6M9 16h3" />
                <path d="m15 16 1 1 2-2" />
              </svg>
              <svg v-else-if="item.icon === 'qa'" viewBox="0 0 24 24">
                <path d="M5 6.5A3.5 3.5 0 0 1 8.5 3h7A3.5 3.5 0 0 1 19 6.5v4a3.5 3.5 0 0 1-3.5 3.5H11l-4 4v-4.2A3.5 3.5 0 0 1 5 10.5Z" />
                <path d="M9 7h6M9 10.5h4" />
              </svg>
              <svg v-else-if="item.icon === 'chart'" viewBox="0 0 24 24">
                <path d="M4 19V5M4 19h16M7 15l3-3 3 2 5-7" />
              </svg>
            </span>
            <span class="menu-label">{{ item.label }}</span>
          </RouterLink>
        </div>
      </nav>
      <button class="fold" type="button" aria-controls="teacher-menu" :aria-expanded="!collapsed" :title="collapsed ? '展开导航' : '收起导航'" :aria-label="collapsed ? '展开导航' : '收起导航'" @click="collapsed = !collapsed">
        <el-icon><Expand v-if="collapsed"/><Fold v-else/></el-icon><span v-if="!collapsed">收起导航</span>
      </button>
    </aside>
    <button v-if="mobileNav" tabindex="-1" class="shade" aria-label="关闭导航" @click="closeNav" />
    <div class="workspace-shell" :inert="mobileNav">
      <header class="teacher-topbar">
        <button ref="toggle" class="hamburger" aria-label="切换侧边栏" aria-controls="teacher-menu"
          :aria-expanded="mobileNav" @click="mobileNav = !mobileNav"><el-icon><Expand /></el-icon></button>
        <div id="teacher-context">
          <span v-if="route.name !== 'teacher-workbench'" class="crumb">
            <span v-if="section !== title">{{ section }}</span>
            <RouterLink v-if="detailTitle" :to="destination('/teacher/courses')">{{ title }}</RouterLink>
            <b aria-current="page">{{ detailTitle || title }}</b>
          </span>
        </div>
        <div id="teacher-tools"></div>
        <el-dropdown trigger="click" @command="handleCommand">
          <button class="user-entry" aria-label="个人中心和退出登录">
            <span class="avatar"><img width="33" height="33" v-if="avatarUrl" :src="avatarUrl" alt=""><template v-else>{{ displayName.slice(0,1) }}</template></span>
            <span class="user-name">{{ displayName }}</span><el-icon><ArrowDown /></el-icon>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="profile">个人中心</el-dropdown-item>
              <el-dropdown-item command="logout" divided>退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </header>
      <main ref="main" id="main-content" tabindex="-1" class="workspace-body" aria-label="主内容区"><router-view /></main>
    </div>
    <Transition name="toast"><div v-if="toastMessage" role="status" class="toast">{{ toastMessage }}</div></Transition>
  </div>
</template>

<style scoped>
.skip { position: absolute; left: -1000px; z-index: 150; padding: 12px 20px; color: var(--blue); background: white; }
.skip:focus { left: 16px; top: 10px; }
.workspace-body:focus-visible { outline-offset: -3px; }
.teacher-admin-layout {
  --topbar-height: 48px;
  --gutter: clamp(16px, 1.6vw, 32px);
  --page-pad: 16px var(--gutter) 24px;
  display: flex; height: 100dvh; color: var(--ink); background: var(--wash); font-size: 14px; }
.teacher-sidebar {
  flex: none; display: flex; flex-direction: column; width: clamp(176px, 15vw, 192px); background: white;
  border-right: 1px solid var(--line); transition: width .17s cubic-bezier(.2,.75,.3,1);
}
.brand, nav a, .fold, .user-entry, .teacher-topbar { display: flex; align-items: center; gap: 12px; }
button, a { background: none; border: none; color: inherit; text-decoration: none; }
.brand { padding-left: 22px; height: var(--topbar-height); flex: none; color: var(--blue); font-size: 19px; font-weight: 700; gap: 9px; }
nav { padding: 8px 10px; flex: 1; overflow: auto; scrollbar-width: thin; scrollbar-color: #d8e1f3 transparent; }
.group + .group { margin-top: 15px; }
.group-title { margin: 0 15px 8px; font-size: 12px; color: var(--muted); }
.group:first-child .group-title { display: none; }
nav a, .fold { font-weight: 500; color: #415171; border-radius: 8px; padding: 0 15px; height: clamp(32px, 4.25vh, 40px); white-space: nowrap; }
nav a + a { margin-top: 2px; }
nav a:hover, .fold:hover, .user-entry:hover { background: var(--wash); color: var(--blue); }
nav a.active { background: var(--soft); color: var(--blue); font-weight: 600; }
.menu-icon, .fold .el-icon { width: 17px; height: 17px; flex: none; font-size: 17px; }
.menu-icon svg { width: 100%; height: 100%; fill: none; stroke: currentColor; stroke-width: 1.75; stroke-linecap: round; stroke-linejoin: round; }
.menu-icon svg[xmlns] { fill: currentColor; stroke: none; }
.fold { margin: 10px 14px; color: var(--muted); }
.workspace-shell { flex: 1; min-width: 0; display: flex; flex-direction: column; }
.teacher-topbar { height: var(--topbar-height); flex: none; background: white; border-bottom: 1px solid var(--line); padding: 0 var(--gutter); gap: 12px; }
#teacher-context { flex: 1; min-width: 0; color: var(--muted); font-weight: 500; }
.user-entry { gap: 7px; padding: 4px; font-size: 13px; border-radius: 8px; color: var(--ink); }
.user-name { max-width: 110px; text-overflow: ellipsis; overflow: hidden; white-space: nowrap; }
.avatar { width: 28px; height: 28px; display: grid; place-items: center; border-radius: 50%; overflow: hidden; background: var(--soft); font-weight: 600; color: var(--blue); }
.avatar img { width: 100%; height: 100%; object-fit: cover; }
.workspace-body { overflow: auto; flex: 1; container-type: inline-size; }
.toast { position: fixed; top: 18px; max-width: 90vw; left: 50%; transform: translateX(-50%); color: white; padding: 11px 20px; border-radius: 9px; background: var(--ink); z-index: 5000; }
.toast-enter-active, .toast-leave-active { transition: opacity .15s; }
.toast-enter-from, .toast-leave-to { opacity: 0; }
.hamburger, .shade { display: none; }
@media (min-width: 901px) {
  .collapsed .teacher-sidebar { width: 76px; }
  .collapsed :is(.menu-label, .group-title, .brand span) { display: none; }
  .collapsed .brand { justify-content: center; padding-left: 0; }
}
@media (max-width: 900px) {
  .teacher-sidebar { position: fixed; inset: 0 auto 0 0; z-index: 101; visibility: hidden; transform: translateX(-100%); transition: transform .15s ease-in, visibility 0s .15s; }
  .teacher-sidebar.visible { visibility: visible; transform: none; transition: transform .21s cubic-bezier(.2,.8,.2,1); }
  .shade { display: block; position: fixed; inset: 0; background: #17254455; z-index: 100; }
  .hamburger { display: grid; place-items: center; font-size: 22px; padding: 6px; }
  .fold, .user-name { display: none; }
  .teacher-admin-layout { --topbar-height: 52px; --gutter: 12px; --page-pad: 12px var(--gutter) 20px; }
  .teacher-topbar { gap: 8px; padding: 0 12px; }
}
.teacher-sidebar { overflow: hidden; }
#teacher-tools:empty, .nav-close { display: none; }
#teacher-context:has(.crumb) { display: flex; align-items: center; gap: 18px; }
.crumb { display: flex; align-items: center; gap: 9px; white-space: nowrap; font-size: 13px; }
.crumb > * + *::before { content: '/'; margin-right: 9px; color: #98a6bc; font-weight: 400; }
.crumb a:hover { color: var(--blue); }
.crumb b { color: var(--ink); font-size: 16px; font-weight: 600; }
.group-title { letter-spacing: .05em; }
.brand { letter-spacing: .035em; }
nav a { position: relative; gap: 11px; }
nav a.active::before { content: ''; position: absolute; width: 3px; left: 0; height: 43%; background: var(--blue); border-radius: 4px; }
nav a, .fold, .user-entry, .shade { transition: color .12s, background-color .14s; }
nav a:active, .fold:active { background-color: #dfe9fc; }
.fold { border-top: 1px solid var(--line); border-radius: 0; margin-block: 4px; min-height: 36px; white-space: nowrap; }
.menu-label { overflow: hidden; }
.workspace-body { scrollbar-gutter: stable; overscroll-behavior-y: contain; }
@media (min-width:901px) {
  .collapsed nav a, .collapsed .fold { justify-content: center; padding-inline: 0; }
  .collapsed .group + .group { padding-top: 8px; border-top: 1px solid var(--line); margin-top: 8px; }
  .collapsed nav a { height: 39px; }
}
@media (min-width:901px) and (max-height:820px) {
  .group + .group { margin-top: 7px; }
  .group-title { margin-bottom: 3px; }
  .teacher-sidebar nav { padding-block: 4px; }
  nav a + a { margin-top: 1px; }
}
@media (max-width:900px) {
  .teacher-sidebar { width: min(280px,86vw); }
  .teacher-sidebar:not(.visible) { pointer-events: none; }
  .nav-close { display: grid; place-items: center; position: absolute; top: 12px; right: 15px; width: 40px; height: 40px; font-size: 19px; }
  .teacher-sidebar nav a { min-height: 44px; }
  .hamburger { width: 40px; height: 40px; }
  .user-entry { gap: 4px; min-height: 40px; }
  .workspace-body { scrollbar-gutter: auto; }
  .shade { animation: shade-in .15s ease-out; }
  @keyframes shade-in { from { opacity: 0; } }
}
@media (max-width:700px) {
  .crumb > :not(b), .crumb b::before { display: none; }
  .teacher-topbar { padding-inline: 8px; gap: 4px; }
  .user-entry > i { display: none; }
}
@media (prefers-reduced-motion: no-preference) {
  .workspace-body > :deep(:is(.teaching-page,.compare,.overview,.studio,.atlas,.knowledge-page,.brain)) { animation: page-in .15s ease-out; }
  @keyframes page-in { from { opacity: .55; } }
}
</style>
