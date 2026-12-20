// @vitest-environment node
import { posix } from 'node:path'
import { createRequire } from 'node:module'
import type { Node, Expression } from 'typescript'
import { expect, it } from 'vitest'
import { parse } from 'vue/compiler-sfc'

const ts = createRequire(import.meta.url)('typescript') as typeof import('typescript')

const files = import.meta.glob<string>('../../src/teaching/flow/**/*.ts', {
  query: '?raw', eager: true, import: 'default',
})

// Runtime links from flow back into a feature would load that entire feature at every entry point.
// TS erases type-only contracts. Inspect emitted imports including re-exports and lazy imports.
function violations(file: string, source: string, graph = false) {
  const { outputText } = ts.transpileModule(source, {
    compilerOptions: { target: ts.ScriptTarget.ESNext, module: ts.ModuleKind.ESNext, verbatimModuleSyntax: true },
  })
  const tree = ts.createSourceFile(file, outputText, ts.ScriptTarget.ESNext)
  const invalid: string[] = []
  function dependency(expr?: Expression) {
    if (!expr || !ts.isStringLiteralLike(expr)) {
      invalid.push('non-literal import')
      return
    }
    const path = expr.text
    if (path === 'vue' || path === 'vue-router') return
    const local = posix.join(posix.dirname(file), path)
    if (graph) {
      if (/^(?:brain|studio|views|workbench|resource)\//.test(local) ||
          /(?:^|\/)teaching\/(?:brain|studio|views|workbench|resource)\//.test(path)) invalid.push(path)
      return
    }
    if (path.startsWith('.') && local.startsWith('flow/') && !path.endsWith('.vue')) return
    invalid.push(path)
  }
  function visit(node: Node) {
    if (ts.isImportDeclaration(node)) dependency(node.moduleSpecifier)
    if (ts.isExportDeclaration(node) && node.moduleSpecifier) dependency(node.moduleSpecifier)
    if (ts.isCallExpression(node) && (node.expression.kind === ts.SyntaxKind.ImportKeyword ||
      (ts.isIdentifier(node.expression) && node.expression.text === 'require'))) dependency(node.arguments[0])
    ts.forEachChild(node, visit)
  }
  visit(tree)
  return invalid
}

it('keeps page orchestration free from business and request implementations', () => {
  expect(Object.keys(files)).toContain('../../src/teaching/flow/citation.ts')
  for (const [path, source] of Object.entries(files)) {
    expect(violations(path.replace('../../src/teaching/', ''), source), path).toEqual([])
  }
})

it('keeps graph panels independent of application pages and their feature implementations', () => {
  const sources = import.meta.glob<string>('../../src/teaching/graph/**/*.{ts,vue}', {
    query: '?raw', eager: true, import: 'default',
  })
  expect(Object.keys(sources)).toContain('../../src/teaching/graph/InsightPanel.vue')
  for (const [path, source] of Object.entries(sources)) {
    const file = path.replace('../../src/teaching/', '')
    const vue = file.endsWith('.vue') ? parse(source, { filename: file }).descriptor : undefined
    const script = vue ? [vue.script?.content, vue.scriptSetup?.content].join('\n') : source
    expect(violations(file, script, true), file).toEqual([])
  }
  const example = [
    "import type { Draft } from '../../studio/lesson'",
    "import Shared from '../../components/ConfirmedSources.vue'",
    "import Ask from '../../brain/ask/AskSource.vue'",
    "const load = () => import('@/teaching/views/TeachingBrain.vue')",
  ].join('\n')
  expect(violations('graph/atlas/example.ts', example, true))
    .toEqual(['../../brain/ask/AskSource.vue', '@/teaching/views/TeachingBrain.vue'])
})

it('detects reverse dependencies including lazy imports without rejecting type-only contracts', () => {
  const sample = [
    "import type { NodeUsageResult } from '../api/nodeUsage'",
    "export type { Draft } from '../studio/lesson'",
    "import { onMounted } from 'vue'",
    "import './changes'",
    "export { load } from '../studio/loader'",
    "import '../api/client'",
    "const page = () => import('../views/TeachingStudio.vue')",
  ]
  expect(violations('flow/link.ts', sample.join('\n'))).toEqual([
    '../studio/loader', '../api/client', '../views/TeachingStudio.vue',
  ])
})
