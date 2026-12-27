import request from '../../api/request'
import { isAxiosError } from 'axios'
import { isLesson, type Lesson } from '../planning'

const path = '/api/classes/v1/schedule'
const options = { skipGlobalErrorMessage: true }

export type ScheduleState = { version: number; lessons: Lesson[] }
export type ScheduleChange = { before: Lesson | null; after: Lesson | null }
export type ScheduleRequest = { courseId: number; classId: number; version: number; changes: ScheduleChange[] }
export type SchedulePreview = {
  version: number; graphVersion: number; fingerprint: string
  conflicts: string[]; cautions: string[]; cautionCount: number
  prerequisitesChecked: number; unlinkedChapters: number
}

function snapshot(state: ScheduleState) {
  if (!Number.isSafeInteger(state?.version) || state.version < 0 || !Array.isArray(state.lessons) || !state.lessons.every(isLesson))
    throw new Error('无法核对日程版本，请重新加载')
  return state
}

export async function loadSchedule() {
  try {
    const response = await request.get<unknown, { data: ScheduleState }>(path, { ...options, timeout: 10000 })
    return snapshot(response.data)
  } catch (error) {
    // Legacy servers have no schedule route. Do not hide an authentication or archive error.
    if (isAxiosError(error) && (!error.response || [404, 405, 501, 502, 503, 504].includes(error.response.status))) return
    throw error
  }
}

export async function previewSchedule(input: ScheduleRequest) {
  const { data } = await request.post<unknown, { data: SchedulePreview }>(path + '/preview', input, options)
  if (!data?.fingerprint || data.version !== input.version || !Array.isArray(data.conflicts) || !Array.isArray(data.cautions)
      || data.cautionCount !== data.cautions.length)
    throw new Error('调课预览不完整，请重新核对')
  return data
}

export async function applySchedule(input: ScheduleRequest, fingerprint: string) {
  const { data } = await request.post<unknown, { data: ScheduleState }>(path + '/apply', { ...input, fingerprint }, options)
  if (snapshot(data).version !== input.version + 1)
    throw new Error('保存结果需要核对，请重新加载日程')
  return data
}
