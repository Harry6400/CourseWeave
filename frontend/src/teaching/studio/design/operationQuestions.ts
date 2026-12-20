import type { EvidenceOperation, GroundedQuestion } from '../../api/grounding'

type Prompt = Omit<GroundedQuestion, 'key'>

function extreme(high: boolean): Prompt {
  const op = high ? 'max()' : 'min()'
  const values = high ? '3、9、9' : '3、3、9'
  return {
    prompt: '给三行依次编号，数值为 ' + values + '。' + op + ' 得到什么值？哪些原始行取到了这个值？',
    expected: '能给出极值和所有并列行的编号，解释只保留汇总值时丢失了哪些信息。',
    variation: '只删掉一条并列记录，预测极值和符合条件的行数各会怎样变化。',
  }
}

function fill(forward: boolean): Prompt {
  return {
    prompt: '按时间排好四行，依次为缺失、3、缺失、9。逐行写出 ' + (forward ? 'ffill()' : 'bfill()') + ' 的结果。',
    expected: forward ? '开头仍缺失，中间空位沿用 3。能指出提供该值的原始行。'
      : '开头补 3，中间空位补 9。能指出提供该值的原始行。',
    variation: '交换中间两行。先按现在的顺序填，再按时间排序后填，比较结果。',
  }
}

function keep(first: boolean): Prompt {
  const arg = first ? 'first' : 'last'
  return {
    prompt: "用键 A、B、A 和不同的行号演示 keep='" + arg + "'。按引文中的去重规则会保留哪几行？",
    expected: first ? '保留第 1、2 行。能说明为什么第 3 行和第 1 行算作一组。'
      : '保留第 2、3 行。能说明为什么第 1 行和第 3 行算作一组。',
    variation: '把第 3 行移到最前，保留原编号。若要留下时间最新的一条，输入顺序应满足什么条件？',
  }
}

// These are small classroom examples. Their numbers are never attributed to the teacher's file.
export const operationQuestions: Record<EvidenceOperation, Prompt> = {
  SUM: {
    prompt: '设一组记录是 2、5、5。手算 sum()，再说明第二个 5 是否应该参与求和。',
    expected: '三条独立记录合计 12。若其中一条是重复上报，需要用事件标识核实。',
    variation: '给两条 5 分别设置相同和不同的事件标识，比较按标识去重后的结果。',
  },
  MEAN: {
    prompt: '设一组记录是 2、缺失、8。分别写出直接 mean() 和先补零后求平均的分子与分母。',
    expected: '默认跳过缺失值时为 10 / 2，补零后为 10 / 3。能解释分母为什么改变。',
    variation: '再加入一条观测值为 0 的记录，判断它和缺失值对平均数的影响是否相同。',
  },
  MEDIAN: {
    prompt: '设一组数是 20、2、4。先排序，再手算 median()。把 20 改成 200 后结果怎样？',
    expected: '中位数两次都是 4。能指出中间位置，并解释平均数为何随大值变化。',
    variation: '再加入 8。现在有四个数，写出参与计算的两个位置和新的中位数。',
  },
  MAX: extreme(true),
  MIN: extreme(false),
  IS_MISSING: {
    prompt: '给出 0、空字符串、None 三个值，先预测 isna() 的布尔结果，再逐行核对。',
    expected: '默认情况下依次为假、假、真。能说明哪一步只检测空值，未改写原表。',
    variation: '约定空字符串表示漏填，如何在检测前统一表示，并保留合法的 0？',
  },
  DROP_MISSING: {
    prompt: '设两行分别缺少日期和备注。用 dropna() 只检查日期时，会留下哪一行？',
    expected: '能指出筛选列和留下的原行号，说明为什么只有备注缺失的行仍保留。',
    variation: '把备注也加入必填列，比较要求任意一列缺失与所有列缺失时的结果。',
  },
  FILL_ZERO: {
    prompt: '设三条读数是 0、缺失、6。写出 fillna(0) 前后的非空记录数和均值。',
    expected: '非空记录数从 2 变成 3，均值从 3 变成 2。能指出哪个 0 来自填补。',
    variation: '怎样增加一个标记列，让下一位读者还能找回原先缺失的位置？',
  },
  FORWARD: fill(true),
  BACKWARD: fill(false),
  MARK_DUPLICATES: {
    prompt: '给键 A、B、A 的每一行编号。对照引文中 duplicated() 的保留参数，逐行预测布尔值。',
    expected: '能说明哪几行被标记，以及为什么生成布尔标记后原表行数不变。',
    variation: '分别使用 keep=False 和默认参数，指出哪个行号的标记发生变化。',
  },
  KEEP_FIRST: keep(true),
  KEEP_LAST: keep(false),
  MULTIPLE_KEYS: {
    prompt: '从引文列出所有匹配键，让右表两行只在其中一列不同。逐一标出能与左表配对的行。',
    expected: '能写出各配对的原始行号，指出少用一个字段时多出的配对。',
    variation: '加入一条所有匹配字段都相同的独立事件，说明为什么此时不能只按键去重。',
  },
}
