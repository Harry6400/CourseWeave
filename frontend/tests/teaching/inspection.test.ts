import { it, expect } from 'vitest'
import { lecture, explain, scanCsv } from '../../src/teaching/studio/inspection/checks'

it('extracts a prompt and its output without running Python',()=>{
  const result=lecture('pandas==2.1\n>>> import pandas as pd\n>>> df.append(other)\n   a\n0  1')
  expect(result.packages).toContain('pandas')
  expect(result.examples[1]?.output).toContain('0  1')
  expect(result.risks.join()).toContain('append')
  expect(lecture('>>> print(42)').risks.join()).toContain('输出')
})
it('pins the last exception to its traceback frame',()=>{
  const result=explain('  File "a.py", line 3\n    df["line"]\nKeyError: \'line\'')
  expect(result).toMatchObject({message:"KeyError: 'line'",line:'3',source:'df["line"]'})
  expect(result?.guide?.[0]).toContain('列名')
  expect(explain('hello')).toBeUndefined()
})
it('redacts entire CSV including unrecognized names, even in multiline strings',()=>{
  const result=scanCsv('姓名,备注,其他\nCANARY,"a,b\nCANARY",demo@example.test')
  expect(result.flags).toContain('1 列 · 字段')
  expect(result.flags).toContain('3 列 · 样本')
  expect(JSON.stringify(result)).not.toMatch(/CANARY|demo/)
  expect(()=>scanCsv('"未结束')).toThrow()
})
