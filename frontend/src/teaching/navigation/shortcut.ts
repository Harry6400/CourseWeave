export function isShortcut(e: KeyboardEvent) {
  if (e.defaultPrevented || e.isComposing || e.altKey || e.shiftKey || e.repeat) return false
  if (!(e.ctrlKey || e.metaKey) || e.key.toLowerCase() !== 'k') return false
  if (document.querySelector('dialog[open]')) return false
  // Element Plus leaves closed overlays in the DOM, under a display:none ancestor.
  const modals = document.querySelectorAll<HTMLElement>('[aria-modal="true"]:not([aria-hidden="true"])')
  return !Array.from(modals).some(el => el.getClientRects().length > 0)
}
