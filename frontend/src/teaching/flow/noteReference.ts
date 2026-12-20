import type { EvidenceSource } from '../api/grounding'

export function citation(s: EvidenceSource) {
  const time = s.second == null ? '' : ' · ' + s.second + ' 秒'
  return s.title + ' · 第 ' + s.revision + ' 版 · ' + s.location + time + ' · 资料 #' + s.resourceId
}

const local = '【本地追问 · '
const model = '【AI 拟稿 · '
const quote = '引文 · '

export function noteReference(source: EvidenceSource, generated: boolean) {
  return [(generated ? model : local) + source.topic + '】' + citation(source), quote + source.quote]
}

// Teacher notes are editable. This hint is never an attachment, permission or verified citation.
export function mentionsEdition(probes: string, id: number, revision: number, expectedQuote?: string) {
  const lines = probes.split(/\r?\n/)
  const passage = expectedQuote == null ? [] : (quote + expectedQuote).split(/\r?\n/)
  return lines.some((line, i) => {
    if (!(line.startsWith(local) || line.startsWith(model)) || !line.endsWith(' · 资料 #' + id)) return false
    const endTopic = line.indexOf('】')
    const edition = Array.from(line.matchAll(/ · 第 (\d+) 版(?= · )/g)).at(-1)
    return endTopic > 0 && edition && edition.index > endTopic + 1 && edition[1] === String(revision)
      && lines[i + 1]?.startsWith(quote) && lines[i + 1].length > quote.length
      && passage.every((part, offset) => lines[i + 1 + offset] === part)
  })
}
