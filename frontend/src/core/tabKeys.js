const TAB_SELECTOR = '[role="tab"]';

/** Index of the tab that should receive focus after `key`, or null when the key is not a tab key. */
export function nextTabIndex(key, current, count) {
  switch (key) {
    case 'ArrowRight': return (current + 1) % count;
    case 'ArrowLeft': return (current - 1 + count) % count;
    case 'Home': return 0;
    case 'End': return count - 1;
    default: return null;
  }
}

/**
 * Svelte action for a role="tablist": arrow/Home/End move focus and activate the tab.
 * Pair with tabindex={selected ? 0 : -1} on each tab so only the selected one is a tab stop.
 */
export function tabKeys(node) {
  function handleKeydown(event) {
    const tabs = [...node.querySelectorAll(TAB_SELECTOR)];
    const current = tabs.indexOf(document.activeElement);
    if (current === -1) return;
    const next = nextTabIndex(event.key, current, tabs.length);
    if (next === null) return;
    event.preventDefault();
    tabs[next].focus();
    tabs[next].click();
  }

  node.addEventListener('keydown', handleKeydown);
  return { destroy: () => node.removeEventListener('keydown', handleKeydown) };
}
