import type { TeacherStudent } from '../api/teacherStudents'

export function compareRoll(raw: string, roster: Pick<TeacherStudent,'studentNo'>[]) {
  const submitted = new Map<string,number>()
  const current = new Map<string,number>()
  for (const id of raw.split(/[\s,，;；、]+/u)) {
    if (id) submitted.set(id,(submitted.get(id) ?? 0) + 1)
  }
  let blank = 0
  for (const row of roster) {
    const id = row.studentNo?.trim()
    if (!id) blank++
    else current.set(id,(current.get(id) ?? 0) + 1)
  }
  const ids = [...submitted.keys()]
  return {
    total: ids.length, blank,
    matched: ids.filter(id => current.get(id) === 1),
    missing: ids.filter(id => !current.has(id)),
    repeated: ids.filter(id => submitted.get(id)! > 1),
    ambiguous: ids.filter(id => (current.get(id) ?? 0) > 1),
    extra: [...current.keys()].filter(id => !submitted.has(id)),
  }
}
