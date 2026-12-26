import { expect, it } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import teacherRoutes from '../src/router/teacher'
import { fallbackRoute } from '../src/router/common'
import { teacherReturnPath } from '../src/router/returnPath'

const router = createRouter({ history: createMemoryHistory(), routes: [...teacherRoutes, fallbackRoute] })
it('preserves teacher page, class and chapter through login', () => {
  const target = '/teacher/compare?courseId=7&classId=8&catalogNodeId=103'
  expect(teacherReturnPath(router, target)).toBe(target)
  expect(teacherReturnPath(router, '/teacher/tasks')).toBe(import.meta.env.MODE === 'assessment' ? '/teacher/tasks' : undefined)
})
it('rejects external, invalid or ambiguous destinations', () => {
  for (const value of [undefined, ['/teacher/ask'], '/login', '//example.invalid', 'https://example.invalid', '/teacher/missing', '/teacher/../login']) {
    expect(teacherReturnPath(router, value)).toBeUndefined()
  }
})
