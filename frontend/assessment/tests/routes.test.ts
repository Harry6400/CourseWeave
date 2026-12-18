import { expect, it } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import teacherRoutes from '../../src/router/teacher'
import { menu, routes } from '../routes'

it('links each assessment menu to its own route without shadowing teaching routes', () => {
  const router = createRouter({ history: createMemoryHistory(), routes: teacherRoutes })
  expect(menu.map(item => item.label)).toEqual(['任务中心', '题库组卷', '成绩分析', '互动答疑'])
  for (const item of menu) {
    const record = routes.find(route => '/teacher/' + route.path === item.path)
    expect(record?.name).toBeTruthy()
    expect(router.resolve(item.path).name).toBe(record?.name)
  }
  expect(routes.every(r => /^(tasks|exams|grades|qa)(\/|$)/.test(r.path))).toBe(true)
  expect(router.resolve('/teacher/knowledge-graph').name).toBe('teacher-knowledge-graph')
})
