import type { Partition } from './units'

// Snake across the rows to keep adjacent units close, including the short final row.
export function constellation(parts: Partition, width: number, height: number) {
  const count = parts.units.length
  const cols = Math.max(
    1,
    Math.min(
      count,
      Math.floor(width / 134),
      Math.max(2, Math.round(Math.sqrt(((count * width) / Math.max(height, 404)) * 0.86))),
    ),
  )
  const rows = Math.max(1, Math.ceil(count / cols))
  const slotWidth = width / cols
  const slotHeight = Math.max(slotWidth >= 156 ? 120 : 126, height / rows)
  const grid = parts.units.map((unit, i) => {
    const row = Math.floor(i / cols)
    const size = Math.min(cols, count - row * cols)
    const col = (row % 2 ? size - 1 - (i % cols) : i % cols) + (cols - size) / 2
    return {
      unit,
      x: (col + 0.5) * slotWidth + Math.sin(row * 3 + 0.5) * Math.min(18, (slotWidth - 132) / 3),
      y: (row + 0.5) * slotHeight - 13 + Math.cos(col * 3 + row) * Math.min((slotHeight - 120) * 0.19, 14),
    }
  })
  return { grid, slotWidth, height: rows * slotHeight, rows }
}
