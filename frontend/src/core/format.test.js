import { describe, expect, it } from 'vitest';
import { formatDateTime, formatNumber, formatRelativeTime } from './format.js';

const NOW = Date.parse('2026-12-04T12:00:00Z');
const secondsAgo = (s) => new Date(NOW - s * 1000).toISOString();

const relative = new Intl.RelativeTimeFormat(undefined, { numeric: 'auto' });

describe('formatRelativeTime', () => {
  it.each([
    [0, 0, 'second'],
    [12, -12, 'second'],
    [120, -2, 'minute'],
    [7200, -2, 'hour'],
    [172800, -2, 'day']
  ])('%i seconds elapsed picks the largest fitting unit', (seconds, value, unit) => {
    expect(formatRelativeTime(secondsAgo(seconds), NOW)).toBe(relative.format(value, unit));
  });

  it('returns null for missing or invalid input', () => {
    expect(formatRelativeTime(null, NOW)).toBeNull();
    expect(formatRelativeTime('not a date', NOW)).toBeNull();
  });
});

describe('formatDateTime', () => {
  it('returns null when missing and the raw value when unparseable', () => {
    expect(formatDateTime(undefined)).toBeNull();
    expect(formatDateTime('garbage')).toBe('garbage');
  });

  it('formats a valid ISO date', () => {
    expect(formatDateTime('2026-12-04T12:00:00Z')).toMatch(/2026/);
  });
});

describe('formatNumber', () => {
  it('groups digits per locale', () => {
    expect(formatNumber(1234567)).toMatch(/1\D?234\D?567/);
  });
});
