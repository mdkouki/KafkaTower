import { describe, expect, it } from 'vitest';
import { ageLabel, bulkSummary, failureLines, matchesOwnerFilter, ownerText, positionLabel } from './ownershipFormat.js';
import { queryString } from './ownershipApi.js';

describe('ageLabel', () => {
  it('names the age in days', () => {
    expect(ageLabel(0)).toBe('today');
    expect(ageLabel(1)).toBe('1 day');
    expect(ageLabel(15)).toBe('15 days');
  });
});

describe('bulk results', () => {
  const results = [
    { topic: 'a', success: true },
    { topic: 'b', success: false, message: 'blocked' },
  ];

  it('lists only the failures', () => {
    expect(failureLines(results)).toEqual(['b: blocked']);
    expect(failureLines(undefined)).toEqual([]);
  });

  it('summarises partial outcomes', () => {
    expect(bulkSummary(results)).toBe('1 of 2 done. Not done: b: blocked');
    expect(bulkSummary([results[0]])).toBe('1 of 1 done.');
  });
});

describe('positionLabel', () => {
  it('describes the latest counterparty position', () => {
    expect(positionLabel(null)).toBe('no position yet');
    expect(positionLabel({ decision: 'REJECT', userName: 'Bob', teamName: 'Billing' })).toBe('rejected by Bob (Billing)');
    expect(positionLabel({ decision: 'APPROVE', userName: 'Bob', teamName: 'Billing' })).toBe('approved by Bob (Billing)');
  });
});

describe('owner column', () => {
  const owner = { teamId: 7, teamName: 'Payments' };

  it('shows the team or a dash', () => {
    expect(ownerText(owner)).toBe('Payments');
    expect(ownerText(undefined)).toBe('—');
  });

  it('filters by all, mine, none or one team', () => {
    expect(matchesOwnerFilter(undefined, 'all', [])).toBe(true);
    expect(matchesOwnerFilter(owner, 'mine', [7])).toBe(true);
    expect(matchesOwnerFilter(owner, 'mine', [8])).toBe(false);
    expect(matchesOwnerFilter(undefined, 'mine', [7])).toBe(false);
    expect(matchesOwnerFilter(undefined, 'none', [])).toBe(true);
    expect(matchesOwnerFilter(owner, 'none', [])).toBe(false);
    expect(matchesOwnerFilter(owner, '7', [])).toBe(true);
    expect(matchesOwnerFilter(owner, '8', [])).toBe(false);
  });
});

describe('queryString', () => {
  it('drops empty values and encodes the rest', () => {
    expect(queryString({ a: 'x y', b: '', c: null, d: undefined, e: false, f: 0, g: true })).toBe('?a=x+y&f=0&g=true');
    expect(queryString({})).toBe('');
  });
});
