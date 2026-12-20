export const sample = [
  'import pandas as pd',
  "trips = pd.read_csv('trips.csv')",
  "alerts = pd.read_csv('alerts.csv')",
  "valid = alerts.dropna(subset=['line', 'day'])",
  "paired = trips.merge(valid, on=['line', 'day'])",
  "counts = paired.groupby('line').size()",
  'assert counts.sum() == len(paired)',
].join('\n')
