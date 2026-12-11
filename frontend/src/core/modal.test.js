import { afterEach, describe, expect, it, vi } from 'vitest';
import { modal } from './modal.js';

function mountDialog(innerHtml) {
  const opener = document.createElement('button');
  document.body.append(opener);
  opener.focus();
  const dialog = document.createElement('div');
  dialog.innerHTML = innerHtml;
  document.body.append(dialog);
  return { opener, dialog };
}

const press = (target, key, options = {}) => {
  const event = new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true, ...options });
  target.dispatchEvent(event);
  return event;
};

afterEach(() => {
  document.body.innerHTML = '';
});

describe('modal', () => {
  it('focuses the first focusable element on open', () => {
    const { dialog } = mountDialog('<button id="a">A</button><button id="b">B</button>');
    modal(dialog, () => {});
    expect(document.activeElement.id).toBe('a');
  });

  it('focuses the dialog itself when it has nothing focusable', () => {
    const { dialog } = mountDialog('<p>Nothing to click</p>');
    modal(dialog, () => {});
    expect(document.activeElement).toBe(dialog);
  });

  it('calls the close callback on Escape', () => {
    const { dialog } = mountDialog('<button>A</button>');
    const onClose = vi.fn();
    modal(dialog, onClose);
    press(document.activeElement, 'Escape');
    expect(onClose).toHaveBeenCalledOnce();
  });

  it('uses the latest close callback after update', () => {
    const { dialog } = mountDialog('<button>A</button>');
    const first = vi.fn();
    const second = vi.fn();
    const action = modal(dialog, first);
    action.update(second);
    press(document.activeElement, 'Escape');
    expect(first).not.toHaveBeenCalled();
    expect(second).toHaveBeenCalledOnce();
  });

  it('wraps Tab from the last element to the first', () => {
    const { dialog } = mountDialog('<button id="a">A</button><button id="b">B</button>');
    modal(dialog, () => {});
    document.getElementById('b').focus();
    const event = press(document.activeElement, 'Tab');
    expect(event.defaultPrevented).toBe(true);
    expect(document.activeElement.id).toBe('a');
  });

  it('wraps Shift+Tab from the first element to the last', () => {
    const { dialog } = mountDialog('<button id="a">A</button><button id="b">B</button>');
    modal(dialog, () => {});
    const event = press(document.activeElement, 'Tab', { shiftKey: true });
    expect(event.defaultPrevented).toBe(true);
    expect(document.activeElement.id).toBe('b');
  });

  it('leaves Tab alone between inner elements', () => {
    const { dialog } = mountDialog('<button id="a">A</button><button id="b">B</button>');
    modal(dialog, () => {});
    const event = press(document.activeElement, 'Tab');
    expect(event.defaultPrevented).toBe(false);
  });

  it('skips disabled and inert content when wrapping', () => {
    const { dialog } = mountDialog(
      '<button id="a">A</button><button id="b">B</button><button id="c" disabled>C</button><div inert><button id="d">D</button></div>'
    );
    modal(dialog, () => {});
    document.getElementById('b').focus();
    press(document.activeElement, 'Tab');
    expect(document.activeElement.id).toBe('a');
  });

  it('does not steal focus that moved to another element before destroy', () => {
    const { opener, dialog } = mountDialog('<button>A</button>');
    const action = modal(dialog, () => {});
    const elsewhere = document.createElement('input');
    document.body.append(elsewhere);
    elsewhere.focus();
    action.destroy();
    expect(document.activeElement).toBe(elsewhere);
    expect(document.activeElement).not.toBe(opener);
  });

  it('ignores buttons taken out of the tab order', () => {
    const { dialog } = mountDialog('<button id="a">A</button><button id="b" tabindex="-1">B</button>');
    modal(dialog, () => {});
    const event = press(document.activeElement, 'Tab');
    expect(event.defaultPrevented).toBe(true);
    expect(document.activeElement.id).toBe('a');
  });

  it('returns focus to the opener on destroy', () => {
    const { opener, dialog } = mountDialog('<button>A</button>');
    const action = modal(dialog, () => {});
    action.destroy();
    expect(document.activeElement).toBe(opener);
  });
});
