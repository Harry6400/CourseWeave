import { describe, expect, it } from 'vitest'
import { DOMWrapper, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import JoinLab from '../../src/teaching/studio/JoinLab.vue'
import JoinPrediction from '../../src/teaching/studio/lab/JoinPrediction.vue'
import { activityRows, revealPairs } from '../../src/teaching/studio/lab/joinActivity'
import PythonLab from '../../src/teaching/studio/lab/PythonLab.vue'
import { compareJoinKeys, joinKeys, type JoinKey } from '../../src/teaching/studio/lesson'
import { minimumJoin, projection, type JoinSource } from '../../src/teaching/studio/lab/joinWitness'
import { trace } from '../../src/teaching/studio/lab/traces'
import { worksheet } from '../../src/teaching/studio/lab/worksheet'

const rows = (text: string): JoinKey[] => text.split(' ').map((r) => [r[0], r[1]])
const example = (left: string, right: string, drop = true): JoinSource => ({
  left: rows(left),
  right: rows(right),
  drop,
})

function tables(max: number, start = 0, table: JoinKey[] = []): JoinKey[][] {
  const keys = rows('A1 B1 A2 B2')
  const result = table.length ? [table] : []
  if (table.length < max) {
    for (let k = start; k < keys.length; k++) result.push(...tables(max, k, [...table, keys[k]]))
  }
  return result
}

// Independent exhaustive oracle for tiny tables. Keep all nonempty subsets in original order.
function subsets(all: readonly JoinKey[]) {
  const result: JoinKey[][] = []
  for (let mask = 1; mask < 2 ** all.length; mask++) {
    result.push(all.filter((_, index) => (mask & (1 << index)) !== 0))
  }
  return result
}

function bruteForce(source: JoinSource) {
  let best = Infinity
  const rightSubsets = subsets(source.right)
  for (const left of subsets(source.left)) {
    for (const right of rightSubsets) {
      let extra = 0,
        lost = 0
      right.forEach(([x, y], j) => {
        const suppressed = source.drop && right.slice(0, j).some((r) => r[0] === x && r[1] === y)
        for (const [u, v] of left) {
          const expected = u === x && v === y
          const observed = v === y && !suppressed
          if (expected && !observed) lost++
          if (observed && !expected) extra++
        }
      })
      if (extra || lost) best = Math.min(best, (extra === lost ? 0 : 10) + left.length + right.length)
    }
  }
  return best
}

describe('minimum join counterexample', () => {
  it('distinguishes three minimal ways to lose and add a pair at the same output size', () => {
    const addRight = minimumJoin(example('A1 B1 C2 D3', 'A1 A1 B1 B1 C2 D3'))
    expect(addRight).toEqual({
      left: [1],
      right: [1, 2, 3],
      extra: { left: 1, right: 3 },
      missing: { left: 1, right: 2, kept: 1 },
    })
    const addLeft = minimumJoin(example('B1 A1', 'A1 A1'))
    expect(addLeft).toEqual({
      left: [1, 2],
      right: [1, 2],
      extra: { left: 1, right: 1 },
      missing: { left: 2, right: 2, kept: 1 },
    })
    const separate = example('C2 B3 A1', 'A1 B2 A1')
    const both = minimumJoin(separate)!
    expect(both).toEqual({
      left: [1, 3],
      right: [1, 2, 3],
      extra: { left: 1, right: 2 },
      missing: { left: 3, right: 3, kept: 1 },
    })
    expect(trace('join', projection(separate, both)).steps.at(-1)?.values).toEqual(['2 行', '2 行'])
  })

  it('preserves a single type of error if cancellation is impossible and reports no witness on identical pairs', () => {
    expect(minimumJoin(example('A1', 'A1 A1 B1', false))).toMatchObject({ left: [1], right: [3] })
    expect(minimumJoin(example('A1', 'A1 A1 A1'))).toMatchObject({ left: [1], right: [1, 2] })
    expect(minimumJoin(example('A1 C2', 'A1 C2'))).toBeUndefined()
    expect(minimumJoin(example('A1', 'B2 B2'))).toBeUndefined()
    expect(minimumJoin(example('A1', 'A1 A1', false))).toBeUndefined()
  })

  it('matches full subset enumeration across all small multisets in a two-by-two key domain', () => {
    let verified = 0
    const rightTables = tables(4)
    for (const left of tables(3))
      for (const right of rightTables)
        for (const drop of [true, false]) {
          const source = { left, right, drop }
          const found = minimumJoin(source)
          const expected = bruteForce(source)
          if (!found) {
            if (expected !== Infinity) throw Error('Missed witness ' + JSON.stringify(source))
          } else {
            const experiment = trace('join', projection(source, found))
            const end = experiment.steps.at(-1)!
            const score = (end.values[0] === end.values[1] ? 0 : 10) + found.left.length + found.right.length
            if (!experiment.first || expected !== score)
              throw Error(JSON.stringify({ source, found, expected, score }))
          }
          verified++
        }
    expect(verified).toBe(4692)
  })

  it('preserves quoted commas, empty keys and row order without copying arbitrary strings to the projector', () => {
    const source = {
      ...joinKeys(
        'a,b\n"private,id",\nnormal,2',
        'b,c,a\n,11,"private,id"\n,12,secret\n,13,"private,id"',
        'a',
        'b',
      ),
      drop: true,
    }
    const result = compareJoinKeys(source, true)
    expect(result).toMatchObject({
      correct: 2,
      wrong: 2,
      extra: ['左 1 行 × 右 2 行'],
      missing: ['左 1 行 × 右 3 行'],
    })
    const reduced = projection(source, minimumJoin(source)!)
    expect(reduced).toEqual({ first: 'A1', second: 'A1, B1, A1', mode: 'dedup' })
    const page = worksheet(trace('join', reduced))
    expect(page).not.toMatch(/private,id|secret|错配|漏配/)
    expect(page).toContain('L1 × R3')
  })

  it('indexes each table once and rejects input outside the 150 row contract', () => {
    let reads = 0
    const observe = (values: JoinKey[]) =>
      new Proxy(values, {
        get(target, k) {
          if (typeof k === 'string' && /^\d+$/.test(k) && ++reads > 300) throw Error('Repeated row scan')
          return Reflect.get(target, k)
        },
      })
    const many = Array.from({ length: 150 }, (_, i): JoinKey => ['route-' + i, 'day-' + i])
    const right = many.slice()
    right[148] = many[149]
    right[147] = ['other', 'day-147']
    const witness = minimumJoin({ left: observe(many), right: observe(right), drop: true })
    expect(witness?.left).toEqual([148, 150])
    expect(witness?.right).toEqual([148, 149, 150])
    expect(reads).toBe(300)
    expect(() => minimumJoin({ left: [], right, drop: true })).toThrow()
    expect(() => minimumJoin({ left: many, right: [...right, right[0]], drop: true })).toThrow()
  })
})

describe('counterexample controls', () => {
  it('keeps original row numbers when the unrelated row precedes a non-contiguous duplicate', () => {
    const source = example('C3 A1', 'B1 A1 C2 A1')
    expect(revealPairs(activityRows(source, 'minimum'))).toEqual({
      bothKeys: ['L2 × R2', 'L2 × R4'], secondOnly: ['L2 × R1', 'L2 × R2'],
    })
    const masked = activityRows(source, 'mask')
    expect(masked.hidden).toBe(1)
    expect(revealPairs(masked).secondOnly).toEqual(['L2 × R2'])
    expect(source.right).toHaveLength(4)
  })

  it('hides the result at every step, restores hidden rows and accepts a fresh store-day example', async () => {
    const stage = mount(JoinPrediction, { global: { plugins: [ElementPlus], stubs: { teleport: true } } })
    const result = '[aria-label="核对结果"]'
    const click = (label: string) => stage.findAll('button').find((b) => b.text() === label)!.trigger('click')
    const predict = async () => {
      expect(stage.find(result).exists()).toBe(false)
      expect(stage.findAll('button').find((b) => b.text() === '揭示配对')!.attributes('disabled')).toBeDefined()
      await stage.get('input[type="radio"]').setValue(true)
      await click('揭示配对')
      return stage.get(result).text()
    }
    try {
      await nextTick()
      expect((await predict()).match(/6 行/g)).toHaveLength(2)
      await click('缩到最小反例')
      const pairs = await predict()
      expect(pairs).toContain('线路和日期 · 2 行　L1 × R1，L1 × R2')
      expect(pairs).toContain('先去重再按日期 · 2 行　L1 × R1，L1 × R3')
      await click('遮住 R3')
      expect(stage.findAll('tbody tr')).toHaveLength(3)
      expect(await predict()).toContain('先去重再按日期 · 1 行')
      await click('恢复遮挡行')
      expect(stage.findAll('tbody tr')).toHaveLength(4)
      await predict()
      await click('换成门店与营业日')
      expect(stage.text()).not.toContain('L1 × R1')
      await stage.get('[aria-label="门店左表"]').setValue('门店,营业日\n东,3')
      const right = stage.get('[aria-label="门店右表"]')
      await right.setValue('门店,营业日\n西,3\n东,3\n东,3')
      expect(await predict()).toContain('门店和营业日 · 2 行　L1 × R2，L1 × R3')
      await right.setValue('门店,营业日\n西,3')
      expect(stage.find(result).exists()).toBe(false)
      await click('恢复原表')
      expect(stage.findAll('tbody tr')).toHaveLength(10)
      expect(stage.emitted('append')).toBeUndefined()
    } finally {
      stage.unmount()
    }
  })

  it('loads only the chosen synthetic rows on request, preserving the original tables', async () => {
    const wrapper = mount(JoinLab, {
      global: {
        plugins: [ElementPlus],
        stubs: { PythonLab: { props: ['seed'], template: '<div class="projection">{{seed}}</div>' } },
      },
    })
    try {
      expect(wrapper.text()).toContain('保留 4 行')
      expect(wrapper.text()).toContain('同为两行')
      const original = wrapper.get('textarea').element.value
      await wrapper.get('.witness button').trigger('click')
      expect(wrapper.get('.projection').text()).toContain('A1, A1, B1')
      expect(wrapper.get('textarea').element.value).toBe(original)
      await wrapper.get('textarea').setValue('线路,日期\nA,9')
      expect(wrapper.get('.witness').text()).toContain('不能证明')
      expect(wrapper.find('.witness button').exists()).toBe(false)
      await wrapper.get('textarea').setValue('线路,日期\nA,9\nA,1')
      expect(wrapper.get('.witness').text()).toContain('原第 2 行 → L1')
    } finally {
      wrapper.unmount()
    }
  })

  it('keeps diagnosis out of prediction, reopens a reduced run, and does not auto-append a script', async () => {
    const stage = new DOMWrapper(document.body)
    const app = mount(PythonLab, {
      props: { start: 'join', remaining: 24 },
      global: { plugins: [ElementPlus] },
    })
    try {
      await nextTick()
      expect(stage.find('.witness').exists()).toBe(false)
      await stage.get('.choices button').trigger('click')
      await stage.get('.lab-primary').trigger('click')
      await stage.get('.lab-stage').trigger('keydown', { key: 'End' })
      expect(stage.get('.witness').text()).toContain('保留 4 行')
      await stage.get('.witness button').trigger('click')
      expect(stage.find('.witness').exists()).toBe(false)
      expect(stage.findAll('.choices button')).toHaveLength(4)
      expect(stage.get('.predict .lab-primary').attributes('disabled')).toBeDefined()
      expect(app.emitted('append')).toBeUndefined()
    } finally {
      app.unmount()
    }
  })
})
