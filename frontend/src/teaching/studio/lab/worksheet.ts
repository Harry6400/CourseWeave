import { topics } from './catalog'
import type { Trace } from './traces'

export const activity = {
  join: {
    goal: '根据来源行判断两种连接是否保留了同一批配对，并解释选择连接键的依据。',
    record: '从 1 开始给行程和告警编号 L、R。逐对填写保留或跳过，再分别统计输出行数。',
    transfer: '只更改一条告警，让原先的某一对记录改变去留。说明是哪一个键起了作用。',
  },
  loop: {
    goal: '跟踪累加和赋值对变量的影响，用中间状态检验两种写法。',
    record: '按列表顺序填写每轮刚结束时两个变量的值。核对时不能跳过中间轮次。',
    transfer: '设计一组新的输入，检验只看最后两个输出能否判断两段逻辑是否等价。',
  },
  alias: {
    goal: '区分对象身份与内容相等，分别解释原地修改和替换列表元素的影响。',
    record: '写下每次修改后两个列表的完整内容。再画出两个变量与内层列表的指向关系。',
    transfer: '改用另一种复制方式。指出哪一处引用关系发生改变，并预测输出。',
  },
  group: {
    goal: '根据分组、缺失值和重复记录选择合适的统计方法。',
    record: '每次加一条记录，写下该行所属线路的两种统计值。保留输入的原始次序。',
    transfer: '只改一个编号，验证你对缺失和重复记录的处理规则。说明哪项统计应改变。',
  },
}

function escape(text: string) {
  return text
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;')
}

// Only extract the prompt, code and checkpoint labels. Teacher notes and answers stay in the app.
export function worksheet(trace: Trace) {
  const kind = trace.visual.kind
  const task = activity[kind]
  const title = escape(topics[kind].title)
  const columns = trace.methods.map((label) => '<th scope="col">' + escape(label) + '</th>').join('')
  const rows = trace.steps
    .map((step) => '<tr><th scope="row">' + escape(step.label) + '</th><td></td><td></td><td></td></tr>')
    .join('\n')
  return `<!doctype html>
<html lang="zh-CN"><head>
<meta charset="utf-8">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Python 独立练习 · ${title}</title>
<style>
@page { size:A4; margin:12mm }
* { box-sizing:border-box }
body { max-width:186mm; margin:auto; color:#183b45; background:white; font:10pt/1.5 system-ui,sans-serif }
header { border-bottom:1.5pt solid #127466; display:flex; align-items:baseline; gap:8pt; flex-wrap:wrap }
header span { margin-left:auto }
h1,h2 { color:#0e6259; font-size:16pt; margin:0 0 1.5mm }
h2 { margin:3mm 0 1mm; font-size:11pt }
p { margin:1mm 0 }
pre { white-space:pre-wrap; overflow-wrap:anywhere; border:1px solid #91acae; border-radius:5px; padding:2mm 3mm; margin:2mm 0; font:10pt/1.32 Consolas,monospace }
table { width:100%; border-collapse:collapse; table-layout:fixed; margin-top:2mm; font-size:9pt }
th,td { border:1px solid #91a3aa; padding:.65mm; height:7mm; overflow-wrap:anywhere }
tr { break-inside:avoid }
th:first-child { width:18% }
.line { border-bottom:1px solid #a8babe; height:8mm }
@media screen { body { padding:16px } }
@media print { body,h1,h2 { color:black } }
</style>
</head><body>
<header><h1>${title}</h1><strong>Python 独立练习</strong><span>日期 ____________</span></header>
<p><b>学习目标　</b>${escape(task.goal)}</p>
<h2>01　先预测</h2>
<pre><code>${escape(trace.code.join('\n'))}</code></pre>
<p>${escape(trace.question)} 如果没有分歧，写“始终一致”。</p>
<p>我的预测 ____________________________　理由 _______________________________________</p>
<h2>02　按步骤核对</h2>
<p>${escape(task.record)}</p>
<table><thead><tr><th scope="col">检查点</th>${columns}<th scope="col">判断依据</th></tr></thead>
<tbody>${rows}</tbody></table>
<p>最终输出 ____________________________　哪一步最能说明原因？ _______________________</p>
<h2>03　改动输入，再验证</h2>
<p>${escape(task.transfer)}</p>
<div class="line"></div><div class="line"></div><div class="line"></div>
</body></html>`
}

export function downloadWorksheet(trace: Trace) {
  const file = new Blob([worksheet(trace)], { type: 'text/html;charset=utf-8' })
  const url = URL.createObjectURL(file)
  try {
    const link = document.createElement('a')
    link.href = url
    link.download = 'Python-' + topics[trace.visual.kind].title + '-独立练习.html'
    link.click()
  } finally {
    setTimeout(() => URL.revokeObjectURL(url), 2000)
  }
}
