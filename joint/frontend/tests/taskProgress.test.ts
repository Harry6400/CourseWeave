import { expect, it } from 'vitest'
import { hasSubmission, taskStatus } from '../src/components/teacher/taskProgress'

const past = '2001-01-01 00:00:00'
const future = '2099-01-01 00:00:00'
const done = {type:'homework', total:30, completed:30, pendingReview:0}

it('separates missing students from pending answers when reconciling list and grading status', () => {
  expect(taskStatus('PUBLISHED', null, past, done)).toBe('reviewed')
  const exam = {...done, type:'exam', completed:1, pendingReview:1}
  expect(taskStatus('PUBLISHED', null, past, exam)).toBe('grading')
  expect(taskStatus('PUBLISHED', null, past, {...exam,pendingReview:0})).toBe('reviewed')
  expect(taskStatus('PUBLISHED', null, future, {...exam,pendingReview:0})).toBe('published')
  expect(taskStatus('PUBLISHED', null, past, {...done,statsUnavailable:true})).not.toBe('reviewed')
  expect(taskStatus('GRADED', null, past, exam)).toBe('ended')
  expect(taskStatus('DRAFT', null, past, done)).toBe('draft')
})

it.each(['reading', 'video', 'checkin'])('uses completion records instead of manual review for %s', type => {
  const partial = { ...done, type, completed: 12 }
  expect(taskStatus('CLOSED', null, past, partial)).toBe('reviewed')
  expect(taskStatus('CLOSED', null, past, { ...partial, completed: 0 })).toBe('closed')
  expect(taskStatus('PUBLISHED', null, future, partial)).toBe('published')
  expect(taskStatus('PUBLISHED', null, future, { ...done, type })).toBe('reviewed')
  expect(taskStatus('PUBLISHED', null, past, { ...partial, statsUnavailable: true })).toBe('closed')
})

it('distinguishes a submitted record without a score from a graded absence', () => {
  expect(hasSubmission({ status: 'SUBMITTED', submitAt: past })).toBe(true)
  expect(hasSubmission({ status: 'GRADED', submitAt: null })).toBe(false)
  expect(hasSubmission({ status: 'MISSING', submitAt: past })).toBe(false)
})
