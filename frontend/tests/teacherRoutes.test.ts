import { expect, it } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import teacherRoutes from '../src/router/teacher'
import { fallbackRoute } from '../src/router/common'

const router = createRouter({ history: createMemoryHistory(), routes: [...teacherRoutes, fallbackRoute] })

it('keeps the five teaching modules and the course detail routes', () => {
  for (const path of ['courses', 'classes', 'students', 'resources', 'knowledge-graph', 'courses/1/catalog', 'courses/1/classes']) {
    expect(router.resolve('/teacher/' + path).name).toMatch(/^teacher-/)
  }
})

it('resolves old evaluation and student links only through the fallback', () => {
  for (const path of ['tasks', 'tasks/1/submissions', 'exams', 'exams/compose/auto', 'grades', 'qa', 'qa/meetings/1', 'ai-assistant']) {
    expect(router.resolve('/teacher/' + path).matched[0]?.path).toBe(fallbackRoute.path)
  }
  expect(router.resolve('/student/home').matched[0]?.path).toBe(fallbackRoute.path)
})
