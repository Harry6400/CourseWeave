import type { pickedExamples } from './lessonExamples'

type Example = ReturnType<typeof pickedExamples>[number]
export function lessonRoutes(item: Example, minutes: 15 | 30 | 45) {
  const k = minutes / 15
  const check = { name: '独立核验', minutes: 4 * k, prompt: item.transfer + ' 请独立写出修改和验证方法。' }
  const routes = [
    { name: '先预测再讨论', steps: [
      { name: '预测输出', minutes: 3 * k, prompt: item.question + ' 暂不运行，先把理由写下来。' },
      { name: '对照推理', minutes: 8 * k, prompt: '请两组对照预测与结果，找出最先出现分歧的一行。' + item.why },
      check,
    ] },
    { name: '先示范再找错', steps: [
      { name: '教师示范', minutes: 6 * k, prompt: '展示一次完整运行，请学生复述输入、操作和输出。' + item.why },
      { name: '找错改错', minutes: 5 * k, prompt: item.question + ' 只改一个输入，让原来的判断失效，解释原因。' },
      check,
    ] },
  ]
  return routes.map(route => {
    let start = 0
    const steps = route.steps.map(s => {
      const from = start
      start += s.minutes
      return { ...s, from, to: start }
    })
    const text = [item.topic + ' · ' + minutes + ' 分钟 · ' + route.name,
      ...steps.map(s => s.from + '–' + s.to + ' 分钟　' + s.name + '　' + s.prompt)].join('\n')
    return { ...route, steps, text }
  })
}
