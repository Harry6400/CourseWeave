export const guides = [
  { goal:'解释关键步骤', action:'圈出决定输出的一行，写出前后的变量值', proof:'再口述省略关键一步的后果',
    check:'能用一组具体输入，从中间状态解释输出为何改变或保持不变。',
    oral:'保持输入不变，跳过哪一步最可能改变结果？', verify:'听到关键一步前后的具体值，能联系到输出。' },
  { goal:'逐条验收', action:'把要求拆成输入、限制和输出，为每项配一个用例', proof:'再指出只看样例会漏掉的要求',
    check:'每项要求都对应一条可复现的测试，预测和实测有差异时能定位到具体条件。',
    oral:'即使样例通过，哪一条要求仍可能没有实现？', verify:'能从原要求找到遗漏，给出能验证它的输入与预期。' },
  { goal:'设计边界测试', action:'先写一个普通用例，只改一项得到边界用例', proof:'再给常规和边界输入各写一条断言',
    check:'运行前已写下两组预期。刻意改错一个条件时，至少一条断言能抓住错误。',
    oral:'哪一项取边界值时，最容易暴露这个实现的问题？', verify:'只改变一个条件，能指出具体失败的断言及原因。' },
  { goal:'验证相同输出', action:'找两种在一个样例上结果相同的写法', proof:'再用最小反例检验两种写法是否等价',
    check:'指出反例里最早出现差异的一步，能用输入和中间记录说明哪种写法符合要求。',
    oral:'两份程序都给出同样的结果。怎样检验它们的处理过程？', verify:'有能区分两种写法的输入，判断依据能对应到具体步骤。' },
  { goal:'独立换题', action:'把材料换成另一种业务背景，从空白开始重做', proof:'再解释输入条件如何对应到程序的每一步',
    check:'能写出新输入和预期，独立完成实现，用一条常规测试和一条边界测试复核。',
    oral:'换了数据和字段，哪些条件要重写，哪条规则仍然成立？', verify:'观察能否独立还原规则、实现并验证，记录最先停顿的地方。' },
  { goal:'挑战新约束', action:'只改变一条业务规则，比较原方案和修改后的方案', proof:'再说明原方案适用与失效的条件',
    check:'能给出一组区分新旧规则的输入，再用一组不受影响的输入验证修改范围。',
    oral:'能否让原方案在新条件下失效，同时保留一个仍适用的例子？', verify:'能说明适用范围，并用两组预测和实测支持判断。' },
]

// Only authored exercises and sentence fragments may enter the student document.
const join = '行程表为 [("A",1),("B",2)]，告警表为 [("A",1),("A",1),("B",1),("B",2)]。每对值表示线路和日期，每行告警是独立事件。用 pandas 找出同线路同日的所有行程与告警配对，保留两表的原行号。'
const dedup = '订单按到达顺序为 [("东",1,10),("东",1,12),("西",1,9)]，字段是门店、店内单号、金额。每笔订单只保留最后一次上报，用 pandas 列出保留的原行号。'
const counts = '记录为 [("A",1),("A",1),("B",None),("B",2)]，分别表示线路和告警编号。用 pandas 按线路统计记录总数和不同的有效编号数。'
const examples = new Map([
  ['多键连接',join], ['双键连接',join], ['双键内连接',join], ['数据去重',dedup], ['双键去重',dedup],
  ['分组聚合',counts], ['分组计数',counts],
  ['循环累加','库存初值为 0。按顺序处理 [2, -2, 5]，用 Python 记录每次增减后的库存与最终库存。'],
  ['列表拷贝','已知 x = [[2], [3]]，要创建 y。向 y 的首个子列表追加 5 时，要求 x 保持原样。用 Python 实现并记录两份列表。'],
  ['列表与字典','两次出行的初始记录都是 {"delay": 2}。用 Python 建立记录列表，只把第一次延误增加 3 分钟，核对两条记录。'],
  ['条件筛选','三次行程的延误为 [4, 5, 6] 分钟。用 Python 分别列出超过五分钟和至少五分钟的行程下标。'],
  ['缺失值','延误记录为 [0, None, 6]，None 表示尚未上报。用 Python 分别统计已上报次数和已上报数据的平均值。'],
  ['数据框','用 pandas 建立行索引为 [9, 2, 8]、线路列为 ["M", "M", "N"] 的表。检查行标签和线路编号是否分别唯一。'],
  ['变量与类型','线路编号 "003" 与 "3" 代表不同线路。用 Python 检查转换数据类型前后的比较结果。'],
  ['文件读取','CSV 的两列是线路和客流，两行分别为 003,12 和 3,7。用 pandas 读取并验证两条线路仍可区分，客流可相加。'],
  ['结果校验','输入订单编号为 [1, 2, 3]。程序输出每笔订单对应的发货编号。用 Python 检查是否恰好每笔订单发货一次。'],
  ['告警分析','行程为 [("A",1),("B",2)]，告警为 [("B",1),("B",2)]。用 Python 列出无法匹配同线路同日行程的告警。'],
  ['数据可视化','东线有 40 次行程、5 次告警，西线有 10 次行程、3 次告警。用 Python 分别为总量和每趟平均告警数设计图表。'],
])

export function studentPage(topic: string, focus: number, action: number, proof: number) {
  const example = examples.get(topic) ?? '从本次作业中选一个可验证的要求，写出最小输入、限制条件和期望输出。'
  const guide = guides[focus]
  const challenge = example === join && focus === 3
    ? '对照另一种写法，先按线路和日期去掉重复告警，只留第一条，再仅按日期连接。两次结果的行数和来源行对分别相同吗？' : ''
  const suggestion = guides[action].action + '，' + guides[proof].proof + '。'
  return `<!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>独立练习卡</title>
<style>
@page { margin:18mm }
body{margin:0 auto;max-width:170mm;padding:14px 18px;color:#203d46;background:white;font:14px/1.7 system-ui,sans-serif;overflow-wrap:anywhere}
h1{font-size:17px;color:#126a60;margin:0 0 10px;border-bottom:1px solid #b9dad4;padding-bottom:8px}
p{margin:7px 0}b{color:#14685d;margin-right:10px}
@media screen{section{display:none}}
@media print{body,h1,b{color:black}section p{margin-top:10mm;height:26mm;border-bottom:1px solid #809492}}
</style></head><body>
<h1>独立练习卡 · ${guide.goal}</h1>
<p><b>材料</b>${example}${challenge}</p>
<p><b>建议</b>${suggestion}</p>
<p>独立完成。先记下预测和原因，再运行核对，留下测试过程。</p>
<p><b>自检</b>${guide.check}</p>
<section><p>我的预测与理由</p><p>实际操作和测试记录</p><p>新输入与验证结论</p></section>
</body></html>`
}

export function downloadCard(page: string) {
  const link = document.createElement('a')
  const url = URL.createObjectURL(new Blob([page], { type: 'text/html;charset=utf-8' }))
  try {
    link.href = url
    link.download = '独立练习卡.html'
    link.click()
  } finally {
    setTimeout(() => URL.revokeObjectURL(url), 2000)
  }
}
