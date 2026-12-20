import { createApp, h } from 'vue'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import ElementPlus, { ElMessage } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import '../../src/style.css'
import Layout from '../../src/views/teacher/TeacherLayout.vue'
import { routes } from '../../src/teaching/routes'
import GraphDemo from './GraphDemo.vue'
import { installFixtures } from './graphFixtures'

const params = new URLSearchParams(location.search)
installFixtures(params.has('empty'))
const review = '/teacher/knowledge-graph/review'
const home = '/teacher/workbench'
const router = createRouter({
  history: createMemoryHistory(),
  routes: [
    {
      path: '/teacher',
      component: Layout,
      children: [...routes, { path: review, component: GraphDemo }],
    },
    {
      path: '/:rest(.*)*',
      component: { render: () => null },
      beforeEnter: () => {
        ElMessage.info('账号功能仅在登录教学版后可用')
        return false
      },
    },
  ],
})
const start = params.get('page') ?? document.documentElement.dataset.startPage
const entry = start === 'review' ? review : start === 'graph' ? '/teacher/knowledge-graph' : home
router.afterEach((to, from, failure) => {
  if (!failure && to.path !== from.path) document.querySelector('.workspace-body')?.scrollTo(0, 0)
})
router.push(entry).then(() => {
  document.title = '文枢 · Python 教师端（离线演示）'
  createApp({ render: () => h(RouterView) })
    .provide('teachingRehearsal', true)
    .use(router)
    .use(ElementPlus, { locale: zhCn })
    .mount('#app')

  // Keep file:// previews in the memory router, including the real layout's brand link.
  document.querySelector('#app a[href="/teacher"]')?.addEventListener('click', (event) => {
    event.preventDefault()
    void router.push(home)
  })
  document.querySelector('#app')?.addEventListener(
    'click',
    (event) => {
      if (!(event.target instanceof Element)) return
      const action = event.target.closest('.user-dropdown button')
      if (action?.textContent?.trim() !== '退出登录') return
      event.stopPropagation()
      ElMessage.info('当前是离线演示，无需退出登录')
    },
    true,
  )
  ElMessage.info('离线演示只使用合成数据。本班备课仅保留在当前页面，刷新重置。')
})
