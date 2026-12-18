import request from '../../api/request'

export interface FoundationOptions {
  schools: string[]
  colleges: string[]
  majors: string[]
  classNames: string[]
  teacherDepartments: string[]
}

export function getFoundationOptions() {
  return request.get<any, { code: number; data: FoundationOptions }>('/api/foundation/options')
}
