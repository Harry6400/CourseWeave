"""Optional local parity check. Run with Python 3.10+, pandas and Node 22.22+.
Only the four operations below are performed. No source text or user input is executed.
"""
from copy import deepcopy
from itertools import product
import json
from pathlib import Path
import random
import subprocess

import pandas as pd


FRONTEND = Path(__file__).resolve().parents[2]
NODE_RUNNER = """
import {readFileSync} from 'node:fs'
import {trace} from './src/teaching/studio/lab/traces.ts'
const cases = JSON.parse(readFileSync(0, 'utf8'))
const observations = cases.map(([topic, input]) => {
  const {steps, first} = trace(topic, input)
  return [first, steps.map(s => [s.values, s.pair ?? s.groups ?? s.lists ?? null])]
})
process.stdout.write(JSON.stringify(observations))
"""


def dataset():
    rng = random.Random(32)
    for _ in range(45):
        def rows(symbols, limit):
            return [rng.choice(symbols) for _ in range(rng.randint(1, limit))]

        left = rows(['A1', 'A2', 'B2', 'C3'], 3)
        right = rows(['A1', 'A1', 'A2', 'B2', 'C1'], 4)
        for mode in ['all', 'dedup']:
            yield 'join', mode, left, right

        grouped = rows(['A1', 'A-', 'B-', 'B1', 'B2', 'C3'], 6)
        for mode in ['unique', 'missing']:
            yield 'group', mode, grouped, []

        for mode in ['copy', 'ref', 'deep']:
            yield 'alias', mode, rng.sample(range(-4, 5), 2), rng.sample(range(-4, 5), 2)
        yield 'loop', '', rows(range(-99, 100), 6), []


def reference(topic, mode, first, second):
    if topic == 'join':
        keys = ['line', 'day']
        left = pd.DataFrame([list(row) for row in first], columns=keys)
        right = pd.DataFrame([list(row) for row in second], columns=keys)
        left['L'] = left.index
        right['R'] = right.index
        kept = right.drop_duplicates(keys) if mode == 'dedup' else right
        a = left.merge(kept, on='day')
        b = left.merge(right, on=keys)
        pairs_a = set(zip(a.L, a.R))
        pairs_b = set(zip(b.L, b.R))
        i = j = 0
        for pair in product(left.index, right.index):
            i += pair in pairs_a
            j += pair in pairs_b
            yield [f'{i} 行', f'{j} 行'], [pair in pairs_a, pair in pairs_b], (pair in pairs_a) != (pair in pairs_b)
    elif topic == 'group':
        lines = list(dict.fromkeys(row[0] for row in first))
        for end in range(1, len(first) + 1):
            data = [(row[0], None if row[1] == '-' else int(row[1])) for row in first[:end]]
            grouped = pd.DataFrame(data, columns=['line', 'id']).groupby('line', sort=False)['id']
            series = [grouped.count(), grouped.nunique()] if mode == 'unique' else [grouped.size(), grouped.count()]
            values = [s.reindex(lines, fill_value=0).tolist() for s in series]
            labels = [' · '.join(f'{k} {n}' for k, n in zip(lines, nums)) for nums in values]
            yield labels, values, values[0] != values[1]
    elif topic == 'loop':
        a = b = 0
        for n in first:
            a += n
            b = +n
            yield [str(a), str(b)], None, a != b
    else:
        x = [[n] for n in first]
        y = x if mode == 'ref' else x.copy() if mode == 'copy' else deepcopy(x)
        x[0].append(second[0])
        for turn in range(2):
            if turn:
                x[1] = [second[1]]
            yield [json.dumps(z, separators=(',', ':')) for z in [x, y]], deepcopy([x, y]), x != y


def check():
    cases = list(dataset())
    inputs = [[topic, dict(first=','.join(map(str, a)), second=','.join(map(str, b)), mode=mode)]
              for topic, mode, a, b in cases]
    response = subprocess.run(
        ['node', '--experimental-strip-types', '--input-type=module', '-e', NODE_RUNNER],
        cwd=FRONTEND, input=json.dumps(inputs), encoding='utf-8', capture_output=True, timeout=30)
    if response.returncode:
        raise RuntimeError(response.stderr)
    results = json.loads(response.stdout)
    n = 0
    for case, result in zip(cases, results, strict=True):
        steps = list(reference(*case))
        n += len(steps)
        divergence = next((i for i, (_, _, different) in enumerate(steps, 1) if different), 0)
        expected = [divergence, [[labels, data] for labels, data, _ in steps]]
        if result != expected:
            raise AssertionError((case, result, expected))
    print(f'Python lab parity passed: {len(cases)} cases, {n} checkpoints, pandas {pd.__version__}')


if __name__ == '__main__':
    check()
