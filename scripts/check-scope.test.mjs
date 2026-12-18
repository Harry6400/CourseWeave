import test from 'node:test'
import assert from 'node:assert/strict'
import { invalidImports, owner } from './check-scope.mjs'

test('only module-specific paths belong to a team', () => {
  assert.equal(owner('frontend/assessment/views/teacher/TeacherTasksView.vue'), 'assessment')
  assert.equal(owner('backend/src/assessment/resources/assessment.properties'), 'assessment')
  assert.equal(owner('backend/src/test/java/com/smartcourse/backend/teaching/Example.java'), 'teaching')
  assert.equal(owner('frontend/src/teaching/routes.ts'), 'teaching')
  for (const file of ['backend/pom.xml', 'frontend/src/teaching/public.ts', 'frontend/src/router/teacher.ts',
    'frontend/src/views/teacher/TeacherLayout.vue', 'frontend/assessment2/routes.ts']) {
    assert.equal(owner(file), 'shared')
  }
})

test('checks both directions, including lazy routes and fully qualified Java dependencies', () => {
  const task = 'frontend/assessment/views/teacher/Task.vue'
  assert.deepEqual(invalidImports(task, "import { getClasses } from '../../../src/teaching/public'"), [])
  assert.deepEqual(invalidImports(task, "import { x } from '../../../src/teaching/api/classes'"), ['../../../src/teaching/api/classes'])
  assert.equal(invalidImports('frontend/src/teaching/routes.ts', "import('../../assessment/routes')").length, 1)
  assert.equal(invalidImports('backend/src/assessment/java/X.java', 'com.smartcourse.backend.teaching.service.A a;').length, 1)
  assert.equal(invalidImports('backend/src/assessment/java/X.java', 'import com.smartcourse.backend.repository.UserRepository;').length, 1)
})
