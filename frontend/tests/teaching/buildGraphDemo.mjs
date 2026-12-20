// Run from frontend. Use an output folder outside the checkout for the optional demo.
import { build } from 'vite'
import { resolve } from 'node:path'
import { writeFile } from 'node:fs/promises'
if (!process.argv[2]) throw Error('请指定演示文件的输出目录')
const { output } = await build({
  envFile: false,
  define: { 'import.meta.env.VITE_API_BASE_URL': JSON.stringify('') },
  logLevel: 'error',
  build: {
    write: false,
    cssCodeSplit: false,
    modulePreload: false,
    assetsInlineLimit: Infinity,
    rolldownOptions: {
      input: resolve('tests/teaching/graphDemo.ts'),
      output: { codeSplitting: false, format: 'iife' },
    },
  },
})
const scripts = output.filter((item) => item.type === 'chunk')
const styles = output.filter((item) => item.fileName.endsWith('.css'))
if (scripts.length !== 1 || !styles.length) throw Error('请检查构建结果')
const html = `<!doctype html>
<html lang="zh-CN"><head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; connect-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; frame-src 'self' blob:; font-src data:; base-uri 'none'; form-action 'none'">
<title>文枢 · Python 教师工作台</title>
<style>${styles.map((item) => item.source).join('\n')}</style>
</head><body><div id="app"></div><script>${scripts[0].code.replace(/<\/script/gi, '<\\/script')}</script></body></html>`
const file = resolve(process.argv[2], 'Python-Classroom.html')
await writeFile(file, html, { encoding: 'utf8' })
const graph = resolve(process.argv[2], 'Python-Graph.html')
await writeFile(
  graph,
  html.replace('<html lang="zh-CN">', '<html lang="zh-CN" data-start-page="graph">'),
  'utf8',
)
const upgrade = resolve(process.argv[2], 'Python-Upgrade.html')
await writeFile(
  upgrade,
  html.replace('<html lang="zh-CN">', '<html lang="zh-CN" data-start-page="graph" data-sample="lesson">'),
  'utf8',
)
console.log(file, graph, upgrade, Buffer.byteLength(html))
