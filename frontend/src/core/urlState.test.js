import { beforeEach, describe, expect, it } from 'vitest';
import { readParam, writeParams } from './urlState.js';

beforeEach(() => {
  window.history.replaceState(null, '', '/');
});

describe('urlState', () => {
  it('reads a param that is present and null for one that is not', () => {
    window.history.replaceState(null, '', '/?cluster=prod');
    expect(readParam('cluster')).toBe('prod');
    expect(readParam('topic')).toBeNull();
  });

  it('sets params and encodes their values', () => {
    writeParams({ topic: 'orders v1', tab: 'content' });
    expect(readParam('topic')).toBe('orders v1');
    expect(readParam('tab')).toBe('content');
    expect(window.location.search).toContain('topic=orders+v1');
  });

  it.each([[null], [undefined], ['']])('removes a param set to %s', (empty) => {
    window.history.replaceState(null, '', '/?topic=a&tab=b');
    writeParams({ topic: empty });
    expect(readParam('topic')).toBeNull();
    expect(readParam('tab')).toBe('b');
  });

  it('does not add history entries', () => {
    const before = window.history.length;
    writeParams({ topic: 'a' });
    expect(window.history.length).toBe(before);
  });
});
