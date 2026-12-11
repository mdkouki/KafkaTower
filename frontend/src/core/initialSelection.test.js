import { describe, expect, it } from 'vitest';
import { pickInitial } from './initialSelection.js';

describe('pickInitial', () => {
  it('returns the requested value when it is present', () => {
    expect(pickInitial(['a', 'b', 'c'], 'b')).toBe('b');
  });

  it('falls back to the first value when the request is absent from the list', () => {
    expect(pickInitial(['a', 'b'], 'x')).toBe('a');
  });

  it('falls back to the first value when nothing was requested', () => {
    expect(pickInitial(['a', 'b'], null)).toBe('a');
    expect(pickInitial(['a', 'b'], undefined)).toBe('a');
  });

  it('returns null when there are no values', () => {
    expect(pickInitial([], 'a')).toBeNull();
    expect(pickInitial([], null)).toBeNull();
  });
});
