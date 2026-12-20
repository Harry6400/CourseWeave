import { graphSearch } from '../graph/pythonSearch'
import { code, type Index } from '../graph/topology'

/** Match explicit names, codes and known API aliases. Do not use examples in descriptions,
 * error explanations or quotes as evidence that a file contains a topic. */
export function buildTitleHints(index: Index) {
  const ambiguous = new Set(index.checks.get('名称重复')?.map((n) => n.id))
  const nodes = index.nodes
    .filter((n) => !ambiguous.has(n.id) && !/[、,，;；\n]/.test(n.nodeName))
    .map((n) => ({ ...n, description: undefined, sourceQuote: undefined, sourceLocation: undefined }))
  const search = graphSearch({ ...index, nodes }, code)
  return (title: string, file: string) => {
    const hints = new Map<number, { id: number; name: string; reason: string }>()
    const sources = [
      ['标题', title],
      ['文件名', file.replace(/\.[^.]+$/, '')],
    ] as const
    for (const [label, value] of sources) {
      const text = value.normalize('NFKC').toLowerCase()
      for (const n of nodes) {
        const name = n.nodeName.normalize('NFKC').trim().toLowerCase()
        if (!hints.has(n.id) && name.length > 1 && /[\u4e00-\u9fff]/.test(name) && text.includes(name)) {
          hints.set(n.id, { id: n.id, name: n.nodeName, reason: label + '同名' })
        }
      }
    }
    const tokens = new Set<string>()
    for (const [label, value] of sources) {
      for (const word of value
        .normalize('NFKC')
        .toLowerCase()
        .match(/[a-z][a-z0-9_]{2,31}/g) ?? []) {
        if (tokens.has(word) || tokens.size >= 12) continue
        tokens.add(word)
        for (const { node, score } of search(word).hits) {
          if ((score !== 0 && score !== 5) || hints.has(node.id)) continue
          hints.set(node.id, { id: node.id, name: node.nodeName, reason: label + ' · ' + word })
        }
      }
    }
    return [...hints.values()]
  }
}
