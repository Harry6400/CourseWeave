import type { Index, Node } from './topology'

// Expand only a topic named in the course. Never infer a student diagnosis or create a graph edge.
const vocabulary: Record<string, string> = {
  变量与类型: 'int float bool str type isinstance 变量绑定',
  字符串处理: 'split strip replace startswith join 字符串',
  类型转换: 'astype to_numeric to_datetime cast 类型转换',
  列表与字典: 'list dict append copy deepcopy items keys values 浅拷贝 可变对象 字典 列表',
  条件分支: 'if elif else 分支',
  循环结构: 'for while range enumerate break continue 循环',
  列表推导式: 'comprehension 推导式',
  函数定义: 'def return lambda 函数',
  异常处理: 'try except finally raise traceback',
  类与对象: 'class self __init__ 实例',
  模块导入: 'import from pip 模块',
  数组运算: 'ndarray array arange numpy reshape 数组',
  文件读取: 'open read_csv read_excel read_json read_table read_parquet csv 编码 分隔符',
  数据框: 'dataframe series columns head shape dtypes index 索引',
  条件筛选: 'loc iloc query isin where 掩码 筛选',
  缺失值: 'dropna fillna isna notna isnull notnull nan na 空值 缺失数据',
  数据去重: 'duplicated drop_duplicates keep 重复键 去重',
  表连接: 'merge join how outer inner 连接键',
  多键连接: 'merge left_on right_on validate many_to_many one_to_many 复合键 双键 双键连接 连接键 错配',
  分组聚合: 'groupby agg count size nunique transform 分组 聚合',
  数据透视: 'pivot pivot_table melt stack unstack 透视表',
  结果校验: 'assert assert_frame_equal pytest 单元测试 边界测试 断言',
  数据可视化: 'plot matplotlib scatter bar hist legend seaborn 折线图 柱状图 散点图',
  机器学习与预测: 'AI 人工智能 ML 机器学习 sklearn scikit-learn',
  特征与标签: 'features feature label target',
  训练集与测试集: 'train_test_split 训练集 测试集 数据划分',
  数据泄漏与预处理: 'leakage scaler standardscaler fit_transform',
  多数类基线: 'baseline dummyclassifier',
  最近邻分类: 'knn k近邻 kneighborsclassifier',
  混淆矩阵: 'confusion_matrix 误报 漏报',
  精确率与召回率: 'precision recall precision_score recall_score 查准率 查全率',
  分类阈值与误差分析: 'threshold 阈值调优',
  大模型与检索问答: 'AI 人工智能 LLM 大语言模型',
  文本分块与来源编号: 'chunk chunking 切片',
  向量嵌入: 'embedding embeddings 文本向量',
  余弦相似度: 'cosine_similarity cosine',
  '语义检索与 Top-K': 'topk 向量检索 retrieval',
  提示词与结构化输出: 'prompt 提示工程 json',
  '检索增强生成 RAG': 'rag 检索增强问答',
  引文核验与拒答: '引用核验 幻觉 hallucination',
  问答回归测试: '评测集 问答评测',
}
const errors: Record<string, string> = {
  列表与字典: 'KeyError IndexError',
  数据框: 'KeyError',
  文件读取: 'FileNotFoundError UnicodeDecodeError ParserError',
  类型转换: 'ValueError TypeError',
  变量与类型: 'NameError TypeError',
  多键连接: 'MergeError KeyError',
  条件筛选: 'IndexingError',
  模块导入: 'ModuleNotFoundError ImportError',
  结果校验: 'AssertionError',
}
const normal = (v?: string) => (v || '').normalize('NFKC').trim().toLowerCase()
const compact = (v: string) =>
  v.replace(/^(?:(?:pd|df|plt|np|pandas|dataframe|numpy)\.)+/, '').replace(/\(\)?$/, '')
const group = (values?: string) => new Set((values || '').toLowerCase().split(' ').filter(Boolean))
const named = new Map(
  [...new Set([...Object.keys(vocabulary), ...Object.keys(errors)])].map((topic) => [
    normal(topic),
    { terms: group(vocabulary[topic]), errors: group(errors[topic]) },
  ]),
)

function oneEdit(a: string, b: string) {
  if (Math.abs(a.length - b.length) > 1) return false
  if (b.length > a.length) [a, b] = [b, a]
  let i = 0
  while (i < b.length && a[i] === b[i]) i++
  if (a.length > b.length) return a.slice(i + 1) === b.slice(i)
  return (
    i < b.length &&
    (a.slice(i + 1) === b.slice(i + 1) ||
      (a[i] === b[i + 1] && a[i + 1] === b[i] && a.slice(i + 2) === b.slice(i + 2)))
  )
}

/** Precompute strings once per graph. All terms have to match the same point. */
export function graphSearch(g: Index, code: (node: Node) => string) {
  const spellings = new Set<string>()
  const rows = g.nodes.map((node) => {
    const title = normal(node.nodeName)
    const dictionary = named.get(title)
    dictionary?.terms.forEach((term) => {
      if (/^[a-z_]{4,}$/.test(term)) spellings.add(term)
    })
    return {
      node,
      title,
      id: normal(code(node)),
      dictionary,
      chapter: normal(g.chapter.get(node.catalogNodeId ?? 0)),
      description: normal(node.description),
      quote: normal(node.sourceQuote),
      position: normal(node.sourceLocation),
    }
  })
  return (raw: string) => {
    const text = normal(raw)
    const terms = [...new Set(text.split(/\s+/).filter(Boolean))].map((word) => ({
      word,
      token: compact(word),
    }))
    const hits: Array<{ node: Node; score: number; hint: string }> = []
    for (const r of rows) {
      let score = 0,
        hint = '',
        weight = 0,
        matched = true
      for (const { word, token } of terms) {
        let rank: number,
          reason = ''
        if (r.title === word || r.id === word) rank = 0
        else if (r.title.includes(word) || r.id.includes(word)) rank = 1
        else if (r.chapter.includes(word)) {
          rank = 2
          reason = '章节'
        } else if (r.quote.includes(word) || r.position.includes(word)) {
          rank = 3
          reason = '原文 · ' + (r.node.sourceLocation || '材料引文')
        } else if (r.description.includes(word)) {
          rank = 4
          reason = '知识点说明'
        } else if (r.dictionary?.terms.has(token)) {
          rank = 5
          reason = '课程术语 · ' + token
        } else if (r.dictionary?.errors.has(token)) {
          rank = 6
          reason = '排查线索 · ' + word
        } else {
          matched = false
          break
        }
        score += rank
        if (rank > weight) {
          weight = rank
          hint = reason
        }
      }
      if (matched) hits.push({ node: r.node, score, hint })
    }
    if (text) hits.sort((a, b) => a.score - b.score || a.node.id - b.node.id)
    const only = terms.length === 1 ? terms[0].token : ''
    const alternatives =
      !hits.length && /^[a-z_]{5,32}$/.test(only)
        ? [...spellings]
            .filter((term) => oneEdit(term, only))
            .sort()
            .slice(0, 3)
        : []
    return { hits, alternatives }
  }
}
