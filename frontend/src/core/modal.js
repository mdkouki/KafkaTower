const FOCUSABLE_SELECTOR = [
  'a[href]',
  'button:not([disabled])',
  'input:not([disabled]):not([type="hidden"])',
  'select:not([disabled])',
  'textarea:not([disabled])',
  '[tabindex]'
].map((selector) => `${selector}:not([tabindex="-1"])`).join(',');

const focusableWithin = (node) =>
  [...node.querySelectorAll(FOCUSABLE_SELECTOR)].filter((el) => !el.closest('[inert]'));

function wrapTabFocus(event, node) {
  const items = focusableWithin(node);
  if (items.length === 0) {
    event.preventDefault();
    node.focus();
    return;
  }
  const first = items[0];
  const last = items[items.length - 1];
  const active = document.activeElement;
  if (event.shiftKey && (active === first || active === node)) {
    event.preventDefault();
    last.focus();
  } else if (!event.shiftKey && active === last) {
    event.preventDefault();
    first.focus();
  }
}

/**
 * Svelte action for the element carrying role="dialog": moves focus inside on open, keeps
 * Tab/Shift+Tab inside, closes on Escape and hands focus back to the opener on destroy.
 * The parameter is the close callback.
 */
export function modal(node, onClose) {
  let close = onClose;
  const opener = document.activeElement;

  node.tabIndex = -1;
  (focusableWithin(node)[0] ?? node).focus();

  function handleKeydown(event) {
    if (event.key === 'Escape') {
      event.stopPropagation();
      close();
    } else if (event.key === 'Tab') {
      wrapTabFocus(event, node);
    }
  }

  node.addEventListener('keydown', handleKeydown);

  return {
    update(nextOnClose) {
      close = nextOnClose;
    },
    destroy() {
      node.removeEventListener('keydown', handleKeydown);
      const focusStillHere = node.contains(document.activeElement) || document.activeElement === document.body;
      if (focusStillHere && opener instanceof HTMLElement && opener.isConnected) opener.focus();
    }
  };
}
