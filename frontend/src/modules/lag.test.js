import { describe, expect, it } from 'vitest';
import { HIGH_LAG_THRESHOLD, lagRatio, lagSeverity, maxLag } from './lag.js';

describe('lagSeverity', () => {
  it('is ok when there is no lag', () => {
    expect(lagSeverity(0)).toBe('ok');
  });

  it('is warn for lag up to and including the threshold', () => {
    expect(lagSeverity(1)).toBe('warn');
    expect(lagSeverity(HIGH_LAG_THRESHOLD)).toBe('warn');
  });

  it('is high above the threshold', () => {
    expect(lagSeverity(HIGH_LAG_THRESHOLD + 1)).toBe('high');
  });

  it('honours a custom threshold', () => {
    expect(lagSeverity(50, 10)).toBe('high');
    expect(lagSeverity(5, 10)).toBe('warn');
  });
});

describe('lagRatio', () => {
  it('is zero for zero lag', () => {
    expect(lagRatio(0, 200)).toBe(0);
  });

  it('is the share of the maximum', () => {
    expect(lagRatio(50, 200)).toBe(0.25);
    expect(lagRatio(200, 200)).toBe(1);
  });

  it('clamps values over the maximum to one', () => {
    expect(lagRatio(500, 200)).toBe(1);
  });

  it('is zero when the maximum is zero', () => {
    expect(lagRatio(0, 0)).toBe(0);
    expect(lagRatio(10, 0)).toBe(0);
  });

  it('clamps negative lag to zero', () => {
    expect(lagRatio(-5, 100)).toBe(0);
  });
});

describe('maxLag', () => {
  it('returns the largest lag', () => {
    expect(maxLag([3, 90, 12])).toBe(90);
  });

  it('is zero for an empty list', () => {
    expect(maxLag([])).toBe(0);
  });
});
