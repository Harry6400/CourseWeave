// Runs with Node alone, including in a fresh checkout before installing dependencies.
import { execFileSync } from 'node:child_process'
import { readFileSync, existsSync } from 'node:fs'
import { dirname, resolve, relative, sep } from 'node:path'
import { fileURLToPath } from 'node:url'

const roots = {
  teaching: [
    'frontend/src/teaching/', 'frontend/tests/teaching/',
    'backend/src/main/java/com/smartcourse/backend/teaching/',
    'backend/src/test/java/com/smartcourse/backend/teaching/',
  ],
  assessment: ['frontend/assessment/', 'backend/src/assessment/'],
}
const surface = 'frontend/src/teaching/public.ts'
const root = fileURLToPath(new URL('../', import.meta.url))
const git = (...args) => execFileSync('git', args, { cwd: root, encoding: 'utf8' }).split('\0').filter(Boolean)
const paths = (...args) => git('diff', '--no-renames', '--name-only', '-z', ...args, '--')
const inTeam = (team, file) => roots[team].some(prefix => file.startsWith(prefix))

export function owner(file) {
  if (file !== surface) {
    for (const team of Object.keys(roots)) if (inTeam(team, file)) return team
  }
  return 'shared'
}

export function invalidImports(file, source) {
  const team = owner(file)
  if (team === 'shared') return []
  const errors = []
  if (file.endsWith('.java')) {
    const forbidden = team === 'teaching' ? 'assessment' : 'teaching|repository|service|dto'
    const pattern = new RegExp('com[.]smartcourse[.]backend[.](' + forbidden + ')[.]', 'g')
    for (const match of source.matchAll(pattern)) errors.push(match[0])
  } else if (/\.(vue|ts|js|tsx|mjs)$/.test(file)) {
    for (const [, ref] of source.matchAll(/(?:\bfrom\s*|\bimport\s*\(?\s*)['"]([^'"]+)['"]/g)) {
      if (ref === '@assessment-routes' && team === 'teaching') errors.push(ref)
      if (!ref.startsWith('.')) continue
      const dest = relative(root, resolve(root, dirname(file), ref)).split(sep).join('/')
      if (team === 'assessment' && inTeam('teaching', dest) && ![surface, surface.slice(0, -3)].includes(dest)) errors.push(ref)
      if (team === 'teaching' && inTeam('assessment', dest)) errors.push(ref)
    }
  }
  return errors
}

function check(team, base) {
  const untracked = git('ls-files', '--others', '--exclude-standard', '-z')
  const errors = []
  if (team === 'imports') {
    const files = new Set([...git('ls-files', '-z'), ...untracked])
    for (const file of files) {
      if (!/\.(vue|ts|js|tsx|mjs|java)$/.test(file) || !existsSync(resolve(root, file))) continue
      for (const ref of invalidImports(file, readFileSync(resolve(root, file), 'utf8'))) {
        errors.push(file + ' → ' + ref)
      }
    }
  } else {
    if (!Object.hasOwn(roots, team) || (base && base.startsWith('-'))) {
      throw new Error('用法 node scripts/check-scope.mjs teaching|assessment [基线] 或 node scripts/check-scope.mjs imports')
    }
    const committed = base ? paths(git('merge-base', base, 'HEAD')[0].trim(), 'HEAD') : []
    const changed = new Set([...committed, ...paths('--cached'), ...paths(), ...untracked])
    for (const file of changed) if (owner(file) !== team) errors.push(owner(file) + '  ' + file)
  }
  if (errors.length) {
    console.error('发现跨区改动或依赖，请拆分处理。文件未修改。\n' + errors.join('\n'))
    process.exitCode = 1
  } else console.log(team + ' 检查通过')
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  check(process.argv[2], process.argv[3])
}
