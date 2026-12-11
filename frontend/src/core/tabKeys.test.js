import { afterEach, describe, expect, it } from 'vitest';
import { nextTabIndex, tabKeys } from './tabKeys.js';

describe('nextTabIndex', () => {
  it.each([
    ['ArrowRight', 0, 3, 1],
    ['ArrowRight', 2, 3, 0],
    ['ArrowLeft', 1, 3, 0],
    ['ArrowLeft', 0, 3, 2],
    ['Home', 2, 3, 0],
    ['End', 0, 3, 2]
  ])('%s from %i of %i goes to %i', (key, current, count, expected) => {
    expect(nextTabIndex(key, current, count)).toBe(expected);
  });

  it('ignores other keys', () => {
    expect(nextTabIndex('Enter', 0, 3)).toBeNull();
  });
});

describe('tabKeys', () => {
  afterEach(() => {
    document.body.innerHTML = '';
  });

  function mountTabs() {
    const list = document.createElement('div');
    list.setAttribute('role', 'tablist');
    list.innerHTML = '<button role="tab" id="t0">0</button><button role="tab" id="t1">1</button>';
    document.body.append(list);
    const clicked = [];
    list.querySelectorAll('[role="tab"]').forEach((tab) =>
      tab.addEventListener('click', () => clicked.push(tab.id))
    );
    tabKeys(list);
    return { list, clicked };
  }

  it('moves focus and activates the next tab on ArrowRight', () => {
    const { clicked } = mountTabs();
    document.getElementById('t0').focus();
    document.activeElement.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }));
    expect(document.activeElement.id).toBe('t1');
    expect(clicked).toEqual(['t1']);
  });

  it('ignores keys while focus is outside the tabs', () => {
    const { list, clicked } = mountTabs();
    list.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }));
    expect(clicked).toEqual([]);
  });
});
